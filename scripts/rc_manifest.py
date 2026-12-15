"""Standalone unsigned producer identity. No allocation or signing authority."""
import hashlib
import json
import re

REPOSITORY = "arthexis/gway-android"
REPOSITORY_ID = 1498223820
PACKAGE = "com.arthexis.gwayremote"
SHA = re.compile(r"[0-9a-f]{40}\Z")
HEX = re.compile(r"[0-9a-f]{64}\Z")


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


FCM_KEYS = tuple("GWAY_ANDROID_FCM_" + key for key in ("APP_ID", "SENDER_ID", "API_KEY", "PROJECT_ID"))


def validate_fcm_config(env):
    """Preserve legacy all-or-none public client configuration; no credentials."""
    values = [env.get(key, "") for key in FCM_KEYS]
    require(all(type(v) is str and re.fullmatch(r"[A-Za-z0-9:_-]{0,180}", v)
                for v in values), "invalid_fcm_app_configuration")
    require(all(values) or not any(values), "partial_fcm_app_configuration")
    return "configured" if all(values) else "absent"


def identity(source_sha, source_tree, version):
    require(all(type(v) is str and SHA.fullmatch(v) for v in (source_sha, source_tree)),
            "invalid_source")
    require(type(version) is int and 0 < version <= 2100000000, "invalid_version")
    return {"schema": 2, "repository": REPOSITORY, "repository_id": REPOSITORY_ID,
            "source_sha": source_sha, "source_tree": source_tree, "version_code": version,
            "version_name": f"0.2.{version}", "package": PACKAGE}


def candidate_id(source_sha, source_tree, version):
    payload = identity(source_sha, source_tree, version)
    return hashlib.sha256(json.dumps(payload, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def manifest(source_sha, source_tree, version, reserved_id, delivery_sha, run_id, digest):
    payload = identity(source_sha, source_tree, version)
    require(reserved_id == candidate_id(source_sha, source_tree, version), "candidate_identity_mismatch")
    require(delivery_sha == source_sha, "delivery_revision_mismatch")
    require(type(run_id) is int and run_id > 0, "invalid_run")
    require(type(digest) is str and HEX.fullmatch(digest), "invalid_artifact_digest")
    return {**payload, "candidate_id": reserved_id, "build_workflow_sha": delivery_sha,
            "build_run_id": run_id, "unsigned_sha256": digest}


def unsigned_digest(apk):
    """Reject v1 signature entries and APK signing-block markers, not merely bad signatures."""
    import zipfile
    require(apk.is_file() and not apk.is_symlink() and 0 < apk.stat().st_size < 104857600,
            "invalid_unsigned_artifact")
    with zipfile.ZipFile(apk) as archive:
        require("AndroidManifest.xml" in archive.namelist(), "invalid_apk_manifest")
        require(not any(re.fullmatch(r"META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)",
                                     name, re.IGNORECASE) for name in archive.namelist()),
                "unexpected_v1_signature")
        with apk.open("rb") as stream:
            if archive.start_dir >= 16:
                stream.seek(archive.start_dir - 16)
                require(stream.read(16) != b"APK Sig Block 42", "unexpected_apk_signing_block")
    return hashlib.sha256(apk.read_bytes()).hexdigest()


def main():
    import os
    from pathlib import Path
    env = os.environ
    require(env.get("GITHUB_REPOSITORY") == REPOSITORY
            and env.get("GITHUB_REPOSITORY_ID") == str(REPOSITORY_ID), "wrong_repository")
    require(env.get("GITHUB_REF") == "refs/heads/main" and env.get("GITHUB_EVENT_NAME") == "workflow_dispatch"
            and env.get("GITHUB_ACTOR") == env.get("GITHUB_TRIGGERING_ACTOR") == "arthexis"
            and env.get("GITHUB_RUN_ATTEMPT") == "1", "wrong_run_identity")
    path = Path(env["DEST"])
    apk = path / "gway-remote-unsigned.apk"
    require(apk.is_file() and not apk.is_symlink() and 0 < apk.stat().st_size < 104857600,
            "invalid_unsigned_artifact")
    document = manifest(env["EXPECTED_SHA"], env["SOURCE_TREE"], int(env["VERSION_CODE"]),
                        env["CANDIDATE_ID"], env["GITHUB_SHA"], int(env["GITHUB_RUN_ID"]),
                        unsigned_digest(apk))
    with (path / "manifest.json").open("x") as target:
        json.dump(document, target, sort_keys=True)


if __name__ == "__main__":
    main()
