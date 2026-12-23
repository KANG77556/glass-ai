package kr.glassai.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 지난 사진 질문과 답. 번호를 받으면 그 기록 하나를 크게 보여 준다. */
public class HistoryActivity extends Activity {
    private static final int PAGE = 30;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private Ui ui;
    private String id;
    private int limit = PAGE;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        id = getIntent().getStringExtra("id");
        if (state != null) limit = state.getInt("limit", PAGE);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("limit", limit);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Updater.visible++;
    }

    @Override
    protected void onStop() {
        Updater.visible--;
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        draw();
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }

    private void draw() {
        if (id == null) list();
        else one();
    }

    // ---------- 목록 ----------

    private void list() {
        LinearLayout column = ui.page("기록");
        List<String> ids = History.ids(this);
        if (ids.isEmpty()) {
            column.addView(ui.text(History.on(this) ? "글라스 사진으로 물으면 사진과 답이 여기에 모입니다."
                    : "기록이 꺼져 있습니다. 설정의 '답변 기록'에서 켤 수 있습니다.", 17, Ui.GRAY, false),
                    Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(24)));
        }
        String day = "";
        for (String i : ids.subList(0, Math.min(limit, ids.size()))) {
            History.Entry e = History.get(this, i);
            if (e == null) continue;
            String date = DateFormat.getDateInstance(DateFormat.LONG).format(new Date(e.time()));
            if (!date.equals(day)) ui.head(column, date);
            day = date;
            column.addView(card(e), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(8)));
        }
        if (ids.size() > limit) {
            column.addView(ui.button("더 보기", 16, Ui.SOFT, Ui.INK, ui.dp(16), () -> {
                limit += PAGE;
                draw();
            }), Ui.size(Ui.MATCH, ui.dp(52), ui.dp(16)));
        }
        if (!ids.isEmpty()) {
            column.addView(ui.button("모두 지우기", 15, Color.WHITE, Ui.RED, ui.dp(16), () ->
                    confirm("기록 " + ids.size() + "개를 모두 지울까요?", () -> {
                        History.clear(this);
                        draw();
                    })), Ui.size(Ui.MATCH, ui.dp(48), ui.dp(16)));
        }
        ui.show(column);
    }

    private LinearLayout card(History.Entry e) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(12), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setBackground(ui.shape(Ui.SOFT, ui.dp(16)));
        row.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class).putExtra("id", e.id)));
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(0xFFD9DEE6);
        row.addView(image, new LinearLayout.LayoutParams(ui.dp(72), ui.dp(72)));
        load(image, e.id, 0, ui.dp(72));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(line(e.question, 16, Ui.INK, true, 1));
        words.addView(line(e.answer.isEmpty() ? "답을 저장하지 못했습니다" : e.answer, 14, Ui.GRAY, false, 2));
        words.addView(ui.text(e.ai.appName() + " · " + time(e) + (e.photos > 1 ? " · 사진 " + e.photos + "장" : ""),
                13, Ui.GRAY, false));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
        p.leftMargin = ui.dp(12);
        row.addView(words, p);
        return row;
    }

    private TextView line(String s, float size, int color, boolean bold, int lines) {
        TextView t = ui.text(s.replace('\n', ' '), size, color, bold);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private static String time(History.Entry e) {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(e.time()));
    }

    // ---------- 하나 보기 ----------

    private void one() {
        History.Entry e = History.get(this, id);
        if (e == null) {
            finish();
            return;
        }
        LinearLayout column = ui.page(e.ai.appName());
        column.addView(ui.text(DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT)
                .format(new Date(e.time())), 14, Ui.GRAY, false));
        for (int i = 0; i < e.photos; i++) {
            ImageView image = new ImageView(this);
            image.setAdjustViewBounds(true);
            image.setMaxHeight(ui.dp(360));
            column.addView(image, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));
            load(image, e.id, i, ui.dp(360));
        }
        column.addView(ui.text(e.question, 18, Ui.INK, true), Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(16)));
        boolean has = !e.answer.isEmpty();
        TextView answer = ui.text(has ? e.answer : "답을 저장하지 못했습니다. " + e.ai.appName() + " 앱에서 확인하세요.",
                18, has ? Ui.INK : Ui.GRAY, false);
        answer.setTextIsSelectable(true);
        answer.setLineSpacing(0, 1.25f);
        column.addView(answer, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(12)));
        if (has) {
            column.addView(ui.button("소리로 듣기", 17, Ui.INK, Color.WHITE, ui.dp(16), () -> {
                if (Speaker.speaking()) Speaker.stop();
                else Speaker.play(this, e.answer, false, null);
            }), Ui.size(Ui.MATCH, ui.dp(56), ui.dp(24)));
            LinearLayout row = new LinearLayout(this);
            row.addView(ui.button("복사", 16, Ui.SOFT, Ui.INK, ui.dp(16), () -> {
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                        .setPrimaryClip(ClipData.newPlainText("답", e.answer));
                toast("답을 복사했습니다.");
            }), new LinearLayout.LayoutParams(0, ui.dp(52), 1));
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, ui.dp(52), 1);
            right.leftMargin = ui.dp(8);
            row.addView(ui.button("공유", 16, Ui.SOFT, Ui.INK, ui.dp(16), () -> startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, e.question + "\n\n" + e.answer), "답 공유"))), right);
            column.addView(row, Ui.size(Ui.MATCH, Ui.WRAP, ui.dp(8)));
        }
        column.addView(ui.button("이 기록 지우기", 15, Color.WHITE, Ui.RED, ui.dp(16), () ->
                confirm("이 기록을 지울까요?", () -> {
                    History.delete(this, e.id);
                    finish();
                })), Ui.size(Ui.MATCH, ui.dp(48), ui.dp(8)));
        ui.show(column);
    }

    private void load(ImageView image, String entry, int i, int side) {
        String path = History.photo(this, entry, i).getPath();
        loader.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth, o.outHeight) / side)));
            Bitmap b = BitmapFactory.decodeFile(path, o);
            if (b != null) handler.post(() -> image.setImageBitmap(b));
        });
    }

    private void confirm(String question, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(question)
                .setPositiveButton("지우기", (d, w) -> yes.run()).setNegativeButton("취소", null).show();
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
