#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/soulkit" "$work/bin" "$work/public"
cp soulkit/publish.sh "$work/soulkit/"
cp Makefile gradle.properties "$work/"
cd "$work"
unset "${!GIT_@}"
export HOME=$work PATH=$work/bin:$PATH JAVA25_HOME=$work GIT_CONFIG_NOSYSTEM=1
ln -s /bin/false bin/java
cat > bin/curl <<'SH'
#!/usr/bin/env bash
set -eu
[[ $1 == -q && $2 == -sS && $3 == -o && $5 == -w && $7 == https://soulkit.soulreturns.com/* ]]
path=${7#https://soulkit.soulreturns.com/}
file=public/${path:-index.html}
file=${file//%2B/+}
if [[ -f $file ]]; then cp "$file" "$4"; echo 200; else echo 404; fi
SH
cat > gradlew <<'SH'
#!/usr/bin/env bash
set -eu
mkdir -p soulkit/build/site
echo docs > soulkit/build/site/index.html
for a in soulkit soulkit-gallery; do
    dir=soulkit/build/repo/com/soulreturns/soulkit/$a
    grep -qx old "$dir/maven-metadata.xml"
    echo new >> "$dir/maven-metadata.xml"
    sha256sum < "$dir/maven-metadata.xml" > "$dir/maven-metadata.xml.sha256"
    v=1.0+mc26.2
    mkdir "$dir/$v"
    for ext in jar pom; do echo "$a" > "$dir/$v/$a-$v.$ext"; done
done
SH
chmod +x gradlew bin/curl
printf '/public/\n/soulkit/build/\n' > .gitignore
git init --template= -q
git add .
git -c user.name=Fixture -c user.email=fixture@example.invalid commit -qm fixture
for a in soulkit soulkit-gallery; do
    dir=public/maven/com/soulreturns/soulkit/$a
    mkdir -p "$dir"
    echo old > "$dir/maven-metadata.xml"
done
expect_failure() {
    local output
    if output=$(bash soulkit/publish.sh "$1" 2>&1); then echo "unexpected success: $1" >&2; exit 1; fi
    [[ $output == *"$2"* ]] || { echo "$output" >&2; exit 1; }
}
make soulkit-prepare
bash soulkit/publish.sh check
expect_failure artifacts 'public file missing or different'
cp -r soulkit/build/repo/. public/maven/
cp soulkit/build/site/index.html public/
make soulkit-verify
echo wrong > public/maven/com/soulreturns/soulkit/soulkit-gallery/maven-metadata.xml.sha256
expect_failure metadata 'maven-metadata.xml.sha256'
echo wrong > public/index.html
expect_failure site 'public file missing or different'
echo unexpected > soulkit/build/site/extra
expect_failure check 'staged files changed'
rm soulkit/build/site/extra
ln -s ../repo soulkit/build/site/link
expect_failure check 'unsafe staged path'
echo 'Offline publication checks passed.'
