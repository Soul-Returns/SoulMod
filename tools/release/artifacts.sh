#!/usr/bin/env bash
# Sourced by the release recipes. Credentials stay in shell variables, not child environments or argv.

signing_public_key() {
    local pub
    pub=$(printf '%s' "$key" | base64 -d | openssl pkey -inform DER -pubout -outform DER | base64 -w0) || return 1
    grep -qF "\"$pub\"" "$1" || { echo 'error: untrusted signing key; installed mods would refuse this release' >&2; return 1; }
    printf '%s' "$pub"
}

verify_manifest() {
    printf '%s' "$1" | base64 -d | openssl pkeyutl -verify -rawin -pubin -keyform DER -inkey /dev/stdin \
        -in "$2.json" -sigfile "$2.sig" >/dev/null 2>&1
}

sign_manifest() {
    printf '%s' "$key" | base64 -d | openssl pkeyutl -sign -rawin -keyform DER -inkey /dev/stdin \
        -in "$1.json" -out "$1.sig"
    verify_manifest "$pub" "$1"
    echo "Signed $1.json"
}

upload_jar() {
    local jar=$1 notes=$2 rollout=$3 backend=$4 status
    status=$(curl -q --fail -sS -o /dev/null -w '%{http_code}' -K <(printf 'header = "Authorization: Basic %s"\n' "$auth") \
        -F "jar=@$jar;type=application/java-archive" \
        -F "manifest=@${jar%.jar}.manifest.json;type=application/json" \
        -F "signature=@${jar%.jar}.manifest.sig;type=application/octet-stream" \
        -F "changelog=<$notes" -F "rolloutPercent=$rollout" "$backend/admin/api/mod-releases")
    [[ $status == 2[0-9][0-9] ]] || { echo "error: upload of $jar failed (HTTP $status)" >&2; return 1; }
    echo "Uploaded $jar (HTTP $status)"
}
