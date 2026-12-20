# Release tooling

Build, sign and publish are separate approvals. Use a clean, reviewed checkout. Keep private keys
and passwords out of Git, CI, command arguments, release artifacts and logs. The updater signing
key is not a Git signing key. Never regenerate it to fix a failed import: installed clients already
trust its public half in `TrustedKeys.kt`, also configured in the backend's `MOD_RELEASE_PUBLIC_KEYS`.

## Staged releases

1. Run `make check-bump V=<V>` before bumping a public release. It checks the committed notes,
   What's-new entry, version, tag availability and clean tree without committing or tagging.
   Create an annotated tag `v<V>` at the approved commit. Test releases use the committed base
   and carry their notes in the annotation body, without a version bump.
2. Run `make prepare V=<V>` without credentials. It builds the tag in a temporary worktree with
   JDK 25 and stages notes, the tag ID, jars and manifests in `build/release/<V>/staged/`.
   Compare the tag and jar hashes with the build output before approving signing. An existing
   stage is never automatically replaced.
3. Approve `release-sign` for `version=<V>`. Its only credential is the existing Ed25519 key
   (one line of base64 PKCS#8 DER) on stdin. The signer checks the staged inputs and trust list,
   signs the exact manifest bytes and verifies each signature. It never uploads.
4. Separately approve `release-publish` for `version=<V>` and `rollout=0` through `100` (always
   `100` for Test). Only the production administrator password goes to stdin. The uploader checks
   every signature, jar and the tagged notes before sending anything to the fixed production API.
   A failed request can leave a partial release; check which jars are live before retrying.

Verify the backend offers **before** pushing the approved branch and exact beta or stable tag.
GitHub and Modrinth fetch the signed jars. Never follow tags automatically or push a test tag.

## Standalone maintainer interface

`make sign V=<V>` and `make publish V=<V>` remain available to maintainers outside managed
sessions. They require `SIGNING_KEY` in the environment and, for uploads, `ADMIN_PASSWORD`.
`DRY_RUN=1` on `publish` still signs. These are not fallbacks for denied managed operations.
Use only throwaway keys and a separate password with an isolated development backend.
See `make help` for options and `python3 tools/release/test_versions.py` for offline checks.
