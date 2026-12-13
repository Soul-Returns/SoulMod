# Release helpers. Everything else goes through ./gradlew.
#
# The one command that matters:
#
#     make bump V=0.2.0
#
# It rewrites the version in the files that carry it, commits that, and tags the commit
# `v0.2.0`. Pushing is left to you. Releasing to players needs no GitHub: `make publish V=0.2.0`
# builds the tag locally (see "auto updater releases" below). A pushed tag still fires
# .github/workflows/release.yml, which publishes the GitHub release with the same notes file.
#
# Every release needs its player-facing notes first (skill `release-notes`): the committed file
# release-notes/<V>.md and the What's-new entry Releases.notes["<V>"] in MenuState.kt. `bump`
# refuses without them, and `publish` uploads the file as it exists at the tag.
#
# Test builds for the testers assigned in the backend (Test update channel) skip all of that:
# `make test-release NOTES="…"`, then `make publish V=<the version it printed>` (see "test releases").

SHELL := /bin/bash

# Every file that hardcodes the mod version. fabric.mod.json is NOT one of them: it carries
# `${version}` and is interpolated by processResources from the build's version: the explicit
# `-Pmod_version` of a release build, else the next `-beta.0.dev` derived from the value here
# (the LAST release, see rule build-run "Build version").
VERSION_FILE := gradle.properties
NOTES_KT := src/main/kotlin/com/soulreturns/config/gui/menu/MenuState.kt

CURRENT_VERSION := $(shell sed -n 's/^mod_version=//p' $(VERSION_FILE))

# stable, beta or test for V (empty when V is unset or malformed); tools/release/versions.py has the rule.
CHANNEL = $(if $(V),$(shell python3 tools/release/versions.py channel '$(V)' 2>/dev/null))

.DEFAULT_GOAL := help

.PHONY: help
help:
	@echo "Current version: $(CURRENT_VERSION)"
	@echo
	@echo "  make bump V=<x.y.z>   bump the version, commit it, tag the commit v<x.y.z> (needs the release notes, see skill release-notes)"
	@echo "  make version          print the current version"
	@echo "  make keygen           create the release signing key as a Clyde secret (once)"
	@echo "  make sign V=<x.y.z>   build tag v<x.y.z> locally (temporary git worktree, JDK 25), write + sign a manifest per jar"
	@echo "  make notes V=<x.y.z>  write the changelog from release-notes/<x.y.z>.md as committed at the tag"
	@echo "  make publish V=<x.y.z> [ROLLOUT=100]   check the notes, sign, then upload every jar to the backend"
	@echo "  make test-release [NOTES=\"…\" | NOTES_FILE=<f>]   tag HEAD as the next <last release>.test.M for"
	@echo "                        the Test channel (local tag only); then make publish V=<that version>"
	@echo "  make soulkit-publish [DRY_RUN=1]   SoulKit's docs site and Maven artifacts to soulkit.soulreturns.com"
	@echo
	@echo "  Options for sign/publish (all optional; append them, e.g. make publish V=0.2.1 DRY_RUN=1):"
	@echo "    GITHUB=1       use the CI release's jar (digest-checked) instead of a local build; needs the"
	@echo "                   tag pushed and its workflow finished first"
	@echo "    DRY_RUN=1      build + sign, stop before the upload (publish only)"
	@echo "    JAR=\"<path> …\"  sign these jars instead of building (each fabric.mod.json must say <x.y.z>+mc<minecraft>)"
	@echo "    CHANGELOG=<f>  use this notes file instead of release-notes/<x.y.z>.md at the tag"
	@echo "    NOTES=\"…\" / NOTES_FILE=<f>   test builds: the changelog (default: the notes in the tag message)"
	@echo "    BACKEND=<url> ADMIN_PASSWORD=<pw>   target another backend (default $(BACKEND))"
	@echo "    SIGNING_KEY=<base64 PKCS#8 DER>     the signing key, normally given by 'secret run' (see tools/release/README.md)"
	@echo
	@echo "Release: make bump V=<x.y.z> && make publish V=<x.y.z>, then git push origin <branch> --follow-tags"

# SoulKit's docs site and Maven repository (soulkit/publish.sh). Independent of the mod's releases.
.PHONY: soulkit-publish
soulkit-publish:
	@DRY_RUN='$(DRY_RUN)' bash soulkit/publish.sh

.PHONY: version
version:
	@echo $(CURRENT_VERSION)

.PHONY: bump
bump:
ifndef V
	$(error usage: make bump V=0.2.0   (current: $(CURRENT_VERSION)))
endif
	@# Shape check only — never a closed list of allowed versions. Accepts 0.2.0 and 0.2.0-rc1.
	@[[ "$(V)" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$$ ]] \
		|| { echo "error: '$(V)' is not a version like 0.2.0 or 0.2.0-rc1" >&2; exit 1; }
	@[ "$(CHANNEL)" != test ] \
		|| { echo "error: '$(V)' is a test build; use 'make test-release', which leaves gradle.properties and Releases.notes alone" >&2; exit 1; }
	@# `-dev` names are what non-release builds call themselves; they are never released.
	@! [[ "$(V)" =~ (^|[.-])dev$$ ]] \
		|| { echo "error: '$(V)' ends in .dev, which is how local builds are named; a release has no such suffix" >&2; exit 1; }
	@# SemVer compares `beta10` < `beta9` (alphanumeric identifiers are lexical), and so do Fabric
	@# and the updater. Past 9 the number must be its own identifier: 0.2.0-beta.10.
	@! [[ "$(V)" =~ [A-Za-z][0-9]{2,} ]] \
		|| { echo "error: '$(V)' would sort before its single-digit predecessors; write e.g. 0.2.0-beta.10" >&2; exit 1; }
	@# Release notes are part of the tag: both must be COMMITTED (read from HEAD, so an untracked
	@# file does not count). The skill `release-notes` writes them.
	@git show "HEAD:release-notes/$(V).md" 2>/dev/null | grep -q '[^[:space:]]' \
		|| { echo "error: release-notes/$(V).md is missing or empty at HEAD; run the release-notes skill (.agents/skills/release-notes/SKILL.md) and commit its result before bumping" >&2; exit 1; }
	@git show "HEAD:$(NOTES_KT)" 2>/dev/null | grep -qE '^[[:space:]]*"$(subst .,\.,$(V))"[[:space:]]+to([[:space:]]|$$)' \
		|| { echo "error: Releases.notes in $(NOTES_KT) has no entry for \"$(V)\" at HEAD; run the release-notes skill (.agents/skills/release-notes/SKILL.md) and commit its result before bumping" >&2; exit 1; }
	@# Refuse when a TRACKED file is modified: the tag must point at the tree you tested, and a
	@# bump made on top of uncommitted work tags a state that exists on nobody else's machine.
	@# Untracked files are deliberately ignored — the commit stages gradle.properties only.
	@git diff --quiet && git diff --cached --quiet \
		|| { echo "error: working tree is dirty — commit or stash first" >&2; exit 1; }
	@git rev-parse -q --verify "refs/tags/v$(V)" >/dev/null \
		&& { echo "error: tag v$(V) already exists" >&2; exit 1; } || true
	@[ "$(CURRENT_VERSION)" != "$(V)" ] \
		|| { echo "error: version is already $(V)" >&2; exit 1; }
	@sed -i 's/^mod_version=.*/mod_version=$(V)/' $(VERSION_FILE)
	@git add $(VERSION_FILE)
	@git commit -q -m "Bump version to $(V)" -m "- Set mod_version to $(V) in gradle.properties"
	@git tag -a "v$(V)" -m "v$(V)"
	@echo "Bumped $(CURRENT_VERSION) -> $(V), committed and tagged v$(V)."
	@echo "Publish it with 'make publish V=$(V)' (local build, no GitHub needed); push it with:"
	@echo "    git push origin $$(git rev-parse --abbrev-ref HEAD) --follow-tags"

# ---------------------------------------------------------------- auto updater releases
#
# A release is one mod version with one jar per Minecraft version (the Stonecutter `versions(...)`
# in settings.gradle.kts at the tag): `soul-<V>+mc<minecraft>.jar`, each with its own signed manifest
# and its own upload. Notes, tags and `make bump` stay keyed by the plain <V>.
#
# Installed mods take an update only if its manifest is signed by a key listed in TrustedKeys.kt.
# The private key (base64 of the Ed25519 PKCS#8 DER, one line) is the Clyde secret
# `$(SIGNING_SECRET)` and reaches `make sign` as SIGNING_KEY for that one command: never a file,
# never GitHub, never the backend.
#     secret run --env "SIGNING_KEY=SoulMod - release signing key/SIGNING_KEY" -- make sign V=…
# By hand it is read from vault Agents with your own 1Password app.
#
#     make keygen                      once; prints the public key for TrustedKeys.kt + the backend
#     make sign V=0.2.0                build tag v0.2.0 locally → build/release/0.2.0/soul-0.2.0+mc<mc>.{jar,manifest.json,manifest.sig}
#     make publish V=0.2.0 ROLLOUT=10  sign, upload every jar to the backend
#
# The jars are built from tag `v<V>` in a temporary `git worktree` (tools/release/build-jar.sh; JDK 25,
# `./gradlew build -Pmod_version=<V>`), never the working tree; a missing tag is an error. GitHub is
# optional: `GITHUB=1` takes the CI release's jars instead (asset digests checked; tag pushed and
# workflow finished first). `DRY_RUN=1` stops publish before the upload. `JAR="a.jar b.jar"` signs
# given jars; the notes are release-notes/<V>.md as committed at the tag (`make notes`; `CHANGELOG=file`
# overrides); `BACKEND=` and `ADMIN_PASSWORD=` point publish at a
# local backend. Contract: docs/research/auto-updater-2026-11-10.md §API.
# The admin password (item `main-vps/sky/secret.env`, field ADMIN_PASSWORD, vault Agents) comes from
# ADMIN_PASSWORD; agents get it together with the signing key:
#     secret run --env "SIGNING_KEY=SoulMod - release signing key/SIGNING_KEY" \
#         --env "ADMIN_PASSWORD=main-vps/sky/secret.env/ADMIN_PASSWORD" -- make publish V=…
# By hand it is read from vault Agents with your own 1Password app.

SIGNING_SECRET  ?= SoulMod - release signing key
SIGNING_VALUE   ?= SIGNING_KEY
SIGNING_VAULT   ?= Agents
SIGNING_REF     := op://$(SIGNING_VAULT)/$(SIGNING_SECRET)/$(SIGNING_VALUE)
TRUSTED_KEYS    := src/main/kotlin/com/soulreturns/platform/updater/TrustedKeys.kt
BACKEND         ?= https://sky.soulreturns.com
ADMIN_USER      ?= soul
ADMIN_ITEM      ?= main-vps/sky/secret.env
ADMIN_VAULT     ?= Agents
ROLLOUT         ?= 100
# Test releases always reach every tester; the backend stores 100 for them anyway.
UPLOAD_ROLLOUT   = $(if $(filter test,$(CHANNEL)),100,$(ROLLOUT))
OP              := env -u OP_SERVICE_ACCOUNT_TOKEN op
RELEASE_DIR      = build/release/$(V)

.PHONY: keygen
keygen:
	@# `secret put` refuses a name the project already has, so an existing release key is never replaced.
	@set -euo pipefail; \
	key="$$(openssl genpkey -algorithm ed25519 -outform DER | base64 -w0)"; \
	pub="$$(printf '%s' "$$key" | base64 -d | openssl pkey -inform DER -pubout -outform DER | base64 -w0)"; \
	printf '%s' "$$key" | secret put "$(SIGNING_SECRET)" "$(SIGNING_VALUE)"; \
	unset key; \
	secret describe "$(SIGNING_SECRET)" "Ed25519 key that signs SoulMod release manifests (base64 PKCS#8 DER). Read by make sign and make publish."; \
	echo "Stored the private key as the Clyde secret '$(SIGNING_SECRET)'; set it to 'asks first' on the Secrets page"; \
	echo "Public key (goes into TrustedKeys.kt and the backend's MOD_RELEASE_PUBLIC_KEYS):"; \
	echo "$$pub"

.PHONY: sign
sign:
ifndef V
	$(error usage: make sign V=0.2.0 [GITHUB=1] [JAR="path/to/soul-0.2.0+mc26.2.jar …"])
endif
	@[ "$(CHANNEL)" != test ] || [ "$(GITHUB)" != 1 ] \
		|| { echo "error: test builds have no GitHub release (their tags are never pushed); drop GITHUB=1" >&2; exit 1; }
	@set -euo pipefail; shopt -s nullglob; mkdir -p "$(RELEASE_DIR)"; \
	rm -f "$(RELEASE_DIR)"/soul-*.jar "$(RELEASE_DIR)"/soul-*.manifest.json "$(RELEASE_DIR)"/soul-*.manifest.sig; \
	if [ -n "$(JAR)" ]; then \
		for given in $(JAR); do \
			v="$$(python3 tools/release/versions.py jar "$$given")"; \
			[ "$${v%%+*}" = "$(V)" ] || { echo "error: $$given is Soul $$v, not $(V)" >&2; exit 1; }; \
			cp "$$given" "$(RELEASE_DIR)/soul-$$v.jar"; \
		done; \
	elif [ "$(GITHUB)" = 1 ]; then \
		for v in $$(python3 tools/release/versions.py jars "$(V)" "v$(V)"); do \
			gh release download "v$(V)" -p "soul-$$v.jar" -D "$(RELEASE_DIR)" --clobber; \
			want="$$(gh release view "v$(V)" --json assets -q ".assets[] | select(.name==\"soul-$$v.jar\") | .digest")"; \
			have="sha256:$$(sha256sum "$(RELEASE_DIR)/soul-$$v.jar" | cut -d' ' -f1)"; \
			[ "$$want" = "$$have" ] || { echo "error: downloaded soul-$$v.jar is $$have but the release asset says $$want" >&2; exit 1; }; \
		done; \
	else bash tools/release/build-jar.sh "$(V)" "$(RELEASE_DIR)"; fi; \
	jars=("$(RELEASE_DIR)"/soul-*.jar); \
	[ "$${#jars[@]}" -gt 0 ] || { echo "error: no jars for $(V) in $(RELEASE_DIR)" >&2; exit 1; }; \
	key="$${SIGNING_KEY:-}"; \
	[ -n "$$key" ] || key="$$($(OP) read "$(SIGNING_REF)")" \
		|| { echo "error: no signing key; agents run: secret run --env \"SIGNING_KEY=$(SIGNING_SECRET)/$(SIGNING_VALUE)\" -- make sign V=$(V)" >&2; exit 1; }; \
	pub="$$(printf '%s' "$$key" | base64 -d | openssl pkey -inform DER -pubout -outform DER | base64 -w0)"; \
	grep -qF "\"$$pub\"" "$(TRUSTED_KEYS)" \
		|| { echo "error: signing key $$pub is not in $(TRUSTED_KEYS); installed mods would refuse this release" >&2; exit 1; }; \
	for jar in "$${jars[@]}"; do \
		v="$$(basename "$$jar" .jar)"; v="$${v#soul-}"; \
		manifest="$(RELEASE_DIR)/soul-$$v.manifest.json"; \
		python3 tools/release/manifest.py "$$jar" "$$v" "$$manifest"; \
		printf '%s' "$$key" | base64 -d | openssl pkeyutl -sign -rawin -keyform DER -inkey /dev/stdin \
			-in "$$manifest" -out "$(RELEASE_DIR)/soul-$$v.manifest.sig"; \
		printf '%s' "$$pub" | base64 -d | openssl pkeyutl -verify -rawin -pubin -keyform DER -inkey /dev/stdin \
			-in "$$manifest" -sigfile "$(RELEASE_DIR)/soul-$$v.manifest.sig" >/dev/null; \
		echo "Signed $$manifest"; \
	done; \
	unset key

.PHONY: publish
publish: notes sign
	@set -euo pipefail; shopt -s nullglob; \
	jars=("$(RELEASE_DIR)"/soul-*.jar); \
	if [ "$(DRY_RUN)" = 1 ]; then \
		echo "DRY_RUN: stopping before upload. Would POST each jar to $(BACKEND)/admin/api/mod-releases (rollout $(UPLOAD_ROLLOUT)%):"; \
		for jar in "$${jars[@]}"; do ls -l "$$jar" "$${jar%.jar}.manifest.json" "$${jar%.jar}.manifest.sig"; done; \
		ls -l "$(RELEASE_DIR)/changelog.md"; \
		exit 0; \
	fi; \
	pw="$${ADMIN_PASSWORD:-$$($(OP) item get "$(ADMIN_ITEM)" --vault "$(ADMIN_VAULT)" --fields label=ADMIN_PASSWORD --reveal)}"; \
	[ -n "$$pw" ] || { echo "error: no ADMIN_PASSWORD (env, or $(ADMIN_ITEM) in vault $(ADMIN_VAULT))" >&2; exit 1; }; \
	for jar in "$${jars[@]}"; do \
		curl --fail-with-body -sS -K <(printf 'user = "%s:%s"\n' "$(ADMIN_USER)" "$$pw") \
			-F "jar=@$$jar;type=application/java-archive" \
			-F "manifest=@$${jar%.jar}.manifest.json;type=application/json" \
			-F "signature=@$${jar%.jar}.manifest.sig;type=application/octet-stream" \
			-F "changelog=<$(RELEASE_DIR)/changelog.md" \
			-F "rolloutPercent=$(UPLOAD_ROLLOUT)" \
			"$(BACKEND)/admin/api/mod-releases"; \
		echo; \
	done; \
	unset pw; \
	if [ "$(GITHUB)" = 1 ] && gh release view "v$(V)" >/dev/null 2>&1; then gh release edit "v$(V)" --draft=false --notes-file "$(RELEASE_DIR)/changelog.md" >/dev/null; echo "GitHub release v$(V) published"; fi; \
	echo "Uploaded v$(V) ($${#jars[@]} jars) to $(BACKEND) (rollout $(UPLOAD_ROLLOUT)%)"

# release-notes/<V>.md as committed at tag v<V> (never the working tree) becomes the changelog that
# publish uploads; CHANGELOG=<file> overrides. Runs before sign so a missing file fails in seconds.
# A test build has no release-notes file: NOTES="…" or NOTES_FILE=<f>, else the notes `make
# test-release` put into the tag message.
.PHONY: notes
notes:
ifndef V
	$(error usage: make notes V=0.2.0 [CHANGELOG=file])
endif
	@set -euo pipefail; mkdir -p "$(RELEASE_DIR)"; \
	out="$(RELEASE_DIR)/changelog.md"; \
	if [ -n "$(CHANGELOG)" ]; then \
		grep -qs '[^[:space:]]' "$(CHANGELOG)" || { echo "error: CHANGELOG=$(CHANGELOG) is missing or empty" >&2; exit 1; }; \
		cp "$(CHANGELOG)" "$$out"; \
	elif [ "$(CHANNEL)" = test ]; then \
		git rev-parse -q --verify "refs/tags/v$(V)^{commit}" >/dev/null \
			|| { echo "error: tag v$(V) does not exist locally; create it with 'make test-release'" >&2; exit 1; }; \
		if [ -n "$${NOTES_FILE:-}" ]; then \
			grep -qs '[^[:space:]]' "$$NOTES_FILE" || { echo "error: NOTES_FILE=$$NOTES_FILE is missing or empty" >&2; exit 1; }; \
			cp "$$NOTES_FILE" "$$out"; \
		elif [ -n "$${NOTES:-}" ]; then \
			printf '%s\n' "$$NOTES" > "$$out"; \
		else \
			git for-each-ref --format='%(contents:body)' "refs/tags/v$(V)" > "$$out"; \
		fi; \
		grep -q '[^[:space:]]' "$$out" \
			|| { echo "error: no notes for test build $(V); pass NOTES=\"…\" or NOTES_FILE=<f>" >&2; exit 1; }; \
	else \
		git rev-parse -q --verify "refs/tags/v$(V)^{commit}" >/dev/null \
			|| { echo "error: tag v$(V) does not exist locally; run the release-notes skill, then 'make bump V=$(V)' (or 'git fetch --tags')" >&2; exit 1; }; \
		git cat-file -e "v$(V):release-notes/$(V).md" 2>/dev/null \
			|| { echo "error: tag v$(V) has no release-notes/$(V).md; write it with the release-notes skill (.agents/skills/release-notes/SKILL.md) before 'make bump', or pass CHANGELOG=<file>" >&2; exit 1; }; \
		git show "v$(V):release-notes/$(V).md" > "$$out"; \
		grep -q '[^[:space:]]' "$$out" \
			|| { echo "error: release-notes/$(V).md at tag v$(V) is empty; write it with the release-notes skill (.agents/skills/release-notes/SKILL.md)" >&2; exit 1; }; \
	fi; \
	echo "Release notes for $(V): $$out"

# ---------------------------------------------------------------- test releases (Test channel)
#
# Test builds reach only the players the owner marked as testers on /admin/mod-releases, who chose
# the Test update channel. Version: <last release>.test.M, built on top of mod_version at HEAD (after
# a stable x.y.z: x.y.(z+1)-beta.0.test.M, the dev builds' base), M one above the highest existing
# tag for that base (tools/release/versions.py). It sorts above that release and below the next beta
# and stable, so testers move on by themselves.
#
#     make test-release NOTES="- Two-player corpse sharing"   tag HEAD v0.3.5-beta.5.test.1 (annotated)
#     make publish V=0.3.5-beta.5.test.1                      build, sign, upload; channel test, rollout 100
#
# Committed HEAD only (a dirty tree is refused); gradle.properties and Releases.notes stay untouched
# (no What's new for test builds). The notes go into the tag message, where publish reads them unless
# NOTES / NOTES_FILE is given again. The tag stays local: never push it (release.yml ignores test tags).
.PHONY: test-release
test-release:
	@set -euo pipefail; \
	git diff --quiet && git diff --cached --quiet \
		|| { echo "error: working tree is dirty — commit or stash first; the tag points at HEAD" >&2; exit 1; }; \
	last="$$(git show "HEAD:$(VERSION_FILE)" | sed -n 's/^mod_version=//p')"; \
	v="$$(python3 tools/release/versions.py next-test "$$last")"; \
	msg="$$(mktemp)"; trap 'rm -f "$$msg"' EXIT; \
	printf 'v%s\n' "$$v" > "$$msg"; \
	if [ -n "$${NOTES_FILE:-}" ]; then \
		grep -qs '[^[:space:]]' "$$NOTES_FILE" || { echo "error: NOTES_FILE=$$NOTES_FILE is missing or empty" >&2; exit 1; }; \
		{ echo; cat "$$NOTES_FILE"; } >> "$$msg"; \
	elif [ -n "$${NOTES:-}" ]; then \
		{ echo; printf '%s\n' "$$NOTES"; } >> "$$msg"; \
	fi; \
	git tag -a --cleanup=verbatim -F "$$msg" "v$$v" HEAD; \
	echo "Tagged HEAD $$(git rev-parse --short HEAD) as v$$v (test build on top of $$last; local only, never push it)."; \
	if [ -n "$${NOTES:-}$${NOTES_FILE:-}" ]; then echo "Publish it to testers: make publish V=$$v"; \
	else echo "Publish it to testers: make publish V=$$v NOTES=\"…\" (no notes in the tag)"; fi
