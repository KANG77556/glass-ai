package kr.glassai.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/** 답을 다 들은 뒤, 열려 있는 대화에 말로 이어서 묻는다. 말이 없으면 조용히 끝낸다. */
final class Follow {
    /** 설정. 기본은 질문 방식이 '말로'일 때만. */
    static final int WITH_VOICE = 0;
    static final int ALWAYS = 1;
    static final int OFF = 2;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Follow() {
    }

    static boolean on(Store store) {
        long mode = store.number("follow", WITH_VOICE);
        return mode == ALWAYS || mode == WITH_VOICE && store.question() == Store.VOICE;
    }

    /** 읽던 소리가 끝나고도 그 AI 화면에 그대로 있으면 듣기 시작한다. */
    static void listen(Context app, Ai ai, String record) {
        MAIN.postDelayed(new Runnable() {
            private int tries;

            @Override
            public void run() {
                if (DotCallService.busy() || ListenActivity.active() || !DotCallService.isShowing(ai)) return;
                if (!Speaker.speaking()) ListenActivity.openFollow(app, ai, record);
                else if (tries++ < 600) MAIN.postDelayed(this, 500); // 길어도 5분까지만
            }
        }, 700);
    }

    static void ask(Context app, Ai ai, String record, String question) {
        DotCallService.followUp(ai, question, (text, problem) -> {
            if (text != null) {
                if (record != null) History.follow(app, record, question, text);
                if (problem == null) listen(app, ai, record);
            } else if (problem.startsWith("입력창") || problem.startsWith("전송")) {
                Speaker.say(app, "이어서 묻지 못했습니다. 폰을 확인하세요.");
            }
        });
    }
}
