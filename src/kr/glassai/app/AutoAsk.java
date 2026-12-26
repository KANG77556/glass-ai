package kr.glassai.app;

import android.app.KeyguardManager;
import android.content.ContentUris;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.util.Log;

import java.util.Collections;

/**
 * 켜 둔 동안 글라스로 찍은 사진을 바로 AI에 묻는다. 정한 시간이 지나면 저절로 꺼진다.
 * 뒤에서 AI 앱을 열 수 있는 접근성 서비스 안에서만 돈다.
 */
final class AutoAsk {
    private static AutoAsk running;

    private final Context c;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private final Runnable end = this::expire;
    private final ContentObserver observer = new ContentObserver(handler) {
        @Override
        public void onChange(boolean self) {
            handler.removeCallbacks(tick);
            handler.post(tick);
        }
    };
    private PowerManager.WakeLock screen;
    private PhotoWatch watch;
    private int tries;

    private AutoAsk(Context c) {
        this.c = c;
    }

    static long until(Context c) {
        long t = new Store(c).number("autoUntil", 0);
        return t > System.currentTimeMillis() ? t : 0;
    }

    static boolean on(Context c) {
        return running != null && until(c) > 0;
    }

    static boolean running() {
        return running != null;
    }

    static int minutes(Context c) {
        return (int) new Store(c).number("autoMinutes", 30);
    }

    /** 접근성 서비스가 켜질 때마다 부른다. 남은 시간이 있으면 이어서 한다. */
    static void attach(Context service) {
        detach();
        if (LegacyGuard.active(service) || until(service) == 0) return;
        running = new AutoAsk(service);
        running.start();
    }

    static void detach() {
        if (running != null) running.release();
        running = null;
    }

    static void turnOn(Context c) {
        new Store(c).saveNumber("autoUntil", System.currentTimeMillis() + minutes(c) * 60_000L);
        DotCallService.attachAuto();
    }

    static void turnOff(Context c) {
        new Store(c).saveNumber("autoUntil", 0);
        detach();
    }

    @SuppressWarnings("deprecation")
    private void start() {
        long left = until(c) - System.currentTimeMillis();
        long[] newest = MainActivity.newestPhoto(c);
        watch = new PhotoWatch(System.currentTimeMillis(), newest == null ? -1 : newest[0]);
        c.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer);
        // 화면이 꺼지면 잠겨서 AI 앱을 열 수 없으므로 어둡게 켜 둔다.
        screen = ((PowerManager) c.getSystemService(Context.POWER_SERVICE))
                .newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "glassai:auto");
        screen.acquire(left);
        handler.postDelayed(end, left);
    }

    private void release() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(end);
        c.getContentResolver().unregisterContentObserver(observer);
        if (screen != null && screen.isHeld()) screen.release();
    }

    private void expire() {
        turnOff(c);
        Speaker.say(c, "자동 질문을 껐습니다.");
    }

    private void tick() {
        if (LegacyGuard.active(c)) { turnOff(c); return; }
        long[] newest = MainActivity.newestPhoto(c);
        if (newest == null || newest[0] == watch.baseline) return;
        if (MainActivity.collecting) { // 화면에서 직접 찍는 중이면 그쪽에 맡긴다.
            skip(newest);
            return;
        }
        if (watch.check(newest, System.currentTimeMillis()) != PhotoWatch.READY) {
            handler.postDelayed(tick, 700);
            return;
        }
        if (DotCallService.busy() || Speaker.speaking() || ListenActivity.active()) {
            handler.postDelayed(tick, 1000);
            return;
        }
        if (((KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE)).isKeyguardLocked()) {
            if (tries++ == 0) Speaker.say(c, "폰 잠금을 풀어 주세요.");
            if (tries < 60) handler.postDelayed(tick, 1000);
            else skip(newest);
            return;
        }
        skip(newest);
        Store store = new Store(c);
        store.saveNumber("lastSent", newest[0]);
        if (store.question() != Store.VOICE) Speaker.say(c, "물어볼게요.");
        Asker.start(c, store.ai(), Collections.singletonList(ContentUris.withAppendedId(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newest[0])), true, true, (problem, hidden) -> {
            Log.i("GlassAI", "auto " + (problem == null ? "sent" : problem));
            if (problem != null) Speaker.say(c, problem + ".");
        });
    }

    /** 이 사진까지는 끝난 것으로 보고 다음 사진을 기다린다. */
    private void skip(long[] newest) {
        tries = 0;
        watch = new PhotoWatch(newest[1] * 1000 + 5_000, newest[0]);
    }
}
