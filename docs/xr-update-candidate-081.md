# 기존 설치 앱 0.8.1 업데이트 후보

- 기존 패키지 kr.glassai.app 유지, versionCode 11 / versionName 0.8.1, minSdk 31 / targetSdk 36. 기존 접근성 서비스 클래스, 공유 provider, 앱 설정 및 업데이트 URL 유지.
- Android XR은 공식 ProjectedContext 및 기기별 권한을 사용하며 직접 촬영은 Android 16(API36) 이상에서 지원된다. 구형 OS는 수동 사진 가져오기/선택을 유지한다.
- 단건 직접 촬영/새 사진은 미리보기 확인 후에만 AI 앱으로 전달한다. 취소 시 직접 촬영본 삭제, 화면 이탈 시 촬영 취소. 기존 명시적으로 켠 자동 질문 및 전송 설정/기록은 변경하지 않는다.
- 이 브랜치는 배포하지 않는다. 기존 main/release/latest.txt는 0.8.0 유지.

## 빌드 및 안전한 서명

Android SDK36, JDK17, AGP9.2.1 호환 Gradle에서 `gradle --no-daemon assembleRelease`를 실행한다. 생성 APK는 미서명 상태로 설치할 수 없다. 디버그 키는 사용하지 않는다.

실제 서명 환경이 승인된 뒤 기존 PKCS12 운영 키를 보유한 환경에서만 `KEYSTORE` 및 `KEYSTORE_PASS`를 안전하게 주입하고, 다음 명령을 실행한다. 자격 증명을 로그나 GitHub, 채팅에 올리지 않는다.

```sh
bash scripts/sign-update-candidate.sh release/glass-ai-0.8.0.apk build/outputs/apk/release/GlassAI-XR-release-unsigned.apk /safe/new-staging
```

실제 생성 APK 파일명에 맞추고, staging은 새로 생성되는 별도 디렉터리여야 한다. 이 스크립트는 기존 공개 APK 해시, 신규 package/version, 동일 서명 인증서, APK 정렬, staged latest.txt 및 로컬 업데이트 피드 회귀시험을 확인한다. 기존 운영용 build.sh는 릴리스 파일을 직접 갱신하므로 이 단계에서 실행하지 않는다.

## 승인 전 남은 검증

1. 실제 안경 모델/companion 앱/Android 버전 확인.
2. GLASSES/PHONE 카드로 올바른 카메라 확인, 미허용/거부/취소/연결 해제/재연결 및 사진 미리보기·확인 동작.
3. 동일 인증서로 서명한 0.8.1을 별도 테스트 환경에서 기존 0.8.0 위에 설치, 설정·기록·권한 보존 확인. 승인된 테스트 기기에만 설치.
4. 실제 AI 연동은 합성 자료로 별도 승인 후 검증.
5. 승인 전 main/feed를 수정하지 않는다.
