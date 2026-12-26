package kr.glassai.app;
import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.BooleanSupplier;
class VisualPhotoProof {
    boolean requested; boolean positive; int calls; boolean usable(){return true;} boolean wasRequested(){return requested;}
    boolean confirm(AccessibilityService service,AccessibilityNodeInfo root,AccessibilityNodeInfo box,AccessibilityNodeInfo send,String pkg,BooleanSupplier current){requested=true;calls++;return positive && current.getAsBoolean();}
    String state(){return "test";}
}
