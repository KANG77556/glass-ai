package kr.glassai.app;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 사용자가 말하기, 사진 자동 전송, 버튼 가르치기를 눌렀을 때만 해당 AI 앱의 화면을 살펴본다.
 * 버튼은 한 번만 누르고, 이름이 겹치거나 앱에서 나가면 누르지 않는다.
 * 닷 통화의 원리는 공개 소스 Dot Voice(MIT)를 참고했다.
 */
public class DotCallService extends AccessibilityService {
    private static final Set<String> TAB = set("dot", "dots", "닷", "닷츠");
    private static final Set<String> CALL = set("call", "voice call", "start call", "start voice call",
            "통화", "통화하기", "통화 시작", "음성 통화", "전화", "전화하기", "전화 걸기");
    private static final Set<String> VOICE = set("voice", "voice mode", "start voice mode", "use voice mode",
            "start voice", "음성", "음성 모드", "음성 모드 시작", "음성 모드 사용", "음성 대화", "음성 대화 시작",
            "gemini live", "open gemini live", "start gemini live", "live", "gemini live 열기", "gemini live 시작");
    private static final Set<String> SEND = set("send", "send message", "send prompt", "submit",
            "보내기", "전송", "메시지 보내기", "메시지 전송", "프롬프트 보내기", "제출");

    private static DotCallService instance;
    /** 실패했을 때 진단용으로 남기는 짧은 버튼 이름. */
    static String lastLabels = "";
    /** 가르치기 중에 마지막으로 본 버튼 이름. */
    static List<String> seen = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int kind;
    private Ai ai;
    private String learned = "";
    private String watching;
    private long startedAt;
    private long readySince;
    private boolean entered;
    private boolean tabClicked;
    private boolean active;

    private static final class Item {
        final String label;
        final AccessibilityNodeInfo node;
        final boolean described;

        Item(String label, AccessibilityNodeInfo node, boolean described) {
            this.label = label;
            this.node = node;
            this.described = described;
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            boolean again;
            try {
                again = watching != null ? watch() : step();
            } catch (RuntimeException e) {
                again = false;
                if (watching == null) failed();
            }
            active = again;
            if (again) handler.postDelayed(this, watching != null ? 500 : 200);
        }
    };

    /** 버튼을 찾는 중이거나 가르치는 중. 이때는 업데이트를 미룬다. */
    static boolean busy() {
        return instance != null && instance.active;
    }

    static boolean isOn() {
        return instance != null;
    }

    /** 앱을 연 직후에 부른다. 권한이 꺼져 있으면 아무 일도 하지 않는다. */
    static void press(int kind, Ai ai) {
        DotCallService s = instance;
        if (s == null) return;
        s.handler.removeCallbacks(s.tick);
        s.kind = kind;
        s.ai = ai;
        s.learned = new Store(s).learned(kind, ai);
        s.watching = null;
        s.startedAt = SystemClock.elapsedRealtime();
        s.readySince = 0;
        s.entered = false;
        s.tabClicked = false;
        s.active = true;
        s.handler.postDelayed(s.tick, 400);
    }

    /** 가르치기: 최대 2분 동안 해당 앱의 버튼 이름만 모은다. */
    static void teach(String pkg) {
        DotCallService s = instance;
        if (s == null) return;
        s.handler.removeCallbacks(s.tick);
        s.watching = pkg;
        s.startedAt = SystemClock.elapsedRealtime();
        seen = new ArrayList<>();
        s.active = true;
        s.handler.postDelayed(s.tick, 500);
    }

    static List<String> finishTeaching() {
        DotCallService s = instance;
        if (s != null) {
            s.handler.removeCallbacks(s.tick);
            s.watching = null;
            s.active = false;
        }
        List<String> found = seen;
        seen = new ArrayList<>();
        return found;
    }

    private boolean watch() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && watching.equals(String.valueOf(root.getPackageName()))) {
            Set<String> names = new LinkedHashSet<>();
            for (Item i : scan(root)) if (names.size() < 40 && clickable(i.node) != null) names.add(i.label);
            if (!names.isEmpty()) seen = new ArrayList<>(names);
        }
        return SystemClock.elapsedRealtime() - startedAt < 120_000;
    }

    /** 계속 살펴봐야 하면 true. */
    private boolean step() {
        long elapsed = SystemClock.elapsedRealtime() - startedAt;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        boolean inside = root != null && ai.pkg.equals(String.valueOf(root.getPackageName()));
        // 사진은 올라가는 시간이 있어 조금 더 기다린다.
        if (elapsed >= (kind == Store.SEND ? 30_000 : 18_000)) {
            if (inside) failed();
            return false;
        }
        if (root == null) return true;
        if (!inside) return !entered; // 도중에 앱에서 나가면 취소한다.
        entered = true;

        List<Item> items = scan(root);
        lastLabels = names(items);
        AccessibilityNodeInfo mine = only(items, learned.isEmpty() ? set() : set(learned), false);

        if (kind == Store.SEND) {
            AccessibilityNodeInfo send = mine != null ? mine : only(items, SEND, true);
            if (send == null) {
                readySince = 0;
                return true;
            }
            // 사진이 붙기 전에 질문만 먼저 보내지 않도록 버튼이 잠시 유지되는지 본다.
            if (readySince == 0) readySince = elapsed;
            if (elapsed - readySince < 2_000) return true;
            return finish(send);
        }

        if (ai != Ai.DOT) {
            if (elapsed < 1_500) return true;
            AccessibilityNodeInfo voice = mine != null ? mine : only(items, VOICE, true);
            return voice == null || finish(voice);
        }

        AccessibilityNodeInfo tab = null;
        for (Item i : items) {
            if (i.described && TAB.contains(i.label)) {
                tab = i.node;
                break;
            }
        }
        boolean onDot = tab != null && selected(tab);
        AccessibilityNodeInfo call = only(items, CALL, true);
        if (mine != null && (onDot || elapsed > 2_500)) return finish(mine);
        // 닷 화면임을 확인했거나, 탭 이름을 못 찾은 채 화면이 안정된 경우에만 누른다.
        if (call != null && (onDot || (tab == null && elapsed > 4_000))) return finish(call);
        if (tab != null && !onDot && !tabClicked && elapsed > 1_300) {
            tabClicked = true;
            click(tab);
        }
        return true;
    }

    private boolean finish(AccessibilityNodeInfo node) {
        if (click(node)) lastLabels = "";
        else failed();
        return false;
    }

    private void failed() {
        String what = kind == Store.SEND ? "전송 버튼" : ai == Ai.DOT ? "통화 버튼" : "음성 버튼";
        Toast.makeText(this, what + "을 찾지 못했습니다. 직접 누른 뒤 글라스 AI 설정에서 버튼을 가르쳐 주세요.",
                Toast.LENGTH_LONG).show();
    }

    // ---------- 화면 읽기 ----------

    private static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    private static List<Item> scan(AccessibilityNodeInfo root) {
        List<Item> out = new ArrayList<>();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        for (int n = 0; n < 600 && !queue.isEmpty(); n++) {
            AccessibilityNodeInfo node = queue.poll();
            if (node.isVisibleToUser() && node.isEnabled() && !node.isEditable()) {
                add(out, node.getContentDescription(), node, true);
                add(out, node.getText(), node, false);
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return out;
    }

    private static void add(List<Item> out, CharSequence s, AccessibilityNodeInfo node, boolean described) {
        if (s == null) return;
        String label = s.toString().trim().toLowerCase(Locale.ROOT);
        if (!label.isEmpty() && label.length() <= 24) out.add(new Item(label, node, described));
    }

    /** 이름이 맞고 누를 수 있는 버튼이 정확히 하나일 때만 돌려준다. */
    private static AccessibilityNodeInfo only(List<Item> items, Set<String> names, boolean describedOnly) {
        AccessibilityNodeInfo found = null;
        for (Item i : items) {
            if (!names.contains(i.label) || (describedOnly && !i.described)) continue;
            AccessibilityNodeInfo target = clickable(i.node);
            if (target == null) continue;
            if (found != null && !found.equals(target)) return null;
            found = target;
        }
        return found;
    }

    private static String names(List<Item> items) {
        Set<String> s = new LinkedHashSet<>();
        for (Item i : items) if (i.described && i.label.length() <= 16 && s.size() < 30) s.add(i.label);
        return s.toString();
    }

    private static boolean selected(AccessibilityNodeInfo node) {
        for (int i = 0; i < 5 && node != null; i++) {
            if (node.isSelected()) return true;
            node = node.getParent();
        }
        return false;
    }

    private static AccessibilityNodeInfo clickable(AccessibilityNodeInfo node) {
        for (int i = 0; i < 7 && node != null; i++) {
            if (node.isClickable()) return node;
            node = node.getParent();
        }
        return null;
    }

    private static boolean click(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo target = clickable(node);
        return target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
