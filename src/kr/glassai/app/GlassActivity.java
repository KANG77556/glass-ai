package kr.glassai.app;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** 시험 기능. 글라스에서 "글라스 AI 열어 줘"라고 했을 때 폰에서 말하기를 시작한다. */
public class GlassActivity extends Activity {
    private TextToSpeech tts;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            finish();
            return;
        }
        boolean started = startOnPhone();
        KeyguardManager lock = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (started && !lock.isKeyguardLocked()) {
            finish();
            return;
        }
        String say = started ? "폰 잠금을 풀면 시작합니다." : "폰에서 Glass AI Next를 열지 못했습니다.";
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS || tts == null) return;
            tts.setLanguage(Locale.KOREAN);
            tts.speak(say, TextToSpeech.QUEUE_FLUSH, null, "say");
        });
        new Handler(Looper.getMainLooper()).postDelayed(this::finish, 5_000);
    }

    private boolean startOnPhone() {
        try {
            ActivityOptions phone = ActivityOptions.makeBasic();
            ActivityOptions.class.getMethod("setLaunchDisplayId", int.class).invoke(phone, 0);
            startActivity(MainActivity.intent(this, MainActivity.TALK), phone.toBundle());
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        tts = null;
        super.onDestroy();
    }
}
