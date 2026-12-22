package kr.glassai.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Properties;

/** 배포 저장소의 latest.txt를 읽고 APK를 내려받아 검사한다. PC에서도 테스트할 수 있다. */
public final class UpdateFeed {
    static final String FILE = "glass-ai-";
    private static final int MAX = 20 * 1024 * 1024;
    public final int code;
    public final String name, sha256, notes;

    UpdateFeed(int code, String name, String sha256, String notes) {
        this.code = code; this.name = name; this.sha256 = sha256; this.notes = notes;
    }
    public static UpdateFeed fetch(String base) throws IOException {
        HttpURLConnection c = open(base + "latest.txt");
        try (InputStream in = c.getInputStream()) {
            Properties p = new Properties();
            p.load(new InputStreamReader(in, "UTF-8"));
            String name = p.getProperty("versionName", "").trim(), sha = p.getProperty("sha256", "").trim();
            if (!name.matches("[0-9]{1,4}(\\.[0-9]{1,4}){1,3}") || !sha.matches("[0-9a-f]{64}"))
                throw new IOException("latest.txt 형식 오류");
            return new UpdateFeed(Integer.parseInt(p.getProperty("versionCode", "").trim()), name, sha, p.getProperty("notes", "").trim());
        } catch (IllegalArgumentException e) {
            throw new IOException("latest.txt 형식 오류", e);
        } finally { c.disconnect(); }
    }
    public void download(String base, File to) throws IOException {
        HttpURLConnection c = open(base + FILE + name + ".apk");
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[16384];
            int total = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                if ((total += n) > MAX) throw new IOException("파일이 너무 큼");
                md.update(b, 0, n);
                out.write(b, 0, n);
            }
            StringBuilder hex = new StringBuilder();
            for (byte x : md.digest()) hex.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            if (!hex.toString().equals(sha256)) throw new IOException("파일 검사 실패");
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        } finally { c.disconnect(); }
    }
    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(20000); c.setUseCaches(false);
        if (c.getResponseCode() != 200) { int code = c.getResponseCode(); c.disconnect(); throw new IOException("서버 응답 " + code); }
        return c;
    }
}
