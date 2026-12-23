package kr.glassai.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import java.util.Locale;

/** 답변을 소리로 읽는다. 글라스가 연결되어 있으면 글라스로 들린다. */
final class Speaker {
    /** 읽어 주기 설정. 기본은 글라스 같은 블루투스 소리가 연결됐을 때만 읽는다. */
    static final int GLASSES = 0;
    static final int PHONE_TOO = 1;
    static final int OFF = 2;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static TextToSpeech tts;
    private static boolean ready;
    private static String waiting;
    private static boolean call;
    private static Runnable after;
    private static int number;

    private Speaker() {
    }

    static boolean allowed(Context c) {
        long mode = new Store(c).number("read", GLASSES);
        if (mode == OFF) return false;
        return mode == PHONE_TOO
                || MainActivity.soundName((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)) != null;
    }

    static void say(Context c, String text) {
        if (allowed(c)) play(c, text, false, null);
    }

    /** 설정과 관계없이 읽는다. onCall이면 통화 소리로 내보내고, 다 읽으면 then을 부른다. */
    static void play(Context c, String text, boolean onCall, Runnable then) {
        call = onCall;
        after = then;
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
                waiting = null;
                finished(number);
                return;
            }
            tts.setLanguage(Locale.KOREAN);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                }

                @Override
                public void onDone(String id) {
                    MAIN.post(() -> finished(Integer.parseInt(id)));
                }

                @Override
                public void onError(String id) {
                    MAIN.post(() -> finished(Integer.parseInt(id)));
                }
            });
            ready = true;
            if (waiting != null) speak(waiting);
        });
    }

    private static void speak(String text) {
        waiting = null;
        tts.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(call ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        int max = TextToSpeech.getMaxSpeechInputLength() - 1;
        tts.speak(text.length() > max ? text.substring(0, max) : text, TextToSpeech.QUEUE_FLUSH, null,
                String.valueOf(++number));
    }

    /** 마지막에 읽기 시작한 말이 끝났을 때만 다음 일을 한다. */
    private static void finished(int id) {
        Runnable next = after;
        if (id != number || next == null) return;
        after = null;
        next.run();
    }

    static void stop() {
        waiting = null;
        after = null;
        if (tts != null && ready) tts.stop();
    }

    static boolean speaking() {
        return waiting != null || tts != null && ready && tts.isSpeaking();
    }
}
