package kr.glassai.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;

/** 안 되는 부분을 알려 줄 때 붙여넣는 진단 결과. 질문, 답, 사진은 넣지 않는다. */
final class Report {
    private Report() {
    }

    /** AI 앱 화면의 버튼 이름이 들어 있으면 true. */
    static boolean copy(Context c) {
        ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("진단 결과", text(c)));
        return !DotCallService.lastLabels.isEmpty();
    }

    private static String text(Context c) {
        Store store = new Store(c);
        Glasses g = Glasses.find(c);
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        String sound = MainActivity.soundName(audio);
        StringBuilder s = new StringBuilder("Glass AI Next " + version(c) + "\n");
        s.append(Build.MODEL).append(" / Android ").append(Build.VERSION.RELEASE).append('\n');
        s.append("소리: ").append(sound == null ? "연결 안 됨" : sound).append('\n');
        s.append("글라스 장치: ").append(g == null ? "없음" : g.hasCamera ? "있음, 카메라 지원" : "있음, 카메라 미지원").append('\n');
        s.append("카메라 권한: 폰 ").append(yes(c.checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED)).append(", 글라스 ").append(yes(g != null && g.allowed())).append('\n');
        s.append("직접 촬영: ").append(store.note("camera").isEmpty() ? "시험 안 함" : store.note("camera")).append('\n');
        s.append("사진 권한: ").append(yes(c.checkSelfPermission(MainActivity.photoPermission())
                == PackageManager.PERMISSION_GRANTED)).append(", 글라스 사진: ")
                .append(MainActivity.newestPhoto(c) != null ? "찾음" : "없음").append('\n');
        for (Ai a : Ai.values()) {
            s.append(a.title).append(": ").append(a.installed(c) ? "설치됨" : "없음").append('\n');
            String route = store.note("shareRoute_" + a.name());
            if (!route.isEmpty()) s.append("  공유 경로: ").append(route).append('\n');
            String stage = store.note("shareStage_" + a.name());
            if (!stage.isEmpty()) s.append("  사진 연결: ").append(stage).append('\n');
            String gate = store.note("sendGate_" + a.name());
            if (!gate.isEmpty()) s.append("  전송 조건: ").append(gate).append('\n');
        }
        s.append("읽어 주기: ").append(SettingsActivity.READ[(int) store.number("read", Speaker.GLASSES)]).append(", 결과: ")
                .append(store.note("readResult").isEmpty() ? "없음" : store.note("readResult"))
                .append(", 얼굴 가리기: ").append(yes(!store.flag("showFaces"))).append('\n');
        s.append("자동 업데이트: ").append(yes(Updater.enabled(c))).append(", 설치 허용: ")
                .append(yes(Updater.allowed(c))).append('\n');
        s.append("자동 누르기: ").append(yes(DotCallService.isOn()))
                .append(", 자동 전송: ").append(yes(store.flag("autoSend"))).append('\n');
        for (Object[] t : SettingsActivity.TEACH) {
            String learned = store.learned((Integer) t[0], (Ai) t[1]);
            if (!learned.isEmpty()) s.append("배움 ").append(t[2]).append(": ").append(learned).append('\n');
        }
        s.append("질문 방식: ").append(store.question() == Store.VOICE ? "말로" : "정해 둔 질문").append(", 이어서 묻기: ")
                .append(SettingsActivity.FOLLOW[(int) store.number("follow", Follow.WITH_VOICE)]).append(", 기록: ")
                .append(yes(History.on(c))).append('\n');
        s.append(CheckActivity.results(store, version(c)));
        if (!DotCallService.lastLabels.isEmpty()) s.append("화면의 버튼 이름: ").append(DotCallService.lastLabels).append('\n');
        return s.toString();
    }

    private static String yes(boolean b) {
        return b ? "켜짐" : "꺼짐";
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
