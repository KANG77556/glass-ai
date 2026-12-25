# XR 카메라 개발 브랜치 검증

- 공개 SDK 36 이상에서 `androidx.xr.projected:projected:1.0.0-alpha13` 사용. 구형 OS는 기존 글라스 버튼 촬영 및 사진 선택 흐름을 유지한다.
- 화면의 '한 장 찍기' 버튼으로 명시적으로 요청한 한 장만 촬영한다. 연결/권한을 확인하는 동안 카메라를 열지 않는다. 휴대폰 카메라 권한을 요청하지 않고, 공식 ProjectedContext가 생성한 기기 ID의 CAMERA 권한만 요청한다. 권한을 허용해도 버튼을 다시 눌러야 촬영된다.
- 공식 projected context에서 CameraManager를 가져온다. 기존 Camera2의 단일 JPEG 스트림을 유지했다. 공식 안내의 CameraX 예제로 변경하지는 않았다. 연결이 끊기거나 액티비티가 닫히면 현재 요청을 중단하고 카메라·세션·이미지 리더·관찰자를 해제한다. 재연결 후에는 새 요청, 새 context가 필요하다.
- 실제 기기에서 모델·OS·개발자 SDK 지원 여부, 안경 카메라만 사용되는지, 별도 권한 표시 및 거부 / 연결 중단 / 재연결 / 화면 중단, 실제 사진 품질과 음성 실행을 검증해야 한다. 이 문서는 실기기 검증 완료를 의미하지 않는다.

## 검증 전용 빌드

이 브랜치에는 `build.gradle`을 추가했다. 기존 `build.sh`는 배포 파일을 덮어쓰는 방식이며 새 Jetpack/Kotlin 의존성을 지원하지 않으므로 사용하지 않는다. 공식 Android SDK 36, JDK 17, AGP 9.2.1 호환 Gradle을 사용하여 다음과 같이 테스트 전용으로 빌드한다.

```sh
python3 test/xr_manifest_test.py
python3 test/xr_camera_policy_test.py
bash test/sim.sh
gradle --no-daemon assembleDebug
```

격리 GitHub Actions는 개발 브랜치에서만 실행하며 배포 자격 증명, 릴리스 파일 및 실제 사용자 장치를 사용하지 않는다. 임시 APK를 생성한 후 검증하고 삭제한다. 정식 배포나 설치는 별도 검증/승인 후 진행한다.

공식 참고:
- https://developer.android.com/develop/xr/jetpack-xr-sdk/access-hardware-projected-context
- https://developer.android.com/develop/xr/jetpack-xr-sdk/request-hardware-permissions
- https://developer.android.com/reference/androidx/xr/projected/ProjectedContext
- https://developer.android.com/jetpack/androidx/releases/xr-projected
