#!/bin/bash
# 가짜 안드로이드 위에서 버튼 누르기와 답 읽기 판단을 시험한다.
set -euo pipefail
cd "$(dirname "$0")/.."; O=build/sim; mkdir -p $O
javac -encoding UTF-8 -d $O $(find test/sim -name '*.java') src/kr/glassai/app/DotCallService.java src/kr/glassai/app/PhotoWatch.java
java -Dstdout.encoding=UTF-8 -cp $O kr.glassai.app.Sim

javac -encoding UTF-8 -d "$O" src/kr/glassai/app/PhotoPixels.java test/PhotoPixelsTest.java
java -Djava.awt.headless=true -cp "$O" kr.glassai.app.PhotoPixelsTest
