#!/bin/bash
# 빌드 도구를 공식 GitHub 배포본에서 받는다.
set -euo pipefail
cd "$(dirname "$0")"; mkdir -p tools; T=$(mktemp -d)
curl -fsSL -o "$T/a.jar" https://github.com/iBotPeaches/Apktool/releases/download/v2.12.1/apktool_2.12.1.jar
curl -fsSL -o "$T/j.zip" https://github.com/skylot/jadx/releases/download/v1.5.1/jadx-1.5.1.zip
unzip -qjo "$T/a.jar" prebuilt/linux/aapt2_64 prebuilt/android-framework.jar -d tools
mv tools/aapt2_64 tools/aapt2; chmod +x tools/aapt2
unzip -qjo "$T/j.zip" lib/jadx-1.5.1-all.jar -d tools; mv tools/jadx-1.5.1-all.jar tools/d8.jar
rm -rf "$T"; echo "도구 준비 완료"
