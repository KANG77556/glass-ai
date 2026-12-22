package kr.glassai.app;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * 폰 안에서만 도는 얼굴 찾기. 누구인지 구별하지 않고 위치만 찾는다.
 * pico(github.com/nenadmarkus/pico, MIT)를 자바로 옮긴 것으로 기울어진 얼굴도 찾는다.
 */
final class Pico {
    /** 가운데 위치, 지름, 확신 정도. */
    static final class Face {
        final float x, y, size, score;

        Face(float x, float y, float size, float score) {
            this.x = x;
            this.y = y;
            this.size = size;
            this.score = score;
        }
    }

    private static final double[] ANGLES = {0, 25, -25, 50, -50};
    private static final int HEADER = 24, TREE = 448, LEAVES = 64, NONE = -(1 << 30);

    private final int trees;
    private final float scale;
    private final byte[] codes; // 비교할 두 점의 위치
    private final byte[] margins;
    private final short[] scores;
    private final int[] limits;

    Pico(byte[] model) {
        ByteBuffer b = ByteBuffer.wrap(model).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0) != 6 || b.getInt(8) != 6) throw new IllegalArgumentException("얼굴 찾기 자료 형식");
        trees = b.getInt(12);
        scale = b.getInt(16);
        codes = new byte[trees * LEAVES * 4];
        margins = new byte[trees * LEAVES];
        scores = new short[trees * LEAVES];
        limits = new int[trees];
        for (int t = 0; t < trees; t++) {
            b.position(HEADER + t * TREE);
            b.get(codes, t * LEAVES * 4 + 4, LEAVES * 4 - 4);
            b.get(margins, t * LEAVES, LEAVES);
            for (int i = 0; i < LEAVES; i++) scores[t * LEAVES + i] = b.getShort();
            limits[t] = b.getInt();
        }
        int stage = NONE;
        for (int t = trees - 1; t >= 0; t--) { // 중간 단계에도 끝 단계의 기준을 적용해 빨리 거른다.
            if (limits[t] > NONE / 2) stage = limits[t];
            else limits[t] = stage;
        }
    }

    /** 흑백 화소에서 얼굴을 찾는다. minScore가 낮을수록 더 많이 찾고 잘못 찾을 가능성도 커진다. */
    List<Face> find(byte[] gray, int width, int height, int minSize, float minScore) {
        List<Face> all = new ArrayList<>();
        int[] offsets = new int[trees * LEAVES * 2];
        for (double angle : ANGLES) {
            float reach = angle == 0 ? .5f : .72f; // 기울이면 모서리가 더 멀리 나간다.
            for (float s = minSize; s <= Math.min(width, height); s *= 1.1f) {
                place(offsets, (int) s, width, angle);
                int step = Math.max(1, (int) (s * .1f)), edge = (int) (s * reach) + 2;
                for (int r = edge; r <= height - edge; r += step) {
                    for (int c = edge; c <= width - edge; c += step) {
                        float q = score(gray, r * width + c, offsets);
                        if (q > 0) all.add(new Face(c, r, (int) s, q));
                    }
                }
            }
        }
        return merge(all, minScore);
    }

    /** 얼굴 크기와 기울기에 맞춰 비교할 점의 위치를 미리 계산한다. */
    private void place(int[] out, int size, int width, double degrees) {
        double cos = Math.cos(Math.toRadians(degrees)) * size / 256, sin = Math.sin(Math.toRadians(degrees)) * size / 256;
        for (int i = 0; i < out.length; i++) {
            int dr = codes[i * 2], dc = codes[i * 2 + 1];
            out[i] = (int) Math.floor(dr * cos - dc * sin) * width + (int) Math.floor(dr * sin + dc * cos);
        }
    }

    private float score(byte[] p, int at, int[] offsets) {
        int sum = 0;
        for (int t = 0; t < trees; t++) {
            int root = t * LEAVES, node = 1;
            for (int d = 0; d < 6; d++) {
                int i = root + node;
                int diff = (p[at + offsets[i * 2]] & 255) - (p[at + offsets[i * 2 + 1]] & 255);
                node = 2 * node + (diff <= margins[i] ? 1 : 0);
            }
            sum += scores[root + node - LEAVES];
            if (sum <= limits[t]) return -1;
        }
        return (sum - limits[trees - 1]) / scale;
    }

    /** 겹치는 결과를 하나로 모은다. 여러 번 겹칠수록 확신이 커진다. */
    private static List<Face> merge(List<Face> all, float minScore) {
        all.sort((a, b) -> Float.compare(b.score, a.score));
        boolean[] used = new boolean[all.size()];
        List<Face> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (used[i]) continue;
            Face a = all.get(i);
            float x = 0, y = 0, s = 0, q = 0;
            int n = 0;
            for (int j = i; j < all.size(); j++) {
                Face b = all.get(j);
                if (used[j] || overlap(a, b) <= .2f) continue;
                used[j] = true;
                x += b.x;
                y += b.y;
                s += b.size;
                q += b.score;
                n++;
            }
            if (q >= minScore) out.add(new Face(x / n, y / n, s / n, q));
        }
        return out;
    }

    private static float overlap(Face a, Face b) {
        float w = Math.max(0, Math.min(a.x + a.size / 2, b.x + b.size / 2) - Math.max(a.x - a.size / 2, b.x - b.size / 2));
        float h = Math.max(0, Math.min(a.y + a.size / 2, b.y + b.size / 2) - Math.max(a.y - a.size / 2, b.y - b.size / 2));
        return w * h / (a.size * a.size + b.size * b.size - w * h);
    }
}
