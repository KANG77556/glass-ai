package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 찍은 사진에 대해 말로 묻는 창. 앞에 떠 있는 동안에만 마이크를 쓴다. */
public class ListenActivity extends Activity {
    /** 듣는 중. 자동 질문이 다음 사진을 기다리게 한다. */
    static boolean active() {
        return current != null;
    }

    private static ListenActivity current;

    private Ui ui;
    private Store store;
    private Ai ai;
    private List<Uri> photos;
    private boolean handsFree;
    /** 답을 들은 뒤 이어서 묻는 창. */
    private boolean follow;
    private Ear ear;
    private boolean sending;
    private String state = "";
    private String words = "";
    private TextView stateView;
    private TextView wordsView;

    static boolean open(Context c, Ai ai, List<Uri> photos, boolean autoSend, boolean handsFree) {
        try {
            c.startActivity(new Intent(c, ListenActivity.class).putExtra("ai", ai.name())
                    .putParcelableArrayListExtra("photos", new ArrayList<>(photos))
                    .putExtra("autoSend", autoSend).putExtra("handsFree", handsFree)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static void openFollow(Context c, Ai ai, String record) {
        try {
            c.startActivity(new Intent(c, ListenActivity.class).putExtra("ai", ai.name()).putExtra("follow", true)
                    .putExtra("record", record)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (RuntimeException ignored) {
            // 듣는 창을 열 수 없으면 여기서 대화를 끝낸다.
        }
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        current = this;
        ui = new Ui(this);
        store = new Store(this);
        ai = Ai.of(getIntent().getStringExtra("ai"), store.ai());
        photos = getIntent().getParcelableArrayListExtra("photos");
        handsFree = getIntent().getBooleanExtra("handsFree", false);
        follow = getIntent().getBooleanExtra("follow", false);
        setFinishOnTouchOutside(follow);
        if (!follow && (photos == null || photos.isEmpty())) {
            finish();
            return;
        }
        draw();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin();
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) begin();
        else if (follow) finish();
        else show("마이크 권한이 없어 들을 수 없습니다", "");
    }

    @Override
    protected void onStart() {
        super.onStart();
        Updater.visible++;
    }

    /** 다른 화면으로 나가면 듣지 않는다. */
    @Override
    protected void onStop() {
        Updater.visible--;
        super.onStop();
        if (ear != null && !sending) {
            Speaker.stop();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        if (ear != null) ear.stop();
        if (current == this) current = null;
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        draw();
    }

    private void begin() {
        if (ear != null) ear.stop();
        ear = new Ear(this, new Ear.Heard() {
            @Override
            public void now(String state, String text) {
                show(state, text);
            }

            @Override
            public void done(String text, String problem) {
                if (problem == null) heard(text);
                else missed(problem);
            }
        });
        ear.start(Speaker.allowed(this) ? title() : null);
    }

    private String title() {
        return follow ? "더 물어볼까요?" : "무엇이 궁금하세요?";
    }

    private void heard(String text) {
        if (follow && text.matches("(아니|아니오|아니요|아니야|괜찮아|괜찮아요|됐어|됐어요|없어|없어요|끝)[.!]?")) {
            finish();
            return;
        }
        if (text.matches("(취소|그만|취소해|취소해 ?줘|그만해)[.!]?")) {
            Speaker.say(this, "취소했습니다.");
            finish();
            return;
        }
        send(text);
    }

    private void missed(String problem) {
        if (follow) {
            finish();
            return;
        }
        show(problem, "");
        if (!handsFree) return;
        Speaker.say(this, "기본 질문으로 물어볼게요.");
        send(store.questionText(0));
    }

    private void send(String question) {
        if (sending) return;
        sending = true;
        if (ear != null) ear.stop();
        show(ai.appName() + "로 보내는 중", question);
        if (follow) {
            Follow.ask(getApplicationContext(), ai, getIntent().getStringExtra("record"), question);
            finish();
            return;
        }
        boolean auto = getIntent().getBooleanExtra("autoSend", false) && DotCallService.isOn();
        Asker.send(this, ai, photos, question, auto, (problem, hidden) -> {
            if (problem != null) {
                Speaker.say(this, problem + ".");
                toast(problem + ".");
            } else if (hidden > 0) {
                toast("얼굴 " + hidden + "개를 가렸습니다.");
            }
            finish();
        });
    }

    private void show(String state, String words) {
        this.state = state;
        this.words = words;
        if (stateView == null) return;
        stateView.setText(state);
        wordsView.setText(!words.isEmpty() ? words : follow ? "예: 더 쉽게 설명해줘" : "예: 이 식물 이름이 뭐야");
        wordsView.setTextColor(words.isEmpty() ? Ui.GRAY : Ui.INK);
    }

    private void draw() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.WHITE);
        column.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(16));
        column.addView(ui.text(title(), 24, Ui.INK, true));
        stateView = ui.text("", 15, Ui.BLUE, true);
        column.addView(stateView, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(8)));
        wordsView = ui.text("", 20, Ui.INK, false);
        wordsView.setMinHeight(ui.dp(72));
        column.addView(wordsView, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));
        LinearLayout row = new LinearLayout(this);
        row.addView(ui.button("다시 말하기", 16, Ui.INK, Color.WHITE, ui.dp(16), () -> {
            if (!sending) begin();
        }), new LinearLayout.LayoutParams(0, ui.dp(56), 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, ui.dp(56), 1);
        right.leftMargin = ui.dp(8);
        row.addView(ui.button(follow ? "끝내기" : "취소", 16, Ui.SOFT, Ui.INK, ui.dp(16), this::finish), right);
        column.addView(row, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));
        if (!follow) column.addView(ui.button("'" + store.questionName(0) + "'로 묻기", 16, Color.WHITE, Ui.BLUE, ui.dp(16),
                () -> send(store.questionText(0))), Ui.size(Ui.MATCH, ui.dp(48), ui.dp(4)));
        setContentView(column);
        int width = getResources().getDisplayMetrics().widthPixels;
        getWindow().setLayout(Math.min(width - ui.dp(32), ui.dp(480)), Ui.WRAP);
        show(state, words);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
