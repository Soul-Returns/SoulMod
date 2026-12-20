#!/usr/bin/env bash
# Build the release jars for tag v<version> from a clean, temporary `git worktree` (never the
# working tree, so local edits and untracked files cannot leak into a signed release).
#
# usage: build-jar.sh <version> <out-dir>
#
# Writes one jar per Minecraft version the tag builds, `soul-<version>+mc<minecraft>.jar`, to
# <out-dir> (the list: tools/release/versions.py jars, from the tag's settings.gradle.kts). A Minecraft
# version the tag pins to a prerelease is built but gets no release jar.
# JDK 25, `./gradlew build -Pmod_version=<version>` (tests included; release.yml's check build skips them).
# JAVA25_HOME overrides the JDK location. The worktree lives under ~/.cache/soulmod/ (disk, not
# tmpfs; Loom unpacks a Minecraft jar per fresh checkout, so the first build takes a few minutes)
# and is removed on exit.
set -euo pipefail

version="${1:?usage: build-jar.sh <version> <out-dir>}"
out="${2:?usage: build-jar.sh <version> <out-dir>}"
tag="v$version"
ref="refs/tags/$tag"
versions_py="$(cd "$(dirname "$0")" && pwd)/versions.py"

die() { echo "error: $*" >&2; exit 1; }

git rev-parse -q --verify "$ref^{commit}" >/dev/null \
    || die "tag $tag does not exist locally; run 'make bump V=$version' (or 'git fetch --tags') first"
commit="$(git rev-parse "$ref^{commit}")"
jar_versions="$(python3 "$versions_py" jars "$version" "$commit")"

jdk="${JAVA25_HOME:-/usr/lib/jvm/java-25-openjdk}"
[ -x "$jdk/bin/java" ] || die "no JDK at $jdk (install jdk25-openjdk or set JAVA25_HOME)"
"$jdk/bin/java" -version 2>&1 | grep -q 'version "25[."]' \
    || die "$jdk is not a JDK 25 ($("$jdk/bin/java" -version 2>&1 | head -1))"

root="${XDG_CACHE_HOME:-$HOME/.cache}/soulmod/release-build"
mkdir -p "$root"
git worktree prune
wt="$(mktemp -d "$root/$tag.XXXXXX")"
cleanup() {
    git worktree remove --force "$wt" >/dev/null 2>&1 || true
    rm -rf "$wt"
    git worktree prune
}
trap cleanup EXIT

echo "Building $tag ($commit) in a temporary worktree with $("$jdk/bin/java" -version 2>&1 | head -1)"
git worktree add --detach -q "$wt" "$commit"
(
    cd "$wt"
    # Kotlin compiles inside this one Gradle JVM with a heap for every version at once: a release
    # build must not depend on a Kotlin daemon some other build left running.
    JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH" ./gradlew build "-Pmod_version=$version" --no-daemon --console=plain -q \
        -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx8g
)

mkdir -p "$out"
for jar_version in $jar_versions; do
    case "$jar_version" in
        *+mc*) built="$wt/versions/${jar_version##*+mc}/build/libs/soul-$jar_version.jar" ;;
        # Tags before the multi-version build: one jar in build/libs.
        *) built="$wt/build/libs/soul-$jar_version.jar" ;;
    esac
    [ -f "$built" ] || die "expected $built; got: $(ls "$(dirname "$built")" 2>&1)"
    cp "$built" "$out/"
    echo "Built $out/$(basename "$built") (sha256 $(sha256sum "$built" | cut -d' ' -f1))"
done
