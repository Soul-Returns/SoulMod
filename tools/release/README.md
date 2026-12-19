# Release tooling

`make publish V=<V>` builds from the named tag, signs and uploads one jar per released Minecraft
version (`python3 tools/release/versions.py jars <V> v<V>`). Each jar has its own manifest and
signature. See `make help` for options.

## Owner-only credentials

In your own terminal, use your desktop 1Password session or trusted local credential loader to
supply these **environment variables** for one command:

| Variable | Used by | Value |
|---|---|---|
| `SIGNING_KEY` | `make sign`, `make publish` | The existing offline Ed25519 private key: one line of base64 PKCS#8 DER. |
| `ADMIN_PASSWORD` | `make publish` (except `DRY_RUN=1`) | The release backend's admin password. For production: field `ADMIN_PASSWORD` of `main-vps/sky/secret.env` in vault `Agents`. |

The recipes never retrieve credentials. Agents hand off both commands to the owner; they never
run `op`, fetch the key or password, or ask for either to be pasted. Do not pass credentials as
`make` arguments, write the key to disk, or send it to the backend, GitHub or CI. Keep the existing
key: the mod's `TrustedKeys.kt` and the backend's `MOD_RELEASE_PUBLIC_KEYS` contain the corresponding
public key only.

With the environment supplied, run `make sign V=<V>` to sign without uploading or
`make publish V=<V>` to sign and publish. `make publish V=<V> DRY_RUN=1` signs but does not upload
and needs no admin password. `BACKEND=<url>` can point at an isolated backend with its own password.

Publish to the backend **before** pushing `git push --no-follow-tags origin main refs/tags/v<V>` for
a beta or stable release. The GitHub and Modrinth jobs fetch the already signed jars. Never push a
test tag, including with automatic tag following.
