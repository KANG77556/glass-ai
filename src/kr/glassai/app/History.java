package kr.glassai.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 사진 질문과 답을 폰 안에만 남긴다. 다른 앱은 볼 수 없고 백업에도 들어가지 않는다. */
final class History {
    static final int MAX = 200;
    private static final int SIDE = 1280;

    static final class Entry {
        final String id;
        final Ai ai;
        final String question;
        final String answer;
        final int photos;

        private Entry(String id, JSONObject o) {
            this.id = id;
            ai = Ai.of(o.optString("ai"), Ai.GPT);
            question = o.optString("question");
            answer = o.optString("answer");
            photos = o.optInt("photos");
        }

        long time() {
            return Long.parseLong(id);
        }
    }

    private History() {
    }

    static boolean on(Context c) {
        return !new Store(c).flag("noHistory");
    }

    private static File dir(Context c) {
        return new File(c.getFilesDir(), "history");
    }

    static File photo(Context c, String id, int i) {
        return new File(dir(c), id + "_" + i + ".jpg");
    }

    /** 새 기록의 번호를 돌려준다. 저장하지 못하면 null이고 질문은 그대로 이어 간다. */
    static synchronized String add(Context c, Ai ai, String question, int photos) {
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) return null;
        long id = System.currentTimeMillis();
        while (new File(d, id + ".json").exists()) id++;
        try {
            write(c, String.valueOf(id), new JSONObject().put("ai", ai.name()).put("question", question)
                    .put("photos", photos));
        } catch (IOException | JSONException e) {
            Log.w("GlassAI", "history", e);
            return null;
        }
        List<String> all = ids(c);
        for (int i = MAX; i < all.size(); i++) delete(c, all.get(i));
        return String.valueOf(id);
    }

    /** 얼굴을 가린 뒤의 사진을 줄여서 남긴다. 시간이 걸리므로 화면을 그리는 곳에서 부르지 않는다. */
    static void addPhotos(Context c, String id, List<Uri> photos) {
        for (int i = 0; i < photos.size(); i++) {
            try {
                Bitmap b = Faces.load(c, photos.get(i));
                float k = Math.min(1f, (float) SIDE / Math.max(b.getWidth(), b.getHeight()));
                b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)),
                        Math.max(1, Math.round(b.getHeight() * k)), true);
                synchronized (History.class) {
                    if (!new File(dir(c), id + ".json").exists()) return; // 그사이 지운 기록
                    try (FileOutputStream out = new FileOutputStream(photo(c, id, i))) {
                        b.compress(Bitmap.CompressFormat.JPEG, 80, out);
                    }
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w("GlassAI", "history", e);
            }
        }
    }

    static synchronized void answer(Context c, String id, String text) {
        try {
            write(c, id, read(c, id).put("answer", text));
        } catch (IOException | JSONException e) { // 그사이 지운 기록
            Log.w("GlassAI", "history", e);
        }
    }

    /** 같은 대화에서 이어진 질문과 답을 뒤에 붙인다. */
    static synchronized void follow(Context c, String id, String question, String text) {
        try {
            JSONObject o = read(c, id);
            write(c, id, o.put("answer", (o.optString("answer") + "\n\n질문: " + question + "\n" + text).trim()));
        } catch (IOException | JSONException e) {
            Log.w("GlassAI", "history", e);
        }
    }

    static synchronized Entry get(Context c, String id) {
        try {
            return new Entry(id, read(c, id));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** 새것부터. */
    static synchronized List<String> ids(Context c) {
        List<String> out = new ArrayList<>();
        String[] names = dir(c).list();
        for (String n : names == null ? new String[0] : names) {
            if (n.matches("[0-9]{13}\\.json")) out.add(n.substring(0, 13));
        }
        Collections.sort(out, Collections.reverseOrder());
        return out;
    }

    static synchronized void delete(Context c, String id) {
        File[] all = dir(c).listFiles();
        for (File f : all == null ? new File[0] : all) if (f.getName().startsWith(id)) f.delete();
    }

    static synchronized void clear(Context c) {
        File[] all = dir(c).listFiles();
        for (File f : all == null ? new File[0] : all) f.delete();
    }

    private static JSONObject read(Context c, String id) throws IOException, JSONException {
        try (InputStream in = new FileInputStream(new File(dir(c), id + ".json"))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return new JSONObject(out.toString("UTF-8"));
        }
    }

    /** 쓰다가 꺼져도 원래 기록이 깨지지 않게 옆에 쓰고 바꾼다. */
    private static void write(Context c, String id, JSONObject o) throws IOException {
        File next = new File(dir(c), id + ".tmp");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(o.toString().getBytes("UTF-8"));
        }
        if (!next.renameTo(new File(dir(c), id + ".json"))) throw new IOException("기록 저장");
    }
}
