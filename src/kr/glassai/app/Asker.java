package kr.glassai.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 사진을 보내는 한 가지 길. 얼굴 가리기 → 앱에 넘기기 → 전송 → 답 읽기. */
final class Asker {
    interface Done {
        /** 보냈으면 problem이 null이고, hidden은 가린 얼굴 수. */
        void done(String problem, int hidden);
    }

    private Asker() {
    }

    static void send(Context c, Ai ai, List<Uri> photos, boolean autoSend, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        if (new Store(c).flag("showFaces")) {
            share(c, ai, new ArrayList<>(photos), autoSend, 0, done);
            return;
        }
        new Thread(() -> {
            ArrayList<Uri> safe = new ArrayList<>();
            int hidden = 0;
            try {
                for (Uri p : photos) {
                    Faces.Hidden h = Faces.hide(c, p);
                    safe.add(h.photo);
                    hidden += h.count;
                }
            } catch (IOException e) {
                Log.w("GlassAI", "faces", e);
                // 얼굴이 있는지 모르는 사진은 보내지 않는다.
                main.post(() -> done.done("얼굴을 확인하지 못해 보내지 않았습니다", 0));
                return;
            }
            int count = hidden;
            main.post(() -> share(c, ai, safe, autoSend, count, done));
        }, "faces").start();
    }

    private static void share(Context c, Ai ai, ArrayList<Uri> photos, boolean autoSend, int hidden, Done done) {
        Store store = new Store(c);
        boolean read = DotCallService.isOn() && Speaker.allowed(c);
        String question = store.questionText(store.question());
        if (read) question += " 소리로 들을 거라 표나 기호 없이 간단히 답해줘.";
        int way = ai.ask(c, photos, question);
        if (way == Ai.DIRECT) DotCallService.afterShare(ai, question, autoSend, read);
        done.done(way == Ai.FAILED ? "사진을 보내지 못했습니다" : null, hidden);
    }
}
