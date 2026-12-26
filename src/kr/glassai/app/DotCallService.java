package kr.glassai.app;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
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
 * 사용자가 말하기, 사진 묻기, 점검, 버튼 가르치기를 눌렀거나 자동 질문을 켜 둔 동안에만 해당 AI 앱의 화면을 살펴본다.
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

    private static final Set<String> STOP = set("stop", "stop generating", "stop streaming", "stop response",
            "중지", "생성 중지", "스트리밍 중지", "응답 중지", "답변 중지", "대답 생성 중지");
    interface Heard {
        /** 화면에서 찾은 답. 못 찾았으면 null이고 problem에 까닭이 있다. */
        void done(String text, String problem);
    }

    /** 보낸 질문의 답이 나오기를 기다리는 단계. */
    private static final int READ = 2;
    static final String MANUAL_PHOTO = "사진 직접 확인 후 수동 전송 (manual)";
    private static final long OVERLAY_GRACE_MS = 3_000;
    private static final Set<String> SYSTEM_OVERLAYS = set("android", "com.android.systemui",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller");
    private static final Set<String> ATTACHMENTS = set("remove image", "remove photo", "remove file",
            "remove attachment", "delete image", "delete photo", "delete attachment",
            "이미지 삭제", "사진 삭제", "첨부 삭제", "첨부파일 삭제", "첨부 파일 삭제", "파일 삭제");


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
    private long overlaySince = -1;
    private int expectedPhotos;
    private boolean attachmentObserved;
    private boolean submitted;
    private boolean photoFillAttempted;
    private boolean manualPhotoReady;
    private VisualPhotoProof visualPhotoProof;
    private String visualStopReason="not initialized";
    private int visualOverlayResumes;
    private String photoFillState = "";
    private String lastStage = "";
    private String lastGate = "";
    private AccessibilityNodeInfo readyButton;
    private boolean entered;
    private boolean tabClicked;
    private boolean active;
    private String question = "";
    private boolean readNext;
    private boolean aloud;
    /** 입력창에 넣을 이어진 질문. 넣고 나면 null. */
    private String typing;
    private boolean typed;
    private Heard heard;
    private boolean asked;
    private Set<String> before = new HashSet<>();
    private String answer = "";
    private long steadySince;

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
            if (LegacyGuard.active(DotCallService.this)) {
                active = false;
                watching = null;
                AutoAsk.detach();
                tell(null, "기존 글라스 AI 자동 통화를 먼저 끄세요.");
                return;
            }
            boolean again;
            try {
                again = watching != null ? watch() : step();
            } catch (RuntimeException e) {
                again = false;
                if (watching == null) failed();
            }
            active = again;
            if (!again) visualPhotoProof=null;
            if (again) handler.postDelayed(this, watching != null ? 500 : 200);
        }
    };

    /** 버튼을 찾는 중이거나 가르치는 중. 이때는 업데이트를 미룬다. */
    static boolean busy() {
        return instance != null && instance.active;
    }

    static boolean isOn() {
        return instance != null && !LegacyGuard.active(instance);
    }

    /** 앱을 연 직후에 부른다. 권한이 꺼져 있으면 아무 일도 하지 않는다. */
    static void press(int kind, Ai ai) {
        DotCallService s = instance;
        if (s == null || LegacyGuard.active(s)) return;
        Speaker.stop();
        s.tell(null, "다른 일을 시작함");
        s.readNext = false;
        s.begin(kind, ai);
    }

    /** Photo handoff: automatic send needs confirmed prompt + attachment(s) + unique send. */
    static void afterShare(Ai ai, String question, boolean send, boolean aloud, Heard heard) {
        afterShare(ai, question, send, aloud, heard, 1);
    }

    static void afterShare(Ai ai, String question, boolean send, boolean aloud, Heard heard, int photos) {
        monitor(ai, question, send, aloud, heard, Math.max(1, photos), null);
    }

    static void afterTextShare(Ai ai, String question, boolean send, boolean aloud, Heard heard) {
        monitor(ai, question, send, aloud, heard, 0, null);
    }

    static void afterShareVisual(Ai ai, String question, boolean send, boolean aloud, Heard heard, int photos, VisualPhotoProof visual) {
        monitor(ai, question, send, aloud, heard, Math.max(1, photos), visual);
    }

    private static void monitor(Ai ai, String question, boolean send, boolean aloud, Heard heard, int photos, VisualPhotoProof visual) {
        DotCallService s = instance;
        boolean read = aloud || heard != null;
        if (s == null || LegacyGuard.active(s) || (!send && !read)) return;
        s.tell(null, "다른 일을 시작함");
        s.heard = heard;
        s.aloud = aloud;
        s.question = plain(question);
        s.readNext = send && read;
        s.asked = false;
        s.before = new HashSet<>();
        s.answer = "";
        s.begin(send ? Store.SEND : READ, ai);
        s.expectedPhotos = photos;
        s.visualPhotoProof = send && photos == 1 ? visual : null;
        s.visualStopReason = !send ? "auto-send off" : photos != 1 ? "requires single photo" : visual == null ? "no visual source" : visual.state();
        s.stage("앱 화면 확인 대기");
        s.gate("대상 화면 확인 대기");
    }

    /** 열려 있는 대화의 입력창에 질문을 넣고 전송한 뒤 답을 읽는다. */
    static void followUp(Ai ai, String question, Heard heard) {
        afterTextShare(ai, question, true, true, heard);
        if (isOn()) instance.typing = question;
        else heard.done(null, "자동 누르기 권한이 필요함");
    }

    /** 지금 그 AI 앱 화면이 앞에 있는지. */
    static boolean isShowing(Ai ai) {
        AccessibilityNodeInfo root = instance == null ? null : instance.getRootInActiveWindow();
        return root != null && ai.pkg.equals(String.valueOf(root.getPackageName()));
    }

    private void tell(String text, String problem) {
        Heard h = heard;
        heard = null;
        if (h != null) h.done(text, problem);
    }

    static void attachAuto() {
        if (isOn()) AutoAsk.attach(instance);
    }

    private void begin(int kind, Ai ai) {
        DotCallService s = this;
        s.handler.removeCallbacks(s.tick);
        s.kind = kind;
        s.ai = ai;
        s.learned = new Store(s).learned(kind, ai);
        s.watching = null;
        s.startedAt = SystemClock.elapsedRealtime();
        s.readySince = 0;
        s.readyButton = null;
        s.expectedPhotos = 0;
        s.attachmentObserved = false;
        s.submitted = false;
        s.photoFillAttempted = false;
        s.manualPhotoReady = false;
        s.visualPhotoProof = null;
        s.visualStopReason="not initialized"; s.visualOverlayResumes=0;
        lastLabels = "";
        s.photoFillState = "not attempted";
        s.overlaySince = -1;
        s.lastStage = "";
        s.lastGate = "";
        s.entered = false;
        s.tabClicked = false;
        s.typing = null;
        s.typed = false;
        s.active = true;
        s.handler.postDelayed(s.tick, 400);
    }

    /** 가르치기: 최대 2분 동안 해당 앱의 버튼 이름만 모은다. */
    static void teach(String pkg) {
        DotCallService s = instance;
        if (s == null || LegacyGuard.active(s)) return;
        s.tell(null, "다른 일을 시작함");
        s.handler.removeCallbacks(s.tick);
        s.visualPhotoProof = null;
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
        String foreground = root == null ? "" : String.valueOf(root.getPackageName());
        boolean inside = root != null && ai.pkg.equals(foreground);
        if (expectedPhotos > 0 && !inside) {
            // Never examine another app's contents. Classify only the active root package.
            gate("target waiting, root=" + rootCategory(root, foreground) + ", visual=" + visualStatus());
            manualPhotoReady = false;
        }
        if (elapsed >= (kind == READ ? 120_000 : typing != null ? 10_000 : kind == Store.SEND ? 30_000 : 18_000)) {
            if (kind == READ && !answer.isEmpty()) found();
            else if (inside && kind == Store.SEND && expectedPhotos > 0 && !attachmentObserved) {
                if (manualPhotoReady) manual("사진과 질문을 직접 확인한 뒤 AI 앱의 보내기 버튼을 눌러 주세요. 자동 전송은 중단했습니다.", MANUAL_PHOTO);
                else manual("사진 첨부를 확인하지 못했습니다. 앱에서 사진과 질문을 확인하고 직접 전송하세요.", "첨부 확인 안 됨");
            } else if (inside) failed();
            else if (expectedPhotos > 0) manual("대상 앱 화면을 확인하지 못했습니다. 앱을 직접 열어 사진을 확인하세요.", "앱이 열리지 않음");
            else tell(null, "앱이 열리지 않음");
            return false;
        }
        if (!inside) {
            if (entered && visualPhotoProof!=null) {
                boolean knownOverlay = root!=null && SYSTEM_OVERLAYS.contains(foreground);
                if (!knownOverlay || visualPhotoProof.wasRequested()) {
                    visualStopReason = knownOverlay ? "capture invalidated by overlay" : root==null ? "unknown root invalidated" : "target departed";
                    visualPhotoProof=null;
                }
            }
            gate("target waiting, root=" + rootCategory(root, foreground) + ", visual=" + visualStatus());
            resetReady();
            if (!entered) return true;
            if (root == null || SYSTEM_OVERLAYS.contains(foreground)) {
                if (overlaySince < 0) overlaySince = elapsed;
                if (elapsed - overlaySince <= OVERLAY_GRACE_MS) {
                    stage("시스템 화면 전환 대기");
                    gate("target waiting, root=" + rootCategory(root, foreground) + ", visual=" + visualStatus());
                    return true;
                }
            }
            if (visualPhotoProof!=null) {visualPhotoProof=null;visualStopReason="overlay grace expired";}
            gate("target waiting, root="+rootCategory(root,foreground)+", visual="+visualStatus());
            stage("대상 앱 이탈 - 중단");
            tell(kind != READ || answer.isEmpty() ? null : answer, "도중에 앱에서 나감");
            return false;
        }
        if (overlaySince >= 0 && visualPhotoProof!=null && visualPhotoProof.usable()) visualOverlayResumes++;
        if (!entered || overlaySince >= 0) stage("대상 앱 화면 확인");
        entered = true;
        overlaySince = -1;

        List<Item> items = scan(root);
        if (kind == READ) return listen(root, items);
        lastLabels = names(items);
        if (typing != null) {
            AccessibilityNodeInfo box = inputBox(root, null);
            if (box == null || !type(box, typing)) return true;
            typing = null;
            typed = true;
            startedAt = SystemClock.elapsedRealtime();
            return true;
        }
        AccessibilityNodeInfo mine = only(items, learned.isEmpty() ? set() : set(learned), false);

        if (kind == Store.SEND) {
            // A taught label is not evidence of a send button. Match one exact explicit send.
            AccessibilityNodeInfo send = only(items, SEND, false);
            if (submitted) return false;
            if (expectedPhotos > 0) {
                AccessibilityNodeInfo box = inputBox(root, null);
                boolean questionMatches = box != null && !box.isShowingHintText() && box.getText() != null
                        && photoQuestionMatches(box.getText(), question);
                int proof = send == null || box == null ? 0 : photoComposerReady(root, box, send, expectedPhotos);
                int edits = editableCount(root);
                int sendCount = exactButtonCount(items, SEND);
                int markers = exactButtonCount(items, ATTACHMENTS);
                boolean empty = box != null && (box.isShowingHintText()
                        || box.getText() == null || box.getText().length() == 0);
                // Require exact local attachment evidence and a single editable, explicit send.
                // A provider may discard EXTRA_TEXT; don't overwrite existing drafts or chase
                // a share selector. One at-most-once ACTION_SET_TEXT, never clipboard/paste.
                attachmentObserved = questionMatches && proof > 0 && edits == 1 && markers == expectedPhotos;
                boolean visualEligible = !attachmentObserved && questionMatches && edits == 1
                        && sendCount == 1 && markers == 0 && expectedPhotos == 1 && visualPhotoProof != null && visualPhotoProof.usable();
                if (visualEligible) {
                    // Start only after the same semantic send button is stable for 2 seconds.
                    if (readyButton == null || !readyButton.equals(send)) {
                        readyButton=send; readySince=elapsed;
                    } else if (elapsed-readySince>=2_000) {
                        VisualPhotoProof attempt=visualPhotoProof;
                        attachmentObserved=attempt.confirm(this,root,box,send,ai.pkg,
                                () -> instance==this && active && watching==null && kind==Store.SEND && !submitted && visualPhotoProof==attempt
                                        && expectedPhotos==1 && !LegacyGuard.active(this));
                    }
                } else if (!attachmentObserved && visualPhotoProof!=null && visualPhotoProof.wasRequested()) {
                    // A changed prompt/editor/marker invalidates a pending visual transaction.
                    visualStopReason="composer changed after capture request";
                    visualPhotoProof=null;
                }
                manualPhotoReady = questionMatches && edits == 1 && sendCount == 1 && markers == 0;
                gate("대상=확인, 입력창=" + edits + ", 질문=" + (box == null ? "없음" : questionMatches ? "일치" : empty ? "빈 입력창" : "불일치")
                        + ", 첨부표식=" + markers + "/" + expectedPhotos
                        + ", 위치=" + (proof == 1 ? "구조확인" : proof == 2 ? "인접확인" : "미확인")
                        + ", 전송버튼=" + sendCount + ", 질문입력=" + photoFillState + ", " + photoShape(root, box)
                        + ", visual=" + visualStatus() + ", visualEligible=" + visualEligible + ", overlayResumes=" + visualOverlayResumes);
                if (!questionMatches && empty && !photoFillAttempted && !question.isEmpty()
                        && edits == 1 && markers == expectedPhotos && proof > 0 && sendCount == 1
                        && ai.pkg.equals(String.valueOf(box.getPackageName()))) {
                    // Reserve the attempt before action; re-read the composer on the next tick.
                    photoFillAttempted = true;
                    photoFillState = type(box, question) ? "set requested" : "set rejected";
                    resetReady();
                    return true;
                }
                if (!attachmentObserved || sendCount != 1) {
                    if (!visualEligible) resetReady();
                    stage("첨부·질문·전송 버튼 확인 대기");
                    return true;
                }
                stage("첨부와 질문 확인 - 전송 버튼 확인");
            } else if (typed) {
                AccessibilityNodeInfo draft = inputBox(root, null);
                if (draft == null || draft.getText() == null || !plain(draft.getText()).equals(question)) {
                    resetReady();
                    return true;
                }
            }
            if (send == null) {
                resetReady();
                return true;
            }
            if (readyButton == null || !readyButton.equals(send)) {
                readyButton = send;
                readySince = elapsed;
                return true;
            }
            if (elapsed - readySince < (typed ? 600 : 2_000)) return true;
            Set<String> old = new HashSet<>();
            for (Line l : lines(root)) old.add(l.text);
            // At most one click, even when the target subsequently disappears.
            submitted = true;
            visualPhotoProof = null;
            if (!click(send)) {
                failed();
                return false;
            }
            lastLabels = "";
            stage("전송 버튼 1회 클릭 - 답변 확인 대기");
            if (!readNext) return false;
            readNext = false;
            before = old;
            asked = true;
            kind = READ;
            startedAt = SystemClock.elapsedRealtime();
            return true;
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

    static boolean safeSendLabel(String label) {
        return label != null && SEND.contains(label.trim().toLowerCase(Locale.ROOT));
    }

    private void resetReady() {
        readySince = 0;
        readyButton = null;
    }

    private void stage(String stage) {
        if (ai != null && !stage.equals(lastStage)) {
            lastStage = stage;
            new Store(this).note("shareStage_" + ai.name(), stage);
        }
    }

    private void manual(String message, String problem) {
        stage(problem);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        tell(null, problem);
    }

    private void gate(String info) {
        if (ai != null && !info.equals(lastGate)) {
            lastGate = info;
            new Store(this).note("sendGate_" + ai.name(), info);
        }
    }

    private String visualStatus() {
        return visualPhotoProof==null ? visualStopReason : visualPhotoProof.state();
    }

    private static String rootCategory(AccessibilityNodeInfo root, String foreground) {
        if (root == null) return "no-root";
        if (SYSTEM_OVERLAYS.contains(foreground)) return "system-overlay";
        if ("com.google.android.googlequicksearchbox".equals(foreground)) return "google-host";
        return "other-app";
    }

    // Diagnostics only. Neither an image-looking class nor a nearby icon verifies an
    // attachment. Record only class counts in a bounded composer band, no labels/IDs/coordinates.
    private static String photoShape(AccessibilityNodeInfo root, AccessibilityNodeInfo box) {
        if (box == null) return "composer-shape=unknown";
        Rect draft = new Rect();
        box.getBoundsInScreen(draft);
        int h = draft.bottom - draft.top;
        if (h <= 0) return "composer-shape=unknown";
        int images=0, buttons=0, described=0;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        for (int n=0; n<600 && !queue.isEmpty(); n++) {
            AccessibilityNodeInfo node=queue.poll();
            if (node.isVisibleToUser() && node.isEnabled() && !node.isEditable()) {
                Rect r=new Rect(); node.getBoundsInScreen(r);
                if (r.bottom>r.top && r.bottom>=draft.top-3*h && r.top<=draft.bottom+h) {
                    String cls=String.valueOf(node.getClassName());
                    if ("android.widget.ImageView".equals(cls)) images++;
                    else if ("android.widget.ImageButton".equals(cls)) buttons++;
                    if (node.getContentDescription()!=null && node.getContentDescription().length()>0) described++;
                }
            }
            for (int i=0;i<node.getChildCount();i++) {
                AccessibilityNodeInfo child=node.getChild(i);
                if (child!=null) queue.add(child);
            }
        }
        return "nearImages="+images+", nearImageButtons="+buttons+", described="+described;
    }

    /** U+FFFC is a platform inline object placeholder, never a text prompt character. */
    private static boolean photoQuestionMatches(CharSequence actual, String expected) {
        return plain(actual.toString().replace("\uFFFC", "")).equals(expected);
    }

    private static int exactButtonCount(List<Item> items, Set<String> labels) {
        Set<AccessibilityNodeInfo> unique = new HashSet<>();
        for (Item item : items) if (labels.contains(item.label)) {
            AccessibilityNodeInfo target = clickable(item.node);
            if (target != null && target.isVisibleToUser() && target.isEnabled()) unique.add(target);
        }
        return unique.size();
    }

    private static int editableCount(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int count = 0;
        for (int n = 0; n < 600 && !queue.isEmpty(); n++) {
            AccessibilityNodeInfo node = queue.poll();
            if (node.isEditable() && node.isVisibleToUser() && node.isEnabled()) count++;
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return count;
    }

    /** 1 = nested composer, 2 = flat composer with exact local semantics, 0 = unverified. */
    private static int photoComposerReady(AccessibilityNodeInfo root, AccessibilityNodeInfo box,
                                           AccessibilityNodeInfo send, int count) {
        AccessibilityNodeInfo ancestor = box.getParent();
        for (int depth = 0; depth < 4 && ancestor != null && !ancestor.equals(root); depth++) {
            if (containsNode(ancestor, send)) {
                Set<AccessibilityNodeInfo> markers = new HashSet<>();
                for (Item item : scan(ancestor)) if (item.described && ATTACHMENTS.contains(item.label)) {
                    AccessibilityNodeInfo target = clickable(item.node);
                    if (target != null && target.isVisibleToUser() && target.isEnabled()) markers.add(target);
                }
                if (markers.size() >= count) return 1;
            }
            ancestor = ancestor.getParent();
        }
        // Some Compose/WebView trees flatten the composer. Require just one editable,
        // explicit unique send and explicit removable attachment chips in the same small band.
        // Do not use history images, unlabeled icons or guessed coordinates.
        if (editableCount(root) != 1 || !root.equals(box.getParent()) || !root.equals(send.getParent())) return 0;
        Rect draft = new Rect(), button = new Rect();
        box.getBoundsInScreen(draft);
        send.getBoundsInScreen(button);
        int draftHeight = draft.bottom - draft.top, buttonHeight = button.bottom - button.top;
        if (draftHeight <= 0 || buttonHeight <= 0 || buttonHeight > 3 * draftHeight) return 0;
        int height = Math.max(draftHeight, buttonHeight);
        if (height <= 0 || button.bottom < draft.top - height || button.top > draft.bottom + height) return 0;
        Set<AccessibilityNodeInfo> markers = new HashSet<>();
        for (Item item : scan(root)) if (item.described && ATTACHMENTS.contains(item.label)) {
            AccessibilityNodeInfo target = clickable(item.node);
            if (target == null || !root.equals(target.getParent()) || !target.isVisibleToUser() || !target.isEnabled()) continue;
            Rect chip = new Rect();
            item.node.getBoundsInScreen(chip);
            if (chip.bottom > chip.top && chip.bottom >= draft.top - 3 * height && chip.top <= draft.bottom + height) {
                markers.add(target);
            }
        }
        return markers.size() >= count ? 2 : 0;
    }

    private static boolean containsNode(AccessibilityNodeInfo root, AccessibilityNodeInfo wanted) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        for (int n = 0; n < 600 && !queue.isEmpty(); n++) {
            AccessibilityNodeInfo node = queue.poll();
            if (node.equals(wanted)) return true;
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return false;
    }

    private boolean finish(AccessibilityNodeInfo node) {
        if (click(node)) lastLabels = "";
        else failed();
        return false;
    }

    // ---------- 답 읽기 ----------

    /** 질문 아래에 새로 생긴 글자가 더 늘어나지 않으면 답이 끝난 것으로 보고 읽는다. */
    private boolean listen(AccessibilityNodeInfo root, List<Item> items) {
        long now = SystemClock.elapsedRealtime();
        List<Line> lines = lines(root);
        int below = Integer.MIN_VALUE;
        for (Line l : lines) if (isQuestion(l.text)) below = Math.max(below, l.bottom);
        if (!asked) { // 사용자가 전송을 직접 누를 때까지 기다린다.
            if (below == Integer.MIN_VALUE || writing(root)) {
                before = new HashSet<>();
                for (Line l : lines) before.add(l.text);
                return true;
            }
            asked = true;
            startedAt = now;
        }
        StringBuilder s = new StringBuilder();
        for (Line l : lines) {
            if (before.contains(l.text) || isQuestion(l.text) || l.top < below - 4 || !worthReading(l)) continue;
            if (s.length() > 0) s.append('\n');
            s.append(l.text);
        }
        String seenNow = s.toString();
        if (!seenNow.equals(answer)) {
            answer = seenNow;
            steadySince = now;
            return true;
        }
        if (answer.isEmpty()) return true;
        boolean growing = false;
        for (Item i : items) if (i.described && STOP.contains(i.label)) growing = true;
        if (now - steadySince < (growing ? 12_000 : 2_500)) return true;
        found();
        return false;
    }

    private void found() {
        String text = answer;
        answer = "";
        Log.i("GlassAI", "read " + text.length());
        new Store(this).note("readResult", text.length() + "자 찾음");
        stage("답변 확인 완료");
        if (aloud) Speaker.say(this, text);
        tell(text, null);
    }

    private boolean isQuestion(String text) {
        // 짧은 질문은 답의 첫머리와 겹칠 수 있어 똑같을 때만 질문으로 본다. '왜'와 '왜냐하면'
        return question.length() > 20 ? text.startsWith(question.substring(0, 20))
                : !question.isEmpty() && text.equals(question);
    }

    /** 입력창에 질문이 아직 남아 있는지. */
    private boolean writing(AccessibilityNodeInfo node) {
        if (node.isEditable() && node.getText() != null && isQuestion(plain(node.getText()))) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null && writing(child)) return true;
        }
        return false;
    }

    /** 화면에서 가장 아래에 있는 입력창. */
    private static AccessibilityNodeInfo inputBox(AccessibilityNodeInfo node, AccessibilityNodeInfo best) {
        if (node.isEditable() && node.isVisibleToUser() && node.isEnabled()) {
            if (best == null || top(node) >= top(best)) best = node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) best = inputBox(child, best);
        }
        return best;
    }

    private static int top(AccessibilityNodeInfo node) {
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return r.top;
    }

    private static boolean type(AccessibilityNodeInfo box, String text) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    private static boolean worthReading(Line l) {
        String t = l.text;
        if (t.length() < 2 || (l.button && t.length() < 15)) return false;
        if (t.length() < 20 && t.matches(".*(중|…|\\.\\.\\.)$")) return false; // '생각 중' 같은 진행 표시
        return !(t.contains("실수") && t.contains("수 있")) && !t.contains("can make mistakes");
    }

    private static final class Line {
        final String text;
        final int top;
        final int bottom;
        final boolean button;

        Line(String text, Rect r, boolean button) {
            this.text = text;
            this.top = r.top;
            this.bottom = r.bottom;
            this.button = button;
        }
    }

    private static List<Line> lines(AccessibilityNodeInfo root) {
        List<Line> out = new ArrayList<>();
        collect(root, out, 0);
        out.sort((a, b) -> Integer.compare(a.top, b.top));
        return out;
    }

    private static void collect(AccessibilityNodeInfo node, List<Line> out, int depth) {
        if (depth > 60 || out.size() > 300) return;
        if (node.isVisibleToUser() && !node.isEditable() && node.getText() != null) {
            String t = plain(node.getText());
            if (!t.isEmpty()) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                out.add(new Line(t, r, node.isClickable()));
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) collect(child, out, depth + 1);
        }
    }

    private static String plain(CharSequence s) {
        return s.toString().replaceAll("\\s+", " ").trim();
    }

    private void failed() {
        if (kind == READ) {
            new Store(this).note("readResult", "답을 찾지 못함");
            if (aloud) Speaker.say(this, "답을 읽지 못했습니다. 폰을 확인하세요.");
            tell(null, "화면에서 답을 찾지 못함");
            return;
        }
        if (typing != null) {
            typing = null;
            tell(null, "입력창을 찾지 못함");
            return;
        }
        String what = kind == Store.SEND ? "전송 버튼" : ai == Ai.DOT ? "통화 버튼" : "음성 버튼";
        stage(what + " 확인 안 됨");
        Toast.makeText(this, what + "을 찾지 못했습니다. 직접 누른 뒤 글라스 AI 설정에서 버튼을 가르쳐 주세요.",
                Toast.LENGTH_LONG).show();
        tell(null, what + "을 찾지 못함");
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
        for (Item i : items) if (i.described && (TAB.contains(i.label) || CALL.contains(i.label)
                || VOICE.contains(i.label) || SEND.contains(i.label) || STOP.contains(i.label)
                || ATTACHMENTS.contains(i.label)) && s.size() < 30) s.add(i.label);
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
        return target != null && target.isVisibleToUser() && target.isEnabled() && target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        if (!LegacyGuard.active(this)) AutoAsk.attach(this);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        visualPhotoProof=null;
        if (instance == this) {
            AutoAsk.detach();
            instance = null;
        }
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
        visualPhotoProof=null;
    }
}
