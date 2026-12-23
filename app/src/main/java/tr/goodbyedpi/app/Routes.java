package tr.goodbyedpi.app;

import java.util.ArrayList;
import java.util.List;

final class Routes {
    private static final long[][] LOCAL = {
            {ip(10, 0), 8}, {ip(100, 64), 10}, {ip(127, 0), 8}, {ip(169, 254), 16},
            {ip(172, 16), 12}, {ip(192, 168), 16}, {ip(224, 0), 3}};

    private Routes() {}

    static List<long[]> publicOnly() {
        List<long[]> out = new ArrayList<>();
        split(0, 0, out);
        return out;
    }

    static String text(long a) {
        return (a >> 24 & 255) + "." + (a >> 16 & 255) + "." + (a >> 8 & 255) + "." + (a & 255);
    }

    private static long ip(int a, int b) {
        return ((long) a << 24) | ((long) b << 16);
    }

    private static void split(long base, int prefix, List<long[]> out) {
        long end = base + (1L << (32 - prefix)) - 1;
        boolean overlaps = false;
        for (long[] x : LOCAL) {
            long from = x[0];
            long to = from + (1L << (32 - x[1])) - 1;
            if (base >= from && end <= to) return;
            if (base <= to && end >= from) overlaps = true;
        }
        if (!overlaps) {
            out.add(new long[]{base, prefix});
            return;
        }
        split(base, prefix + 1, out);
        split(base + (1L << (31 - prefix)), prefix + 1, out);
    }
}
