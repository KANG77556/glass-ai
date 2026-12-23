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

/** 여러 화면이 함께 쓰는 모양과 간격. */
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

    /** 제목과 닫기 버튼이 있는 새 화면. */
    LinearLayout page(String title) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(24), dp(16), dp(24), dp(32));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(title, 28, INK, true), new LinearLayout.LayoutParams(0, WRAP, 1));
        top.addView(button("닫기", 15, SOFT, INK, dp(22), a::finish), new LinearLayout.LayoutParams(dp(68), dp(48)));
        column.addView(top, size(MATCH, WRAP, 0));
        return column;
    }

    void head(LinearLayout column, String title) {
        column.addView(text(title, 15, BLUE, true), size(MATCH, WRAP, dp(28)));
    }

    /** 제목, 설명, 상태가 있는 한 줄. */
    void row(LinearLayout column, String title, String about, String value, int color, Runnable click) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setMinimumHeight(dp(64));
        row.setBackground(shape(SOFT, dp(16)));
        row.setOnClickListener(v -> click.run());
        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(title, 17, INK, true));
        words.addView(text(about, 14, GRAY, false));
        row.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (!value.isEmpty()) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
            p.leftMargin = dp(12);
            row.addView(text(value, 15, color, true), p);
        }
        column.addView(row, size(MATCH, WRAP, dp(8)));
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
