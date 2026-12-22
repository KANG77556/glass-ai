package kr.glassai.app;

/** 새 사진이 도착했는지 판단한다. 사진 정보는 {번호, 추가된 시각(초), 크기}. */
final class PhotoWatch {
    static final int WAIT = 0;
    static final int READY = 1;
    static final int TIMEOUT = 2;
    static final long LIMIT_MS = 120_000;

    final long started;
    final long baseline;
    private long id = -1;
    private long size = -1;

    PhotoWatch(long started, long baseline) {
        this.started = started;
        this.baseline = baseline;
    }

    int check(long[] newest, long now) {
        if (newest != null && newest[0] != baseline && newest[1] * 1000 >= started - 5_000) {
            // 크기가 두 번 연속 같으면 저장이 끝난 것으로 본다.
            if (newest[0] == id && newest[2] == size) return READY;
            id = newest[0];
            size = newest[2];
        }
        return now - started > LIMIT_MS ? TIMEOUT : WAIT;
    }
}
