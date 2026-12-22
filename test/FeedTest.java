package kr.glassai.app;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.*;

/** 실제 배포 파일을 임시 서버에 올려 내려받기와 검사를 시험한다. */
public class FeedTest {
    static int bad;
    interface Try { void run() throws Exception; }
    static void ok(String name, boolean b) { if (!b) bad++; System.out.println((b ? "통과 " : "실패 ") + name); }
    static void rejects(String name, String why, Try t) {
        try { t.run(); ok(name, false); } catch (IOException e) { ok(name + " (" + e.getMessage() + ")", e.getMessage().contains(why)); }
        catch (Exception e) { ok(name + " " + e, false); }
    }
    public static void main(String[] a) throws Exception {
        Path src = Paths.get(a[0]), dir = Files.createTempDirectory("feed");
        for (File f : src.toFile().listFiles()) Files.copy(f.toPath(), dir.resolve(f.getName()));
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            Path p = dir.resolve(x.getRequestURI().getPath().substring(1));
            if (!Files.exists(p)) { x.sendResponseHeaders(404, -1); x.close(); return; }
            byte[] b = Files.readAllBytes(p); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort() + "/";
        File to = dir.resolve("out.apk").toFile();
        UpdateFeed f = UpdateFeed.fetch(base);
        ok("버전 읽기 " + f.name + " (" + f.code + ")", f.code > 0);
        f.download(base, to);
        Path apk = dir.resolve(UpdateFeed.FILE + f.name + ".apk");
        ok("APK 받기", Files.size(to.toPath()) == Files.size(apk));
        byte[] good = Files.readAllBytes(apk), broken = good.clone(); broken[broken.length / 2] ^= 1;
        Files.write(apk, broken); rejects("바뀐 파일 거부", "검사 실패", () -> f.download(base, to));
        Files.delete(apk); rejects("파일 없음", "404", () -> f.download(base, to));
        String text = new String(Files.readAllBytes(dir.resolve("latest.txt")), "UTF-8");
        Files.write(dir.resolve("latest.txt"), text.replace("versionName=", "versionName=../").getBytes("UTF-8"));
        rejects("이상한 버전 이름 거부", "형식 오류", () -> UpdateFeed.fetch(base));
        Files.delete(dir.resolve("latest.txt")); rejects("저장소 준비 전", "404", () -> UpdateFeed.fetch(base));
        s.stop(0);
        System.exit(bad);
    }
}
