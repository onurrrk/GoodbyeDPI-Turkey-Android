package tr.goodbyedpi.app;

final class Labels {
    private Labels() {}

    static String shortText(int state) {
        switch (state) {
            case GoodbyeVpnService.STARTING: return "Bağlantı kuruluyor";
            case GoodbyeVpnService.CONNECTED: return "Bağlı";
            case GoodbyeVpnService.PROBLEM: return "Deneniyor";
            case GoodbyeVpnService.OFFLINE: return "İnternet yok";
            default: return "Kapalı";
        }
    }
}
