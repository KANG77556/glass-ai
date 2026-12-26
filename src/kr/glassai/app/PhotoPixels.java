package kr.glassai.app;

/** Strict whole-thumbnail matching. No semantic recognition, image search or OCR. */
final class PhotoPixels {
    static final int N = 48;
    private PhotoPixels() {}
    static boolean same(int[] source, int[] shown) {
        if (source == null || shown == null || source.length != N*N || shown.length != N*N) return false;
        int edges=0, different=0, sum=0;
        int[] tiles=new int[64];
        for(int y=0;y<N;y++) for(int x=0;x<N;x++) {
            int i=y*N+x;
            if (x>0 && distance(source[i],source[i-1])>40) edges++;
            if (y>0 && distance(source[i],source[i-N])>40) edges++;
            int d=distance(source[i],shown[i]);
            if(d>12) different++;
            sum+=d;
            tiles[(y/6)*8+x/6]+=d;
        }
        // Blank/near-blank and low-detail pictures never provide evidence.
        if(edges<80 || different>24 || sum>3*N*N) return false;
        // Disallow locally concentrated differences (e.g. a changed digit).
        for(int tile:tiles) if(tile>4*36) return false;
        return true;
    }
    private static int distance(int a,int b) {
        return Math.max(Math.abs((a&255)-(b&255)), Math.max(Math.abs(((a>>8)&255)-((b>>8)&255)),Math.abs(((a>>16)&255)-((b>>16)&255))));
    }
}
