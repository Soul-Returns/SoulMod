#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")/.."

url=https://soulkit.soulreturns.com
group=com/soulreturns/soulkit
repo=soulkit/build/repo
site=soulkit/build/site
stage=soulkit/build/publication
artifacts=(soulkit soulkit-gallery)

die() { echo "soulkit: $*" >&2; exit 1; }
[[ $# == 1 ]] || die 'expected prepare, check, artifacts, metadata or site'
[[ $(realpath -m soulkit/build) == "$PWD/soulkit/build" ]] || die 'redirected build directory'
for dir in "$repo" "$site" "$stage"; do
    [[ ! -L $dir ]] || die "redirected directory: $dir"
done
commit=$(git rev-parse --verify HEAD)
status=$(git status --porcelain --untracked-files=normal)
[[ -z $status ]] || die 'a publication requires a clean checkout'

tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT

# A missing artifact is normal on first publication; a failed request is not.
fetch() {
    local code
    code=$(curl -q -sS -o "$tmp/download" -w '%{http_code}' "$url/${1//+/%2B}") || die "cannot fetch $1"
    case $code in
        200) return 0 ;;
        404) return 1 ;;
        *) die "$1 answered $code" ;;
    esac
}

verify() {
    fetch "$1" && cmp -s "$tmp/download" "$2" || die "public file missing or different: $1"
}

manifest() {
    local unsafe
    unsafe=$(find "$site" "$repo" ! -type d ! -type f -print -quit) || return 1
    [[ -z $unsafe ]] || die "unsafe staged path: $unsafe"
    find "$repo" "$site" "$stage/new" -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum
}

case $1 in
    prepare)
        jdk=${JAVA25_HOME:-/usr/lib/jvm/java-25-openjdk}
        [[ -x $jdk/bin/java ]] || die "no JDK 25 at $jdk (set JAVA25_HOME)"
        rm -rf -- "$stage" "$repo"
        # Seed Gradle with the public version history before it appends this release.
        for a in "${artifacts[@]}"; do
            file=$group/$a/maven-metadata.xml
            mkdir -p "$repo/$group/$a"
            if fetch "maven/$file"; then mv "$tmp/download" "$repo/$file"; fi
        done
        JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH" ./gradlew --console=plain -q soulkitSite soulkitPublishLocal
        [[ -s $site/index.html ]] || die 'missing docs index'
        : > "$tmp/new"
        for a in "${artifacts[@]}"; do
            [[ -s $repo/$group/$a/maven-metadata.xml ]] || die "missing metadata for $a"
            for dir in "$repo/$group/$a"/*/; do
                [[ -d $dir ]] || die "no versions for $a"
                v=$(basename "$dir")
                file=$group/$a/$v/$a-$v
                [[ -s $repo/$file.jar && -s $repo/$file.pom ]] || die "incomplete publication: $file"
                if fetch "maven/$file.pom"; then
                    echo "$a $v: already published, immutable"
                else
                    echo "$a $v: new"
                    echo "$file" >> "$tmp/new"
                fi
            done
        done
        mkdir "$stage"
        mv "$tmp/new" "$stage/new"
        manifest > "$stage/files"
        echo "$commit" > "$stage/commit"
        echo "Prepared $commit; nothing uploaded. Review the file manifest before transferring."
        exit 0 ;;
    check|artifacts|metadata|site) ;;
    *) die 'expected prepare, check, artifacts, metadata or site' ;;
esac

[[ -f $stage/commit && $(<"$stage/commit") == "$commit" ]] || die 'prepare this commit first'
manifest | cmp -s "$stage/files" - || die 'staged files changed'
case $1 in
    artifacts)
        while IFS= read -r file; do
            verify "maven/$file.jar" "$repo/$file.jar"
            verify "maven/$file.pom" "$repo/$file.pom"
        done < "$stage/new" ;;
    metadata)
        for a in "${artifacts[@]}"; do
            for file in "$repo/$group/$a"/maven-metadata.xml*; do
                verify "maven/${file#"$repo/"}" "$file"
            done
        done ;;
    site) verify '' "$site/index.html" ;;
esac
echo "Verified $1 for $commit"
