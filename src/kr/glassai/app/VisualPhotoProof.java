package kr.glassai.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** One explicitly enabled comparison of the current owned share image to a single
 * native ImageView in a proven narrow composer. No screen/image bytes persist. */
final class VisualPhotoProof {
    private final Uri source;
    private boolean requested, verified, invalidated;
    private long verifiedAt;
    private Candidate captured;
    private String state="waiting";
    private VisualPhotoProof(Uri source, String reason) { this.source=source; state=reason; }

    static VisualPhotoProof create(Context c, Uri source) {
        if (Build.VERSION.SDK_INT < 34) return new VisualPhotoProof(null,"android below 14");
        if (!new Store(c).flag("visualPhotoProof")) return new VisualPhotoProof(null,"opt-in off");
        if (source==null) return new VisualPhotoProof(null,"source unavailable");
        if (!"content".equals(source.getScheme()) || !"kr.glassai.next.share".equals(source.getAuthority()))
            return new VisualPhotoProof(null,"source not owned");
        return new VisualPhotoProof(source,"ready");
    }
    String state() { return state; }
    boolean wasRequested() { return requested; }
    boolean usable() { return source!=null; }

    boolean confirm(AccessibilityService service, AccessibilityNodeInfo root,
                    AccessibilityNodeInfo box, AccessibilityNodeInfo send, String pkg,
                    BooleanSupplier current) {
        if (!usable() || invalidated) return false;
        if (Build.VERSION.SDK_INT < 34 || !new Store(service).flag("visualPhotoProof") || !current.getAsBoolean()) {invalidated=true;verified=false;state="consent or transaction no longer valid";return false;}
        Candidate now=candidate(root,box,send,pkg);
        if (now==null) {if(requested){invalidated=true;verified=false;state="thumbnail geometry changed after request";}return false;}
        if (verified) {
            boolean fresh=SystemClock.elapsedRealtime()-verifiedAt<=800;
            if (!fresh || !captured.same(now)) {verified=false;state="stale";return false;}
            return true;
        }
        if (requested) return false;
        requested=true;
        captured=now;
        long requestedAt=SystemClock.elapsedRealtime();
        state="window comparison requested";
        try {
            // This is the exact verified target window ID, never a display screenshot.
            service.takeScreenshotOfWindow(now.windowId, service.getMainExecutor(), new AccessibilityService.TakeScreenshotCallback(){
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    HardwareBuffer buffer=result.getHardwareBuffer();
                    Bitmap window=null, crop=null;
                    try {
                        if (invalidated || !current.getAsBoolean() || !new Store(service).flag("visualPhotoProof")
                                || SystemClock.elapsedRealtime()-requestedAt>800) { state="stale"; return; }
                        AccessibilityNodeInfo live=service.getRootInActiveWindow();
                        if (live==null || !pkg.equals(String.valueOf(live.getPackageName())) || live.getWindowId()!=now.windowId) {
                            state="target changed";return;
                        }
                        window=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if (window==null || window.getWidth()!=now.rootWidth || window.getHeight()!=now.rootHeight) {
                            state="unverified dimensions";return;
                        }
                        // Only the candidate's bounded window-local rectangle is interpreted.
                        crop=Bitmap.createBitmap(window,now.bounds.left,now.bounds.top,now.bounds.width(),now.bounds.height());
                        verified=matchesSource(service,crop) && current.getAsBoolean() && SystemClock.elapsedRealtime()-requestedAt<=800;
                        verifiedAt=SystemClock.elapsedRealtime();
                        state=verified?"unique thumbnail match":state.equals("thumbnail aspect mismatch")?state:"no conservative match";
                    } catch (RuntimeException e) { verified=false; state="comparison unavailable"; }
                    finally {
                        if(crop!=null && crop!=window) crop.recycle();
                        if(window!=null) window.recycle();
                        buffer.close();
                    }
                }
                @Override public void onFailure(int code) { verified=false; state="window capture denied or unavailable"; }
            });
        } catch (RuntimeException e) { state="window capture unavailable"; }
        return false;
    }

    private boolean matchesSource(Context c, Bitmap crop) {
        Bitmap raw=null, sourceScaled=null, cropScaled=null, cropPixels=null;
        int[] a=null,b=null;
        try {
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            try(InputStream stream=c.getContentResolver().openInputStream(source)){BitmapFactory.decodeStream(stream,null,bounds);}
            int w=bounds.outWidth,h=bounds.outHeight;
            if(w<PhotoPixels.N || h<PhotoPixels.N || crop.getWidth()<PhotoPixels.N || crop.getHeight()<PhotoPixels.N) return false;
            double aspect=(double)w/h, other=(double)crop.getWidth()/crop.getHeight();
            if(Math.abs(aspect-other)/aspect>0.02) {state="thumbnail aspect mismatch";return false;}
            BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;
            while(Math.max(w,h)/options.inSampleSize>1024)options.inSampleSize*=2;
            try(InputStream stream=c.getContentResolver().openInputStream(source)){raw=BitmapFactory.decodeStream(stream,null,options);}
            if(raw==null)return false;
            sourceScaled=Bitmap.createScaledBitmap(raw,PhotoPixels.N,PhotoPixels.N,true);
            cropScaled=Bitmap.createScaledBitmap(crop,PhotoPixels.N,PhotoPixels.N,true);
            cropPixels=cropScaled.copy(Bitmap.Config.ARGB_8888,false);
            if(cropPixels==null)return false;
            a=new int[PhotoPixels.N*PhotoPixels.N];b=new int[a.length];
            sourceScaled.getPixels(a,0,PhotoPixels.N,0,0,PhotoPixels.N,PhotoPixels.N);
            cropPixels.getPixels(b,0,PhotoPixels.N,0,0,PhotoPixels.N,PhotoPixels.N);
            return PhotoPixels.same(a,b);
        }catch(Exception e){return false;}
        finally {
            if(a!=null)java.util.Arrays.fill(a,0);
            if(b!=null)java.util.Arrays.fill(b,0);
            if(cropPixels!=null && cropPixels!=cropScaled)cropPixels.recycle();
            if(cropScaled!=null && cropScaled!=crop)cropScaled.recycle();
            if(sourceScaled!=null && sourceScaled!=raw)sourceScaled.recycle();
            if(raw!=null)raw.recycle();
        }
    }

    private static final class Candidate {
        final int windowId,rootWidth,rootHeight; final Rect bounds;
        final AccessibilityNodeInfo editor,send,thumbnail;
        Candidate(int id,Rect root,Rect bounds,AccessibilityNodeInfo editor,AccessibilityNodeInfo send,AccessibilityNodeInfo thumbnail){windowId=id;rootWidth=root.width();rootHeight=root.height();this.bounds=bounds;this.editor=editor;this.send=send;this.thumbnail=thumbnail;}
        boolean same(Candidate b){return windowId==b.windowId && rootWidth==b.rootWidth && rootHeight==b.rootHeight && bounds.equals(b.bounds) && editor.equals(b.editor) && send.equals(b.send) && thumbnail.equals(b.thumbnail);}
    }
    private static Rect local(AccessibilityNodeInfo n){Rect r=new Rect();if(Build.VERSION.SDK_INT>=34)n.getBoundsInWindow(r);return r;}
    private static boolean inWindow(AccessibilityNodeInfo node,int id,String pkg){
        return node!=null && node.isVisibleToUser() && node.getWindowId()==id && pkg.equals(String.valueOf(node.getPackageName()));
    }
    private Candidate candidate(AccessibilityNodeInfo root,AccessibilityNodeInfo box,AccessibilityNodeInfo send,String pkg) {
        if(root==null || box==null || send==null){state="no editor or send";return null;}
        int id=root.getWindowId();
        if(id<0 || !inWindow(root,id,pkg) || !inWindow(box,id,pkg) || !inWindow(send,id,pkg)){state="target window identity unverified";return null;}
        Rect full=local(root),editor=local(box),button=local(send);
        if(full.left!=0||full.top!=0||full.width()<=0||full.height()<=0
                || !full.contains(editor) || !full.contains(button) || editor.height()<=0){state="window bounds unverified";return null;}
        AccessibilityNodeInfo ancestor=box.getParent();
        for(int depth=0;depth<4 && ancestor!=null && !ancestor.equals(root);depth++,ancestor=ancestor.getParent()){
            if(!inWindow(ancestor,id,pkg)){state="composer window identity unverified";return null;}
            Rect area=local(ancestor);
            // No root/history or large container and no below/overlapping editor thumbnail.

            ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(ancestor);
            ArrayList<AccessibilityNodeInfo> images=new ArrayList<>();boolean hasSend=false;int count=0;
            while(!q.isEmpty() && count++<180){
                AccessibilityNodeInfo n=q.poll();if(n.equals(send))hasSend=true;
                if(!n.equals(send)&&inWindow(n,id,pkg)&&"android.widget.ImageView".equals(String.valueOf(n.getClassName()))){
                    Rect chip=local(n);
                    if(area.contains(chip)&&chip.width()>=PhotoPixels.N&&chip.height()>=PhotoPixels.N
                            && chip.bottom<=editor.top && editor.top-chip.bottom<=2*editor.height())images.add(n);
                }
                for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);}
            }
            if(!q.isEmpty()){state="composer tree exceeds limit";return null;}
            if(!hasSend)continue;
            // This is the closest common container. Never climb into a larger ancestor
            // to find a history image if the actual composer contains no thumbnail.
            if(!full.contains(area)||!area.contains(editor)||!area.contains(button)
                    || area.height()>full.height()/3||area.height()>editor.height()*7){state="composer bounds unverified";return null;}
            if(images.size()!=1){state=images.isEmpty()?"no bounded thumbnail":"multiple bounded thumbnails";return null;}
            return new Candidate(id,full,local(images.get(0)),box,send,images.get(0));
        }
        state="no common composer";return null;
    }
}
