package tr.goodbyedpi.app;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.Arrays;

final class Desync {
    static final int COUNT = 5;
    private static final int TLSREC = 0, TLSREC_SPLIT = 1, DISORDER = 2, TLSREC_DISORDER = 3, SPLIT = 4;
    private static final int PIECE_DELAY_MS = 30;

    interface Ttl {
        boolean set(Socket s, int ttl);
    }

    private Desync() {}

    static void send(Socket up, byte[] data, int length, int strategy, Ttl ttl) throws IOException {
        OutputStream out = up.getOutputStream();
        int[] sni = findSni(data, length);
        if (sni == null) {
            out.write(data, 0, length);
            out.flush();
            return;
        }
        int mid = sni[0] + Math.max(1, sni[1] / 2);
        byte[] hello = Arrays.copyOf(data, length);
        if (strategy == TLSREC || strategy == TLSREC_SPLIT || strategy == TLSREC_DISORDER) {
            hello = splitRecord(hello, mid);
        }
        if (strategy == TLSREC || mid <= 0 || mid >= hello.length) {
            out.write(hello);
            out.flush();
            return;
        }
        boolean lowered = (strategy == DISORDER || strategy == TLSREC_DISORDER) && ttl != null && ttl.set(up, 1);
        try {
            out.write(hello, 0, mid);
            out.flush();
            pause();
        } finally {
            if (lowered) ttl.set(up, 64);
        }
        out.write(hello, mid, hello.length - mid);
        out.flush();
    }

    static int[] findSni(byte[] d, int n) {
        if (n < 43 || d[0] != 0x16 || d[5] != 0x01) return null;
        int p = 43;
        if (p >= n) return null;
        p += 1 + (d[p] & 0xFF);
        if (p + 2 > n) return null;
        p += 2 + u16(d, p);
        if (p >= n) return null;
        p += 1 + (d[p] & 0xFF);
        if (p + 2 > n) return null;
        int end = Math.min(n, p + 2 + u16(d, p));
        p += 2;
        while (p + 4 <= end) {
            int type = u16(d, p);
            int len = u16(d, p + 2);
            p += 4;
            if (type == 0) {
                if (p + 5 > end || d[p + 2] != 0) return null;
                int nameLength = u16(d, p + 3);
                if (nameLength < 1 || p + 5 + nameLength > end) return null;
                return new int[]{p + 5, nameLength};
            }
            if (p + len > end) return null;
            p += len;
        }
        return null;
    }

    static byte[] splitRecord(byte[] d, int at) {
        if (d.length < 5 || d[0] != 0x16) return d;
        int len = u16(d, 3);
        int first = at - 5;
        if (first <= 0 || first >= len || 5 + len > d.length) return d;
        byte[] r = new byte[d.length + 5];
        System.arraycopy(d, 0, r, 0, at);
        r[3] = (byte) (first >> 8);
        r[4] = (byte) first;
        r[at] = d[0];
        r[at + 1] = d[1];
        r[at + 2] = d[2];
        r[at + 3] = (byte) ((len - first) >> 8);
        r[at + 4] = (byte) (len - first);
        System.arraycopy(d, at, r, at + 5, d.length - at);
        return r;
    }

    private static int u16(byte[] d, int p) {
        return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF);
    }

    private static void pause() {
        try {
            Thread.sleep(PIECE_DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
