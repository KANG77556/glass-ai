package kr.glassai.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 새 버전을 확인해 앱을 쓰지 않을 때 조용히 설치한다. 폰이 확인을 요구하면 첫 화면에 설치 버튼을 남긴다.
 * 파일 검사값, 앱 이름, 버전을 확인하고, 서명이 다른 APK는 안드로이드가 설치를 거부한다.
 */
public final class Updater extends BroadcastReceiver {
    static final String BASE = "https://raw.githubusercontent.com/KANG77556/glass-ai/main/release/";
    private static final String TAG = "GlassAI";
    private static final long INTERVAL = 6 * 3_600_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean busy;
    private static long tried;
    /** 화면에 보이는 우리 앱의 화면 수. */
    static volatile int visible;
    static volatile String message = "";
    static Runnable refresh;

    static boolean enabled(Context c) {
        return !new Store(c).flag("noAutoUpdate");
    }

    static void enable(Context c, boolean on) {
        new Store(c).flag("noAutoUpdate", !on);
        if (on) UpdateJob.schedule(c);
        else UpdateJob.cancel(c);
    }

    /** '출처를 알 수 없는 앱 설치'를 허용했는지. 이것이 있어야 조용히 설치된다. */
    static boolean allowed(Context c) {
        try {
            return (Boolean) PackageManager.class.getMethod("canRequestPackageInstalls").invoke(c.getPackageManager());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    static Intent allowScreen(Context c) {
        return new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES",
                Uri.fromParts("package", c.getPackageName(), null));
    }

    static PackageInfo self(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 설치를 기다리는 새 버전 이름. 없으면 null. */
    static String ready(Context c) {
        Store s = new Store(c);
        return s.number("updateCode", 0) > self(c).versionCode ? s.note("updateName") : null;
    }

    /** 앱을 열었을 때. 자주 열어도 6시간에 한 번만 확인한다. */
    static void onOpen(Context c) {
        if (!enabled(c)) return;
        UpdateJob.schedule(c);
        long since = System.currentTimeMillis() - new Store(c).number("updateChecked", 0);
        // 인터넷이 안 될 때 화면을 켤 때마다 다시 시도하지 않게 10분은 쉰다.
        long now = android.os.SystemClock.elapsedRealtime();
        if (since >= 0 && since <= INTERVAL || tried != 0 && now - tried < 600_000) return;
        tried = now;
        run(c, false, null);
    }

    /** 예약 작업에서. 끝나면 done을 부른다. */
    static void inBackground(Context c, Runnable done) {
        if (enabled(c)) run(c, false, done);
        else done.run();
    }

    static void now(Context c) {
        run(c, true, null);
    }

    private static void run(Context context, boolean manual, Runnable done) {
        if (busy) {
            if (done != null) done.run();
            return;
        }
        busy = true;
        Context c = context.getApplicationContext();
        if (manual) say("확인하는 중");
        new Thread(() -> {
            try {
                check(c, manual);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "update", e);
                if (manual) say(reason(e));
            } finally {
                busy = false;
                if (done != null) MAIN.post(done);
            }
        }, "update").start();
    }

    private static void check(Context c, boolean manual) throws IOException {
        UpdateFeed feed = UpdateFeed.fetch(BASE);
        Store s = new Store(c);
        s.saveNumber("updateChecked", System.currentTimeMillis());
        if (feed.code <= self(c).versionCode) {
            if (manual) say("최신 버전입니다");
            return;
        }
        s.saveNumber("updateCode", feed.code);
        s.note("updateName", feed.name);
        s.note("updateNotes", feed.notes);
        if (!allowed(c) || blocked(manual)) {
            say("");
            if (allowed(c)) UpdateJob.soon(c); // 앱을 다 쓴 뒤 설치한다.
            return;
        }
        if (manual) say(feed.name + " 설치 중, 끝나면 앱이 닫힙니다");
        File apk = new File(c.getCacheDir(), "update.apk");
        try {
            feed.download(BASE, apk);
            PackageInfo p = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
            if (p == null || !p.packageName.equals(c.getPackageName()) || p.versionCode != feed.code) {
                throw new IOException("다른 앱 파일");
            }
            if (blocked(manual)) { // 받는 사이에 앱을 열었다.
                say("");
                UpdateJob.soon(c);
                return;
            }
            install(c, apk, manual);
        } finally {
            if (!apk.delete()) Log.w(TAG, "cache");
        }
    }

    /** 설치하면 앱이 잠시 꺼지므로 앱을 보는 중이거나 버튼을 누르는 중이면 미룬다. */
    private static boolean blocked(boolean manual) {
        return DotCallService.busy() || Speaker.speaking() || (!manual && (visible > 0 || AutoAsk.running()));
    }

    private static void install(Context c, File apk, boolean manual) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        try { // 자기 자신을 업데이트할 때 확인 창을 생략하도록 요청한다. 2 = USER_ACTION_NOT_REQUIRED
            PackageInstaller.SessionParams.class.getMethod("setRequireUserAction", int.class).invoke(params, 2);
        } catch (ReflectiveOperationException e) {
            Log.i(TAG, "update needs confirmation");
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("app", 0, apk.length())) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                session.fsync(out);
            }
            Intent result = new Intent(c, Updater.class).putExtra("manual", manual);
            // 설치 결과를 시스템이 채워 넣어야 하므로 변경 가능해야 한다. 0x02000000 = FLAG_MUTABLE
            session.commit(PendingIntent.getBroadcast(c, id, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | 0x02000000).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            if (enabled(c)) UpdateJob.schedule(c);
            return;
        }
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        boolean manual = i.getBooleanExtra("manual", false);
        if (status == PackageInstaller.STATUS_SUCCESS) return;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (manual && ask != null && visible > 0) {
                say("폰의 설치 확인 창에서 '업데이트'를 누르세요");
                c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            // 뒤에서 확인 창을 띄울 수 없으니 접고, 첫 화면의 설치 버튼에 맡긴다.
            try {
                c.getPackageManager().getPackageInstaller()
                        .abandonSession(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0));
            } catch (RuntimeException e) {
                Log.w(TAG, "abandon", e);
            }
            say("");
            return;
        }
        Log.w(TAG, "install " + status + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (manual) {
            say(status == PackageInstaller.STATUS_FAILURE_ABORTED ? "설치를 취소했습니다"
                    : status == PackageInstaller.STATUS_FAILURE_BLOCKED
                    ? "폰이 설치를 막았습니다. 보안 위험 자동 차단을 확인하세요" : "설치하지 못했습니다 (" + status + ")");
        }
    }

    private static String reason(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.equals("서버 응답 404")) return "아직 올라온 버전이 없습니다";
        if (e instanceof java.net.UnknownHostException) return "인터넷 연결을 확인하세요";
        return "업데이트하지 못했습니다: " + m;
    }

    private static void say(String s) {
        MAIN.post(() -> {
            message = s;
            if (refresh != null && visible > 0) refresh.run();
        });
    }
}
