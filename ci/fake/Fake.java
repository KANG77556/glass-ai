package ci;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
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
    private final Handler h = new Handler();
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
        send.setOnClickListener(x -> {
            Log.i("FAKE", "sent");
            box.setText("");
            send.setEnabled(false);
            label(text);
            TextView a = label("생각 중");
            Button stop = add("중지", "stop");
            label("ChatGPT는 실수를 할 수 있습니다. 중요한 정보는 확인하세요.");
            // 중간에 3초 넘게 멈췄다가 이어 쓴다. 이때 다 쓴 것으로 착각하면 안 된다.
            h.postDelayed(() -> a.setText(ANSWER.substring(0, 14)), 4000);
            h.postDelayed(() -> a.setText(ANSWER.substring(0, 28)), 8000);
            h.postDelayed(() -> { a.setText(ANSWER); v.removeView(stop); }, 9000);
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
