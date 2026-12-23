"""가상 폰에서 앱을 실제로 눌러 보고 화면과 결과를 out/에 남긴다."""
import os, re, subprocess, time, traceback, urllib.request
PKG = 'kr.glassai.app'; SVC = PKG + '/' + PKG + '.DotCallService'; NAME = re.search(r'versionName=(\S+)', open('release/latest.txt').read()).group(1)
# 앱은 main에 배포된 버전을 받으므로, 업데이트 점검은 그 버전을 기준으로 한다.
LIVE = re.search(r'versionName=(\S+)', urllib.request.urlopen('https://raw.githubusercontent.com/KANG77556/glass-ai/main/release/latest.txt', timeout=30).read().decode()).group(1)
os.makedirs('out', exist_ok=True); report = []
def adb(*a, t=90):
    try: return subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def sh(*a, t=60): return adb('shell', *a, t=t)
def log(*a):
    s = ' '.join(map(str, a)); print(s, flush=True); report.append(s); open('out/report.txt', 'w').write('\n'.join(report))
def check(name, good, more=''): log('통과' if good else '실패', name, more)
def shot(name): open(f'out/{name}.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout)
def bound(): return '글라스 AI 자동 통화' in ''.join(re.findall(r'Bound services:\{.*', sh('dumpsys', 'accessibility')))
def service(on):
    sh('settings', 'put', 'secure', 'enabled_accessibility_services', SVC if on else '""'); sh('settings', 'put', 'secure', 'accessibility_enabled', '1' if on else '0')
    for _ in range(20):
        if bound() == on: break
        time.sleep(.4)
    else: log('서비스 전환 안 됨', on)
def nodes():
    # 접근성 서비스가 켜져 있으면 화면을 읽을 수 없어, 읽는 동안만 끈다.
    on = SVC in sh('settings', 'get', 'secure', 'enabled_accessibility_services'); x = ''; out = []
    if on: service(False)
    for k in range(3):
        p = f'/sdcard/u{time.time_ns()}.xml'; r = sh('uiautomator', 'dump', p); x = sh('cat', p)
        if '<node' in x: break
        time.sleep(1.5)
    else: log('화면을 읽지 못함', r.strip()[:80])
    if on: service(True)
    if "isn&apos;t responding" in x or "isn't responding" in x: log('다른 앱 응답 없음 창 닫음'); sh('input', 'keyevent', '4'); time.sleep(2)
    for n in re.findall(r'<node [^>]*>', x):
        g = lambda k: re.search(' ' + k + r'="([^"]*)"', n).group(1)
        out.append((g('text') or g('content-desc'), list(map(int, re.findall(r'\d+', g('bounds'))))))
    return out
def has(text): return any(text in t for t, b in nodes())
def tap(text, exact=False, scroll=0):
    for k in range(scroll + 1):
        for t, b in nodes():
            if t == text or (not exact and text in t):
                sh('input', 'tap', str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(1.5); return True
        if k < scroll: sh('input', 'swipe', '500', '1500', '500', '800', '300'); time.sleep(.8)
    log('못 찾음:', text); return False
def seek(text, scroll=4):
    for k in range(scroll + 1):
        if has(text): return True
        sh('input', 'swipe', '500', '1500', '500', '800', '300'); time.sleep(.8)
    return False
def fake(): return [x.strip() for x in re.findall(r'FAKE\s*:\s*(.*)', sh('logcat', '-d', '-s', 'FAKE:I'))]
def clear(): sh('logcat', '-c')
def wait(want, sec):
    for _ in range(sec):
        got = fake()
        if any(want in g for g in got): return got
        time.sleep(1)
    return fake()
def app(): sh('am', 'start', '-W', '-n', PKG + '/.MainActivity'); time.sleep(2)
def home(): sh('input', 'keyevent', '3'); time.sleep(1.5)
def screen(w, h, d=420): sh('wm', 'size', f'{w}x{h}'); sh('wm', 'density', str(d)); time.sleep(3)
def version(): return (re.findall(r'versionName=(\S+)', sh('dumpsys', 'package', PKG)) or ['없음'])[0]
def crashes(): return [l for l in adb('logcat', '-d', '-b', 'crash').split('\n') if PKG in l]
def step(name, f):
    try: f()
    except Exception: log('단계 오류', name, traceback.format_exc()[-500:])

FOLDED, OPEN = (1248, 1972), (2448, 1848)
sh('settings', 'put', 'system', 'screen_off_timeout', '1800000'); sh('input', 'keyevent', '82')
# 느린 가상 폰에서 다른 앱의 '응답 없음' 창이 화면을 가리지 않게 한다.
sh('settings', 'put', 'global', 'hide_error_dialogs', '1'); time.sleep(20); sh('input', 'keyevent', '3')
adb('install', '-r', f'release/glass-ai-{NAME}.apk'); adb('logcat', '-b', 'all', '-c')

def looks():
    screen(*FOLDED); app(); shot('01_first'); check('업데이트 안내', has('자동 업데이트를 켤까요')); tap('나중에'); shot('02_main')
    check('첫 화면', has('통화하기') and has('글라스 사진으로 묻기'))
    for n in ('ChatGPT', 'Claude', 'Gemini'): tap(n, True); shot('03_' + n)
    tap('닷', True); tap('통화하기'); check('앱 없으면 설치 안내', has('설치되어 있지 않습니다')); shot('04_missing'); tap('닫기')
    tap('설정', True); shot('05_settings'); check('설정 화면', has('버튼 가르치기'))
    sh('input', 'swipe', '600', '1700', '600', '500', '300'); time.sleep(1); shot('06_settings2'); sh('input', 'keyevent', '4'); time.sleep(1)
    screen(*OPEN); app(); shot('07_open'); tap('설정', True); shot('08_open_settings'); sh('input', 'keyevent', '4')
    screen(1848, 2448); app(); shot('09_open_tall'); screen(*FOLDED)
    sh('settings', 'put', 'system', 'font_scale', '1.5'); time.sleep(2); app(); shot('10_bigfont'); tap('설정', True); shot('11_bigfont_settings'); sh('input', 'keyevent', '4')
    sh('settings', 'put', 'system', 'font_scale', '1.0'); time.sleep(2)
step('화면', looks)

adb('install', '-r', 'ci/fake/out/fake.apk'); sh('pm', 'set-app-links', '--package', 'com.openai.chatgpt', '2', 'all')
def dot():
    app(); tap('닷', True); tap('통화하기'); check('자동 누르기 안내', has('자동 누르기를 켤까요')); shot('20_auto'); tap('직접 누르기'); check('권한 없이 닷 화면 열기', has('통화')); shot('21_dot')
    service(True); check('자동 누르기 서비스 켜짐', bound())
    home(); clear(); app(); tap('통화하기'); got = wait('call', 12); check('닷 자동 통화', got.count('call') == 1, got)
step('닷', dot)
def gpt():
    clear(); app(); tap('ChatGPT', True); tap('말하기', True); got = wait('voice', 8); check('ChatGPT 음성 화면', 'voice' in got, got)
step('ChatGPT', gpt)

urllib.request.urlretrieve('https://raw.githubusercontent.com/nenadmarkus/picojs/master/examples/img.jpg', '/tmp/face.jpg')
subprocess.run(['python3', '-c', '''import zlib,struct
w=h=600
r=b"".join(b"\\0"+bytes((x*y)%256 for x in range(w*3)) for y in range(h))
c=lambda t,d:struct.pack(">I",len(d))+t+d+struct.pack(">I",zlib.crc32(t+d))
open("/tmp/p.png","wb").write(b"\\x89PNG\\r\\n\\x1a\\n"+c(b"IHDR",struct.pack(">IIBBBBB",w,h,8,2,0,0,0))+c(b"IDAT",zlib.compress(r))+c(b"IEND",b""))'''], check=True)
MORE = len(re.search(r'MORE = "([^"]+)"', open('ci/fake/Fake.java').read()).group(1))
ANSWER = len(re.search(r'ANSWER = "([^"]+)"', open('ci/fake/Fake.java').read()).group(1))
def reads(): return [int(x) for x in re.findall(r'GlassAI\s*:\s*read (\d+)', sh('logcat', '-d', '-s', 'GlassAI:I'))]
def wait_read(sec):
    for _ in range(sec):
        if reads(): return reads()
        time.sleep(1)
    return []
def arrive(n, src='/tmp/p.png'):
    sh('mkdir', '-p', '/sdcard/DCIM/Glasses'); adb('push', src, f'/sdcard/DCIM/Glasses/{n}{src[-4:]}')
    sh('content', 'call', '--uri', 'content://media/', '--method', 'scan_volume', '--arg', 'external_primary'); time.sleep(1)
def photo():
    clear(); app(); tap('글라스 사진으로 묻기'); check('끝까지 자동 안내', has('끝까지 자동으로 할까요')); shot('30_offer'); tap('직접 하기'); shot('30_permission')
    for t in ('Allow all', '모두 허용'):
        if has(t): tap(t); break
    time.sleep(1); check('사진 기다리는 창', has('글라스로 사진을 찍으세요')); shot('31_waiting')
    screen(*OPEN); check('펼쳐도 계속 기다림', has('글라스로 사진을 찍으세요')); shot('32_waiting_open'); screen(*FOLDED)
    arrive('a'); got = wait('photo', 12); check('새 사진과 질문 전달', any(re.match(r'photo [1-9]\d+ count 1 from media text .+', g) for g in got), got); shot('33_shared')
    time.sleep(6); check('자동 전송 꺼짐이면 안 누름', 'sent' not in fake())
step('사진', photo)
def auto():
    app(); tap('설정', True); tap('사진 자동 전송'); shot('34_autosend'); tap('켜기', True); sh('input', 'keyevent', '4'); time.sleep(1)
    clear(); tap('글라스 사진으로 묻기'); time.sleep(1); arrive('b'); wait('photo', 12); got = wait('sent', 15); check('사진 자동 전송', got.count('sent') == 1, got)
step('자동 전송', auto)
def teach():
    app(); tap('설정', True); tap('버튼 가르치기'); shot('40_teach'); tap('닷 통화'); tap('시작', True); time.sleep(4); app(); time.sleep(1); shot('41_choose')
    check('버튼 이름 목록', has('통화 버튼을 고르세요') or has('닷 통화 버튼을 고르세요')); tap('통화', True); tap('버튼 가르치기'); check('배운 이름 저장', has('배움: 통화')); tap('닫기'); sh('input', 'keyevent', '4')
step('가르치기', teach)
def read():
    app(); tap('설정', True); tap('답변 읽어 주기', scroll=2); shot('42_read'); tap('폰 스피커로도'); check('읽어 주기 설정', has('폰도')); shot('43_settings_photo'); sh('input', 'keyevent', '4'); time.sleep(1)
    clear(); tap('글라스 사진으로 묻기'); time.sleep(1); arrive('c'); wait('sent', 25); shot('44_answering'); got = wait_read(40); check('답이 끝난 뒤 답만 읽기', got == [ANSWER], f'{got} 기대 {ANSWER}'); shot('45_answered')
step('읽어 주기', read)
def faces():
    clear(); app(); time.sleep(1); tap('글라스 사진으로 묻기'); time.sleep(1); arrive('d', '/tmp/face.jpg'); got = wait('photo', 15); shot('46_faces'); check('얼굴 가린 사본 전달', any('from kr.glassai.app.share' in g for g in got), got)
    adb('pull', '/sdcard/Android/data/com.openai.chatgpt/files/got0.img', 'out/47_hidden.jpg'); wait_read(40)
step('얼굴 가리기', faces)
def pages():
    clear(); app(); tap('여러 장', True); check('여러 장 창', has('모인 사진: 0장')); arrive('e'); arrive('f'); arrive('g'); time.sleep(6); shot('48_pages'); check('세 장 모임', has('모인 사진: 3장')); tap('보내기', True); got = wait('photo', 15); check('여러 장 전달', any('count 3' in g for g in got), got); wait_read(40)
step('여러 장', pages)
def hands_free():
    app(); tap('찍으면 자동 질문 켜기'); shot('49_auto_ask'); tap('켜기', True); time.sleep(1); check('자동 질문 켜짐', has('자동 질문 중')); shot('49_auto_on'); home(); time.sleep(4)
    clear(); arrive('h'); got = wait('sent', 25); check('홈 화면에서 찍기만 해도 질문', any('count 1' in g for g in got) and got.count('sent') == 1, got); got = wait_read(40); check('자동 질문의 답 읽기', got == [ANSWER], got); time.sleep(12)
    home(); clear(); arrive('i'); got = wait('sent', 40); check('두 번째 사진도 한 번만', got.count('sent') == 1, got); wait_read(40); time.sleep(8); check('같은 사진 반복 없음', fake().count('sent') == 1, fake())
    app(); tap('자동 질문 중'); check('자동 질문 끄기', has('찍으면 자동 질문 켜기')); home(); clear(); arrive('j'); time.sleep(8); check('끄면 보내지 않음', not fake(), fake())
step('자동 질문', hands_free)
def speech(s): sh('settings', 'put', 'global', 'fake_speech', f"'{s}'")
def voice():
    sh('pm', 'grant', 'com.openai.chatgpt', 'android.permission.RECORD_AUDIO'); sh('settings', 'put', 'secure', 'voice_recognition_service', "'com.openai.chatgpt/ci.Fake$Ears'")
    app(); tap('말로', True); shot('52_mic_permission')
    for t in ('While using the app', '앱 사용 중에만 허용'):
        if has(t): tap(t); break
    check('말로 묻기 고름', has('찍고 말로 묻기')); shot('52_voice_main')
    speech('이거 얼마야|none'); clear(); tap('찍고 말로 묻기'); time.sleep(1); arrive('k'); wait('listen', 20); time.sleep(2); shot('53_listening'); screen(*OPEN); shot('53_listening_open'); got = wait('sent', 40); check('듣는 중에 펼쳐도 말한 질문 전달', any('text 이거 얼마야' in g for g in got) and got.count('sent') == 1, got); screen(*FOLDED); wait_read(40)
    speech('none'); clear(); app(); tap('찍고 말로 묻기'); time.sleep(1); arrive('l'); time.sleep(16); shot('54_missed'); check('못 들으면 보내지 않고 기다림', has('말을 알아듣지 못함') and not any(g.startswith('photo') for g in fake()), fake())
    speech('이 꽃 이름이 뭐야|none'); tap('다시 말하기'); got = wait('sent', 40); check('다시 말하기', any('text 이 꽃 이름이 뭐야' in g for g in got), got); wait_read(40)
    app(); tap('찍으면 자동 질문 켜기'); time.sleep(1); home(); time.sleep(4)
    speech('이거 영어로 뭐라고 해|none'); clear(); arrive('m'); got = wait('sent', 50); check('홈 화면에서 찍고 말로 질문', any('text 이거 영어로 뭐라고 해' in g for g in got) and got.count('sent') == 1, got); wait_read(40); time.sleep(12)
    home(); speech('none'); clear(); arrive('n'); got = wait('sent', 50); check('자동 질문에서 말이 없으면 기본 질문', any('무엇인지' in g for g in got), got); wait_read(40); time.sleep(12)
    home(); speech('취소'); clear(); arrive('o'); time.sleep(30); check('취소라고 말하면 안 보냄', not any(g.startswith('photo') for g in fake()) and 'listen ko-KR' in fake(), fake())
    app(); tap('자동 질문 중'); tap('이게 뭐야?', True); check('정해 둔 질문으로 되돌림', has('글라스 사진으로 묻기'))
step('말로 묻기', voice)
def follow():
    app(); tap('말로', True); speech('이거 얼마야|왜 비싸|아니'); clear(); tap('찍고 말로 묻기'); time.sleep(1); arrive('t'); wait('sent', 40)
    for _ in range(40):
        if fake().count('listen ko-KR') > 1: break
        time.sleep(1)
    time.sleep(2); shot('59_follow'); got = wait('more', 30); check('답을 들은 뒤 이어서 묻기', 'more 왜 비싸' in got and got.count('sent') == 1, got)
    for _ in range(50):
        if fake().count('listen ko-KR') > 2: break
        time.sleep(1)
    check('이어진 답만 읽기', reads() == [ANSWER, MORE], f'{reads()} 기대 {[ANSWER, MORE]}'); time.sleep(15); shot('59_follow_end'); got = fake(); check('아니라고 하면 끝', got.count('listen ko-KR') == 3 and sum(g.startswith('more') for g in got) == 1, got)
    app(); tap('이게 뭐야?', True); tap('기록', True); tap('이거 얼마야'); check('이어진 대화도 한 기록에', has('질문: 왜 비싸')); shot('59_follow_history'); tap('닫기', True); tap('닫기', True)
    clear(); app(); tap('글라스 사진으로 묻기'); time.sleep(1); arrive('u'); wait('sent', 25); wait_read(40); time.sleep(12); check('정해 둔 질문은 이어서 묻지 않음', 'listen ko-KR' not in fake(), fake())
step('이어서 묻기', follow)
def history():
    app(); tap('기록', True); shot('55_history'); check('기록 목록', has('이거 영어로 뭐라고 해')); tap('이거 영어로 뭐라고 해'); shot('56_answer'); check('기록에 답 전체', has('세 번째 문장입니다') and has('소리로 듣기')); clear(); tap('소리로 듣기', True)
    tap('이 기록 지우기', scroll=1); tap('지우기', True); time.sleep(1); check('하나 지우기', not has('이거 영어로 뭐라고 해') and has('이 꽃 이름이 뭐야'))
    screen(*OPEN); shot('57_history_open'); screen(*FOLDED); tap('모두 지우기', scroll=6); tap('지우기', True); time.sleep(1); check('모두 지우기', has('여기에 모입니다')); shot('58_history_empty'); tap('닫기', True)
    tap('설정', True); tap('답변 기록', scroll=4); check('기록 끄기', has('꺼짐')); sh('input', 'keyevent', '4'); time.sleep(1); clear(); tap('글라스 사진으로 묻기'); time.sleep(1); arrive('p'); wait('sent', 25); wait_read(40)
    app(); tap('기록', True); check('끄면 남기지 않음', has('기록이 꺼져 있습니다')); tap('닫기', True); tap('설정', True); tap('답변 기록', scroll=4); sh('input', 'keyevent', '4')
step('기록', history)
def code(sec):
    for _ in range(sec):
        c = re.findall(r'GlassAI\s*:\s*check (\d+)', sh('logcat', '-d', '-s', 'GlassAI:I'))
        if c: return c[-1]
        time.sleep(1)
    return 'none'
def helper():
    speech('점검 말하기'); clear(); app(); tap('설정', True); tap('점검 도우미', scroll=6); shot('62_check'); check('점검 화면', has('차례로 점검하기') and has('고치기')); tap('차례로 점검하기'); shot('63_check_start'); tap('시작', True); time.sleep(2); shot('64_check_sound'); tap('글라스', True)
    time.sleep(5); shot('65_check_mic'); time.sleep(16); shot('66_check_photo'); arrive('q'); n = code(20); sh('settings', 'put', 'global', 'fake_answer', f"'숫자는 {n}입니다.'"); wait_read(45); time.sleep(8); shot('67_check_done')
    s = ' '.join(t for t, b in nodes()); check('점검 결과 창', '1가지가 안 됩니다' in s and '자동 촬영: 안 됨. 앱이 글라스를 찾지 못함' in s and s.count(': 통과') == 4, f'{n} {s[:200]}'); tap('닫기', True); check('결과 줄', seek('글라스에서 들림') and seek('그림을 보내고 답을 읽음')); shot('67_check_rows')
    clear(); tap('ChatGPT 사진 질문', scroll=2); wait_read(45); time.sleep(6); shot('68_check_wrong'); check('다른 숫자면 안 됨', seek('숫자가 다름')); sh('settings', 'put', 'global', 'fake_answer', 'none')
step('점검 도우미', helper)
def quick():
    home(); clear(); sh('am', 'start', '-a', PKG + '.TALK', '--es', 'ai', 'GPT', '-n', PKG + '/.MainActivity'); check('바로가기', 'voice' in wait('voice', 8), fake())
    home(); clear(); sh('cmd', 'role', 'add-role-holder', '--user', '0', 'android.app.role.ASSISTANT', PKG); check('어시스턴트 지정', PKG in sh('cmd', 'role', 'get-role-holders', 'android.app.role.ASSISTANT'))
    sh('input', 'keyevent', '219'); check('어시스턴트 버튼으로 말하기', 'voice' in wait('voice', 10), fake()); shot('50_assist')
    app(); tap('설정', True); tap('측면 버튼', scroll=2); shot('50_side'); tap('찍고 묻기'); check('측면 버튼 설정', has('찍고 묻기')); home(); clear()
    sh('input', 'keyevent', '219'); time.sleep(3); check('측면 버튼으로 찍고 묻기', has('글라스로 사진을 찍으세요')); arrive('v'); got = wait('sent', 40); check('측면 버튼 뒤 전송까지', got.count('sent') == 1, got); wait_read(40)
    home(); clear(); sh('cmd', 'statusbar', 'add-tile', PKG + '/.QuickTile'); time.sleep(2); sh('cmd', 'statusbar', 'expand-settings'); time.sleep(2); shot('51_tile'); sh('cmd', 'statusbar', 'click-tile', PKG + '/.QuickTile'); check('빠른 설정', 'voice' in wait('voice', 10), fake()); sh('cmd', 'statusbar', 'collapse')
step('빠른 실행', quick)
def report_copy():
    app(); tap('설정', True); tap('질문 바꾸기', scroll=5); tap('닫기', True); tap('얼굴 가리기'); shot('60_place'); check('누른 뒤에도 보던 자리 유지', has('질문 바꾸기')); tap('얼굴 가리기'); tap('자동 촬영', scroll=0); shot('60_camera'); tap('진단 결과 복사', scroll=6); shot('61_report'); sh('input', 'keyevent', '4')
step('진단', report_copy)
def full_auto():
    sh('pm', 'clear', PKG); service(False); app(); tap('나중에'); tap('ChatGPT', True); sh('pm', 'grant', PKG, 'android.permission.READ_MEDIA_IMAGES')
    tap('글라스 사진으로 묻기'); tap('자동으로', True); check('전송 권한 안내', has('하나 더 켜야 합니다')); shot('80_need_service'); tap('닫기', True)
    service(True); clear(); app(); tap('글라스 사진으로 묻기'); check('다시 묻지 않음', has('글라스로 사진을 찍으세요')); shot('81_auto_wait'); arrive('r'); got = wait('sent', 40); check('고른 뒤에는 전송까지 자동', got.count('sent') == 1, got)
step('끝까지 자동', full_auto)
def monkey():
    sh('monkey', '-p', PKG, '--pct-syskeys', '0', '-s', '7', '--throttle', '60', '1500', t=300); home(); c = crashes(); check('무작위 1500회 치명적 오류 없음', not c, c[:6])
def update():
    service(False); adb('uninstall', PKG); adb('install', 'ci/old.apk'); old = version()
    sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow'); screen(*FOLDED); app(); time.sleep(8); shot('70_update_button'); check('새 버전 버튼', has(f'새 버전 {LIVE} 설치')); check('보는 중에는 설치 안 함', version() == old, version())
    home(); time.sleep(2); sh('cmd', 'jobscheduler', 'run', '-f', PKG, '1')
    for _ in range(40):
        if version() == LIVE: break
        time.sleep(1)
    check('뒤에서 조용히 업데이트', version() == LIVE, f'{old} -> {version()}'); app(); shot('71_updated')
    adb('uninstall', PKG); adb('install', 'ci/old.apk'); sh('appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow'); app(); time.sleep(8); tap(f'새 버전 {LIVE} 설치'); time.sleep(3); shot('72_manual')
    for t in ('Update', '업데이트'):
        if has(t) and version() != LIVE: tap(t, True); break
    time.sleep(10); check('버튼으로 업데이트', version() == LIVE, version())
    c = crashes(); check('전체 치명적 오류 없음', not c, c[:6])
step('업데이트', update)
step('무작위', monkey)
open('out/crash.txt', 'w').write(adb('logcat', '-d', '-b', 'crash')); open('out/log.txt', 'w').write(adb('logcat', '-d', '-t', '3000', '-s', 'GlassAI', 'FAKE', 'AndroidRuntime'))
log('끝. 통과', sum(r.startswith('통과') for r in report), '실패', sum(r.startswith(('실패', '단계 오류')) for r in report))
