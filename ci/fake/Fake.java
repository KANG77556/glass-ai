package ci;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 받은 요청을 FAKE 로그로 남기고, AI처럼 답을 조금씩 써 내려간다. */
public class Fake extends Activity {
    static final String ANSWER = "이것은 시험용 답변입니다. 사진을 잘 받았습니다. 세 번째 문장입니다.";
    static final String MORE = "이어진 질문에 답합니다. 두 번째 문장입니다.";
    private final Handler h = new Handler();

    /** 말한 셈 치고 fake_speech에 적어 둔 글자를 돌려주는 음성 인식. '|'로 나누면 들을 때마다 다음 것을 돌려준다. 비어 있으면 못 들은 것으로 한다. */
    public static class Ears extends RecognitionService {
        private static String script = "";
        private static int turn;
        private final Handler h = new Handler();

        @Override protected void onStartListening(Intent i, Callback to) {
            String all = String.valueOf(Settings.Global.getString(getContentResolver(), "fake_speech"));
            if (!all.equals(script)) { script = all; turn = 0; }
            String[] parts = all.split("\\|");
            String said = parts[Math.min(turn++, parts.length - 1)];
            Log.i("FAKE", "listen " + i.getStringExtra("android.speech.extra.LANGUAGE"));
            run(() -> to.readyForSpeech(new Bundle()), 200);
            if (said.equals("null") || said.equals("none")) { run(() -> to.error(SpeechRecognizer.ERROR_NO_MATCH), 3000); return; }
            run(() -> to.partialResults(words(said.substring(0, 1))), 1500);
            run(() -> to.results(words(said)), 9000);
        }

        private static Bundle words(String s) {
            Bundle b = new Bundle();
            b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(s)));
            return b;
        }

        private interface Step { void go() throws Exception; }
        private void run(Step s, long after) { h.postDelayed(() -> { try { s.go(); } catch (Exception e) { Log.i("FAKE", "ears " + e); } }, after); }
        @Override protected void onCancel(Callback to) { h.removeCallbacksAndMessages(null); }
        @Override protected void onStopListening(Callback to) { }
    }

    private LinearLayout v;

    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }

    private void show(Intent i) {
        h.removeCallbacksAndMessages(null);
        v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        setContentView(v);
        if (i.getComponent().getClassName().contains("Assistant")) { Log.i("FAKE", "voice"); return; }
        if (Intent.ACTION_SEND.equals(i.getAction()) || Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) { shared(i); return; }
        Button tab = add("닷", "tab");
        tab.setSelected(Intent.ACTION_VIEW.equals(i.getAction()));
        add("통화", "call");
    }

    private void shared(Intent i) {
        List<Uri> all = Intent.ACTION_SEND.equals(i.getAction()) ? Collections.singletonList((Uri) i.getParcelableExtra(Intent.EXTRA_STREAM))
                : i.<Uri>getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        int size = 0, n = 0;
        for (Uri u : all) {
            try (InputStream in = getContentResolver().openInputStream(u);
                 FileOutputStream out = new FileOutputStream(new File(getExternalFilesDir(null), "got" + n++ + ".img"))) {
                byte[] b = new byte[65536];
                for (int k; (k = in.read(b)) > 0; size += k) out.write(b, 0, k);
            } catch (Exception e) { Log.i("FAKE", "photo error " + e); }
        }
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        Log.i("FAKE", "photo " + size + " count " + all.size() + " from " + all.get(0).getAuthority() + " text " + text);
        label("새 채팅");
        EditText box = new EditText(this);
        box.setText(text);
        v.addView(box);
        Button send = add("전송", "sent");
        send.setEnabled(false);
        h.postDelayed(() -> send.setEnabled(true), 3000);
        int[] times = {0};
        // 실제 앱처럼 글자를 넣어야 전송할 수 있다.
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { if (times[0] > 0) send.setEnabled(s.length() > 0); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        send.setOnClickListener(x -> {
            String asked = box.getText().toString();
            boolean first = times[0]++ == 0;
            Log.i("FAKE", first ? "sent" : "more " + asked);
            box.setText("");
            send.setEnabled(false);
            label(asked);
            TextView a = label("생각 중");
            Button stop = add("중지", "stop");
            label("ChatGPT는 실수를 할 수 있습니다. 중요한 정보는 확인하세요.");
            String full = first ? ANSWER : MORE;
            // 중간에 3초 넘게 멈췄다가 이어 쓴다. 이때 다 쓴 것으로 착각하면 안 된다.
            h.postDelayed(() -> a.setText(full.substring(0, 14)), 4000);
            h.postDelayed(() -> a.setText(full.substring(0, 20)), 8000);
            h.postDelayed(() -> {
                String other = Settings.Global.getString(getContentResolver(), "fake_answer");
                a.setText(other == null || other.equals("none") ? full : other);
                v.removeView(stop);
            }, 9000);
        });
    }

    private TextView label(String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(18); v.addView(t); return t; }

    private Button add(String name, String log) {
        Button b = new Button(this);
        b.setText(name);
        b.setContentDescription(name);
        b.setOnClickListener(x -> Log.i("FAKE", log));
        v.addView(b);
        return b;
    }
}
