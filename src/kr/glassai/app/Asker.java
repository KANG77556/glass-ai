package kr.glassai.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 사진을 보내는 한 가지 길. 질문 듣기 → 얼굴 가리기 → 앱에 넘기기 → 전송 → 답 읽기와 기록. */
final class Asker {
    interface Done {
        /** 보냈으면 problem이 null이고, hidden은 가린 얼굴 수. */
        void done(String problem, int hidden);
    }

    static final String FOR_EARS = " 소리로 들을 거라 표나 기호 없이 간단히 답해줘.";

    private Asker() {
    }

    /** 고른 질문으로 묻는다. '말로'를 골랐으면 듣는 창에서 이어진다. */
    static void start(Context c, Ai ai, List<Uri> photos, boolean autoSend, boolean handsFree, Done done) {
        Store store = new Store(c);
        if (store.question() == Store.VOICE) {
            if (!ListenActivity.open(c, ai, photos, autoSend, handsFree)) done.done("듣는 창을 열지 못했습니다", 0);
            return;
        }
        send(c, ai, photos, store.questionText(store.question()), autoSend, done);
    }

    static void send(Context c, Ai ai, List<Uri> photos, String question, boolean autoSend, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        boolean showFaces = new Store(c).flag("showFaces");
        new Thread(() -> {
            ArrayList<Uri> safe = new ArrayList<>();
            int hidden = 0;
            try {
                for (Uri p : photos) {
                    Faces.Hidden h = showFaces ? new Faces.Hidden(p, 0) : Faces.hide(c, p);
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
            String record = History.on(c) ? History.add(c, ai, question, safe.size()) : null;
            main.post(() -> share(c, ai, safe, question, autoSend, count, record, done));
            if (record != null) History.addPhotos(c, record, safe);
        }, "ask").start();
    }

    private static void share(Context c, Ai ai, ArrayList<Uri> photos, String question, boolean autoSend, int hidden,
                              String record, Done done) {
        Context app = c.getApplicationContext();
        boolean read = DotCallService.isOn() && Speaker.allowed(c);
        String full = read ? question + FOR_EARS : question;
        int way = ai.ask(c, photos, full);
        if (way == Ai.DIRECT) {
            boolean follow = read && autoSend && Follow.on(new Store(c));
            DotCallService.afterShareVisual(ai, full, autoSend, read, record == null && !follow ? null : (text, problem) -> {
                if (text == null) return;
                if (record != null) History.answer(app, record, text);
                if (follow && problem == null) Follow.listen(app, ai, record);
            }, photos.size(), photos.size()==1 ? VisualPhotoProof.create(c,photos.get(0)) : null);
        } else if (way == Ai.FAILED && record != null) {
            History.delete(app, record);
        }
        done.done(way == Ai.FAILED ? "사진을 보내지 못했습니다" : null, hidden);
    }
}
