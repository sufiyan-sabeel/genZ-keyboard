#!/usr/bin/env bash
# Проверка подписанного релизного APK перед публикацией.
# Использование: tools/verify-release-apk.sh <путь-к-APK>
# Ожидаемый сертификат — тот же, что у v1.0.6: без него APK не обновит установленную копию.
set -euo pipefail

APK="${1:?usage: verify-release-apk.sh <apk>}"
EXPECTED_CERT="02d069b2d38a291cb8e63d1ba3daef57a9f38654bbace2633fa758c7206e477d"
EXPECTED_PACKAGE="com.genz.keyboard"
EXPECTED_CODE="12"
EXPECTED_NAME="1.0.7"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
BT=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)
[ -n "$BT" ] || { echo "no Android build-tools found (set ANDROID_HOME)"; exit 2; }

echo "APK:   $APK"
echo "Size:  $(stat -c%s "$APK") bytes"
echo "SHA256: $(sha256sum "$APK" | cut -d' ' -f1)"

BADGE=$("$BT/aapt2" dump badging "$APK" | head -1)
PKG=$(echo "$BADGE" | grep -oE "name='[^']+'" | head -1 | cut -d"'" -f2)
CODE=$(echo "$BADGE" | grep -oE "versionCode='[^']+'" | cut -d"'" -f2)
NAME=$(echo "$BADGE" | grep -oE "versionName='[^']+'" | cut -d"'" -f2)
CERT=$("$BT/apksigner" verify --print-certs "$APK" 2>/dev/null | grep -i 'sha-256 digest' | head -1 | grep -oE '[0-9a-fA-F]{64}' | tr 'A-F' 'a-f')

echo "package:      $PKG"
echo "versionCode:  $CODE"
echo "versionName:  $NAME"
echo "cert SHA-256: $CERT"

fail=0
[ "$PKG"  = "$EXPECTED_PACKAGE" ] || { echo "FAIL: package is not $EXPECTED_PACKAGE"; fail=1; }
[ "$CODE" = "$EXPECTED_CODE" ]    || { echo "FAIL: versionCode is not $EXPECTED_CODE"; fail=1; }
[ "$NAME" = "$EXPECTED_NAME" ]    || { echo "FAIL: versionName is not $EXPECTED_NAME"; fail=1; }
if [ "$CERT" != "$EXPECTED_CERT" ]; then
  echo "FAIL: certificate does not match the v1.0.6 production certificate."
  echo "      An APK signed with any other key cannot update an installed v1.0.6."
  fail=1
fi
[ "$fail" = 0 ] && echo "OK: package, version and certificate all match the release plan."
exit $fail
