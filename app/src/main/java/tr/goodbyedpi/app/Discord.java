package tr.goodbyedpi.app;

import java.util.Locale;

final class Discord {
    private static final String[] DOMAINS = {
            "discord.com", "discord.gg", "discord.co", "discord.new", "discord.gift", "discord.gifts",
            "discord.dev", "discord.media", "discordapp.com", "discordapp.net", "discordcdn.com",
            "discordstatus.com", "discordsays.com", "discordactivities.com", "discordpartygames.com",
            "dis.gd"};

    private Discord() {}

    static boolean owns(String host) {
        if (host == null) return false;
        String name = host.toLowerCase(Locale.ROOT);
        if (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        for (String domain : DOMAINS) {
            if (name.equals(domain) || name.endsWith("." + domain)) return true;
        }
        return false;
    }
}
