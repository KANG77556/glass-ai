package kr.glassai.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 두 화면이 함께 쓰는 모양과 간격. */
final class Ui {
    static final int INK = 0xFF101318;
    static final int SOFT = 0xFFEEF1F5;
    static final int GRAY = 0xFF4A5260;
    static final int BLUE = 0xFF0057D9;
    static final int RED = 0xFFC62828;
    static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private final Activity a;
    private ScrollView shown;

    Ui(Activity a) {
        this.a = a;
    }

    int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    Drawable shape(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return new RippleDrawable(ColorStateList.valueOf(0x33808080), g, null);
    }

    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    Button button(String s, float size, int bg, int fg, float radius, Runnable click) {
        Button b = new Button(a);
        b.setText(s);
        b.setTextSize(size);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setBackground(shape(bg, radius));
        b.setOnClickListener(v -> click.run());
        return b;
    }

    static LinearLayout.LayoutParams size(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = top;
        return p;
    }

    /** 접은 화면은 꽉 차게, 펼친 화면은 가운데로 모은다. */
    void show(LinearLayout column) {
        boolean wide = a.getResources().getConfiguration().screenWidthDp > 600;
        FrameLayout center = new FrameLayout(a);
        center.addView(column, new FrameLayout.LayoutParams(wide ? dp(520) : MATCH, MATCH,
                Gravity.CENTER_HORIZONTAL));
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.setFillViewport(true);
        scroll.addView(center, new FrameLayout.LayoutParams(MATCH, WRAP));
        scroll.setOnApplyWindowInsetsListener((View v, android.view.WindowInsets in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        int y = shown == null ? 0 : shown.getScrollY();
        shown = scroll;
        a.setContentView(scroll);
        scroll.requestApplyInsets();
        // 다시 그려도 보던 자리를 지킨다. 그리기 직전에 옮겨 깜박이지 않게 한다.
        if (y > 0) {
            scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                    scroll.scrollTo(0, y);
                    return true;
                }
            });
        }
    }
}
