# 글라스 AI (2026-12-22, v0.4.0)
목적: 젠틀몬스터 글라스 + 갤럭시 폴드8에서 API 없이 공식 AI 앱(닷, ChatGPT, Claude, Gemini)을 전환해 사용

## 구조
- MainActivity: 첫 화면, 말하기, 사진으로 묻기 / SettingsActivity: 설정, 가르치기, 진단
- Ai: 앱 열기와 공유 / DotCallService: 접근성으로 버튼 한 번 누르기(이름 변경 금지, 바꾸면 권한이 풀림)
- Glasses: 가상 장치 'ProjectionDevice'를 찾아 Camera2로 촬영 / PhotoWatch: 새 사진 판단
- QuickTile: 빠른 설정 / GlassActivity: 글라스에서 음성으로 열기(시험)

## 0.4.0 추가: 자동 업데이트
- UpdateFeed(폴드 링과 같은 형식의 latest.txt) / Updater(확인, 검사, 설치) / UpdateJob(12시간마다, 쓰는 중이면 15분 뒤)
- 주소: https://raw.githubusercontent.com/KANG77556/glass-ai/main/release/ (저장소 생성 대기, 공개여야 함)
- 새 버전 배포: AndroidManifest의 versionCode, versionName을 올리고 NOTES="내용" bash build.sh → release/를 main에 올림

## 0.3.0 추가
- 글라스 카메라 직접 촬영 + 실패 시 글라스 버튼 사진으로 자동 전환
- 버튼 가르치기, Claude·Gemini 음성 버튼 누르기, 사진 자동 전송(기본 꺼짐)
- 측면 버튼(디지털 어시스턴트), 빠른 설정, 아이콘 길게 누르기 바로가기
- 질문 편집, 설정 화면, 단색 테마 아이콘

## 검증
- 완료: 빌드, 서명(0.2.x와 같은 키), 모의 시험 22개(test/sim), 업데이트 파일 시험 6개(test/FeedTest)
- 미검증(실제 기기 필요): 화면 모양, 모든 앱 연동, 글라스 카메라, 측면 버튼, 글라스 음성 열기, 폴드8에서 실제 자동 설치

## 빌드
bash tools.sh 후 KEYSTORE_PASS=$(cat signing-pass.txt) bash build.sh
signing.p12와 signing-pass.txt는 업데이트에 꼭 필요하며 공개 금지

## 예정
GitHub 공개 저장소 glass-ai 등록(사용자가 생성) → 에뮬레이터 자동 점검(폴드 링 방식) → 기기 진단 결과로 보정
참고: 닷 자동 통화 원리는 github.com/Razewang/Vot (MIT)
