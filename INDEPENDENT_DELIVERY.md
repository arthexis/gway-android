# Independent Android delivery (GWay Remote #1067)

The extracted client is repository ID 1498223820. It produces unsigned APKs
and named hosted test receipts. The existing Remote coordinator records versions, isolates production signing and verifies publication. Stable APKs are published here after explicit approval. This checkout needs no production key.

Candidate identity v2 is SHA-256 of UTF-8 canonical JSON (sorted keys, compact
separators) containing schema 2, repository full name and numeric repository ID,
source commit and full root tree, version code/name and production package.
Historical v1 candidates and receipts must retain their original identities.

The unsigned workflow is disabled unless ANDROID_RC_EXTERNAL_BUILD_ENABLED
is explicitly enabled as part of the coordinated migration. It accepts only
owner-dispatched attempt one on the current exact protected main, after CI,
with the coordinator-reserved version and v2 candidate identity. Its manifest
also binds delivery revision, build run ID and APK digest. The existing signer
must independently verify repository/workflow/run/artifact, approved source,
version, package, debug/test flags, unsigned bytes, current compatibility and
production certificate. A matching candidate digest alone is not proof of
reservation or authority. No secrets or signing step exist here.

The hosted Compose phone workflow emits a bounded v2 named-test receipt,
preserving the original fixed case set; it is synthetic module evidence, not
physical acceptance, publication authority or a live credential check.

## Stable channel and recovery

Keep the [Remote bridge](https://github.com/arthexis/gway-remote/releases/tag/android-v0.2.820) available for old installations. This repository distributes stable updates starting at 821. [829](https://github.com/arthexis/gway-android/releases/tag/android-v0.2.829) shipped directly from reviewed Android source without a mirror PR. See [cutover evidence](https://github.com/arthexis/gway-remote/issues/1067).

For the next release, verify protected main and its exact CI run. The coordinator checks the full source tree and reviewed build inputs. Changes to those inputs require a separate delivery policy review. Preserve the stable package, signer and monotonic version. Reconcile an uncertain dispatch or publication against its original intent before proceeding. Restore temporary grants and verify the public download against the exact approved receipt.

The updater trusts only the legacy bridge and this channel. The extracted channel must publish repository-bound provenance, exact tag,
version and SHA-256 metadata. Missing extracted releases (404) retain the
legacy channel; equal versions with different bytes fail closed. The APK
package, signer and actual increasing version are checked before installation.
No canary behavior, publication policy or credentials are changed.


## Production configuration and CI cache

Published legacy version 816 and the cached signed/installed 818 artifact
both lack the four FCM app configuration resources. The independent build
preserves the original all-or-none public client configuration contract:
absent is valid, partial or malformed is rejected. No laboratory
configuration or sender credential may be substituted.

The independent CI initially used a read-only Gradle cache for every run,
including protected main. This prevents trusted main from refreshing cached
dependencies and makes subsequent PRs vulnerable to Maven Central rate
limits. Allow cache writes only on protected-main pushes; PR and unsigned
candidate builds remain read-only. Preserve every test, exact source check
and the coordinator's first-attempt premerge CI admission. No retry or
suppression is introduced inside the workflow.
