package tr.goodbyedpi.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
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
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Socket;
import java.util.Collections;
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
    static final String DNS_HOST = "77.88.8.8";
    static final int DNS_PORT = 1253;
    private static final String PREF_STRATEGY = "strategy";
    private static final String CHANNEL = "goodbyedpi";
    private static final String ACTION_START = "start", ACTION_STOP = "stop", ACTION_RESTART = "restart";
    private static final int ID_STATUS = 1, ID_ERROR = 2, MTU = 1500;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService ENGINE = Executors.newSingleThreadExecutor();
    private static final ExecutorService CHECK = Executors.newSingleThreadExecutor();
    private static int request;
    private static final CopyOnWriteArrayList<Runnable> OBSERVERS = new CopyOnWriteArrayList<>();
    private static volatile int state = OFF;
    private static volatile long since;
    private static volatile String error;
    private static volatile long liveSent, liveReceived, liveSentSpeed, liveReceivedSpeed;
    private static volatile int liveStrategy = -1;
    private static GoodbyeVpnService instance;
    private static boolean cancelled;

    private Session session;
    private boolean channelReady;
    private long sent, received, sentSpeed, receivedSpeed, sampled;
    private final Runnable meter = new Runnable() {
        public void run() { measure(); }
    };

    static int state() { return state; }
    static long since() { return since; }
    static String error() { return error; }
    static long sentBytes() { return liveSent; }
    static long receivedBytes() { return liveReceived; }
    static long sentSpeed() { return liveSentSpeed; }
    static long receivedSpeed() { return liveReceivedSpeed; }
    static int activeStrategy() { return liveStrategy; }
    static String dnsLabel() { return DNS_HOST + ":" + DNS_PORT; }
    static void clearError() { error = null; }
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
        final int ticket = ++request;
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
                        if (ticket == request && state == OFF) {
                            if (!broken && permission == null) {
                                begin(app);
                                launch(app);
                            } else {
                                error = null;
                                if (broken) error = "Bu cihaz VPN bağlantısına izin vermiyor.";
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
        liveSent = liveReceived = liveSentSpeed = liveReceivedSpeed = 0;
        liveStrategy = -1;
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

    static void restart(Context c) { command(c, ACTION_RESTART); }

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
            clearForeground();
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
            ENGINE.execute(session.closer());
            session = null;
        }
        boolean fresh = session == null;
        if (fresh) {
            session = new Session();
            since = 0;
            error = null;
            state = STARTING;
            sent = received = sentSpeed = receivedSpeed = sampled = 0;
            liveSent = liveReceived = liveSentSpeed = liveReceivedSpeed = 0;
            liveStrategy = -1;
        }
        if (!foreground()) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (fresh) {
            NotificationManager nm = manager();
            if (nm != null) nm.cancel(ID_ERROR);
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
        liveSent = liveReceived = liveSentSpeed = liveReceivedSpeed = 0;
        liveStrategy = -1;
        state = OFF;
        announce();
        if (old != null) ENGINE.execute(old.closer());
        clearForeground();
        NotificationManager nm = manager();
        if (nm != null) {
            try {
                nm.cancel(ID_STATUS);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void clearForeground() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (RuntimeException ignored) {
        }
    }

    private void announce() {
        announce(this);
    }

    private static void announce(final Context c) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(new Runnable() {
                public void run() { dispatchAnnounce(c); }
            });
            return;
        }
        dispatchAnnounce(c);
    }

    private static void dispatchAnnounce(Context c) {
        for (Runnable r : OBSERVERS) r.run();
        GoodbyeWidget.refreshAll(c);
        if (Build.VERSION.SDK_INT >= 24) GoodbyeTile.refresh();
    }

    private NotificationManager manager() {
        return (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    }

    private Notification.Builder builder() {
        if (Build.VERSION.SDK_INT >= 26) {
            if (!channelReady) {
                NotificationManager nm = manager();
                if (nm != null) {
                    nm.createNotificationChannel(new NotificationChannel(
                            CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW));
                    channelReady = true;
                }
            }
            return new Notification.Builder(this, CHANNEL);
        }
        return new Notification.Builder(this);
    }

    private PendingIntent openApp() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), flags);
    }

    private Notification status() {
        String title, text;
        if (state == CONNECTED) {
            title = "GoodbyeDPI TR · Aktif";
            text = "↓ " + size(received) + " (" + size(receivedSpeed) + "/s)  ↑ "
                    + size(sent) + " (" + size(sentSpeed) + "/s)";
        } else if (state == PROBLEM) {
            title = "Bağlantı doğrulanamadı";
            text = "Otomatik olarak yeniden deneniyor";
        } else if (state == OFFLINE) {
            title = "İnternet bekleniyor";
            text = "Bağlantı gelince devam edecek";
        } else {
            title = "Bağlanıyor…";
            text = "Uygun yöntem belirleniyor";
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, GoodbyeVpnService.class).setAction(ACTION_STOP), flags);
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
        sentSpeed = elapsed > 0 ? Math.max(0, (up - sent) * 1000 / elapsed) : 0;
        receivedSpeed = elapsed > 0 ? Math.max(0, (down - received) * 1000 / elapsed) : 0;
        sent = up;
        received = down;
        sampled = now;
        liveSent = up;
        liveReceived = down;
        liveSentSpeed = sentSpeed;
        liveReceivedSpeed = receivedSpeed;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || pm.isInteractive()) {
            NotificationManager nm = manager();
            if (nm != null) nm.notify(ID_STATUS, status());
            for (Runnable r : OBSERVERS) r.run();
        }
        MAIN.postDelayed(meter, 1000);
    }

    static String size(long bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double value = Math.max(0, bytes);
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(new Locale("tr", "TR"), unit == 0 ? "%.0f %s" : "%.1f %s", value, units[unit]);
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
        NotificationManager nm = manager();
        if (nm != null) {
            try {
                nm.notify(ID_ERROR, builder()
                        .setContentTitle("Bağlantı başlatılamadı")
                        .setContentText(message)
                        .setStyle(new Notification.BigTextStyle().bigText(message))
                        .setSmallIcon(R.drawable.ic_shield_off)
                        .setContentIntent(openApp())
                        .setAutoCancel(true)
                        .build());
            } catch (RuntimeException ignored) {
            }
        }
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

        Runnable closer() {
            return new Runnable() {
                public void run() { close(); }
            };
        }

        private void open() {
            if (dead) return;
            try {
                socks = new Socks5Server(protector(), ttl(), DNS_HOST, DNS_PORT);
                int savedStrategy = preferences().getInt(PREF_STRATEGY, 0);
                socks.strategy = ((savedStrategy % Desync.COUNT) + Desync.COUNT) % Desync.COUNT;
                liveStrategy = socks.strategy;
                port = socks.start();
                ParcelFileDescriptor descriptor = establish();
                preferences().edit().putBoolean(PREF_GRANTED, descriptor != null).apply();
                if (descriptor == null) {
                    abort("VPN izni verilmemiş. Bağlanmak için tekrar dokun.");
                    return;
                }
                tun = descriptor.detachFd();
                Key key = new Key();
                key.setDevice("fd://" + tun);
                key.setProxy("socks5://" + Socks5Server.HOST + ":" + port);
                key.setMTU(MTU);
                key.setLogLevel("error");
                Engine.insert(key);
                Engine.start();
                engineStarted = true;
                watch();
            } catch (UnsupportedOperationException e) {
                abort("Tünel motoru (tun2socks) bu pakette yüklü değil.");
            } catch (Throwable e) {
                abort("Bu cihazda tünel kurulamadı: " + e.getClass().getSimpleName());
            }
        }

        private void abort(final String message) {
            MAIN.post(new Runnable() {
                public void run() { fail(Session.this, message); }
            });
        }

        private ParcelFileDescriptor establish() throws PackageManager.NameNotFoundException {
            Builder b = new Builder()
                    .setSession("GoodbyeDPI")
                    .setMtu(MTU)
                    .addAddress("172.31.255.254", 32)
                    .addDnsServer(DNS_HOST);
            boolean limited = false;
            if (preferences().getBoolean(PREF_DISCORD_ONLY, true)) {
                for (String app : new String[]{"com.discord", "com.discord.canary", "com.discord.ptb"}) {
                    try {
                        b.addAllowedApplication(app);
                        limited = true;
                    } catch (PackageManager.NameNotFoundException ignored) {
                    }
                }
            }
            if (limited) {
                b.addRoute("0.0.0.0", 0);
            } else {
                b.addDisallowedApplication(getPackageName());
                for (long[] route : Routes.publicOnly()) {
                    b.addRoute(Routes.text(route[0]), (int) route[1]);
                }
            }
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
            return b.establish();
        }

        private void watch() {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                Network active = cm.getActiveNetwork();
                if (active != null) networks.add(active);
            }
            prober = Executors.newSingleThreadScheduledExecutor();
            callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    networks.add(network);
                    failures = 0;
                    if (state == OFFLINE) publish(STARTING);
                    schedule(0);
                }

                @Override public void onLost(Network network) {
                    networks.remove(network);
                    if (networks.isEmpty()) publish(OFFLINE);
                }
            };
            schedule(1500);
            if (cm != null) {
                try {
                    cm.registerNetworkCallback(new NetworkRequest.Builder()
                            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            .build(), callback);
                } catch (RuntimeException ignored) {
                    callback = null;
                }
            }
        }

        private synchronized void schedule(long delay) {
            if (dead || prober == null || prober.isShutdown()) return;
            if (pending != null) pending.cancel(false);
            pending = prober.schedule(new Runnable() {
                public void run() { probe(); }
            }, delay, TimeUnit.MILLISECONDS);
        }

        private void probe() {
            if (dead) return;
            if (networks.isEmpty()) {
                publish(OFFLINE);
                return;
            }
            int found = Probe.find(socks, port, socks.strategy);
            if (dead) return;
            if (found >= 0) {
                socks.strategy = found;
                liveStrategy = found;
                preferences().edit().putInt(PREF_STRATEGY, found).apply();
                failures = 0;
                publish(CONNECTED);
                return;
            }
            if (dead || networks.isEmpty()) return;
            if (state == CONNECTED && failures == 0) {
                failures++;
                schedule(1000);
                return;
            }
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

        private void close() {
            if (callback != null) {
                try {
                    ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                    if (cm != null) cm.unregisterNetworkCallback(callback);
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
            if (hung) android.os.Process.killProcess(android.os.Process.myPid());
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
            String target = Os.readlink("/proc/self/fd/" + fd);
            if (target != null && target.contains("tun")) {
                FileDescriptor empty = Os.open("/dev/null", OsConstants.O_RDWR, 0);
                try {
                    Os.dup2(empty, fd);
                } finally {
                    Os.close(empty);
                }
                return;
            }
        } catch (Exception ignored) {
        }
        try (ParcelFileDescriptor adopted = ParcelFileDescriptor.adoptFd(fd)) {
            adopted.close();
        } catch (IOException | RuntimeException ignored) {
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
