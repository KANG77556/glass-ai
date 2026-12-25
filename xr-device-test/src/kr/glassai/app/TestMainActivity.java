package kr.glassai.app;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import android.graphics.Color;
import java.io.File;

/** Isolated diagnostic UI: no AI, no networking, no gallery, no updater. */
public class TestMainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final int XR_PERMISSION = 4;
    private TextView status;
    private ImageView preview;
    private Glasses.Shot shot;
    private File photo;
    private Button capture;
    private boolean active;
    private int generation;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        clearCache();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        TextView title = new TextView(this);
        title.setText("GLASS AI XR TEST\n시험용 · AI 전송 및 업데이트 없음");
        title.setTextSize(23);
        root.addView(title);
        status = new TextView(this);
        status.setTextSize(17);
        status.setText(getIntent().getBooleanExtra("projectedLaunch",false) ? "안경 실행 경로에서 열림. 연결 확인을 누르세요." : "연결 확인 후 시험 촬영하세요.");
        root.addView(status);
        Button check = new Button(this);
        check.setText("연결 확인");
        check.setOnClickListener(v -> { if (shot == null) check(); });
        root.addView(check);
        capture = new Button(this);
        capture.setText("안경으로 한 장 찍기");
        capture.setOnClickListener(v -> shoot());
        root.addView(capture);
        Button cancel = new Button(this);
        cancel.setText("취소 / 사진 지우기");
        cancel.setOnClickListener(v -> { stopShot(); status.setText("취소됨 · 사진 없음"); });
        root.addView(cancel);
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(preview, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }
    @Override protected void onStart(){super.onStart(); active=true;}
    @Override protected void onStop(){active=false; stopShot(); if(status!=null)status.setText("중단됨 · 사진 없음. 다시 확인하세요.");super.onStop();}
    private void check() {
        if(Build.VERSION.SDK_INT<36){status.setText("직접 XR 카메라는 Android 16(API36) 이상 필요"); return;}
        Glasses g=Glasses.find(this);
        status.setText(g==null ? "XR 연결 없음 / 지원되지 않는 장치" : g.allowed() ? "XR 연결 확인 · 안경 카메라 권한 허용" : "XR 연결 확인 · 안경 카메라 권한 미허용");
    }
    private void shoot() {
        if(!active || shot!=null)return;
        stopShot();
        Glasses g=Glasses.find(this);
        if(g==null || !g.hasCamera){status.setText("XR 카메라 사용 불가 · 휴대폰으로 대체 촬영하지 않음");return;}
        if(!g.allowed()){
            status.setText("안경 카메라 권한 요청 중. 허용 후 다시 버튼을 누르세요.");
            if(!g.requestPermission(this,XR_PERMISSION))status.setText("권한 요청 실패");
            return;
        }
        final int request=++generation;
        status.setText("안경 카메라 촬영 중 (최대 10초)");
        capture.setEnabled(false);
        shot=g.shoot(handler,(uri,reason)->{
            if(!active || request!=generation){if(uri!=null)new File(uri.getPath()).delete();return;}
            shot=null;capture.setEnabled(true);
            if(uri==null){status.setText("촬영 실패: "+reason+" · 사진 없음");return;}
            photo=new File(uri.getPath());
            preview.setImageURI(uri);
            status.setText("촬영 완료 · 아래 사진이 GLASSES 카드인지 확인하세요. 앱 내부에만 임시 저장.");
        });
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results,int deviceId){
        if(code!=XR_PERMISSION){super.onRequestPermissionsResult(code,permissions,results,deviceId);return;}
        Glasses g=Glasses.find(this);
        status.setText(g!=null && g.deviceId==deviceId && results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED && g.allowed()
            ? "안경 카메라 권한 허용됨 · 다시 촬영 버튼을 누르세요." : "안경 권한 거부 또는 연결 종료 · 촬영 안 함");
    }
    private void stopShot(){
        ++generation;
        if(shot!=null){shot.cancel();shot=null;}
        if(capture!=null)capture.setEnabled(true);
        if(preview!=null)preview.setImageDrawable(null);
        if(photo!=null){photo.delete();photo=null;}
        clearCache();
    }
    private void clearCache(){
        File[] files=getCacheDir().listFiles((dir,name)->name.startsWith("xr-sample-") && name.endsWith(".jpg"));
        if(files!=null)for(File file:files)file.delete();
    }
}
