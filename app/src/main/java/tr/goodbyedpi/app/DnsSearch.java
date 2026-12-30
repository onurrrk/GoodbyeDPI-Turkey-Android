package tr.goodbyedpi.app;

import java.net.InetAddress;

final class DnsSearch {
    interface Trial {
        boolean cancelled();
        boolean answers(int dns, int server);
        int verify(int dns, int server);
    }

    private DnsSearch() {}

    static boolean usable(InetAddress address) {
        return address != null && !address.isAnyLocalAddress() && !address.isLoopbackAddress()
                && !address.isSiteLocalAddress() && !address.isLinkLocalAddress()
                && !address.isMulticastAddress();
    }

    static int[] preferring(int[] order, int first) {
        int[] result = order.clone();
        for (int i = 0; i < result.length; i++) {
            if (result[i] != first) continue;
            System.arraycopy(result, 0, result, 1, i);
            result[0] = first;
            break;
        }
        return result;
    }

    static int[] verified(int[] order, int current, int servers, Trial trial) {
        for (int dns : order) {
            if (dns == current) continue;
            for (int server = 0; server < servers; server++) {
                if (trial.cancelled()) return null;
                if (!trial.answers(dns, server)) continue;
                int strategy = trial.verify(dns, server);
                if (strategy >= 0) return new int[]{dns, server, strategy};
                break;
            }
        }
        return null;
    }
}
