#!/bin/bash
# 우분투용 빌드. 준비: apt install openjdk-21-jdk apksigner zipalign libandroid-23-java
# tools/: aapt2와 android-framework.jar(Apktool 2.12.1에 포함), d8.jar(jadx 1.5.1 all.jar)
set -euo pipefail
cd "$(dirname "$0")"
JAR=${ANDROID_JAR:-$(dpkg -L libandroid-23-java | grep -E '/android(-23)?\.jar$' | head -1)}
KEY=${KEYSTORE:-signing.p12}
: "${KEYSTORE_PASS:?KEYSTORE_PASS 환경 변수가 필요합니다}"
export KEYSTORE_PASS
V=$(grep -oP 'versionName="\K[^"]+' AndroidManifest.xml)
rm -rf build && mkdir -p build/{gen,stubs,classes,dex}
tools/aapt2 compile --dir res -o build/res.zip
tools/aapt2 link -I tools/android-framework.jar --manifest AndroidManifest.xml --java build/gen -o build/raw.apk build/res.zip
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$JAR" -d build/stubs $(find stubs -name '*.java')
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$JAR:build/stubs" -d build/classes $(find src build/gen -name '*.java')
java -cp tools/d8.jar com.android.tools.r8.D8 --release --min-api 31 --lib "$JAR" --classpath build/stubs \
  --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q -0 ../raw.apk classes.dex)
zipalign -f -p 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$KEY" --ks-type PKCS12 --ks-pass env:KEYSTORE_PASS --min-sdk-version 31 \
  --out "build/glass-ai-$V.apk" build/aligned.apk
apksigner verify --min-sdk-version 31 "build/glass-ai-$V.apk"
# 배포할 두 파일. NOTES="바뀐 내용"을 함께 주면 앱 설정에 보인다.
mkdir -p release && cp "build/glass-ai-$V.apk" release/
CODE=$(grep -oP 'versionCode="\K[^"]+' AndroidManifest.xml)
printf 'versionCode=%s\nversionName=%s\nnotes=%s\nsha256=%s\n' "$CODE" "$V" "${NOTES:-}" \
  "$(sha256sum "release/glass-ai-$V.apk" | cut -d' ' -f1)" > release/latest.txt
javac -encoding UTF-8 -cp build/classes -d build/test test/FeedTest.java
java -Dstdout.encoding=UTF-8 -cp build/classes:build/test kr.glassai.app.FeedTest release
echo "완료: release/glass-ai-$V.apk"
