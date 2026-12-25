package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.IntConsumer;

/** 1안 '버튼 하나' 화면. 글라스 소리는 각 공식 앱이 블루투스로 주고받는다. */
public class MainActivity extends Activity {
    static final String TALK = "kr.glassai.app.TALK";
    static final String ASK = "kr.glassai.app.ASK";
    private static final int REQ_PHOTOS = 1;
    private static final int REQ_PICK = 2;
    private static final int REQ_GLASSES = 4;
    private static final int REQ_AUTO = 5;
    private static final int REQ_MIC = 6;
    private static final int MAX_PHOTOS = 10;
    /** 이 화면에서 사진을 기다리는 중. 자동 질문과 겹쳐 두 번 보내지 않게 한다. */
    static volatile boolean collecting;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ui ui;
    private Store store;
    private AudioManager audio;
    private Ai ai;
    private TextView status;
    private String pending;
    private AlertDialog waiting;
    private AlertDialog photoReview;
    private boolean foreground;
    private PhotoWatch watch;
    private Glasses.Shot shot;
    private List<Uri> pages;
    private long pagesFrom;
    private long pagesLast;

    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            showStatus();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
            showStatus();
        }
    };

    private final Runnable watchPhoto = this::watchPhoto;
    private final Runnable watchPages = this::watchPages;

    static Intent intent(Context c, String action) {
        return new Intent(action).setClass(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        store = new Store(this);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        ai = store.ai();
        if (state == null) accept(getIntent());
        draw();
        // 화면이 완전히 다시 만들어져도 사진 기다리기를 이어 간다.
        if (state != null && state.getBoolean("waiting")) {
            showWaiting(new PhotoWatch(state.getLong("started"), state.getLong("baseline")));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        accept(intent);
        draw();
    }

    /** 바로가기, 빠른 설정, 측면 버튼, 글라스에서 들어온 요청. */
    private void accept(Intent i) {
        if (i == null || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        String action = i.getAction();
        if (Intent.ACTION_ASSIST.equals(action)) pending = store.flag("sidePhoto") ? ASK : TALK;
        else if (TALK.equals(action)) pending = TALK;
        else if (ASK.equals(action)) pending = ASK;
        else return;
        Ai chosen = Ai.of(i.getStringExtra("ai"), ai);
        if (chosen != ai) {
            ai = chosen;
            store.ai(ai);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw(); // 설정에서 바꾼 질문과 버튼을 반영한다.
        KeyguardManager lock = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        Speaker.stop(); // 앱으로 돌아오면 읽던 것을 멈춘다.
        Updater.refresh = this::draw;
        Updater.onOpen(this);
        if (pending == null) askUpdatePermission();
        if (pending == null || lock.isKeyguardLocked()) return;
        String action = pending;
        pending = null;
        handler.post(TALK.equals(action) ? (Runnable) this::talk : this::askPhoto);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("waiting", watch != null);
        if (watch != null) {
            state.putLong("started", watch.started);
            state.putLong("baseline", watch.baseline);
        }
    }

    /** 폴드를 접거나 펼쳐도 기다리던 일이 끊기지 않게 화면만 다시 그린다. */
    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        draw();
    }

    @Override
    protected void onStart() {
        super.onStart();
        foreground = true;
        Updater.visible++;
        audio.registerAudioDeviceCallback(devices, handler);
    }

    @Override
    protected void onStop() {
        foreground = false;
        Updater.visible--;
        closeWaiting();
        if (photoReview != null) photoReview.dismiss();
        audio.unregisterAudioDeviceCallback(devices);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        closeWaiting();
        super.onDestroy();
    }

    /** 자동 설치에 필요한 허용을 처음 한 번만 안내한다. */
    private void askUpdatePermission() {
        if (watch != null || !Updater.enabled(this) || Updater.allowed(this) || store.flag("updateAsked")) return;
        store.flag("updateAsked", true);
        new AlertDialog.Builder(this)
                .setTitle("자동 업데이트를 켤까요?")
                .setMessage("다음 화면에서 '이 출처 허용'을 켜면, 앞으로 새 버전이 자동으로 설치됩니다. "
                        + "글라스 AI 자신을 업데이트할 때만 씁니다.")
                .setPositiveButton("설정 열기", (d, w) -> open(Updater.allowScreen(this)))
                .setNegativeButton("나중에", null)
                .show();
    }

    private void installUpdate() {
        if (Updater.allowed(this)) {
            Updater.now(this);
        } else {
            toast("'이 출처 허용'을 켠 뒤 다시 눌러 주세요.");
            open(Updater.allowScreen(this));
        }
    }

    // ---------- 음성 ----------

    private void talk() {
        if (missingApp()) return;
        if (ai != Ai.GPT && !DotCallService.isOn() && !store.flag("autoAsked")) {
            store.flag("autoAsked", true);
            new AlertDialog.Builder(this)
                    .setTitle("자동 누르기를 켤까요?")
                    .setMessage("켜면 통화나 음성 버튼까지 대신 눌러 드립니다. 접근성 설정의 '설치된 앱'에서 "
                            + "'글라스 AI 자동 통화'를 켜세요.\n\n말하기를 눌렀을 때 해당 AI 앱 화면에서만 쓰입니다.")
                    .setPositiveButton("설정 열기", (d, w) -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                    .setNegativeButton("직접 누르기", (d, w) -> startTalk())
                    .show();
            return;
        }
        startTalk();
    }

    private void startTalk() {
        if (!ai.talk(this)) {
            toast(ai.appName() + " 앱을 열지 못했습니다.");
        } else if (ai != Ai.GPT && !DotCallService.isOn()) {
            toast(ai == Ai.DOT ? "닷 화면에서 전화 버튼을 누르세요." : "열린 화면에서 음성 버튼을 누르세요.");
        }
    }

    private boolean missingApp() {
        if (ai.installed(this)) return false;
        Ai target = ai;
        new AlertDialog.Builder(this)
                .setMessage(target.appName() + " 앱이 설치되어 있지 않습니다.")
                .setPositiveButton("설치하기", (d, w) -> target.openStore(this))
                .setNegativeButton("닫기", null)
                .show();
        return true;
    }

    // ---------- 사진 ----------

    static String photoPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? "android.permission.READ_MEDIA_IMAGES" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** 찍기부터 전송까지 자동으로 할지 처음 한 번 묻는다. 창을 띄웠으면 true. */
    private boolean offerAuto() {
        if (store.flag("autoOffered")) return false;
        if (store.flag("autoSend") && DotCallService.isOn()) {
            acceptAuto();
            return false;
        }
        new AlertDialog.Builder(this)
                .setTitle("끝까지 자동으로 할까요?")
                .setMessage("사진을 확인한 뒤 AI 앱으로 넘기고 전송까지 합니다.\n\n"
                        + "보내기 전에 확인하는 화면이 없으니, 다른 사람이나 학생 정보가 찍히지 않게 주의하세요.")
                .setPositiveButton("자동으로", (d, w) -> {
                    acceptAuto();
                    store.flag("autoSend", true);
                    if (DotCallService.isOn()) askPhoto();
                    else needService("하나 더 켜야 합니다. ");
                })
                .setNegativeButton("직접 하기", (d, w) -> {
                    store.flag("autoOffered", true);
                    askPhoto();
                })
                .show();
        return true;
    }

    private void acceptAuto() {
        store.flag("autoOffered", true);
    }

    private void needService(String first) {
        new AlertDialog.Builder(this)
                .setMessage(first + "접근성의 '설치된 앱'에서 '글라스 AI 자동 통화'를 켜면 전송 버튼까지 대신 누릅니다.")
                .setPositiveButton("설정 열기", (d, w) -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("닫기", null)
                .show();
    }

    private void askPhoto() {
        if (photoReview != null || watch != null || pages != null || missingApp() || offerAuto()) return;
        Glasses glasses = Glasses.find(this);
        if (glasses == null && !granted(photoPermission()) && !store.flag("photosAsked")) {
            store.flag("photosAsked", true);
            requestPermissions(Build.VERSION.SDK_INT >= 34
                    ? new String[]{photoPermission(), "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"}
                    : new String[]{photoPermission()}, REQ_PHOTOS);
            return;
        }
        if (glasses == null && !granted(photoPermission())) {
            toast("사진 권한을 '모두 허용'하면 자동으로 찾습니다. 지금은 직접 고르세요.");
            store.flag("photosAsked", false);
            pick();
            return;
        }
        long[] newest = newestPhoto(this);
        showWaiting(new PhotoWatch(System.currentTimeMillis(), newest == null ? -1 : newest[0]));
    }

    /** 화면의 촬영 버튼을 직접 눌렀을 때만 한 장을 요청한다. */
    private void tryShoot() {
        if (shot != null || watch == null || waiting == null) return;
        Glasses g = Glasses.find(this);
        if (g == null || !g.hasCamera) {
            toast("연결된 XR 카메라가 없습니다. 글라스 버튼으로 찍거나 사진을 고르세요.");
            return;
        }
        if (!canShoot(g)) {
            if (!g.requestPermission(this, REQ_GLASSES)) toast("글라스 카메라 권한을 요청하지 못했습니다.");
            return;
        }
        waiting.setTitle("글라스로 찍는 중");
        waiting.setMessage("보고 있는 방향 그대로 잠시 멈춰 주세요.");
        shot = g.shoot(handler, this::shotDone);
    }

    private boolean canShoot(Glasses g) {
        return g != null && g.hasCamera && g.allowed();
    }

    private void shotDone(Uri photo, String reason) {
        shot = null;
        store.note("camera", photo != null ? "촬영 성공" : reason);
        if (watch == null || !foreground) {
            if (photo != null) discardReviewPhoto(photo);
            return;
        }
        if (photo != null) {
            closeWaiting();
            reviewPhoto(photo, -1, true);
        } else if (!granted(photoPermission())) {
            waiting.setTitle("자동 촬영이 되지 않았습니다");
            waiting.setMessage("글라스 버튼으로 찍은 뒤 '사진 고르기'를 누르세요.");
        } else {
            waiting.setTitle("글라스 버튼으로 찍어 주세요");
            waiting.setMessage("자동 촬영이 되지 않았습니다. 글라스 버튼으로 찍으면 사진을 확인한 뒤 "
                    + ai.appName() + "로 넘길 수 있습니다.");
        }
    }

    private String shootHint(Glasses g) {
        if (g == null) return "XR 카메라가 연결되지 않았습니다. 글라스 버튼으로 찍거나 사진을 고르세요.";
        if (!g.hasCamera) return "지금은 앱에서 바로 찍을 수 없어 글라스 버튼으로 찍어야 합니다.";
        return "'한 장 찍기'를 누르면 글라스 카메라로 촬영합니다. 권한을 허용한 뒤 다시 누르세요.";
    }

    private void showWaiting(PhotoWatch w) {
        watch = w;
        collecting = true;
        long[] last = newestPhoto(this);
        Glasses g = Glasses.find(this);
        AlertDialog.Builder box = new AlertDialog.Builder(this)
                .setTitle("글라스로 사진을 찍으세요")
                .setMessage(shootHint(g) + "\n\n사진을 확인하고 보내기를 눌러야 " + ai.appName() + "로 넘깁니다.")
                .setPositiveButton("사진 고르기", (d, b) -> {
                    closeWaiting();
                    pick();
                })
                .setNegativeButton("취소", (d, b) -> closeWaiting())
                .setOnCancelListener(d -> closeWaiting());
        if (Build.VERSION.SDK_INT >= 36) {
            box.setNeutralButton("한 장 찍기", null);
        } else if (last != null) {
            box.setNeutralButton("마지막 사진", (d, b) -> {
                closeWaiting();
                reviewPhoto(photoUri(last[0]), last[0], false);
            });
        }
        waiting = box.show();
        if (Build.VERSION.SDK_INT >= 36) {
            waiting.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> tryShoot());
        }
        handler.post(watchPhoto);
    }

    private void watchPhoto() {
        if (watch == null) return;
        if (shot != null) { handler.postDelayed(watchPhoto, 700); return; }
        long[] newest = newestPhoto(this);
        int state = watch.check(newest, System.currentTimeMillis());
        if (state == PhotoWatch.WAIT) {
            handler.postDelayed(watchPhoto, 700);
            return;
        }
        closeWaiting();
        if (state == PhotoWatch.READY) reviewPhoto(photoUri(newest[0]), newest[0], false);
        else toast("새 사진이 도착하지 않았습니다. 삼성 글라스 앱에서 '사진 바로 가져오기'를 켰는지 확인하세요.");
    }

    private void closeWaiting() {
        handler.removeCallbacks(watchPhoto);
        handler.removeCallbacks(watchPages);
        collecting = false;
        pages = null;
        if (shot != null) shot.cancel();
        AlertDialog d = waiting;
        shot = null;
        watch = null;
        waiting = null;
        if (d != null && d.isShowing()) d.dismiss();
    }

    /** 삼성 글라스 앱이 저장하는 DCIM/Glasses 폴더의 최신 사진. {번호, 추가된 시각(초), 크기} */
    static long[] newestPhoto(Context c) {
        try (Cursor q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{"_id", "date_added", "_size"}, "relative_path LIKE ? AND _size > 0",
                new String[]{"DCIM/Glasses%"}, "date_added DESC, _id DESC")) {
            if (q != null && q.moveToFirst()) return new long[]{q.getLong(0), q.getLong(1), q.getLong(2)};
        } catch (RuntimeException ignored) {
            // 권한이 도중에 꺼진 경우. 사진 고르기로 이어 갈 수 있다.
        }
        return null;
    }

    private static Uri photoUri(long id) {
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }

    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), REQ_PICK);
        } catch (RuntimeException e) {
            toast("사진 선택 화면을 열지 못했습니다.");
        }
    }

    /** 직접 촬영/도착 사진은 미리보기에서 확인할 때까지 외부 AI에 넘기지 않는다. */
    private void reviewPhoto(Uri photo, long id, boolean ownedCapture) {
        if (!foreground || isFinishing() || photoReview != null) {
            if (ownedCapture) discardReviewPhoto(photo);
            return;
        }
        ImageView preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(ui.dp(320));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try { preview.setImageURI(photo); } catch (RuntimeException ignored) {}
        if (preview.getDrawable() == null) {
            if (ownedCapture) discardReviewPhoto(photo);
            toast("사진 미리보기를 열지 못했습니다. 보내지 않았습니다.");
            return;
        }
        final boolean[] approved = {false};
        collecting = true;
        photoReview = new AlertDialog.Builder(this)
                .setTitle("사진 확인 후 " + ai.appName() + "에 보내기")
                .setView(preview)
                .setNegativeButton("취소", null)
                .setPositiveButton("보내기", (d, w) -> {
                    if (!foreground) return;
                    approved[0] = true;
                    if (id >= 0) store.saveNumber("lastSent", id);
                    send(Collections.singletonList(photo));
                }).create();
        photoReview.setOnDismissListener(d -> {
            photoReview = null;
            collecting = false;
            if (!approved[0] && ownedCapture) discardReviewPhoto(photo);
        });
        photoReview.show();
    }

    private void discardReviewPhoto(Uri photo) {
        try { getContentResolver().delete(photo, null, null); } catch (RuntimeException ignored) {}
    }

    private void sendOne(long id) {
        store.saveNumber("lastSent", id);
        send(Collections.singletonList(photoUri(id)));
    }

    private void send(List<Uri> photos) {
        boolean auto = store.flag("autoSend") && DotCallService.isOn();
        Asker.start(this, ai, photos, auto, false, (problem, hidden) -> {
            if (problem != null) {
                toast(problem + ".");
                return;
            }
            String text = hidden > 0 ? "얼굴 " + hidden + "개를 가렸습니다. " : "";
            if (!auto) text += "전송 버튼을 누르면 답이 나옵니다.";
            if (!text.isEmpty()) toast(text.trim());
        });
    }

    // ---------- 여러 장 ----------

    private void askPages() {
        if (watch != null || pages != null || missingApp()) return;
        if (Build.VERSION.SDK_INT < 36 && !granted(photoPermission())) {
            toast("보낼 사진을 여러 장 고르세요.");
            pick();
            return;
        }
        pages = new ArrayList<>();
        pagesFrom = System.currentTimeMillis() / 1000;
        long[] newest = newestPhoto(this);
        pagesLast = newest == null ? -1 : newest[0];
        collecting = true;
        boolean direct = Build.VERSION.SDK_INT >= 36;
        waiting = new AlertDialog.Builder(this)
                .setTitle("여러 장 찍기")
                .setMessage(pagesText())
                .setPositiveButton("보내기", null)
                .setNeutralButton(direct ? "한 장 찍기" : "사진 고르기", null)
                .setNegativeButton("취소", (d, b) -> closeWaiting())
                .setOnCancelListener(d -> closeWaiting())
                .show();
        waiting.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (pages.isEmpty()) {
                toast("아직 도착한 사진이 없습니다.");
                return;
            }
            List<Uri> all = pages;
            store.saveNumber("lastSent", pagesLast);
            closeWaiting();
            send(all);
        });
        waiting.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (!direct) {
                closeWaiting();
                pick();
            } else if (shot == null) {
                shootPage();
            }
        });
        handler.postDelayed(watchPages, 700);
    }

    private String pagesText() {
        return "글라스로 찍으면 여기에 모입니다. 다 찍으면 보내기를 누르세요.\n\n모인 사진: "
                + pages.size() + "장 (최대 " + MAX_PHOTOS + "장)";
    }

    private void shootPage() {
        Glasses g = Glasses.find(this);
        if (pages == null || pages.size() >= MAX_PHOTOS || shot != null) return;
        if (g == null || !g.hasCamera) { toast("연결된 XR 카메라가 없습니다."); return; }
        if (!canShoot(g)) {
            if (!g.requestPermission(this, REQ_GLASSES)) toast("글라스 카메라 권한을 요청하지 못했습니다.");
            return;
        }
        shot = g.shoot(handler, (photo, reason) -> {
            shot = null;
            if (pages == null) return;
            if (photo == null) {
                toast("글라스 버튼으로 찍어 주세요. (" + reason + ")");
                return;
            }
            pages.add(photo);
            waiting.setMessage(pagesText());
        });
    }

    private void watchPages() {
        if (pages == null) return;
        // 막 도착한 사진은 저장이 끝나도록 2초 지난 것만 모은다.
        long ready = System.currentTimeMillis() / 1000 - 2;
        try (Cursor q = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{"_id"}, "relative_path LIKE ? AND _size > 0 AND _id > ? AND date_added BETWEEN ? AND ?",
                new String[]{"DCIM/Glasses%", String.valueOf(pagesLast), String.valueOf(pagesFrom - 5),
                        String.valueOf(ready)}, "_id")) {
            while (q != null && q.moveToNext() && pages.size() < MAX_PHOTOS) {
                pagesLast = q.getLong(0);
                pages.add(photoUri(pagesLast));
                waiting.setMessage(pagesText());
            }
        } catch (RuntimeException ignored) {
            // 권한이 도중에 꺼진 경우
        }
        handler.postDelayed(watchPages, 700);
    }

    // ---------- 자동 질문 ----------

    private void toggleAuto() {
        if (AutoAsk.on(this)) {
            AutoAsk.turnOff(this);
            draw();
            return;
        }
        if (missingApp()) return;
        if (!DotCallService.isOn()) {
            needService("자동 질문은 '자동 누르기 권한'이 필요합니다. ");
            return;
        }
        if (!granted(photoPermission())) {
            requestPermissions(new String[]{photoPermission()}, REQ_AUTO);
            return;
        }
        if (store.flag("autoKnown")) {
            startAuto();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("찍으면 자동 질문")
                .setMessage("켜 둔 " + AutoAsk.minutes(this) + "분 동안 글라스로 찍은 사진을 확인 없이 고른 AI로 보냅니다."
                        + "\n\n그동안 폰 화면이 켜져 있습니다. 폰을 주머니에 넣을 때는 끄세요.")
                .setPositiveButton("켜기", (d, w) -> {
                    store.flag("autoKnown", true);
                    startAuto();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void startAuto() {
        AutoAsk.turnOn(this);
        draw();
        toast("이제 글라스로 찍으면 " + ai.appName() + "에 묻습니다.");
    }

    private void chooseQuestion(int i) {
        store.question(i);
        draw();
        if (i != Store.VOICE) return;
        if (granted(Manifest.permission.RECORD_AUDIO)) toast("사진을 찍은 뒤 궁금한 것을 말하세요.");
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQ_MIC) {
            if (results.length == 0) return;
            if (granted(Manifest.permission.RECORD_AUDIO)) {
                toast("사진을 찍은 뒤 궁금한 것을 말하세요.");
            } else {
                store.question(0);
                draw();
                toast("말로 물으려면 마이크 권한이 필요합니다. 앱 정보의 권한에서 켤 수 있습니다.");
            }
            return;
        }
        if (code == REQ_AUTO) {
            if (granted(photoPermission())) toggleAuto();
            else toast("사진 권한을 '모두 허용'해야 자동 질문을 쓸 수 있습니다.");
            return;
        }
        if (code == REQ_GLASSES) return; // deviceId 콜백만 처리하며 자동 촬영하지 않는다.
        if (code == REQ_PHOTOS) askPhoto();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results, int deviceId) {
        if (code != REQ_GLASSES) {
            super.onRequestPermissionsResult(code, permissions, results, deviceId);
            return;
        }
        Glasses g = Glasses.find(this);
        if (g != null && g.deviceId == deviceId && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED && g.allowed()) {
            toast("글라스 카메라 권한을 허용했습니다. 다시 '한 장 찍기'를 누르세요.");
        } else {
            toast("글라스 카메라 권한 또는 연결이 없습니다. 글라스 버튼이나 사진 고르기를 사용하세요.");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_PICK || result != RESULT_OK || data == null) return;
        List<Uri> chosen = new ArrayList<>();
        ClipData clip = data.getClipData();
        for (int i = 0; clip != null && i < clip.getItemCount() && i < MAX_PHOTOS; i++) {
            chosen.add(clip.getItemAt(i).getUri());
        }
        if (chosen.isEmpty() && data.getData() != null) chosen.add(data.getData());
        if (!chosen.isEmpty()) send(chosen);
    }

    // ---------- 화면 ----------

    /** 연결된 블루투스 소리 장치 이름. 없으면 null. */
    static String soundName(AudioManager audio) {
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            // 26, 27은 BLE 헤드셋과 스피커
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || t == 26 || t == 27) {
                return String.valueOf(d.getProductName());
            }
        }
        return null;
    }

    private void showStatus() {
        if (status == null) return;
        String sound = soundName(audio);
        boolean glasses = Glasses.find(this) != null;
        status.setText(sound != null ? "소리 연결: " + sound
                : glasses ? "글라스는 연결됨, 소리 연결 안 됨" : "글라스 소리 연결 안 됨");
        status.setTextColor(sound != null ? Ui.INK : Ui.RED);
    }

    private LinearLayout choices(String[] names, int selected, int color, IntConsumer choose) {
        LinearLayout row = new LinearLayout(this);
        row.setBackground(ui.shape(Ui.SOFT, ui.dp(16)));
        row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        for (int i = 0; i < names.length; i++) {
            int index = i;
            boolean on = i == selected;
            Button b = ui.button(names[i], 14, on ? Color.WHITE : Ui.SOFT, on ? color : Ui.GRAY, ui.dp(12),
                    () -> choose.accept(index));
            b.setSelected(on);
            b.setSingleLine(true);
            // 글자 크기를 크게 쓰는 폰에서도 칸 안에 들어가게 한다.
            b.setTextSize(TypedValue.COMPLEX_UNIT_DIP,
                    (names.length > 4 ? 13 : 14) * Math.min(1.1f, getResources().getConfiguration().fontScale));
            b.setPadding(0, 0, 0, 0);
            row.addView(b, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        }
        return row;
    }

    private String hint() {
        if (ai == Ai.GPT) return "ChatGPT 음성 대화를 엽니다";
        if (DotCallService.isOn()) return ai == Ai.DOT ? "닷과 바로 통화합니다" : ai.title + " 음성 대화를 엽니다";
        return ai == Ai.DOT ? "열린 화면에서 전화 버튼을 누르세요" : "열린 화면에서 음성 버튼을 누르세요";
    }

    private void draw() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(24));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        status = ui.text("", 16, Ui.INK, false);
        top.addView(status, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ui.dp(68), ui.dp(48));
        gap.rightMargin = ui.dp(8);
        top.addView(ui.button("기록", 15, Ui.SOFT, Ui.INK, ui.dp(22),
                () -> startActivity(new Intent(this, HistoryActivity.class))), gap);
        top.addView(ui.button("설정", 15, Ui.SOFT, Ui.INK, ui.dp(22),
                () -> startActivity(new Intent(this, SettingsActivity.class))),
                new LinearLayout.LayoutParams(ui.dp(68), ui.dp(48)));
        column.addView(top, Ui.size(Ui.MATCH, Ui.WRAP, 0));

        String update = Updater.ready(this);
        if (update != null) {
            String label = Updater.message.isEmpty() ? "새 버전 " + update + " 설치" : Updater.message;
            column.addView(ui.button(label, 15, Ui.BLUE, Color.WHITE, ui.dp(14), this::installUpdate),
                    Ui.size(Ui.MATCH, ui.dp(48), ui.dp(12)));
        }

        String[] names = new String[Ai.values().length];
        for (int i = 0; i < names.length; i++) names[i] = Ai.values()[i].title;
        column.addView(choices(names, ai.ordinal(), ai.color, i -> {
            ai = Ai.values()[i];
            store.ai(ai);
            draw();
        }), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));

        column.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(20), 1));

        // 접은 화면, 펼친 화면, 가로 화면에서 모두 원이 잘리지 않게 한다.
        int height = getResources().getConfiguration().screenHeightDp;
        int circle = ui.dp(Math.max(150, Math.min(250, height * 0.32f)));
        column.addView(ui.button(ai == Ai.DOT ? "통화하기" : "말하기", 28, ai.color, Color.WHITE, circle / 2f,
                this::talk), Ui.size(circle, circle, 0));
        TextView hint = ui.text(hint(), 17, Ui.INK, false);
        hint.setGravity(Gravity.CENTER);
        column.addView(hint, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));

        column.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(20), 1));

        String[] asks = new String[Store.QUESTION_COUNT + 1];
        for (int i = 0; i < Store.QUESTION_COUNT; i++) asks[i] = store.questionName(i);
        asks[Store.VOICE] = "말로";
        column.addView(choices(asks, store.question(), Ui.INK, this::chooseQuestion), Ui.size(Ui.MATCH, Ui.WRAP, 0));
        LinearLayout photo = new LinearLayout(this);
        photo.addView(ui.button(store.question() == Store.VOICE ? "찍고 말로 묻기" : "글라스 사진으로 묻기", 18, Ui.INK, Color.WHITE, ui.dp(20), this::askPhoto),
                new LinearLayout.LayoutParams(0, ui.dp(64), 1));
        LinearLayout.LayoutParams side = new LinearLayout.LayoutParams(ui.dp(88), ui.dp(64));
        side.leftMargin = ui.dp(8);
        photo.addView(ui.button("여러 장", 16, Ui.SOFT, Ui.INK, ui.dp(20), this::askPages), side);
        column.addView(photo, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(10)));

        boolean auto = AutoAsk.on(this);
        String label = auto ? "자동 질문 중 (" + DateFormat.getTimeInstance(DateFormat.SHORT)
                .format(new Date(AutoAsk.until(this))) + "까지) 끄기" : "찍으면 자동 질문 켜기";
        column.addView(ui.button(label, 16, auto ? Ui.BLUE : Ui.SOFT, auto ? Color.WHITE : Ui.INK, ui.dp(16),
                this::toggleAuto), Ui.size(Ui.MATCH, ui.dp(52), ui.dp(8)));

        ui.show(column);
        showStatus();
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            toast("설정 화면을 열지 못했습니다.");
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
