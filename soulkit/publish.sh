#!/usr/bin/env bash
# Publish SoulKit to https://soulkit.soulreturns.com: the docs site at / and the Maven repository at
# /maven/ (`make soulkit-publish`, from a clean checkout).
#
# The site is replaced as a whole. A Maven version already on the server is never touched: other
# builds cache what they downloaded, so a version is published once (raise soulkit_version in
# gradle.properties for the next one). DRY_RUN=1 builds everything and stops before the upload.
#
# The upload key is `~/.ssh/soulkit-publish` when that file exists. In a Clyde session it stays in
# the vault ('SoulKit - publish key (main-vps)'): the session's SSH agent offers it. On the box the
# key is pinned to a write-only rsync into the stack's files folder and can do nothing else.
# JAVA25_HOME overrides the JDK location.
set -euo pipefail

cd "$(dirname "$(readlink -f "$0")")/.."

url=https://soulkit.soulreturns.com
host=51.91.73.117
host_key="$host ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIIg4wuW1MrjnaZzPBUav6bpwTAJpLgYOtE6ZdM4dY57j"
key_name='SoulKit - publish key (main-vps)'
group=com/soulreturns/soulkit
artifacts="soulkit soulkit-gallery"
repo=soulkit/build/repo
site=soulkit/build/site
dry=${DRY_RUN:-}

die() { echo "soulkit-publish: $*" >&2; exit 1; }

if [ -z "$dry" ] && [ -n "$(git status --porcelain)" ]; then
    die "the working tree has uncommitted changes; a published version must match a commit"
fi

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

if [ -z "$dry" ]; then
    if [ -f "$HOME/.ssh/soulkit-publish" ]; then
        key_file=$HOME/.ssh/soulkit-publish
        unset SSH_AUTH_SOCK
    else
        # Naming the public half is what picks this key among the agent's.
        key_file=$tmp/key.pub
        ssh-add -L 2>/dev/null | grep -F "$key_name" > "$key_file" \
            || die "no ~/.ssh/soulkit-publish and the SSH agent does not offer '$key_name' (ssh-add -L, secret list)"
    fi
    printf '%s\n' "$host_key" > "$tmp/known_hosts"
    ssh="ssh -T -i $key_file -o IdentityAgent=SSH_AUTH_SOCK -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile=$tmp/known_hosts"
fi

# Start from the server's version lists, so Gradle adds this version to them instead of replacing them.
rm -rf "$repo"
for a in $artifacts; do
    mkdir -p "$repo/$group/$a"
    code=$(curl -sS -o "$tmp/metadata.xml" -w '%{http_code}' "$url/maven/$group/$a/maven-metadata.xml")
    case "$code" in
        200) mv "$tmp/metadata.xml" "$repo/$group/$a/maven-metadata.xml" ;;
        404) ;;
        *) die "$url/maven/$group/$a/maven-metadata.xml answered $code" ;;
    esac
done

jdk=${JAVA25_HOME:-/usr/lib/jvm/java-25-openjdk}
[ -x "$jdk/bin/java" ] || die "no JDK 25 at $jdk (set JAVA25_HOME)"
JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH" ./gradlew --console=plain -q soulkitSite soulkitPublishLocal

[ -s "$site/index.html" ] || die "$site/index.html is missing"
versions=$(cd "$repo/$group/soulkit" && find . -mindepth 1 -maxdepth 1 -type d -printf '%f\n' | LC_ALL=C sort)
[ -n "$versions" ] || die "nothing was published to $repo"

new=
for v in $versions; do
    # `+` in a version must be escaped in a URL's path.
    code=$(curl -sS -o /dev/null -w '%{http_code}' "$url/maven/$group/soulkit/${v//+/%2B}/soulkit-${v//+/%2B}.pom")
    case "$code" in
        200) echo "$v: already published, left as it is" ;;
        404) echo "$v: new"; new="$new $v" ;;
        *) die "$url/maven/ answered $code for $v" ;;
    esac
done

if [ -n "$dry" ]; then
    echo "DRY_RUN: built $site ($(du -sh "$site" | cut -f1)) and $repo; nothing uploaded"
    exit 0
fi

# Artifacts first, the version lists that name them second, the pages that mention them last.
rsync -rt --ignore-existing --chmod=D755,F644 --exclude='maven-metadata.xml*' -e "$ssh" "$repo/" "root@$host:maven/"
(cd "$repo" && find . -name 'maven-metadata.xml*' -printf '%P\n') > "$tmp/metadata-files"
rsync -t --chmod=D755,F644 --files-from="$tmp/metadata-files" -e "$ssh" "$repo/" "root@$host:maven/"
rsync -rt --delete --chmod=D755,F644 -e "$ssh" "$site/" "root@$host:site/"

# Prove what the public now gets.
for v in $new; do
    for a in $artifacts; do
        f="$group/$a/$v/$a-$v.jar"
        want=$(sha1sum "$repo/$f" | cut -d' ' -f1)
        got=$(curl -fsS "$url/maven/${f//+/%2B}" | sha1sum | cut -d' ' -f1)
        [ "$got" = "$want" ] || die "$url/maven/$f is not the jar that was built"
    done
done
curl -fsS "$url/" | cmp -s - "$site/index.html" || die "$url/ is not the site that was built"

echo "Published: $url/ (docs)${new:+, new in $url/maven/:$new}"
