package kr.glassai.app;

import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.List;

/**
 * 폰의 음성 인식으로 말을 글자로 바꾼다. 글라스가 연결되어 있으면 글라스 마이크를 먼저 쓴다.
 * 어떤 경로로 끝나도 마이크와 통화 소리 길을 돌려놓고 결과를 한 번만 알린다.
 */
final class Ear implements RecognitionListener {
    interface Heard {
        /** 지금 상태와 여기까지 들은 말. */
        void now(String state, String text);

        /** 알아들었으면 problem이 null이다. */
        void done(String text, String problem);
    }

    private final Context c;
    private final AudioManager audio;
    private final Heard heard;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable listen = this::listen;
    private final Runnable late = () -> end(null, "말이 들리지 않음");
    private SpeechRecognizer recognizer;
    private AudioDeviceInfo glasses;
    private boolean routed;
    private boolean over;
    private boolean retried;
    private String text = "";
    /** 어느 마이크로 들었는지. 점검 결과에 남긴다. */
    String mic = "폰 마이크";

    Ear(Context c, Heard heard) {
        this.c = c;
        this.heard = heard;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    /** prompt가 있으면 먼저 소리로 묻고 나서 듣는다. */
    void start(String prompt) {
        if (!SpeechRecognizer.isRecognitionAvailable(c)) {
            handler.post(() -> end(null, "폰에 음성 인식 기능이 없음"));
            return;
        }
        heard.now("준비하는 중", "");
        connect();
        waitForMic(prompt, 0);
    }

    void stop() {
        over = true;
        release();
    }

    // ---------- 글라스 마이크 ----------

    /** 통화할 때처럼 글라스 마이크 길을 연다. 안 되면 폰 마이크를 쓴다. */
    private void connect() {
        if (new Store(c).flag("phoneMic")) return;
        try {
            List<?> all = (List<?>) AudioManager.class.getMethod("getAvailableCommunicationDevices").invoke(audio);
            String sound = MainActivity.soundName(audio);
            for (Object o : all) {
                AudioDeviceInfo d = (AudioDeviceInfo) o;
                // 26은 BLE 헤드셋. 시계 같은 다른 기기보다 소리가 연결된 기기를 먼저 고른다.
                if (d.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO && d.getType() != 26) continue;
                if (glasses == null || String.valueOf(d.getProductName()).equals(sound)) glasses = d;
            }
            if (glasses == null) return;
            routed = true;
            audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
            if (!(Boolean) AudioManager.class.getMethod("setCommunicationDevice", AudioDeviceInfo.class)
                    .invoke(audio, glasses)) disconnect();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("GlassAI", "mic", e);
            disconnect();
        }
    }

    private void waitForMic(String prompt, int tries) {
        if (over) return;
        if (glasses != null && !connected()) {
            if (tries < 15) {
                handler.postDelayed(() -> waitForMic(prompt, tries + 1), 200);
                return;
            }
            disconnect();
        }
        if (glasses != null) mic = glasses.getProductName() + " 마이크";
        if (prompt == null) {
            handler.postDelayed(listen, glasses == null ? 0 : 400);
            return;
        }
        // 읽기가 끝났다는 신호를 주지 않는 폰에서도 멈추지 않게 한다.
        handler.postDelayed(listen, 6_000);
        handler.postDelayed(() -> {
            if (!over) Speaker.play(c, prompt, glasses != null, listen);
        }, glasses == null ? 0 : 400);
    }

    private boolean connected() {
        try {
            AudioDeviceInfo now = (AudioDeviceInfo) AudioManager.class.getMethod("getCommunicationDevice").invoke(audio);
            return now != null && now.getId() == glasses.getId();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private void disconnect() {
        glasses = null;
        if (!routed) return;
        routed = false;
        try {
            AudioManager.class.getMethod("clearCommunicationDevice").invoke(audio);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("GlassAI", "mic", e);
        }
        audio.setMode(AudioManager.MODE_NORMAL);
    }

    // ---------- 음성 인식 ----------

    private void listen() {
        handler.removeCallbacks(listen);
        if (over || recognizer != null) return;
        handler.removeCallbacks(late);
        handler.postDelayed(late, 20_000);
        recognizer = SpeechRecognizer.createSpeechRecognizer(c);
        recognizer.setRecognitionListener(this);
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }

    private void end(String result, String problem) {
        if (over) return;
        over = true;
        release();
        heard.done(result, problem);
    }

    private void release() {
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            try {
                recognizer.destroy();
            } catch (RuntimeException ignored) {
                // 이미 끊긴 음성 인식
            }
            recognizer = null;
        }
        disconnect();
    }

    private static String best(Bundle results) {
        List<String> all = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return all == null || all.isEmpty() || all.get(0) == null ? "" : all.get(0).trim();
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        if (!over) heard.now("지금 말씀하세요", text);
    }

    @Override
    public void onPartialResults(Bundle partial) {
        String s = best(partial);
        if (over || s.isEmpty()) return;
        text = s;
        heard.now("듣고 있습니다", text);
    }

    @Override
    public void onResults(Bundle results) {
        String s = best(results);
        if (s.isEmpty()) s = text;
        if (s.isEmpty()) end(null, "말을 알아듣지 못함");
        else end(s, null);
    }

    @Override
    public void onError(int error) {
        if (over) return;
        if (!text.isEmpty()) { // 끝맺음만 실패했으면 들은 데까지 쓴다.
            end(text, null);
            return;
        }
        boolean busy = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT;
        if (busy && !retried) {
            retried = true;
            recognizer.destroy();
            recognizer = null;
            handler.postDelayed(listen, 600);
            return;
        }
        end(null, reason(error));
    }

    private static String reason(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH: return "말을 알아듣지 못함";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "말이 들리지 않음";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "인터넷 연결이 필요함";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "마이크 권한이 필요함";
            case SpeechRecognizer.ERROR_AUDIO: return "마이크를 열지 못함";
            case 12:
            case 13: return "한국어 음성 인식을 내려받아야 함";
            default: return "음성 인식 오류 " + error;
        }
    }

    @Override
    public void onBeginningOfSpeech() {
    }

    @Override
    public void onRmsChanged(float level) {
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onEvent(int type, Bundle params) {
    }
}
