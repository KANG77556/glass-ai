# 글라스 AI (2026-12-23, v0.8.0)
목적: 젠틀몬스터 글라스 + 갤럭시 폴드8에서 API 없이 공식 AI 앱(닷, ChatGPT, Claude, Gemini)을 전환해 사용

## 구조
- MainActivity: 첫 화면, 말하기, 사진으로 묻기 / SettingsActivity: 설정, 가르치기, 진단
- Ai: 앱 열기와 공유 / DotCallService: 접근성으로 버튼 한 번 누르기(이름 변경 금지, 바꾸면 권한이 풀림)
- Glasses: 가상 장치 'ProjectionDevice'를 찾아 Camera2로 촬영 / PhotoWatch: 새 사진 판단
- QuickTile: 빠른 설정 / GlassActivity: 글라스에서 음성으로 열기(시험)

## 0.8.0 추가
- 측면 버튼: 디지털 어시스턴트로 지정했을 때 '말하기'와 '찍고 묻기' 중 고름(sidePhoto)
- Follow: 답을 다 읽은 뒤 '더 물어볼까요?'로 듣고, DotCallService.followUp이 같은 대화의 가장 아래 입력창에 글자를 넣어 전송. 말이 없거나 '아니'라고 하면 끝. 기본은 질문이 '말로'일 때만, 설정에서 항상/꺼짐
- 이어진 질문과 답은 같은 기록 뒤에 붙음(History.follow)
- 짧은 질문이 답의 첫머리와 같을 때 답을 빠뜨리던 문제 고침(20자 이하는 똑같을 때만 질문으로 봄)

## 0.7.0 추가: 촬영부터 전송까지 자동
- 처음 '글라스 사진으로 묻기'를 누르면 '끝까지 자동으로 할까요?'를 한 번 물음(autoOffered). 고르면 사진 자동 전송을 켜고 카메라 허용을 다시 물음
- 기다리는 동안 글라스 카메라가 보이면 그때 바로 촬영(tryShoot). 못 찍으면 까닭을 보여 주고 글라스 버튼 사진으로 이어 감
- 설정의 '글라스 카메라 시험'을 '자동 촬영'으로 바꿈. 점검 도우미에 '자동 촬영' 추가
- 확인한 사실(삼성 글라스 앱 1.0.0 분석): '사진 바로 가져오기'의 기본은 켜짐. 외부 앱이 삼성 앱의 촬영 기능을 부르는 길은 시스템 권한이 필요해 쓸 수 없음. 공식 문서상 폰 앱은 글라스용 컨텍스트의 CameraManager로 촬영 가능

## 0.6.0 추가
- ListenActivity + Ear: 질문을 '말로'로 고르면 찍은 뒤 말한 내용을 사진과 보냄. 한 장, 여러 장, 자동 질문에 모두 적용. 폰의 음성 인식(SpeechRecognizer, ko-KR) 사용
- Ear: 글라스 마이크는 setCommunicationDevice(통화 소리 길)로 연결, 3초 안에 안 되면 폰 마이크. 설정의 '말하기 마이크'로 바꿀 수 있음
- 자동 질문에서 말이 없으면 기본 질문으로 보냄. '취소'라고 말하면 안 보냄. 화면에서 직접 눌렀을 때는 말이 없으면 보내지 않고 기다림
- History + HistoryActivity: 사진(얼굴 가린 뒤, 1280px)과 질문, 답을 앱 전용 저장소에 최근 200개. 백업 제외, 설정에서 끄기
- CheckActivity: 소리, 마이크, 사진 도착, AI별 숫자 그림 질문을 차례로 시험. 결과는 진단 결과(Report)에 포함하고 말한 내용은 남기지 않음
- DotCallService.afterShare에 Heard 추가: 찾은 답 또는 못 찾은 까닭을 알림

## 0.5.0 추가
- Asker: 사진을 보내는 한 가지 길(얼굴 가리기 → 넘기기 → 전송 → 답 읽기)
- Speaker + DotCallService의 READ 단계: 질문 아래 새 글자가 멈추면 읽음. 기본은 블루투스 소리 연결 때만
- AutoAsk: 켜 둔 30분/1시간/2시간 동안 글라스 사진을 자동 질문. 접근성 서비스 안에서 돌고 화면을 켜 둠
- Faces + Pico(res/raw/facefinder, pico v6, MIT): 폰 안에서 얼굴 가리기. 확인 실패 시 보내지 않음. 옆모습과 아주 작은 얼굴은 놓칠 수 있음
- ShareProvider: 가린 사본을 고른 앱에만 전달, 하루 뒤 삭제
- 여러 장(최대 10장)

## 0.4.1 고침
- 설정을 다시 그릴 때 맨 위로 올라가던 문제, 어색한 안내 문구

## 0.4.0 추가: 자동 업데이트
- UpdateFeed(폴드 링과 같은 형식의 latest.txt) / Updater(확인, 검사, 설치) / UpdateJob(12시간마다, 쓰는 중이면 15분 뒤)
- 주소: https://raw.githubusercontent.com/KANG77556/glass-ai/main/release/ (공개 저장소 유지 필요)
- 새 버전 배포: AndroidManifest의 versionCode, versionName을 올리고 NOTES="내용" bash build.sh → release/를 main에 올림

## 0.3.0 추가
- 글라스 카메라 직접 촬영 + 실패 시 글라스 버튼 사진으로 자동 전환
- 버튼 가르치기, Claude·Gemini 음성 버튼 누르기, 사진 자동 전송(기본 꺼짐)
- 측면 버튼(디지털 어시스턴트), 빠른 설정, 아이콘 길게 누르기 바로가기
- 질문 편집, 설정 화면, 단색 테마 아이콘

## 검증
- 완료: 빌드, 서명(0.2.x와 같은 키), 모의 시험 31개(bash test/sim.sh), 업데이트 파일 시험 6개(test/FeedTest)
- 가상 폰 점검(Android 15, 폴드8 화면 크기, 가짜 AI 앱): device-test 브랜치에 올리면 실행되고 device-test-results에 화면과 기록이 남음. 0.8.0 70개 통과
- 배포 순서: device-test에서 통과 확인 → main에 올림(올리는 순간 폰에 배포됨)
- 사용자 확인(2026-12-23): 0.5.0을 폴드8에 설치했고 잘 됨. 어느 기능까지 확인했는지는 듣지 못함
- 미검증(실제 기기 필요): 글라스 마이크로 말하기, 0.7.0 이후 기능 전체(사용자가 아직 안 해봄, 12-23), 진짜 AI 앱 입력창에 글자 넣기, 글라스 카메라 직접 촬영, 진짜 음성 인식 정확도, 화면 모양, 모든 앱 연동, 글라스 카메라, 측면 버튼, 글라스 음성 열기, 폴드8에서 실제 자동 설치, 진짜 AI 앱의 버튼 이름과 답 읽기

## 빌드
bash tools.sh 후 KEYSTORE_PASS=$(cat signing-pass.txt) bash build.sh
signing.p12와 signing-pass.txt는 업데이트에 꼭 필요하며 공개 금지

## 예정
기기 진단 결과로 보정
참고: 닷 자동 통화 원리는 github.com/Razewang/Vot (MIT)
