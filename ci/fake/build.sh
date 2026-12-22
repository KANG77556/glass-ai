#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
BT=$(ls -d "$ANDROID_HOME"/build-tools/3* | sort -V | tail -1); JAR=$(ls "$ANDROID_HOME"/platforms/android-3[4-6]/android.jar | sort -V | tail -1)
rm -rf out && mkdir -p out/c out/d
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml --min-sdk-version 31 --target-sdk-version 34 -o out/raw.apk
javac -encoding UTF-8 -source 11 -target 11 -cp "$JAR" -d out/c Fake.java
"$BT/d8" --min-api 31 --lib "$JAR" --output out/d $(find out/c -name '*.class')
(cd out/d && zip -q ../raw.apk classes.dex)
"$BT/zipalign" -f 4 out/raw.apk out/fake.apk
keytool -genkeypair -keystore out/k -storepass android -alias k -keyalg RSA -dname CN=ci -validity 30 2>/dev/null
"$BT/apksigner" sign --ks out/k --ks-pass pass:android out/fake.apk
