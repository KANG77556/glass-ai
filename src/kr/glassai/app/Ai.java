package kr.glassai.app;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** 폰에 설치된 공식 AI 앱. API 키를 쓰지 않고 각 앱의 로그인과 구독을 그대로 쓴다. */
enum Ai {
    DOT("닷", "com.openai.chatgpt", 0xFF5B2BD9),
    GPT("ChatGPT", "com.openai.chatgpt", 0xFF0A7F5A),
    CLAUDE("Claude", "com.anthropic.claude", 0xFFC2410C),
    GEMINI("Gemini", "com.google.android.apps.bard", 0xFF0057D9);

    final String title;
    final String pkg;
    final int color;

    Ai(String title, String pkg, int color) {
        this.title = title;
        this.pkg = pkg;
        this.color = color;
    }

    static Ai of(String name, Ai def) {
        for (Ai a : values()) if (a.name().equals(name)) return a;
        return def;
    }

    String appName() {
        return this == DOT ? "ChatGPT" : title;
    }

    boolean installed(Context c) {
        return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
    }

    /** 음성 대화를 시작한다. 전용 화면이 없으면 앱을 열고 음성 버튼을 대신 누른다. */
    boolean talk(Context c) {
        if (this == GPT) {
            Intent voice = new Intent().setComponent(
                    new ComponentName(pkg, "com.openai.voice.assistant.AssistantActivity"));
            if (start(c, voice)) return true;
        }
        if (!open(c)) return false;
        DotCallService.press(Store.TALK, this);
        return true;
    }

    /** 말하기를 시작할 화면만 연다. */
    boolean open(Context c) {
        if (this == DOT && start(c, new Intent(Intent.ACTION_VIEW, Uri.parse("https://chatgpt.com/dots"))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg))) {
            return true;
        }
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
        return launch != null && start(c, launch);
    }

    /** 사진과 질문을 앱에 넘긴다. 앱이 직접 받지 못하면 공유 목록을 보여 준다. */
    boolean ask(Context c, Uri photo, String question, boolean autoSend) {
        String type = c.getContentResolver().getType(photo);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType(type != null ? type : "image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, photo)
                .putExtra(Intent.EXTRA_TEXT, question)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("photo", photo));
        if (start(c, new Intent(send).setPackage(pkg))) {
            if (autoSend) DotCallService.press(Store.SEND, this);
            return true;
        }
        return start(c, Intent.createChooser(send, "사진을 보낼 앱"));
    }

    void openStore(Context c) {
        if (!start(c, new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)))) {
            start(c, new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)));
        }
    }

    private static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) { // 앱 없음 또는 외부 실행을 막아 둔 화면
            return false;
        }
    }
}
