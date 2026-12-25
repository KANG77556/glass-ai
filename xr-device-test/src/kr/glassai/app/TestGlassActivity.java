package kr.glassai.app;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
public class TestGlassActivity extends Activity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){finish();return;}
        try{
            ActivityOptions options=ActivityOptions.makeBasic();
            options.setLaunchDisplayId(0);
            startActivity(new Intent(this,TestMainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("projectedLaunch",true),options.toBundle());
            finish();
        }catch(RuntimeException failure){
            TextView text=new TextView(this);
            text.setText("Glass AI XR Test: 휴대폰 화면을 열지 못했습니다.");
            setContentView(text);
        }
    }
}
