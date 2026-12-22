package kr.glassai.app;

import android.content.Context;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.util.Log;

import java.util.Locale;

/** 답변을 소리로 읽는다. 글라스가 연결되어 있으면 글라스로 들린다. */
final class Speaker {
    /** 읽어 주기 설정. 기본은 글라스 같은 블루투스 소리가 연결됐을 때만 읽는다. */
    static final int GLASSES = 0;
    static final int PHONE_TOO = 1;
    static final int OFF = 2;

    private static TextToSpeech tts;
    private static boolean ready;
    private static String waiting;

    private Speaker() {
    }

    static boolean allowed(Context c) {
        long mode = new Store(c).number("read", GLASSES);
        if (mode == OFF) return false;
        return mode == PHONE_TOO
                || MainActivity.soundName((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)) != null;
    }

    static void say(Context c, String text) {
        if (!allowed(c)) return;
        if (tts != null && ready) {
            speak(text);
            return;
        }
        waiting = text;
        if (tts != null) return;
        tts = new TextToSpeech(c.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS || tts == null) {
                Log.w("GlassAI", "tts " + status);
                tts = null;
                return;
            }
            tts.setLanguage(Locale.KOREAN);
            ready = true;
            if (waiting != null) speak(waiting);
        });
    }

    private static void speak(String text) {
        waiting = null;
        int max = TextToSpeech.getMaxSpeechInputLength() - 1;
        tts.speak(text.length() > max ? text.substring(0, max) : text, TextToSpeech.QUEUE_FLUSH, null, "answer");
    }

    static void stop() {
        waiting = null;
        if (tts != null && ready) tts.stop();
    }

    static boolean speaking() {
        return waiting != null || tts != null && ready && tts.isSpeaking();
    }
}
