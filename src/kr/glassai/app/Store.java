package kr.glassai.app;

import android.content.Context;
import android.content.SharedPreferences;

/** 폰 안에만 저장하는 설정. */
final class Store {
    static final int TALK = 0;
    static final int SEND = 1;

    private static final String[][] QUESTIONS = {
            {"이게 뭐야?", "이 사진에 보이는 것이 무엇인지 한국어로 짧게 설명해줘."},
            {"번역", "이 사진 속 글자를 한국어로 번역해줘."},
            {"글자 읽기", "이 사진 속 글자를 그대로 읽어줘."},
            {"요약", "이 사진 속 내용을 한국어로 핵심만 요약해줘."},
    };
    static final int QUESTION_COUNT = QUESTIONS.length;
    /** 정해 둔 질문 대신 찍은 뒤에 말로 묻는다. */
    static final int VOICE = QUESTION_COUNT;

    private final SharedPreferences p;

    Store(Context c) {
        p = c.getSharedPreferences("app", Context.MODE_PRIVATE);
    }

    Ai ai() {
        return Ai.of(p.getString("ai", null), Ai.DOT);
    }

    void ai(Ai a) {
        p.edit().putString("ai", a.name()).apply();
    }

    int question() {
        return Math.max(0, Math.min(VOICE, p.getInt("question", 0)));
    }

    void question(int i) {
        p.edit().putInt("question", i).apply();
    }

    String questionName(int i) {
        return p.getString("qName" + i, QUESTIONS[i][0]);
    }

    String questionText(int i) {
        return p.getString("qText" + i, QUESTIONS[i][1]);
    }

    /** 빈 값이면 처음 질문으로 되돌린다. */
    void editQuestion(int i, String name, String text) {
        SharedPreferences.Editor e = p.edit();
        if (name.trim().isEmpty() || text.trim().isEmpty()) {
            e.remove("qName" + i).remove("qText" + i);
        } else {
            e.putString("qName" + i, name.trim()).putString("qText" + i, text.trim());
        }
        e.apply();
    }

    /** 사용자가 가르쳐 준 버튼 이름. 없으면 빈 글자. */
    String learned(int kind, Ai a) {
        String label = p.getString(learnKey(kind, a), "");
        return kind == SEND && !DotCallService.safeSendLabel(label) ? "" : label;
    }

    void learn(int kind, Ai a, String label) {
        p.edit().putString(learnKey(kind, a), kind == SEND && !DotCallService.safeSendLabel(label) ? "" : label).apply();
    }

    private static String learnKey(int kind, Ai a) {
        return kind == SEND ? "learnSendSafe_" + a.name() : "learnTalk_" + a.name();
    }

    boolean flag(String key) {
        return p.getBoolean(key, false);
    }

    void flag(String key, boolean on) {
        p.edit().putBoolean(key, on).apply();
    }

    long number(String key, long def) {
        return p.getLong(key, def);
    }

    void saveNumber(String key, long v) {
        p.edit().putLong(key, v).apply();
    }

    String note(String key) {
        return p.getString(key, "");
    }

    void note(String key, String v) {
        p.edit().putString(key, v).apply();
    }
}
