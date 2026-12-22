package ci;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import java.io.InputStream;

/** 받은 요청을 FAKE 로그로 남긴다. */
public class Fake extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }

    private void show(Intent i) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        setContentView(v);
        if (i.getComponent().getClassName().contains("Assistant")) { Log.i("FAKE", "voice"); return; }
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            int size = 0;
            try (InputStream in = getContentResolver().openInputStream((Uri) i.getParcelableExtra(Intent.EXTRA_STREAM))) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) size += n;
            } catch (Exception e) { Log.i("FAKE", "photo error " + e); }
            Log.i("FAKE", "photo " + size + " text " + i.getStringExtra(Intent.EXTRA_TEXT));
            Button send = add(v, "전송", "sent");
            send.setEnabled(false);
            send.postDelayed(() -> send.setEnabled(true), 3000);
            return;
        }
        Button tab = add(v, "닷", "tab");
        tab.setSelected(Intent.ACTION_VIEW.equals(i.getAction()));
        add(v, "통화", "call");
    }

    private Button add(LinearLayout v, String name, String log) {
        Button b = new Button(this);
        b.setText(name);
        b.setContentDescription(name);
        b.setOnClickListener(x -> Log.i("FAKE", log));
        v.addView(b);
        return b;
    }
}
