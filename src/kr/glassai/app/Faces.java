package kr.glassai.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** 사진을 보내기 전에 폰 안에서 얼굴을 알아볼 수 없게 만든다. 원본 사진은 그대로 둔다. */
final class Faces {
    private static final int MAX_SIDE = 2560;
    private static final int LOOK_SIDE = 1280;
    private static final float MIN_SCORE = 13;
    private static Pico pico;

    static final class Hidden {
        final Uri photo;
        final int count;

        Hidden(Uri photo, int count) {
            this.photo = photo;
            this.count = count;
        }
    }

    private Faces() {
    }

    /** 얼굴이 없으면 원본 주소를 그대로 돌려준다. 확인하지 못하면 예외를 던져 보내지 않게 한다. */
    static synchronized Hidden hide(Context c, Uri photo) throws IOException {
        try {
            Bitmap image = load(c, photo);
            List<Pico.Face> faces = find(c, image);
            if (faces.isEmpty()) return new Hidden(photo, 0);
            Canvas canvas = new Canvas(image);
            for (Pico.Face f : faces) cover(image, canvas, f);
            File file = ShareProvider.newFile(c);
            try (FileOutputStream out = new FileOutputStream(file)) {
                if (!image.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException("사진 저장");
            }
            return new Hidden(ShareProvider.uri(file), faces.size());
        } catch (RuntimeException | OutOfMemoryError e) {
            throw new IOException(e);
        }
    }

    private static List<Pico.Face> find(Context c, Bitmap image) throws IOException {
        if (pico == null) pico = new Pico(read(c.getResources().openRawResource(R.raw.facefinder)));
        float k = Math.min(1f, (float) LOOK_SIDE / Math.max(image.getWidth(), image.getHeight()));
        int w = Math.max(1, Math.round(image.getWidth() * k)), h = Math.max(1, Math.round(image.getHeight() * k));
        Bitmap small = Bitmap.createScaledBitmap(image, w, h, true);
        int[] row = new int[w];
        byte[] gray = new byte[w * h];
        for (int y = 0; y < h; y++) {
            small.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                gray[y * w + x] = (byte) (((p >> 16 & 255) * 77 + (p >> 8 & 255) * 150 + (p & 255) * 29) >> 8);
            }
        }
        List<Pico.Face> found = pico.find(gray, w, h, 20, MIN_SCORE);
        for (int i = 0; i < found.size(); i++) {
            Pico.Face f = found.get(i);
            found.set(i, new Pico.Face(f.x / k, f.y / k, f.size / k, f.score));
        }
        return found;
    }

    /** 머리까지 덮는 크기로 6칸짜리 모자이크를 씌운다. 되돌릴 수 없다. */
    private static void cover(Bitmap image, Canvas canvas, Pico.Face f) {
        float r = f.size * .75f;
        int left = clamp(f.x - r, image.getWidth()), top = clamp(f.y - r, image.getHeight());
        int right = clamp(f.x + r, image.getWidth()), bottom = clamp(f.y + r, image.getHeight());
        if (right - left < 2 || bottom - top < 2) return;
        Bitmap part = Bitmap.createBitmap(image, left, top, right - left, bottom - top);
        Bitmap blocks = Bitmap.createScaledBitmap(part, 6, 6, true);
        RectF area = new RectF(left, top, right, bottom);
        Path oval = new Path();
        oval.addOval(area, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(oval);
        canvas.drawBitmap(blocks, null, area, new Paint());
        canvas.restore();
    }

    private static int clamp(float v, int max) {
        return Math.max(0, Math.min(max, Math.round(v)));
    }

    private static Bitmap load(Context c, Uri photo) throws IOException {
        byte[] data = read(c.getContentResolver().openInputStream(photo));
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inJustDecodeBounds = false;
        o.inMutable = true;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize = Math.max(1, o.inSampleSize)) > MAX_SIDE) {
            o.inSampleSize *= 2;
        }
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) throw new IOException("사진을 열지 못함");
        int turn = rotation(data);
        if (turn != 0) {
            Matrix m = new Matrix();
            m.postRotate(turn);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        return b.isMutable() ? b : b.copy(Bitmap.Config.ARGB_8888, true);
    }

    private static int rotation(byte[] data) {
        try {
            ExifInterface e = ExifInterface.class.getConstructor(InputStream.class)
                    .newInstance(new java.io.ByteArrayInputStream(data));
            switch (e.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0; // 방향 정보가 없는 사진
        }
    }

    private static byte[] read(InputStream source) throws IOException {
        if (source == null) throw new IOException("파일을 열지 못함");
        try (InputStream in = source) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toByteArray();
        }
    }
}
