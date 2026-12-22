package kr.glassai.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** 얼굴을 가린 사진을 고른 AI 앱에만 잠시 읽게 해 준다. 갤러리에는 남기지 않고 하루 뒤 지운다. */
public class ShareProvider extends ContentProvider {
    private static final String AUTHORITY = "kr.glassai.app.share";

    static File newFile(Context c) throws IOException {
        File dir = folder(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("저장 공간");
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 86_400_000L) f.delete();
        }
        return new File(dir, System.nanoTime() + ".jpg");
    }

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(f.getName()).build();
    }

    private static File folder(Context c) {
        return new File(c.getCacheDir(), "share");
    }

    private File file(Uri uri) throws FileNotFoundException {
        String name = String.valueOf(uri.getLastPathSegment());
        File f = new File(folder(getContext()), name);
        if (!name.matches("-?[0-9]+\\.jpg") || !f.isFile()) throw new FileNotFoundException();
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("읽기 전용");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        String[] want = columns != null ? columns : new String[]{"_display_name", "_size"};
        MatrixCursor out = new MatrixCursor(want);
        try {
            File f = file(uri);
            Object[] row = new Object[want.length];
            for (int i = 0; i < want.length; i++) {
                row[i] = "_display_name".equals(want[i]) ? f.getName() : "_size".equals(want[i]) ? f.length()
                        : "mime_type".equals(want[i]) ? "image/jpeg" : null;
            }
            out.addRow(row);
        } catch (FileNotFoundException ignored) {
            // 빈 결과
        }
        return out;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Uri insert(Uri uri, ContentValues v) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues v, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
