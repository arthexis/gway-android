import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from rc_manifest import REPOSITORY, REPOSITORY_ID, candidate_id, identity, manifest, unsigned_digest, FCM_KEYS, validate_fcm_config
from rc_contracts import CASES, GROUPS, from_junit


class EvidenceTests(unittest.TestCase):
    def test_fcm_configuration_preserves_optional_legacy_mode(self):
        self.assertEqual(validate_fcm_config({}), "absent")
        self.assertEqual(validate_fcm_config(dict.fromkeys(FCM_KEYS, "")), "absent")
        self.assertEqual(validate_fcm_config(dict.fromkeys(FCM_KEYS, "fixture_123")), "configured")
        for key in FCM_KEYS:
            with self.assertRaisesRegex(ValueError, "partial_fcm_app_configuration"):
                validate_fcm_config({key: "fixture"})
        with self.assertRaisesRegex(ValueError, "invalid_fcm_app_configuration"):
            validate_fcm_config(dict.fromkeys(FCM_KEYS, "bad value"))

    def test_repository_bound_identity(self):
        sha, tree = "a"*40, "b"*40
        cid = candidate_id(sha, tree, 820)
        self.assertEqual(cid, hashlib.sha256(json.dumps(identity(sha, tree, 820),
            sort_keys=True, separators=(",", ":")).encode()).hexdigest())
        result = manifest(sha, tree, 820, cid, sha, 123, "c"*64)
        self.assertEqual((result["repository"], result["repository_id"]), (REPOSITORY, REPOSITORY_ID))
        self.assertEqual(result["candidate_id"], cid)
        self.assertNotEqual(cid, candidate_id(sha, tree, 821))
        self.assertNotEqual(cid, candidate_id(sha, "d"*40, 820))
        with self.assertRaisesRegex(ValueError, "candidate_identity_mismatch"):
            manifest(sha, tree, 821, cid, sha, 123, "c"*64)
        with self.assertRaisesRegex(ValueError, "delivery_revision_mismatch"):
            manifest(sha, tree, 820, cid, "e"*40, 123, "c"*64)
        for bad in (0, True, 2100000001):
            with self.assertRaises(ValueError):
                identity(sha, tree, bad)

    def test_first_extracted_successor_matches_remote_allocator(self):
        # Fixed vector from Remote RepositoryCandidate, independent of identity().
        expected = "779dd6ae8d7051805bd68be45ffe633c2370469d155486f2339f2a441a9cee69"
        result = manifest("a"*40, "b"*40, 821, expected, "a"*40, 123, "c"*64)
        self.assertEqual(result["version_name"], "0.2.821")
        self.assertEqual(result["package"], "com.arthexis.gwayremote")
        self.assertEqual(result["repository"], "arthexis/gway-android")
        self.assertEqual(result["repository_id"], 1498223820)

    def test_exact_named_cases_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            suite = ET.Element("testsuite")
            for case in sorted(CASES):
                cls, name = case.rsplit(".", 1)
                ET.SubElement(suite, "testcase", classname=cls, name=name)
            path = root / "TEST-named.xml"
            ET.ElementTree(suite).write(path, encoding="utf-8")
            result = from_junit(root, "a"*40, "b"*40, 123)
            self.assertEqual(result["schema"], 2)
            self.assertEqual(result["repository_id"], REPOSITORY_ID)
            self.assertEqual(result["groups"], dict.fromkeys(GROUPS, "pass"))
            self.assertEqual(result["cases"], sorted(CASES))
            for element in ("skipped", "failure", "error"):
                item = ET.SubElement(suite[0], element)
                ET.ElementTree(suite).write(path)
                with self.assertRaises(ValueError):
                    from_junit(root, "a"*40, "b"*40, 123)
                suite[0].remove(item)
            suite.remove(suite[0])
            ET.ElementTree(suite).write(path)
            with self.assertRaisesRegex(ValueError, "required_contract_cases_missing"):
                from_junit(root, "a"*40, "b"*40, 123)

    def test_unsigned_artifact_rejects_signature_and_missing_manifest(self):
        import zipfile
        with tempfile.TemporaryDirectory() as tmp:
            apk = Path(tmp) / "fixture.apk"
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"synthetic")
            self.assertEqual(unsigned_digest(apk), hashlib.sha256(apk.read_bytes()).hexdigest())
            with zipfile.ZipFile(apk, "a") as archive:
                archive.writestr("META-INF/SIGNER.RSA", b"synthetic")
            with self.assertRaisesRegex(ValueError, "unexpected_v1_signature"):
                unsigned_digest(apk)
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", b"synthetic")
            with self.assertRaisesRegex(ValueError, "invalid_apk_manifest"):
                unsigned_digest(apk)
