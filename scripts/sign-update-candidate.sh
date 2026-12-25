#!/usr/bin/env bash
# Run only in the authorized release-signing environment. No release/ writes.
set -euo pipefail
: "${ANDROID_HOME:?Android SDK required}"
: "${KEYSTORE:?existing production signing key required}"
: "${KEYSTORE_PASS:?existing secure environment variable required}"
export KEYSTORE_PASS
if [ "$#" -ne 3 ]; then
  echo "Usage: $0 <existing-v0.8.0.apk> <unsigned-v0.8.1.apk> <fresh-staging-directory>" >&2
  exit 2
fi
OLD=$1; UNSIGNED=$2; OUT=$3
BT="$ANDROID_HOME/build-tools/36.0.0"
test -f "$OLD" && test -f "$UNSIGNED"
test "$(sha256sum "$OLD" | cut -d' ' -f1)" = a5da2c15d794d571999a507858d1cce2013f6ecbaf3ff3ef89b62c43f9e38ee8
test ! -e "$OUT"
case "$(realpath -m "$OUT")/" in */release/*) echo 'Refusing release directory'; exit 2;; esac
mkdir -p "$OUT"
trap 'rm -f "$OUT/aligned.apk" "$OUT/candidate.apk"' EXIT
cert() { "$BT/apksigner" verify --print-certs --min-sdk-version 31 "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'; }
OLD_CERT="$(cert "$OLD")"
test -n "$OLD_CERT"
"$BT/aapt2" dump badging "$UNSIGNED" | grep -F "package: name='kr.glassai.app' versionCode='11' versionName='0.8.1'"
"$BT/zipalign" -f -p 4 "$UNSIGNED" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-type PKCS12 --ks-pass env:KEYSTORE_PASS --min-sdk-version 31 --out "$OUT/candidate.apk" "$OUT/aligned.apk"
NEW_CERT="$(cert "$OUT/candidate.apk")"
test "$NEW_CERT" = "$OLD_CERT"
"$BT/zipalign" -c -p 4 "$OUT/candidate.apk"
mv "$OUT/candidate.apk" "$OUT/glass-ai-0.8.1.apk"
HASH="$(sha256sum "$OUT/glass-ai-0.8.1.apk" | cut -d' ' -f1)"
printf 'versionCode=11\nversionName=0.8.1\nnotes=공식 XR 카메라 및 사진 확인\nsha256=%s\n' "$HASH" > "$OUT/latest.txt"
printf 'Candidate certificate SHA-256: %s\nAPK SHA-256: %s\n' "$NEW_CERT" "$HASH"
# Run actual update feed tests against this staging directory only.
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"; rm -f "$OUT/aligned.apk" "$OUT/candidate.apk"' EXIT
javac -encoding UTF-8 -d "$TMP" src/kr/glassai/app/UpdateFeed.java test/FeedTest.java
java -cp "$TMP" kr.glassai.app.FeedTest "$OUT"
echo 'Signed staging candidate only. Do not publish before actual device acceptance.'
