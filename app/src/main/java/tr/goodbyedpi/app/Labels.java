package tr.goodbyedpi.app;

final class Labels {
    private Labels() {}

    static String shortText(int state) {
        switch (state) {
            case GoodbyeVpnService.STARTING: return "Bağlanıyor";
            case GoodbyeVpnService.CONNECTED: return "Bağlı";
            case GoodbyeVpnService.PROBLEM: return "Deneniyor";
            case GoodbyeVpnService.OFFLINE: return "Çevrimdışı";
            default: return "Kapalı";
        }
    }

    static String badge(int state, boolean hasError) {
        if (state == GoodbyeVpnService.OFF && hasError) return "HATA";
        switch (state) {
            case GoodbyeVpnService.STARTING: return "BAĞLANIYOR";
            case GoodbyeVpnService.CONNECTED: return "AKTİF";
            case GoodbyeVpnService.PROBLEM: return "YENİDEN DENENİYOR";
            case GoodbyeVpnService.OFFLINE: return "İNTERNET YOK";
            default: return "KAPALI";
        }
    }

    static String headline(int state) {
        switch (state) {
            case GoodbyeVpnService.STARTING: return "Bağlanıyor";
            case GoodbyeVpnService.CONNECTED: return "Koruma aktif";
            case GoodbyeVpnService.PROBLEM: return "Doğrulanamadı";
            case GoodbyeVpnService.OFFLINE: return "İnternet bekleniyor";
            default: return "Bağlantı kapalı";
        }
    }

    static String strategyName(int strategy) {
        switch (strategy) {
            case 0: return "TLS parçala";
            case 1: return "TLS + TCP böl";
            case 2: return "TTL sırasız";
            case 3: return "TLS + TTL";
            case 4: return "TCP böl";
            default: return "Otomatik";
        }
    }
}
