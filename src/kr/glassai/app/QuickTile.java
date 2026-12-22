package kr.glassai.app;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

/** 빠른 설정에서 마지막으로 고른 AI와 바로 말한다. */
public class QuickTile extends TileService {
    @Override
    public void onClick() {
        Intent talk = MainActivity.intent(this, MainActivity.TALK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, talk,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(talk);
        }
    }
}
