package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Random;

/** 글라스 연결부터 답 읽기까지 실제로 해 보고, 안 되는 곳을 짚어 준다. */
public class CheckActivity extends Activity {
    private static final String SOUND = "sound";
    private static final String MIC = "mic";
    private static final String SHOOT = "shoot";
    private static final String PHOTO = "photo";
    private static final String ASK = "ask_";
    private static final Ai[] ASKED = {Ai.GPT, Ai.CLAUDE, Ai.GEMINI};
    private static final String GOOD = "통과";
    private static final String BAD = "안 됨";
    private static final int REQ_MIC = 1;
    private static final int REQ_CAMERA = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable next = this::next;
    private final Runnable watchPhoto = this::watchPhoto;
    private Ui ui;
    private Store store;
    private final List<String> queue = new ArrayList<>();
    private boolean all;
    private String running;
    private long runId;
    private AlertDialog box;
    private PhotoWatch watch;
    private Ear ear;
    private Glasses.Shot shot;

    /** 진단 결과에 붙일 점검 기록. */
    static String results(Store store, String version) {
        StringBuilder s = new StringBuilder();
        for (String key : keys()) {
            String[] r = store.note("check_" + version + "_" + key).split("\\|", 2);
            if (r.length == 2) s.append("점검 ").append(title(key)).append(": ").append(r[0]).append(", ").append(r[1])
                    .append('\n');
        }
        if (s.length() > 0 && !store.note("checkTime_" + version).isEmpty()) {
            s.append("점검 시각: ").append(store.note("checkTime_" + version)).append('\n');
        }
        return s.toString();
    }

    private static List<String> keys() {
        List<String> out = new ArrayList<>();
        Collections.addAll(out, SOUND, MIC, SHOOT, PHOTO);
        for (Ai a : ASKED) out.add(ASK + a.name());
        return out;
    }

    private static Ai aiOf(String key) {
        return key.startsWith(ASK) ? Ai.of(key.substring(ASK.length()), null) : null;
    }

    private static String title(String key) {
        Ai ai = aiOf(key);
        return ai != null ? ai.title + " 사진 질문" : SOUND.equals(key) ? "글라스 소리 듣기"
                : MIC.equals(key) ? "말 알아듣기" : SHOOT.equals(key) ? "자동 촬영" : "글라스 사진 받기";
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        store = new Store(this);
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
        // AI 앱으로 넘어간 때가 아니면 하던 시험을 멈춘다.
        if (running != null && aiOf(running) == null) cancel();
    }

    @Override
    protected void onDestroy() {
        cancel();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        draw();
    }

    // ---------- 화면 ----------

    private void draw() {
        LinearLayout column = ui.page("점검");
        column.addView(ui.button("차례로 점검하기", 18, Ui.INK, Color.WHITE, ui.dp(20), this::startAll),
                Ui.size(Ui.MATCH, ui.dp(64), ui.dp(20)));

        ui.head(column, "연결과 권한");
        String sound = MainActivity.soundName((AudioManager) getSystemService(AUDIO_SERVICE));
        state(column, "글라스 소리 연결", sound != null ? sound : "블루투스에서 글라스를 연결하세요", sound != null,
                () -> open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        Glasses g = Glasses.find(this);
        ui.row(column, "글라스 카메라", g == null ? "앱이 글라스를 찾지 못했습니다. 글라스 버튼으로 찍으면 됩니다"
                        : g.hasCamera ? "앱에서 바로 찍을 수 있습니다" : "글라스 버튼으로 찍으면 됩니다",
                g != null && g.hasCamera ? GOOD : "버튼으로", g != null && g.hasCamera ? Ui.BLUE : Ui.GRAY, this::draw);
        state(column, "자동 누르기 권한", "전송 버튼을 누르고 답을 읽는 데 필요합니다", DotCallService.isOn(),
                () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        state(column, "사진 권한", "'모두 허용'이어야 새 사진을 찾습니다", granted(MainActivity.photoPermission()),
                () -> permit(MainActivity.photoPermission(), 0));
        state(column, "마이크 권한", "'말로' 물을 때 필요합니다", granted(Manifest.permission.RECORD_AUDIO),
                () -> permit(Manifest.permission.RECORD_AUDIO, 0));

        ui.head(column, "해 보기");
        for (String key : planned()) {
            String[] r = store.note(resultKey(key)).split("\\|", 2);
            boolean done = r.length == 2;
            boolean now = key.equals(running);
            ui.row(column, title(key), done && !now ? r[1] : about(key), now ? "시험 중" : done ? r[0] : "시험 전",
                    now || !done ? Ui.GRAY : GOOD.equals(r[0]) ? Ui.BLUE : Ui.RED, () -> {
                        if (running != null) return;
                        all = false;
                        run(key);
                    });
        }
        column.addView(ui.button("결과 복사", 16, Ui.SOFT, Ui.INK, ui.dp(16), this::copy), Ui.size(Ui.MATCH, ui.dp(56), ui.dp(24)));
        ui.show(column);
    }

    private static String about(String key) {
        Ai ai = aiOf(key);
        return ai != null ? "숫자 그림을 보내고 답을 읽을 수 있는지 봅니다" : SOUND.equals(key) ? "글라스에서 소리가 나는지 듣습니다"
                : MIC.equals(key) ? "말한 것을 글자로 바꿔 봅니다"
                : SHOOT.equals(key) ? "앱이 글라스로 바로 찍어 봅니다" : "글라스 버튼으로 한 장 찍어 봅니다";
    }

    private void state(LinearLayout column, String title, String about, boolean good, Runnable fix) {
        ui.row(column, title, about, good ? GOOD : "고치기", good ? Ui.BLUE : Ui.RED, fix);
    }

    // ---------- 순서 ----------

    private void startAll() {
        if (running != null) return;
        new AlertDialog.Builder(this).setTitle("차례로 점검하기")
                .setMessage("글라스를 쓰고 시작하세요. 2~3분 걸립니다.\n\n설치된 AI 앱에 숫자 그림을 한 번씩 보내므로 "
                        + "각 앱의 대화 목록에 점검용 대화가 남습니다.")
                .setPositiveButton("시작", (d, w) -> {
                    queue.clear();
                    for (String key : keys()) store.note(resultKey(key), "");
                    queue.addAll(planned());
                    all = true;
                    next();
                })
                .setNegativeButton("취소", null).show();
    }

    private void next() {
        if (!all || running != null) return;
        if (Speaker.speaking()) { // 읽던 답을 끝까지 듣는다.
            handler.postDelayed(next, 500);
            return;
        }
        if (!queue.isEmpty()) {
            run(queue.remove(0));
            return;
        }
        all = false;
        store.note("checkTime_" + Report.version(this), DateFormat.getDateTimeInstance().format(new Date()));
        summary();
    }

    /** 결과 줄이 화면 아래에 있어도 바로 보이게 한 창에 모은다. */
    private void summary() {
        int good = 0, bad = 0;
        StringBuilder s = new StringBuilder();
        for (String key : planned()) {
            String[] r = store.note(resultKey(key)).split("\\|", 2);
            boolean ok = GOOD.equals(r[0]);
            if (ok) good++;
            else if (r.length == 2) bad++;
            if (s.length() > 0) s.append('\n');
            s.append(title(key)).append(": ").append(r.length < 2 ? "건너뜀" : ok ? GOOD : BAD + ". " + r[1]);
        }
        box = new AlertDialog.Builder(this)
                .setTitle(bad > 0 ? bad + "가지가 안 됩니다" : good == planned().size() ? "모두 통과했습니다" : "점검을 마쳤습니다")
                .setMessage(s)
                .setPositiveButton("결과 복사", (d, w) -> copy())
                .setNegativeButton("닫기", null).show();
    }

    private List<String> planned() {
        List<String> out = keys();
        out.removeIf(key -> aiOf(key) != null && !aiOf(key).installed(this));
        return out;
    }

    private void copy() {
        Report.copy(this);
        toast("복사했습니다. 안 되는 부분을 알려 줄 때 붙여넣으세요.");
    }

    private String resultKey(String key) { return "check_" + Report.version(this) + "_" + key; }

    private void run(String key) {
        runId++;
        store.note(resultKey(key), "");
        Ai target = aiOf(key);
        if (target != null) {
            store.note("shareRoute_" + target.name(), "");
            store.note("shareStage_" + target.name(), "");
            store.note("sendGate_" + target.name(), "");
        }
        running = key;
        draw();
        Ai ai = aiOf(key);
        if (ai != null) ask(ai);
        else if (SOUND.equals(key)) sound();
        else if (MIC.equals(key)) mic();
        else if (SHOOT.equals(key)) shoot();
        else photo();
    }

    private void done(boolean good, String detail) {
        if (running == null) return;
        store.note(resultKey(running), (good ? GOOD : BAD) + "|" + detail);
        store.note("checkTime_" + Report.version(this), DateFormat.getDateTimeInstance().format(new Date()));
        skip();
    }

    /** 결과를 남기지 않고 다음으로 넘어간다. */
    private void skip() {
        cancel();
        draw();
        handler.postDelayed(next, 800);
    }

    private void cancel() {
        running = null;
        handler.removeCallbacks(watchPhoto);
        handler.removeCallbacks(next);
        if (watch != null) MainActivity.collecting = false;
        watch = null;
        if (ear != null) ear.stop();
        ear = null;
        if (shot != null) shot.cancel();
        shot = null;
        if (box != null && box.isShowing()) box.dismiss();
        box = null;
    }

    private AlertDialog.Builder dialog(String title, String text) {
        return new AlertDialog.Builder(this).setTitle(title).setMessage(text).setCancelable(false);
    }

    // ---------- 시험 ----------

    private void sound() {
        String name = MainActivity.soundName((AudioManager) getSystemService(AUDIO_SERVICE));
        Speaker.play(this, "글라스 에이아이입니다. 이 소리가 어디서 들리나요?", false, null);
        box = dialog("소리가 어디서 들렸나요?", name == null ? "지금은 글라스 소리가 연결되어 있지 않습니다." : "연결된 기기: " + name)
                .setPositiveButton("글라스", (d, w) -> done(true, "글라스에서 들림"))
                .setNeutralButton("폰", (d, w) -> done(false, "폰에서만 들림. 블루투스 연결을 확인하세요"))
                .setNegativeButton("안 들림", (d, w) -> done(false, "들리지 않음. 미디어 소리 크기를 확인하세요"))
                .show();
    }

    private void mic() {
        if (!granted(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        box = dialog("아무 말이나 해 보세요", "준비하는 중")
                .setNegativeButton("건너뛰기", (d, w) -> skip()).show();
        ear = new Ear(this, new Ear.Heard() {
            @Override
            public void now(String state, String text) {
                if (box != null) box.setMessage(text.isEmpty() ? state : text);
            }

            @Override
            public void done(String text, String problem) {
                String mic = ear == null ? "" : ear.mic;
                if (problem == null) toast("이렇게 들었습니다: " + text);
                // 말한 내용은 진단 결과에 들어가지 않게 저장하지 않는다.
                CheckActivity.this.done(problem == null, (problem == null ? "알아들음" : problem) + " (" + mic + ")");
            }
        });
        ear.start("아무 말이나 해 보세요.");
    }

    private void shoot() {
        Glasses g = Glasses.find(this);
        if (g == null || !g.hasCamera) {
            done(false, (g == null ? "앱이 글라스를 찾지 못함" : "글라스가 앱에 카메라를 열어 주지 않음")
                    + ". 글라스 버튼으로 찍으면 됩니다");
            return;
        }
        if (!granted(Manifest.permission.CAMERA)) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        if (!g.allowed()) {
            if (!g.requestPermission(this, REQ_CAMERA)) done(false, "글라스 카메라 권한을 받을 수 없음");
            return;
        }
        box = dialog("글라스로 찍는 중", "보고 있는 방향 그대로 잠시 멈춰 주세요. AI로 보내지는 않습니다.").show();
        shot = g.shoot(handler, (photo, reason) -> {
            shot = null;
            store.note("camera", photo != null ? "촬영 성공" : reason);
            done(photo != null, photo != null ? "앱이 바로 찍음" : reason);
        });
    }

    private void photo() {
        if (!granted(MainActivity.photoPermission())) {
            done(false, "사진 권한이 '모두 허용'이 아님");
            return;
        }
        long[] newest = MainActivity.newestPhoto(this);
        watch = new PhotoWatch(System.currentTimeMillis(), newest == null ? -1 : newest[0]);
        MainActivity.collecting = true;
        box = dialog("글라스 버튼으로 한 장 찍으세요", "사진이 폰에 도착하는지 봅니다. AI로 보내지는 않습니다.")
                .setNegativeButton("건너뛰기", (d, w) -> skip()).show();
        handler.postDelayed(watchPhoto, 700);
    }

    private void watchPhoto() {
        if (watch == null) return;
        long now = System.currentTimeMillis();
        int state = watch.check(MainActivity.newestPhoto(this), now);
        if (state == PhotoWatch.WAIT) handler.postDelayed(watchPhoto, 700);
        else if (state == PhotoWatch.READY) done(true, "사진이 폰에 도착함");
        else done(false, "2분 안에 도착하지 않음. 삼성 글라스 앱의 '사진 바로 가져오기'를 확인하세요");
    }

    private void ask(Ai ai) {
        if (!DotCallService.isOn()) {
            done(false, "자동 누르기 권한이 필요함");
            return;
        }
        String code = String.valueOf(1000 + new Random().nextInt(9000));
        Log.i("GlassAI", "check " + code);
        String question = "이 그림에 적힌 숫자만 말해줘.";
        int way;
        Uri trialPhoto;
        try {
            trialPhoto=draw(code);
            way = ai.ask(this, new ArrayList<>(Collections.singletonList(trialPhoto)), question);
        } catch (IOException e) {
            done(false, "점검용 그림을 만들지 못함");
            return;
        }
        if (way != Ai.DIRECT) {
            if (way == Ai.CHOSEN) {
                all = false;
                queue.clear();
                done(false, "공유 대상 직접 선택 후 사진과 질문 확인 및 수동 전송");
                return;
            }
            done(false, "앱이 사진을 바로 받지 않음");
            return;
        }
        toast("점검 중입니다. 화면을 그대로 두세요.");
        long trial = runId;
        DotCallService.afterShareVisual(ai, question, true, Speaker.allowed(this), (text, problem) -> handler.post(() -> {
            if (trial != runId || !(ASK + ai.name()).equals(running)) return;
            boolean right = text != null && text.replaceAll("[^0-9]", "").contains(code);
            if (DotCallService.MANUAL_PHOTO.equals(problem)) {
                // Do not reopen the diagnostics screen or start another provider over the draft.
                all = false;
                queue.clear();
                done(false, problem);
                return;
            }
            String hint = problem != null && problem.contains("버튼") ? ". 설정의 '버튼 가르치기'를 해 보세요" : "";
            done(right, right ? "그림을 보내고 답을 읽음" : text != null ? "답은 찾았지만 숫자가 다름" : problem + hint);
            getApplicationContext().startActivity(new Intent(this, CheckActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }), 1, VisualPhotoProof.create(this,trialPhoto));
    }

    /** 사람 얼굴이나 개인 정보가 없는 점검용 숫자 그림. */
    private Uri draw(String code) throws IOException {
        Bitmap b = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(320);
        p.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(code, 500, 410, p);
        File file = ShareProvider.newFile(this);
        try (FileOutputStream out = new FileOutputStream(file)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        return ShareProvider.uri(file);
    }

    // ---------- 권한 ----------

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void permit(String permission, int code) {
        if (granted(permission)) return;
        requestPermissions(new String[]{permission}, code);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        boolean yes = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQ_MIC && MIC.equals(running)) {
            if (yes) mic();
            else done(false, "마이크 권한이 없음");
        } else if (code == REQ_CAMERA && SHOOT.equals(running)) {
            if (yes) shoot();
            else done(false, "카메라 권한이 없음");
        } else if (!yes && results.length > 0) {
            // 두 번 거절하면 창이 뜨지 않으므로 앱 정보로 보낸다.
            toast("권한에서 허용으로 바꿔 주세요.");
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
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
