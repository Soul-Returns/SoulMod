# Release tooling

`make publish V=<x.y.z>` builds, signs and uploads a release: one jar per Minecraft version in
`settings.gradle.kts` at the tag (`soul-<x.y.z>+mc<mc>.jar`, `python3 versions.py jars <x.y.z>`), each
with its own manifest and signature (see the Makefile's "auto updater releases" block for every option).

Secrets:

- Signing key: your own 1Password, vault `Personal` (`SIGNING_VAULT`). Not for agents.
- Backend admin password: item `main-vps/sky/secret.env`, field `ADMIN_PASSWORD`, vault `Agents`.
  - Agents: `secret run --env "ADMIN_PASSWORD=main-vps/sky/secret.env/ADMIN_PASSWORD" -- make publish V=<x.y.z>`
  - By hand: plain `make publish V=<x.y.z>` reads it from vault `Agents` with your own 1Password app
    (`op item get … --fields label=ADMIN_PASSWORD`, service-account token unset).
- `ADMIN_PASSWORD=` in the environment always wins (e.g. a local backend).

`DRY_RUN=1` stops before the upload and never reads the admin password.
