package kr.glassai.app;
final class LegacyGuard {
    static boolean enabled;
    static boolean active(android.content.Context ignored) { return enabled; }
}
