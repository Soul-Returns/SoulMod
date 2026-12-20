#!/usr/bin/env bash
set -euo pipefail
umask 077
source tools/release/artifacts.sh

die() { echo "release: $*" >&2; exit 1; }
keys=src/main/kotlin/com/soulreturns/platform/updater/TrustedKeys.kt
action=${1:-}
version=${2:-}
case $action in
    prepare) [[ $# == 2 && ! -v SIGNING_KEY && ! -v ADMIN_PASSWORD ]] || die 'prepare without credentials' ;;
    check-key|sign|publish)
        # Consume the private input before any subprocess can inherit the pipe.
        IFS= read -r -d '' credential && die 'invalid credential'
        exec </dev/null
        [[ -n $credential ]] || die 'missing credential'
        ;;
    *) die 'expected prepare, check-key, sign or publish' ;;
esac
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] || die 'invalid release version'
channel=$(python3 tools/release/versions.py channel "$version")
if [[ $action == publish ]]; then
    [[ $# == 3 && $3 =~ ^(100|[1-9]?[0-9])$ ]] || die 'rollout must be 0 to 100'
    [[ $channel != test || $3 == 100 ]] || die 'test rollout must be 100'
else
    [[ $# == 2 ]] || die 'expected a release version only'
fi

ref=refs/tags/v$version
tag=$(git rev-parse --verify "$ref^{tag}") || die 'expected an annotated release tag'
if [[ $action == check-key ]]; then
    key=$credential
    signing_public_key "$keys" >/dev/null
    signing_public_key <(git show "$tag:$keys") >/dev/null
    echo "Signing key matches the checkout and v$version."
    exit 0
fi
versions=$(python3 tools/release/versions.py jars "$version" "$tag")
root=build/release/$version
stage=$root/staged
[[ $(realpath -m "$stage") == "$PWD/$stage" ]] || die 'refusing redirected staging directory'
mkdir -p "$root"
tmp=$(mktemp -d "$root/.stage.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
if [[ $channel == test ]]; then
    git for-each-ref --format='%(contents:body)' "$ref" > "$tmp/changelog.md"
else
    git show "$tag:release-notes/$version.md" > "$tmp/changelog.md"
fi
grep -q '[^[:space:]]' "$tmp/changelog.md" || die 'missing release notes'
printf '%s\n' "$tag" > "$tmp/tag"
if [[ $action == prepare ]]; then
    [[ ! -e $stage ]] || die 'release already staged; review it before preparing another build'
    bash tools/release/build-jar.sh "$version" "$tmp"
    [[ $(git rev-parse --verify "$ref^{tag}") == "$tag" ]] || die 'tag changed during build'
    dir=$tmp
else
    dir=$stage
    for file in tag changelog.md; do
        [[ -f $dir/$file && ! -L $dir/$file ]] && cmp -s "$tmp/$file" "$dir/$file" || die "staged $file differs from tag"
    done
fi

jars=()
while IFS= read -r v; do
    [[ $v == "$version" || ( $v == "$version"+mc* && ${v#*+mc} =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ ) ]] || die 'invalid jar version'
    jar=$dir/soul-$v.jar
    [[ -f $jar && ! -L $jar ]] || die "missing regular jar: $jar"
    jars+=("$jar")
    manifest=${jar%.jar}.manifest
    python3 tools/release/manifest.py "$jar" "$v" "$tmp/soul-$v.manifest.json"
    if [[ $action != prepare ]]; then
        [[ -f $manifest.json && ! -L $manifest.json ]] && cmp -s "$tmp/soul-$v.manifest.json" "$manifest.json" || die "changed jar or manifest: $v"
    fi
done <<< "$versions"
shopt -s nullglob
found=("$dir"/*.jar)
[[ ${#found[@]} == ${#jars[@]} ]] || die 'unexpected staged jars'

if [[ $action == prepare ]]; then
    mv -T "$tmp" "$stage"
    echo "Prepared $version from $tag in $stage"
elif [[ $action == sign ]]; then
    key=$credential
    pub=$(signing_public_key "$keys")
    signing_public_key <(git show "$tag:$keys") >/dev/null
    for jar in "${jars[@]}"; do
        sign_manifest "$tmp/$(basename "${jar%.jar}").manifest"
    done
    mv -t "$stage" "$tmp"/*.manifest.sig
else
    # Verify the entire set before the first POST; an invalid last jar must not publish the first.
    mapfile -t trusted < <(grep -oE '"MCowBQYDK2VwAyEA[A-Za-z0-9+/]+=*"' "$keys" | tr -d '"')
    for jar in "${jars[@]}"; do
        manifest=${jar%.jar}.manifest
        [[ -f $manifest.sig && ! -L $manifest.sig ]] || die "missing signature: $jar"
        verified=false
        for pub in "${trusted[@]}"; do
            if verify_manifest "$pub" "$manifest"; then verified=true; break; fi
        done
        "$verified" || die "untrusted signature: $jar"
    done
    auth=$(printf 'soul:%s' "$credential" | base64 -w0)
    unset credential
    for jar in "${jars[@]}"; do
        upload_jar "$jar" "$stage/changelog.md" "$3" https://sky.soulreturns.com
    done
fi
