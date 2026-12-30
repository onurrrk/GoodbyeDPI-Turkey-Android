package tr.goodbyedpi.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;

import java.io.FileDescriptor;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import engine.Engine;
import engine.Key;

public class GoodbyeVpnService extends VpnService {
    static final int OFF = 0, STARTING = 1, CONNECTED = 2, PROBLEM = 3, OFFLINE = 4;
    static final String PREFS = "goodbye", PREF_DISCORD_ONLY = "discord_only", PREF_GRANTED = "vpn_granted";
    private static final String PREF_STRATEGY = "strategy";
    private static final String CHANNEL = "goodbyedpi";
    private static final String ACTION_START = "start", ACTION_STOP = "stop", ACTION_RESTART = "restart";
    private static final int ID_STATUS = 1, ID_ERROR = 2, MTU = 1500;
    private static final String TUNNEL_ADDRESS = "172.31.255.254", TUNNEL_DNS = "172.31.255.253";
    static final String PREF_DNS = "dns";
    private static final String PREF_DNS_ORDER = "dns_order_2", PREF_DNS_VERIFIED = "dns_verified";
    private static final String CHECK_HOST = "discord.com";
    static final String[] DNS_FLAGS = {"\uD83C\uDDF7\uD83C\uDDFA", "\uD83C\uDDE8\uD83C\uDDED", "\uD83C\uDDFA\uD83C\uDDF8", "\uD83C\uDDFA\uD83C\uDDF8", "\uD83C\uDDE8\uD83C\uDDFE", "\uD83C\uDDE9\uD83C\uDDEA"};
    static final String[] DNS_NAMES = {"Rusya (Yandex)", "İsviçre (Quad9)", "ABD (OpenDNS)", "ABD (Cloudflare)", "Kıbrıs (AdGuard)", "Almanya (DNS.SB)"};
    private static final String[][] DNS_HOSTS = {
            {"77.88.8.8", "77.88.8.1"},
            {"9.9.9.10", "149.112.112.10"},
            {"208.67.222.222", "208.67.220.220"},
            {"1.1.1.1", "1.0.0.1"},
            {"94.140.14.140", "94.140.14.141"},
            {"185.222.222.222", "45.11.45.11"}};
    private static final int[] DNS_PORTS = {1253, 9953, 5353, 53, 5353, 53};
    private static final int[] AUTO_ORDER = {0, 1, 2, 4, 3, 5};

    static void migrateDns(Context c) {
        SharedPreferences preferences = c.getSharedPreferences(PREFS, MODE_PRIVATE);
        if (preferences.getBoolean(PREF_DNS_ORDER, false)) return;
        int choice = preferences.getInt(PREF_DNS, -1);
        int moved = choice == 5 ? 3 : choice == 3 || choice == 4 ? choice + 1 : choice;
        preferences.edit().putInt(PREF_DNS, moved).putBoolean(PREF_DNS_ORDER, true).apply();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService ENGINE = Executors.newSingleThreadExecutor();
    private static final ExecutorService CHECK = Executors.newSingleThreadExecutor();
    private static int request;
    private static final CopyOnWriteArrayList<Runnable> OBSERVERS = new CopyOnWriteArrayList<>();
    private static volatile int state = OFF;
    private static volatile long since;
    private static volatile String error;
    private static GoodbyeVpnService instance;
    private static boolean cancelled;
    private static boolean interfaceOpen;

    private Session session;
    private long sent, received, sentSpeed, receivedSpeed, sampled;
    private String shownText;
    private final Runnable meter = new Runnable() {
        public void run() { measure(); }
    };

    static int state() { return state; }
    private static volatile int liveDns = -1;
    private volatile int liveServer;
    static int activeDns() { return liveDns; }

    private int[] findDns(Session asking) {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        int[] order = automaticDns()
                ? DnsSearch.preferring(AUTO_ORDER, preferences.getInt(PREF_DNS_VERIFIED, -1))
                : new int[]{preferences.getInt(PREF_DNS, -1)};
        for (int n : order) {
            for (int server = 0; server < DNS_HOSTS[n].length; server++) {
                if (asking.dead) return null;
                if (answers(n, server)) return new int[]{n, server};
            }
        }
        return null;
    }


    private boolean automaticDns() {
        int choice = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(PREF_DNS, -1);
        return choice < 0 || choice >= DNS_HOSTS.length;
    }

    private boolean answers(int n, int server) {
        try (DatagramSocket socket = new DatagramSocket()) {
            protect(socket);
            byte[] query = Socks5Server.dnsQuery(CHECK_HOST);
            socket.connect(InetAddress.getByName(DNS_HOSTS[n][server]), DNS_PORTS[n]);
            socket.setSoTimeout(1200);
            socket.send(new DatagramPacket(query, query.length));
            byte[] reply = new byte[1500];
            DatagramPacket packet = new DatagramPacket(reply, reply.length);
            socket.receive(packet);
            return packet.getLength() > 12 && reply[0] == query[0] && reply[1] == query[1]
                    && (reply[3] & 0x0F) == 0
                    && DnsSearch.usable(Socks5Server.parseA(reply, packet.getLength()));
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }
    private static volatile long liveSent, liveReceived, liveSentSpeed, liveReceivedSpeed;
    static long receivedBytes() { return liveReceived; }
    static long sentBytes() { return liveSent; }
    static long sentSpeed() { return liveSentSpeed; }
    static long receivedSpeed() { return liveReceivedSpeed; }
    static long since() { return since; }
    static String error() { return error; }
    static void observe(Runnable r) { OBSERVERS.addIfAbsent(r); }
    static void forget(Runnable r) { OBSERVERS.remove(r); }

    static void warm() {
        ENGINE.execute(new Runnable() {
            public void run() {
                try {
                    Engine.touch();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    interface Consent {
        void needed(Intent permission);
    }

    static void start(Context c) {
        if (state != OFF) return;
        begin(c);
        launch(c);
    }

    static void connect(Context c, final Consent consent, final Runnable done) {
        if (state != OFF) {
            if (done != null) done.run();
            return;
        }
        final Context app = c.getApplicationContext();
        begin(app);
        final int ticket = request;
        warm();
        CHECK.execute(new Runnable() {
            public void run() {
                Intent intent = null;
                boolean failed = false;
                try {
                    intent = VpnService.prepare(app);
                } catch (RuntimeException e) {
                    failed = true;
                }
                final Intent permission = intent;
                final boolean broken = failed;
                MAIN.post(new Runnable() {
                    public void run() {
                        if (ticket == request && state == STARTING) {
                            if (!broken && permission == null) {
                                launch(app);
                            } else {
                                stop(app);
                                if (broken) error = "Bu cihaz VPN bağlantısına izin vermiyor";
                                else app.getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                        .putBoolean(PREF_GRANTED, false).apply();
                                announce(app);
                                if (!broken && consent != null) consent.needed(permission);
                            }
                        }
                        if (done != null) done.run();
                    }
                });
            }
        });
    }

    private static void begin(Context c) {
        request++;
        cancelled = false;
        error = null;
        since = 0;
        state = STARTING;
        announce(c);
    }

    private static void launch(Context c) {
        Intent i = new Intent(c, GoodbyeVpnService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (RuntimeException e) {
            state = OFF;
            error = "Başlatılamadı. Uygulamayı açıp tekrar dene.";
            announce(c);
        }
    }

    static void stop(Context c) {
        if (instance != null && instance.session != null) {
            instance.halt();
        } else if (state == STARTING) {
            request++;
            cancelled = true;
            state = OFF;
            announce(c);
        }
    }

    static void restart(Context c) {
        if (instance != null && instance.session != null) command(c, ACTION_RESTART);
    }

    private static void command(Context c, String action) {
        if (state == OFF) return;
        try {
            c.startService(new Intent(c, GoodbyeVpnService.class).setAction(action));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action) && cancelled) {
            cancelled = false;
            foreground();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            halt();
            return START_NOT_STICKY;
        }
        if (ACTION_RESTART.equals(action)) {
            if (session == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            session.dead = true;
            ENGINE.execute(session.closer(false));
            session = null;
        }
        boolean fresh = session == null;
        if (fresh) {
            liveSent = liveReceived = liveSentSpeed = liveReceivedSpeed = 0;
            session = new Session();
            since = 0;
            error = null;
            state = STARTING;
            sent = received = sentSpeed = receivedSpeed = sampled = 0;
        }
        if (!foreground()) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (fresh) {
            manager().cancel(ID_ERROR);
            announce();
            ENGINE.execute(session.opener());
        }
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override
    public void onRevoke() {
        preferences().edit().putBoolean(PREF_GRANTED, false).apply();
        MAIN.post(new Runnable() {
            public void run() { halt(); }
        });
    }

    private void halt() {
        shutdown();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        if (session != null) shutdown();
        super.onDestroy();
    }

    private void shutdown() {
        Session old = session;
        session = null;
        if (old != null) old.dead = true;
        MAIN.removeCallbacks(meter);
        since = 0;
        state = OFF;
        announce();
        if (old != null) ENGINE.execute(old.closer(true));
        stopForeground(true);
        manager().cancel(ID_STATUS);
    }

    private void announce() {
        announce(this);
    }

    private static void announce(Context c) {
        if (Build.VERSION.SDK_INT >= 24) GoodbyeTile.refresh();
        for (Runnable r : OBSERVERS) r.run();
        GoodbyeWidget.refreshAll(c);
    }

    private NotificationManager manager() {
        return (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    }

    private Notification.Builder builder() {
        if (Build.VERSION.SDK_INT >= 26) {
            manager().createNotificationChannel(new NotificationChannel(
                    CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW));
            return new Notification.Builder(this, CHANNEL);
        }
        return new Notification.Builder(this);
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification status() {
        String title, text;
        if (state == CONNECTED) {
            title = "GoodbyeDPI TR Bağlısınız";
            text = traffic();
        } else if (state == PROBLEM) {
            title = "Bağlantı doğrulanamadı";
            text = "Otomatik olarak yeniden deneniyor";
        } else if (state == OFFLINE) {
            title = "İnternet bekleniyor";
            text = "Bağlantı gelince devam edecek";
        } else {
            title = "Bağlanıyor…";
            text = "Bağlantı doğrulanıyor";
        }
        shownText = text;
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, GoodbyeVpnService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = builder()
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_shield)
                .setContentIntent(openApp())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(state == CONNECTED && since > 0)
                .setUsesChronometer(state == CONNECTED && since > 0)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_shield_off, getString(R.string.notif_stop), stop).build());
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (state == CONNECTED && since > 0) {
            b.setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - since));
        }
        return b.build();
    }

    private void measure() {
        MAIN.removeCallbacks(meter);
        if (session == null || session.socks == null || state != CONNECTED) return;
        long now = SystemClock.elapsedRealtime();
        long up = session.socks.sent.get();
        long down = session.socks.received.get();
        long elapsed = sampled == 0 ? 0 : now - sampled;
        sentSpeed = elapsed > 0 ? (up - sent) * 1000 / elapsed : 0;
        receivedSpeed = elapsed > 0 ? (down - received) * 1000 / elapsed : 0;
        sent = up;
        received = down;
        sampled = now;
        liveSent = up;
        liveReceived = down;
        liveSentSpeed = sentSpeed;
        liveReceivedSpeed = receivedSpeed;
        if (((PowerManager) getSystemService(POWER_SERVICE)).isInteractive() && !traffic().equals(shownText)) {
            show(ID_STATUS, status());
        }
        MAIN.postDelayed(meter, 1000);
    }

    private String traffic() {
        return "↓ " + size(received) + " | " + size(receivedSpeed) + "/s  ↑ "
                + size(sent) + " | " + size(sentSpeed) + "/s";
    }

    private void show(int id, Notification notification) {
        try {
            manager().notify(id, notification);
        } catch (RuntimeException ignored) {
        }
    }

    static String size(long bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(new Locale("tr", "TR"), "%.2f %s", value, units[unit]);
    }

    private boolean foreground() {
        Notification notification = status();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID_STATUS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(ID_STATUS, notification);
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void fail(Session failed, String message) {
        if (session != failed) return;
        shutdown();
        error = message;
        announce();
        show(ID_ERROR, builder()
                .setContentTitle("Bağlantı başlatılamadı")
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setSmallIcon(R.drawable.ic_shield_off)
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build());
        stopSelf();
    }

    private final class Session {
        volatile boolean dead;
        private int tun = -1;
        private int port;
        private boolean engineStarted;
        private volatile Socks5Server socks;
        private ScheduledExecutorService prober;
        private ScheduledFuture<?> pending;
        private ConnectivityManager.NetworkCallback callback;
        private final Set<Network> networks = Collections.newSetFromMap(new ConcurrentHashMap<Network, Boolean>());
        private int failures;

        Runnable opener() {
            return new Runnable() {
                public void run() { open(); }
            };
        }

        Runnable closer(final boolean disconnect) {
            return new Runnable() {
                public void run() { close(disconnect); }
            };
        }

        private void open() {
            if (dead) return;
            try {
                int[] found = findDns(this);
                if (dead) return;
                int choice = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(PREF_DNS, -1);
                liveDns = found != null ? found[0] : choice >= 0 && choice < DNS_HOSTS.length ? choice : 0;
                liveServer = found != null ? found[1] : 0;
                socks = new Socks5Server(protector(), ttl(), DNS_HOSTS[liveDns][liveServer], DNS_PORTS[liveDns]);
                socks.strategy = preferences().getInt(PREF_STRATEGY, 0) % Desync.COUNT;
                socks.discordOnly = preferences().getBoolean(PREF_DISCORD_ONLY, true);
                if (socks.discordOnly) {
                    socks.tunnelDns = TUNNEL_DNS;
                    refreshPlainDns();
                }
                port = socks.start();
                if (dead) return;
                ParcelFileDescriptor descriptor = establish(socks.discordOnly);
                preferences().edit().putBoolean(PREF_GRANTED, descriptor != null).apply();
                if (descriptor == null) {
                    abort("VPN izni verilmemiş. Uygulamayı açıp daireye dokun.");
                    return;
                }
                tun = descriptor.detachFd();
                interfaceOpen = true;
                if (dead) return;
                Key key = new Key();
                key.setDevice("fd://" + tun);
                key.setProxy("socks5://" + Socks5Server.HOST + ":" + port);
                key.setMTU(MTU);
                key.setLogLevel("error");
                Engine.insert(key);
                Engine.start();
                engineStarted = true;
                watch();
            } catch (Throwable e) {
                abort("Bu cihazda tünel kurulamadı: " + e.getClass().getSimpleName());
            }
        }

        private void abort(final String message) {
            MAIN.post(new Runnable() {
                public void run() { fail(Session.this, message); }
            });
        }

        private ParcelFileDescriptor establish(boolean discordOnly) throws PackageManager.NameNotFoundException {
            Builder b = new Builder()
                    .setSession("GoodbyeDPI")
                    .setMtu(MTU)
                    .addAddress(TUNNEL_ADDRESS, 32)
                    .addDnsServer(discordOnly ? TUNNEL_DNS : DNS_HOSTS[liveDns][liveServer]);
            boolean limited = false;
            if (discordOnly) {
                Set<String> apps = new HashSet<>();
                Collections.addAll(apps, "com.discord", "com.discord.canary", "com.discord.ptb");
                apps.addAll(browsers());
                apps.remove(getPackageName());
                for (String app : apps) {
                    try {
                        b.addAllowedApplication(app);
                        limited = true;
                    } catch (PackageManager.NameNotFoundException ignored) {
                    }
                }
                b.addRoute(TUNNEL_DNS, 32);
            }
            if (!limited) b.addDisallowedApplication(getPackageName());
            for (long[] route : Routes.publicOnly()) {
                b.addRoute(Routes.text(route[0]), (int) route[1]);
            }
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
            return b.establish();
        }

        private Set<String> browsers() {
            Set<String> found = new HashSet<>();
            for (String address : new String[]{"http://www.example.com", "https://www.example.com"}) {
                Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(address))
                        .addCategory(Intent.CATEGORY_BROWSABLE);
                try {
                    for (ResolveInfo info : getPackageManager().queryIntentActivities(view,
                            PackageManager.MATCH_ALL | PackageManager.GET_RESOLVED_FILTER)) {
                        if (info.activityInfo != null && info.filter != null
                                && info.filter.countDataAuthorities() == 0) {
                            found.add(info.activityInfo.packageName);
                        }
                    }
                } catch (RuntimeException ignored) {
                }
            }
            return found;
        }

        private void refreshPlainDns() {
            Socks5Server server = socks;
            if (server == null || !server.discordOnly) return;
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                InetAddress found = Build.VERSION.SDK_INT >= 23 ? dnsOf(cm, cm.getActiveNetwork()) : null;
                if (found == null) {
                    for (Network network : cm.getAllNetworks()) {
                        found = dnsOf(cm, network);
                        if (found != null) break;
                    }
                }
                if (found != null) server.plainDns = found;
            } catch (RuntimeException ignored) {
            }
        }

        private InetAddress dnsOf(ConnectivityManager cm, Network network) {
            if (network == null) return null;
            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            if (capabilities == null || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null;
            LinkProperties link = cm.getLinkProperties(network);
            if (link == null) return null;
            InetAddress other = null;
            for (InetAddress address : link.getDnsServers()) {
                if (address instanceof Inet4Address) return address;
                if (other == null) other = address;
            }
            return other;
        }

        private void watch() {
            prober = Executors.newSingleThreadScheduledExecutor();
            callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    networks.add(network);
                    failures = 0;
                    refreshPlainDns();
                    if (state == OFFLINE) publish(STARTING);
                    schedule(0);
                }

                @Override public void onLost(Network network) {
                    networks.remove(network);
                    refreshPlainDns();
                    if (networks.isEmpty()) {
                        publish(OFFLINE);
                    } else {
                        failures = 0;
                        schedule(500);
                    }
                }

                @Override public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
                    refreshPlainDns();
                }
            };
            schedule(1500);
            socks.dnsStalled = new Runnable() {
                public void run() {
                    synchronized (Session.this) {
                        if (dead || prober == null || prober.isShutdown()) return;
                        prober.execute(new Runnable() {
                            public void run() {
                                if (checkDns()) schedule(0);
                            }
                        });
                    }
                }
            };
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(), callback);
        }

        private boolean checkDns() {
            try {
                if (dead || networks.isEmpty() || socks == null || liveDns < 0) return false;
                if (answers(liveDns, liveServer)) return false;
                int[] found = findDns(this);
                if (found == null || dead) return false;
                useDns(found[0], found[1]);
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        private void useDns(int dns, int server) {
            liveDns = dns;
            liveServer = server;
            socks.useDns(DNS_HOSTS[dns][server], DNS_PORTS[dns]);
        }

        private int searchVerifiedDns() {
            int previousDns = liveDns, previousServer = liveServer;
            int[] found = DnsSearch.verified(AUTO_ORDER, previousDns, DNS_HOSTS[0].length, new DnsSearch.Trial() {
                public boolean cancelled() {
                    return dead || networks.isEmpty();
                }

                public boolean answers(int dns, int server) {
                    return GoodbyeVpnService.this.answers(dns, server);
                }

                public int verify(int dns, int server) {
                    socks.useDns(DNS_HOSTS[dns][server], DNS_PORTS[dns]);
                    int strategy = Probe.find(socks, port, socks.strategy);
                    return strategy >= 0 && Probe.reaches(socks, port, strategy, CHECK_HOST) ? strategy : -1;
                }
            });
            if (found == null) {
                useDns(previousDns, previousServer);
                return -1;
            }
            useDns(found[0], found[1]);
            return found[2];
        }

        private synchronized void schedule(long delay) {
            if (dead || prober == null || prober.isShutdown()) return;
            if (pending != null) pending.cancel(false);
            pending = prober.schedule(new Runnable() {
                public void run() { probe(); }
            }, delay, TimeUnit.MILLISECONDS);
        }

        private void probe() {
            try {
                check();
            } catch (RuntimeException | OutOfMemoryError e) {
                schedule(5000);
            }
        }

        private void check() {
            if (dead) return;
            if (networks.isEmpty()) {
                publish(OFFLINE);
                return;
            }
            refreshPlainDns();
            checkDns();
            int found = Probe.find(socks, port, socks.strategy);
            if (dead || found < 0 && networks.isEmpty()) return;
            if (found < 0 && state == CONNECTED && failures == 0) {
                failures++;
                schedule(1000);
                return;
            }
            boolean trusted = found >= 0 && Probe.reaches(socks, port, found, CHECK_HOST);
            if (!trusted && automaticDns()) {
                if (found < 0) publish(PROBLEM);
                int verified = searchVerifiedDns();
                if (dead) return;
                if (verified >= 0) {
                    found = verified;
                    trusted = true;
                }
            }
            if (found >= 0) {
                socks.strategy = found;
                SharedPreferences.Editor editor = preferences().edit().putInt(PREF_STRATEGY, found);
                if (trusted && automaticDns()) editor.putInt(PREF_DNS_VERIFIED, liveDns);
                editor.apply();
                failures = 0;
                publish(CONNECTED);
                return;
            }
            if (networks.isEmpty()) return;
            publish(PROBLEM);
            schedule(Math.min(60000, 3000L << Math.min(5, failures++)));
        }

        private void publish(final int next) {
            MAIN.post(new Runnable() {
                public void run() {
                    if (session != Session.this || dead || state == next) return;
                    since = next == CONNECTED ? SystemClock.elapsedRealtime() : 0;
                    state = next;
                    sampled = 0;
                    foreground();
                    measure();
                    announce();
                }
            });
        }

        private void close(boolean disconnect) {
            if (callback != null) {
                try {
                    ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(callback);
                } catch (RuntimeException ignored) {
                }
                callback = null;
            }
            synchronized (this) {
                if (prober != null) prober.shutdownNow();
            }
            if (socks != null) socks.stop();
            boolean hung = engineStarted && !stopEngine();
            engineStarted = false;
            releaseTun(tun);
            tun = -1;
            if ((disconnect || hung) && interfaceOpen) dropInterface();
            if (hung) android.os.Process.killProcess(android.os.Process.myPid());
        }
    }

    private void dropInterface() {
        try {
            ParcelFileDescriptor replacement = new Builder()
                    .setSession("GoodbyeDPI")
                    .addAddress(TUNNEL_ADDRESS, 32)
                    .addDisallowedApplication(getPackageName())
                    .establish();
            if (replacement != null) replacement.close();
            interfaceOpen = false;
        } catch (Exception ignored) {
        }
    }

    private static boolean stopEngine() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    Engine.stop();
                } catch (Throwable ignored) {
                }
            }
        }, "engine-stop");
        t.start();
        try {
            t.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !t.isAlive();
    }

    private static void releaseTun(int fd) {
        if (fd < 0) return;
        try {
            if (!Os.readlink("/proc/self/fd/" + fd).contains("tun")) return;
            FileDescriptor empty = Os.open("/dev/null", OsConstants.O_RDWR, 0);
            Os.dup2(empty, fd);
            Os.close(empty);
        } catch (Exception ignored) {
        }
    }

    private SharedPreferences preferences() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private Socks5Server.Protector protector() {
        return new Socks5Server.Protector() {
            public boolean protect(Socket s) { return GoodbyeVpnService.this.protect(s); }
            public boolean protect(DatagramSocket s) { return GoodbyeVpnService.this.protect(s); }
        };
    }

    private static Desync.Ttl ttl() {
        return new Desync.Ttl() {
            public boolean set(Socket s, int value) {
                try (ParcelFileDescriptor p = ParcelFileDescriptor.fromSocket(s)) {
                    Os.class.getMethod("setsockoptInt", FileDescriptor.class, int.class, int.class, int.class)
                            .invoke(null, p.getFileDescriptor(), OsConstants.IPPROTO_IP, OsConstants.IP_TTL, value);
                    return true;
                } catch (Throwable e) {
                    return false;
                }
            }
        };
    }
}
