#!/usr/bin/env bash
# Builds the release APK, signed with the key from the repository's secrets, as raku-v<version>.apk.
set -euo pipefail
version=${1#v}
stop() { echo "::error::$1"; exit 1; }

[ -n "${KEYSTORE_BASE64:-}" ] || stop "The secret RELEASE_KEYSTORE_BASE64 is missing."
[ -n "${RELEASE_STORE_PASSWORD:-}" ] || stop "The secret RELEASE_STORE_PASSWORD is missing."
# What keytool does unless told otherwise: one password for both.
export RELEASE_KEY_ALIAS=${RELEASE_KEY_ALIAS:-notifguard}
export RELEASE_KEY_PASSWORD=${RELEASE_KEY_PASSWORD:-$RELEASE_STORE_PASSWORD}
RELEASE_STORE_FILE=$(mktemp)
export RELEASE_STORE_FILE
trap 'rm -f "$RELEASE_STORE_FILE"' EXIT
# PowerShell and certutil both like to add line breaks.
printf %s "$KEYSTORE_BASE64" | tr -d '[:space:]' | base64 -d > "$RELEASE_STORE_FILE" || stop "RELEASE_KEYSTORE_BASE64 is not base64."
unset KEYSTORE_BASE64

# No daemon: nothing that has seen the passwords is left running.
./gradlew --console=plain --no-daemon --no-configuration-cache :app:assembleRelease

apk=raku-v$version.apk
cp app/build/outputs/apk/release/app-release.apk "$apk"
"$(dirname "$0")/check-network.sh" "$apk"
signer=$("$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs "$apk")
if grep -q "CN=Android Debug" <<< "$signer"; then stop "The APK came out signed with a debug key."; fi
echo "$signer" | sed -n 's/.*certificate SHA-256 digest: //p' > signer.txt
[ -s signer.txt ] || stop "Could not read who signed the APK."
