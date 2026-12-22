#!/usr/bin/env bash
set -euo pipefail

if [[ "$#" -ne 4 ]]; then
    echo "Usage: $0 <vMAJOR.MINOR.PATCH> <unsigned APK> <output directory> <Lite|Standard|Large>" >&2
    exit 2
fi

tag="$1"
unsigned_apk="$2"
output_dir="$3"
edition="$4"
if [[ ! "$tag" =~ ^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(a[1-9][0-9]*|b[1-9][0-9]*|rc[1-9][0-9]*)?$ ]]; then
    echo "Invalid release tag: $tag" >&2
    exit 2
fi
case "$edition" in
    Lite|Standard|Large) ;;
    *) echo "Unknown edition: $edition" >&2; exit 2 ;;
esac

project_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
build_tools_version=$(python3 - "$project_dir/gradle/libs.versions.toml" <<'PY'
import sys
import tomllib

with open(sys.argv[1], "rb") as catalog:
    print(tomllib.load(catalog)["versions"]["android-build-tools"])
PY
)
sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${sdk_dir:?Set ANDROID_HOME or ANDROID_SDK_ROOT to the Android SDK directory}"
tools_dir="$sdk_dir/build-tools/$build_tools_version"

badging=$("$tools_dir/aapt2" dump badging "$unsigned_apk")
package=$(sed -n '/^package: /p' <<< "$badging")
if [[ "$package" != *"name='com.wz.tscaptions'"* ||
      "$package" != *"versionName='${tag#v}'"* ]]; then
    echo "Unexpected APK package or version for $tag: $package" >&2
    exit 2
fi

: "${ANDROID_KEYSTORE_BASE64:?Configure the Android signing keystore secret}"
: "${ANDROID_KEYSTORE_PASSWORD:?Configure the Android keystore password secret}"
: "${ANDROID_KEY_ALIAS:?Configure the Android signing key alias}"
: "${ANDROID_KEY_PASSWORD:?Configure the Android key password secret}"

umask 077
work_dir=$(mktemp -d)
trap 'rm -rf -- "$work_dir"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$work_dir/release-keystore"
unset ANDROID_KEYSTORE_BASE64

"$tools_dir/zipalign" -f -P 16 4 "$unsigned_apk" "$work_dir/aligned.apk"
"$tools_dir/apksigner" sign \
    --ks "$work_dir/release-keystore" \
    --ks-key-alias "$ANDROID_KEY_ALIAS" \
    --ks-pass env:ANDROID_KEYSTORE_PASSWORD \
    --key-pass env:ANDROID_KEY_PASSWORD \
    --out "$work_dir/signed.apk" "$work_dir/aligned.apk"
"$tools_dir/apksigner" verify --verbose --print-certs "$work_dir/signed.apk"
"$tools_dir/zipalign" -c -P 16 4 "$work_dir/signed.apk"
if (( $(stat -c '%s' "$work_dir/signed.apk") >= 2 ** 31 )); then
    echo "Signed $edition APK exceeds the size limit for a Release asset" >&2
    exit 2
fi

mkdir -p "$output_dir"
apk_name="LocalCap-$tag-$edition.apk"
chmod 0644 "$work_dir/signed.apk"
mv -- "$work_dir/signed.apk" "$output_dir/$apk_name"
(
    cd "$output_dir"
    sha256sum "$apk_name" > "$apk_name.sha256"
)
