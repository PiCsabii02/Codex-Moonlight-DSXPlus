#!/usr/bin/env bash
set -euo pipefail

fail() {
    printf '%s\n' "$*" >&2
    exit 1
}

if [[ $# != 4 ]]; then
    fail "Usage: $0 <new nonRootDebug APK> <previous published APK> <vX.Y tag> <output directory>"
fi

input=$1
previous=$2
tag=$3
output_dir=$4
expected_package=com.limelight.debug
expected_signer=f72fbaaafbbf9939689b3101adabcc36f221f6faf6833b2701a7a4123167820b
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android SDK build-tools directory.}"
: "${MOONLIGHT_RELEASE_KEYSTORE:?Set MOONLIGHT_RELEASE_KEYSTORE to the private release keystore path.}"
[[ -r "$input" && -r "$previous" ]] || fail "Both the new and previous APK must be readable."
[[ "$tag" =~ ^v[0-9]+\.[0-9]+(\.[0-9]+)?$ ]] || fail "Use a release tag such as v0.8."

aapt="$ANDROID_BUILD_TOOLS/aapt"
apksigner="$ANDROID_BUILD_TOOLS/apksigner"
[[ -x "$aapt" && -x "$apksigner" ]] || fail "Android Build Tools must include aapt and apksigner."

check_signature() {
    local report signer
    report=$(LC_ALL=C "$apksigner" verify --print-certs "$1") ||
        fail "APK signature verification failed: $1"
    signer=$(sed -nE 's/^Signer #[0-9]+ certificate SHA-256 digest: ([[:xdigit:]]+)$/\1/p' <<< "$report")
    [[ "$signer" == "$expected_signer" ]] || fail "APK does not have the existing release certificate: $1"
}

read_package() {
    local badging
    badging=$("$aapt" dump badging "$1") || fail "Cannot read APK metadata: $1"
    sed -nE "s/^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'.*/\1 \2 \3/p" <<< "$badging"
}

check_signature "$previous"
read -r old_package old_code old_version <<< "$(read_package "$previous")"
read -r new_package new_code new_version <<< "$(read_package "$input")"
[[ "$old_package" == "$expected_package" && "$new_package" == "$old_package" ]] ||
    fail "APKs must use the existing package $expected_package."
[[ "$new_version" == "${tag#v}" ]] || fail "APK versionName must match $tag."
[[ "$new_code" =~ ^[0-9]+$ && "$old_code" =~ ^[0-9]+$ && "$new_code" -gt "$old_code" ]] ||
    fail "The new versionCode must exceed $old_code."

mkdir -p -- "$output_dir"
output="$output_dir/app-nonRoot-debug.apk"
[[ ! -e "$output" && ! -L "$output" ]] || fail "Output already exists: $output"
staging=$(mktemp -d "$output_dir/.sign-release.XXXXXXXX")
trap 'rm -rf -- "$staging"' EXIT

sign_options=(--ks "$MOONLIGHT_RELEASE_KEYSTORE")
if [[ -n ${MOONLIGHT_RELEASE_KEY_ALIAS:-} ]]; then
    sign_options+=(--ks-key-alias "$MOONLIGHT_RELEASE_KEY_ALIAS")
fi
if [[ -v MOONLIGHT_RELEASE_STORE_PASSWORD ]]; then
    sign_options+=(--ks-pass env:MOONLIGHT_RELEASE_STORE_PASSWORD)
fi
if [[ -v MOONLIGHT_RELEASE_KEY_PASSWORD ]]; then
    sign_options+=(--key-pass env:MOONLIGHT_RELEASE_KEY_PASSWORD)
fi

"$apksigner" sign "${sign_options[@]}" --v4-signing-enabled false \
    --out "$staging/app-nonRoot-debug.apk" "$input"
check_signature "$staging/app-nonRoot-debug.apk"
ln -- "$staging/app-nonRoot-debug.apk" "$output"
sha256sum -- "$output"
