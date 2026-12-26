package kr.glassai.app;

import android.content.Context;
import android.provider.Settings;

/** Do not run two versions of the accessibility automation at the same time. */
final class LegacyGuard {
    private LegacyGuard() {}
    static boolean active(Context c) {
        try {
            String enabled = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            for (String service : enabled.split(":")) {
                if (service.startsWith("kr.glassai.app/")) return true;
            }
            return false;
        } catch (RuntimeException e) { return true; }
    }
}
