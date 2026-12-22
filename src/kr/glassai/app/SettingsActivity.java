package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** 자동 누르기, 빠른 실행, 질문, 문제 해결. */
public class SettingsActivity extends Activity {
    private static final int REQ_CAMERA = 1;
    /** 가르칠 버튼: {종류, AI} */
    private static final Object[][] TEACH = {
            {Store.TALK, Ai.DOT, "닷 통화"},
            {Store.SEND, Ai.GPT, "ChatGPT 사진 전송"},
            {Store.TALK, Ai.CLAUDE, "Claude 음성"},
            {Store.SEND, Ai.CLAUDE, "Claude 사진 전송"},
            {Store.TALK, Ai.GEMINI, "Gemini 음성"},
            {Store.SEND, Ai.GEMINI, "Gemini 사진 전송"},
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui ui;
    private Store store;
    private LinearLayout column;
    private static final String[] READ = {"글라스만", "폰도", "꺼짐"};
    private int teaching = -1;
    private Glasses.Shot shot;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        store = new Store(this);
        if (state != null) teaching = state.getInt("teaching", -1);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("teaching", teaching);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Updater.visible++;
    }

    @Override
    protected void onStop() {
        Updater.visible--;
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Updater.refresh = this::draw;
        draw();
        if (teaching >= 0) {
            int target = teaching;
            teaching = -1;
            chooseLabel(target, DotCallService.finishTeaching());
        }
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        draw();
    }

    @Override
    protected void onDestroy() {
        if (shot != null) shot.cancel();
        super.onDestroy();
    }

    // ---------- 화면 ----------

    private void draw() {
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(32));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.text("설정", 28, Ui.INK, true), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        top.addView(ui.button("닫기", 15, Ui.SOFT, Ui.INK, ui.dp(22), this::finish),
                new LinearLayout.LayoutParams(ui.dp(68), ui.dp(48)));
        column.addView(top, Ui.size(Ui.MATCH, Ui.WRAP, 0));

        head("자동 누르기");
        row("자동 누르기 권한", "통화, 음성, 전송 버튼을 대신 누릅니다", DotCallService.isOn() ? "켜짐" : "꺼짐",
                () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        row("사진 자동 전송", "사진과 질문을 넘긴 뒤 전송까지 누릅니다", store.flag("autoSend") ? "켜짐" : "꺼짐",
                this::toggleAutoSend);
        row("버튼 가르치기", "버튼을 못 찾을 때 이름을 골라 알려 줍니다", "", this::teach);

        head("빠르게 열기");
        row("측면 버튼으로 말하기", "디지털 어시스턴트 앱으로 글라스 AI를 고르세요", isAssistant() ? "켜짐" : "꺼짐",
                this::sideButton);
        row("빠른 설정에 추가", "화면을 내려 한 번에 말하기", "", this::addTile);

        head("사진");
        row("답변 읽어 주기", "사진 질문의 답을 소리로 들려줍니다", !DotCallService.isOn() ? "권한 필요"
                : READ[(int) store.number("read", Speaker.GLASSES)], this::chooseRead);
        row("얼굴 가리기", "보내기 전에 폰 안에서 가립니다. 옆모습은 놓칠 수 있습니다",
                store.flag("showFaces") ? "꺼짐" : "켜짐", () -> {
                    store.flag("showFaces", !store.flag("showFaces"));
                    draw();
                });
        row("자동 질문 시간", "'찍으면 자동 질문'이 저절로 꺼지는 시간", AutoAsk.minutes(this) + "분", this::chooseMinutes);
        row("질문 바꾸기", "수업이나 업무에 맞는 질문으로 고칩니다", "", this::pickQuestion);
        row("글라스 카메라 시험", "앱에서 바로 찍을 수 있는지 확인합니다", store.note("camera").isEmpty() ? "" :
                "촬영 성공".equals(store.note("camera")) ? "성공" : "안 됨", this::testCamera);

        head("업데이트");
        boolean auto = Updater.enabled(this);
        row("자동 업데이트", "앱을 쓰지 않을 때 새 버전을 설치합니다",
                !auto ? "꺼짐" : Updater.allowed(this) ? "켜짐" : "허용 필요", this::toggleUpdate);
        String ready = Updater.ready(this);
        row(ready == null ? "지금 확인" : "새 버전 " + ready + " 설치",
                !Updater.message.isEmpty() ? Updater.message
                        : ready != null && !store.note("updateNotes").isEmpty() ? store.note("updateNotes")
                        : "지금 버전 " + version(), "", this::updateNow);

        head("문제 해결");
        row("앱 정보", "권한이 회색이면 ⋮에서 제한된 설정 허용", "", () -> open(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
        row("진단 결과 복사", "안 되는 부분을 알려 줄 때 붙여넣으세요", "", this::copyReport);
        column.addView(ui.text("글라스 AI " + version(), 14, Ui.GRAY, false), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(24)));
        ui.show(column);
    }

    private void head(String title) {
        column.addView(ui.text(title, 15, Ui.BLUE, true), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(28)));
    }

    private void row(String title, String about, String value, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setMinimumHeight(ui.dp(64));
        row.setBackground(ui.shape(Ui.SOFT, ui.dp(16)));
        row.setOnClickListener(v -> click.run());
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(ui.text(title, 17, Ui.INK, true));
        words.addView(ui.text(about, 14, Ui.GRAY, false));
        row.addView(words, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        if (!value.isEmpty()) {
            boolean good = value.equals("켜짐") || value.equals("성공") || value.equals("글라스만") || value.equals("폰도");
            row.addView(ui.text(value, 15, good ? Ui.BLUE : Ui.GRAY, true),
                    new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        }
        column.addView(row, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(8)));
    }

    // ---------- 자동 누르기 ----------

    private boolean needService() {
        if (DotCallService.isOn()) return false;
        new AlertDialog.Builder(this)
                .setMessage("먼저 접근성의 '설치된 앱'에서 '글라스 AI 자동 통화'를 켜 주세요.")
                .setPositiveButton("설정 열기", (d, w) -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("닫기", null)
                .show();
        return true;
    }

    private void toggleAutoSend() {
        if (store.flag("autoSend")) {
            store.flag("autoSend", false);
            draw();
            return;
        }
        if (needService()) return;
        new AlertDialog.Builder(this)
                .setTitle("사진 자동 전송")
                .setMessage("찍은 사진이 확인 없이 AI 서비스로 전송됩니다. 다른 사람의 얼굴이나 "
                        + "학생 정보가 찍히지 않도록 주의하세요.")
                .setPositiveButton("켜기", (d, w) -> {
                    store.flag("autoSend", true);
                    draw();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void teach() {
        if (needService()) return;
        String[] names = new String[TEACH.length];
        for (int i = 0; i < names.length; i++) {
            String now = store.learned((Integer) TEACH[i][0], (Ai) TEACH[i][1]);
            names[i] = TEACH[i][2] + (now.isEmpty() ? "" : "  (배움: " + now + ")");
        }
        new AlertDialog.Builder(this).setTitle("어떤 버튼인가요?")
                .setItems(names, (d, i) -> explainTeaching(i)).setNegativeButton("닫기", null).show();
    }

    private void explainTeaching(int i) {
        int kind = (Integer) TEACH[i][0];
        Ai ai = (Ai) TEACH[i][1];
        AlertDialog.Builder box = new AlertDialog.Builder(this)
                .setTitle(String.valueOf(TEACH[i][2]))
                .setMessage((kind == Store.SEND
                        ? "앱이 열리면 입력창에 아무 글자나 써서 전송 버튼이 보이게 하세요."
                        : "앱이 열리면 그 버튼이 보이는 화면으로 가세요.")
                        + "\n\n누르지 말고 2초쯤 기다렸다가 글라스 AI로 돌아오면 버튼 이름을 고를 수 있습니다.")
                .setPositiveButton("시작", (d, w) -> {
                    DotCallService.teach(ai.pkg);
                    if (ai.open(this)) {
                        teaching = i;
                    } else {
                        DotCallService.finishTeaching();
                        toast(ai.appName() + " 앱을 열지 못했습니다.");
                    }
                })
                .setNegativeButton("취소", null);
        if (!store.learned(kind, ai).isEmpty()) {
            box.setNeutralButton("지우기", (d, w) -> store.learn(kind, ai, ""));
        }
        box.show();
    }

    private void chooseLabel(int i, List<String> found) {
        if (found.isEmpty()) {
            toast("버튼 이름을 찾지 못했습니다. 버튼이 보이는 화면에서 조금 더 기다려 주세요.");
            return;
        }
        String[] names = found.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(TEACH[i][2] + " 버튼을 고르세요")
                .setItems(names, (d, n) -> {
                    store.learn((Integer) TEACH[i][0], (Ai) TEACH[i][1], names[n]);
                    toast("'" + names[n] + "' 버튼을 배웠습니다.");
                })
                .setNegativeButton("여기 없음", null)
                .show();
    }

    // ---------- 빠르게 열기 ----------

    private boolean isAssistant() {
        try {
            Object roles = getSystemService("role");
            return (Boolean) roles.getClass().getMethod("isRoleHeld", String.class)
                    .invoke(roles, "android.app.role.ASSISTANT");
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private void sideButton() {
        new AlertDialog.Builder(this)
                .setTitle("측면 버튼으로 말하기")
                .setMessage("다음 화면에서 디지털 어시스턴트 앱을 '글라스 AI'로 바꾸면, 측면 버튼을 길게 눌러 "
                        + "마지막에 고른 AI와 바로 말할 수 있습니다.\n\n폰의 Gemini 호출이 이 앱으로 바뀝니다. "
                        + "글라스의 Gemini까지 이상해지면 같은 화면에서 Google로 되돌리세요.")
                .setPositiveButton("설정 열기", (d, w) -> open(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)))
                .setNegativeButton("취소", null)
                .show();
    }

    private void addTile() {
        try {
            Object bar = getSystemService("statusbar");
            Executor main = handler::post;
            Consumer<Integer> done = r -> toast(r == 1 ? "이미 추가되어 있습니다." : r == 2 ? "추가했습니다." : "추가하지 않았습니다.");
            bar.getClass().getMethod("requestAddTileService", ComponentName.class, CharSequence.class, Icon.class,
                    Executor.class, Consumer.class).invoke(bar, new ComponentName(this, QuickTile.class),
                    getString(R.string.app_name), Icon.createWithResource(this, R.drawable.tile), main, done);
        } catch (ReflectiveOperationException | RuntimeException e) {
            toast("빠른 설정 편집 화면에서 '글라스 AI'를 끌어다 놓으세요.");
        }
    }

    // ---------- 사진 ----------

    private void chooseRead() {
        if (needService()) return;
        new AlertDialog.Builder(this).setTitle("답변 읽어 주기")
                .setItems(new String[]{"글라스가 연결됐을 때만", "연결이 없으면 폰 스피커로도", "읽지 않기"}, (d, i) -> {
                    store.saveNumber("read", i);
                    draw();
                })
                .setNegativeButton("닫기", null).show();
    }

    private void chooseMinutes() {
        int[] minutes = {30, 60, 120};
        new AlertDialog.Builder(this).setTitle("자동 질문 시간")
                .setItems(new String[]{"30분", "1시간", "2시간"}, (d, i) -> {
                    store.saveNumber("autoMinutes", minutes[i]);
                    draw();
                })
                .setNegativeButton("닫기", null).show();
    }

    private void pickQuestion() {
        String[] names = new String[Store.QUESTION_COUNT];
        for (int i = 0; i < names.length; i++) names[i] = store.questionName(i);
        new AlertDialog.Builder(this).setTitle("바꿀 질문")
                .setItems(names, (d, i) -> editQuestion(i)).setNegativeButton("닫기", null).show();
    }

    private void editQuestion(int i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0);
        EditText name = field(box, "버튼 이름 (짧게)", store.questionName(i), false);
        EditText text = field(box, "AI에게 보낼 질문", store.questionText(i), true);
        new AlertDialog.Builder(this).setTitle("질문 바꾸기").setView(box)
                .setPositiveButton("저장", (d, w) ->
                        store.editQuestion(i, name.getText().toString(), text.getText().toString()))
                .setNeutralButton("처음 질문으로", (d, w) -> store.editQuestion(i, "", ""))
                .setNegativeButton("취소", null)
                .show();
    }

    private EditText field(LinearLayout box, String label, String value, boolean lines) {
        box.addView(ui.text(label, 14, Ui.GRAY, false), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(12)));
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | (lines ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setText(value);
        e.setContentDescription(label);
        box.addView(e, Ui.size(Ui.MATCH, Ui.WRAP, 0));
        return e;
    }

    private void testCamera() {
        if (shot != null) return;
        Glasses g = Glasses.find(this);
        if (g == null || !g.hasCamera) {
            store.note("camera", g == null ? "글라스 장치를 찾지 못함" : "글라스가 카메라를 열어 주지 않음");
            draw();
            toast(store.note("camera") + ". 글라스를 펼쳐 쓰고 다시 해 보세요.");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        if (!g.allowed()) {
            if (!g.requestPermission(this, REQ_CAMERA)) toast("이 폰에서는 글라스 카메라 권한을 받을 수 없습니다.");
            return;
        }
        toast("글라스로 촬영합니다.");
        shot = g.shoot(handler, (photo, reason) -> {
            shot = null;
            store.note("camera", photo != null ? "촬영 성공" : reason);
            draw();
            if (photo != null) {
                open(new Intent(Intent.ACTION_VIEW).setDataAndType(photo, "image/jpeg")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } else {
                toast("촬영하지 못했습니다: " + reason);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) testCamera();
        else if (results.length > 0) toast("카메라 권한이 없어 시험하지 못했습니다.");
    }

    // ---------- 업데이트 ----------

    private void toggleUpdate() {
        boolean on = Updater.enabled(this);
        if (on && !Updater.allowed(this)) {
            open(Updater.allowScreen(this));
            return;
        }
        Updater.enable(this, !on);
        if (!on && !Updater.allowed(this)) open(Updater.allowScreen(this));
        draw();
    }

    private void updateNow() {
        if (Updater.ready(this) != null && !Updater.allowed(this)) {
            toast("'이 출처 허용'을 켠 뒤 다시 눌러 주세요.");
            open(Updater.allowScreen(this));
            return;
        }
        Updater.now(this);
    }

    // ---------- 진단 ----------

    private void copyReport() {
        Glasses g = Glasses.find(this);
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        String sound = MainActivity.soundName(audio);
        StringBuilder s = new StringBuilder("글라스 AI " + version() + "\n");
        s.append(Build.MODEL).append(" / Android ").append(Build.VERSION.RELEASE).append('\n');
        s.append("소리: ").append(sound == null ? "연결 안 됨" : sound).append('\n');
        s.append("글라스 장치: ").append(g == null ? "없음" : g.hasCamera ? "있음, 카메라 지원" : "있음, 카메라 미지원").append('\n');
        s.append("카메라 권한: 폰 ").append(yes(checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED)).append(", 글라스 ").append(yes(g != null && g.allowed())).append('\n');
        s.append("직접 촬영: ").append(store.note("camera").isEmpty() ? "시험 안 함" : store.note("camera")).append('\n');
        s.append("사진 권한: ").append(yes(checkSelfPermission(MainActivity.photoPermission())
                == PackageManager.PERMISSION_GRANTED)).append(", 글라스 사진: ")
                .append(MainActivity.newestPhoto(this) != null ? "찾음" : "없음").append('\n');
        for (Ai a : Ai.values()) {
            s.append(a.title).append(": ").append(a.installed(this) ? "설치됨" : "없음").append('\n');
        }
        s.append("읽어 주기: ").append(READ[(int) store.number("read", Speaker.GLASSES)]).append(", 결과: ")
                .append(store.note("readResult").isEmpty() ? "없음" : store.note("readResult"))
                .append(", 얼굴 가리기: ").append(yes(!store.flag("showFaces"))).append('\n');
        s.append("자동 업데이트: ").append(yes(Updater.enabled(this))).append(", 설치 허용: ")
                .append(yes(Updater.allowed(this))).append('\n');
        s.append("자동 누르기: ").append(yes(DotCallService.isOn()))
                .append(", 자동 전송: ").append(yes(store.flag("autoSend"))).append('\n');
        for (Object[] t : TEACH) {
            String learned = store.learned((Integer) t[0], (Ai) t[1]);
            if (!learned.isEmpty()) s.append("배움 ").append(t[2]).append(": ").append(learned).append('\n');
        }
        boolean labels = !DotCallService.lastLabels.isEmpty();
        if (labels) s.append("화면의 버튼 이름: ").append(DotCallService.lastLabels).append('\n');
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("진단 결과", s.toString()));
        toast(labels ? "복사했습니다. AI 앱 화면의 짧은 글자가 들어 있으니 확인하고 붙여넣으세요." : "진단 결과를 복사했습니다.");
    }

    private static String yes(boolean b) {
        return b ? "켜짐" : "꺼짐";
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            toast("화면을 열지 못했습니다.");
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
