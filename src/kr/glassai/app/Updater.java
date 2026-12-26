package kr.glassai.app;

import android.content.Context;
import android.content.Intent;

/** Next has no update endpoint until a separately signed feed is authorized. */
public final class Updater {
    static volatile int visible;
    static volatile String message = "Next 업데이트 경로 준비 중";
    static Runnable refresh;
    static boolean enabled(Context c) { return false; }
    static void enable(Context c, boolean on) { }
    static boolean allowed(Context c) { return false; }
    static String ready(Context c) { return null; }
    static Intent allowScreen(Context c) { return new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", c.getPackageName(), null)); }
    static void onOpen(Context c) { }
    static void inBackground(Context c, Runnable done) { done.run(); }
    static void now(Context c) { }
}
