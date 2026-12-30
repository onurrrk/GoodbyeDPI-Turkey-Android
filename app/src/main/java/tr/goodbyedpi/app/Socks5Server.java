package tr.goodbyedpi.app;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

final class Socks5Server {
    static final String HOST = "127.0.0.1";
    private static final int STREAM_BUFFER = 16384;
    private static final int HELLO_BUFFER = 16389;
    private static final int DATAGRAM_BUFFER = 8192;
    private static final int MAX_FLOWS = 64;
    private static final int MAX_THREADS = 1024;

    interface Protector {
        boolean protect(Socket s);
        boolean protect(DatagramSocket s);
    }

    private final Protector protector;
    private final Desync.Ttl ttl;
    private volatile String dnsHost;
    private volatile int dnsPort;
    private final Set<Closeable> open = Collections.newSetFromMap(new ConcurrentHashMap<Closeable, Boolean>());
    private final ConcurrentHashMap<Integer, Integer> overrides = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(0, MAX_THREADS, 60, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(), new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(null, r, "socks", 256 * 1024);
            t.setDaemon(true);
            return t;
        }
    });
    private ServerSocket server;
    private volatile boolean running;
    volatile int strategy;
    volatile boolean discordOnly;
    volatile InetAddress plainDns;
    volatile String tunnelDns;
    final AtomicLong sent = new AtomicLong();
    final AtomicLong received = new AtomicLong();

    volatile Runnable dnsStalled;
    private final AtomicLong dnsReplies = new AtomicLong();
    private final java.util.concurrent.atomic.AtomicBoolean dnsWaiting =
            new java.util.concurrent.atomic.AtomicBoolean();

    private void watchDns() {
        if (dnsStalled == null || !dnsWaiting.compareAndSet(false, true)) return;
        final long before = dnsReplies.get();
        if (!spawn(new Runnable() {
            public void run() {
                try {
                    Thread.sleep(2000);
                    Runnable listener = dnsStalled;
                    if (running && listener != null && dnsReplies.get() == before) listener.run();
                } catch (InterruptedException ignored) {
                } finally {
                    dnsWaiting.set(false);
                }
            }
        })) dnsWaiting.set(false);
    }

    void useDns(String host, int port) {
        dnsHost = host;
        dnsPort = port;
    }

    Socks5Server(Protector protector, Desync.Ttl ttl, String dnsHost, int dnsPort) {
        this.protector = protector;
        this.ttl = ttl;
        this.dnsHost = dnsHost;
        this.dnsPort = dnsPort;
    }

    int start() throws IOException {
        server = new ServerSocket();
        server.bind(new InetSocketAddress(HOST, 0), 256);
        running = true;
        if (!spawn(new Runnable() {
            public void run() { acceptLoop(); }
        })) {
            close(server);
            throw new IOException("thread");
        }
        return server.getLocalPort();
    }

    void stop() {
        running = false;
        close(server);
        for (Closeable c : open) close(c);
        open.clear();
        overrides.clear();
        pool.shutdown();
    }

    private boolean spawn(Runnable task) {
        try {
            pool.execute(task);
            return true;
        } catch (RuntimeException | OutOfMemoryError e) {
            return false;
        }
    }

    void override(int clientPort, Integer value) {
        if (value == null) overrides.remove(clientPort);
        else overrides.put(clientPort, value);
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket client = server.accept();
                if (!spawn(new Runnable() {
                    public void run() { handle(client); }
                })) close(client);
            } catch (IOException e) {
                if (!running || server.isClosed()) return;
                try {
                    Thread.sleep(100);
                } catch (InterruptedException interrupted) {
                    return;
                }
            } catch (RuntimeException e) {
                return;
            }
        }
    }

    private boolean track(Closeable c) {
        open.add(c);
        if (running) return true;
        release(c);
        return false;
    }

    private void release(Closeable c) {
        if (c == null) return;
        open.remove(c);
        close(c);
    }

    private void handle(Socket client) {
        Socket up = null;
        try {
            if (!track(client)) return;
            client.setTcpNoDelay(true);
            client.setSoTimeout(10000);
            DataInputStream in = new DataInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();

            if (in.readUnsignedByte() != 5) return;
            in.readFully(new byte[in.readUnsignedByte()]);
            out.write(new byte[]{5, 0});

            if (in.readUnsignedByte() != 5) return;
            int command = in.readUnsignedByte();
            in.readUnsignedByte();
            int type = in.readUnsignedByte();
            InetAddress address = null;
            String name = null;
            if (type == 1 || type == 4) {
                byte[] raw = new byte[type == 1 ? 4 : 16];
                in.readFully(raw);
                address = InetAddress.getByAddress(raw);
            } else if (type == 3) {
                byte[] raw = new byte[in.readUnsignedByte()];
                in.readFully(raw);
                name = new String(raw, "US-ASCII");
            } else {
                reply(out, 8, 0);
                return;
            }
            int port = in.readUnsignedShort();
            client.setSoTimeout(0);

            if (command == 3) {
                associate(client, out);
                return;
            }
            if (command != 1) {
                reply(out, 7, 0);
                return;
            }

            if (address == null) address = resolve(name);
            if (address == null) {
                reply(out, 4, 0);
                return;
            }
            InetSocketAddress target;
            if (port == 53) {
                InetAddress plain = discordOnly ? plainDns : null;
                target = plain != null
                        ? new InetSocketAddress(plain, 53)
                        : new InetSocketAddress(InetAddress.getByName(dnsHost), dnsPort);
            } else if (address.getHostAddress().equals(tunnelDns)) {
                reply(out, 5, 0);
                return;
            } else {
                target = new InetSocketAddress(address, port);
            }

            up = new Socket();
            up.bind(null);
            if (!track(up)) return;
            protector.protect(up);
            try {
                up.connect(target, 8000);
            } catch (IOException e) {
                reply(out, 5, 0);
                return;
            }
            up.setTcpNoDelay(true);
            up.setKeepAlive(true);
            Integer forced = overrides.get(client.getPort());
            reply(out, 0, 0);

            if (port == 443) firstFlight(client, up, forced != null ? forced : strategy, forced == null);
            bridge(client, up, forced == null);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            release(up);
        } finally {
            release(client);
            release(up);
        }
    }

    private void firstFlight(Socket client, Socket up, int chosen, boolean counted) throws IOException {
        InputStream in = client.getInputStream();
        byte[] buffer = new byte[HELLO_BUFFER];
        int n = 0;
        int need = 5;
        client.setSoTimeout(3000);
        try {
            while (n < need) {
                int r = in.read(buffer, n, buffer.length - n);
                if (r < 0) break;
                n += r;
                if (buffer[0] != 0x16) break;
                if (n >= 5) need = Math.min(buffer.length, 5 + (((buffer[3] & 0xFF) << 8) | (buffer[4] & 0xFF)));
            }
        } catch (SocketTimeoutException ignored) {
        }
        client.setSoTimeout(0);
        if (n > 0) {
            if (counted && discordOnly && !Discord.owns(serverName(buffer, n))) {
                OutputStream out = up.getOutputStream();
                out.write(buffer, 0, n);
                out.flush();
            } else {
                Desync.send(up, buffer, n, chosen, ttl);
            }
            if (counted) sent.addAndGet(n);
        }
    }

    private void bridge(final Socket client, final Socket up, final boolean counted) {
        final CountDownLatch done = new CountDownLatch(1);
        if (!spawn(new Runnable() {
            public void run() {
                try {
                    pipe(up, client, counted ? received : null);
                } finally {
                    done.countDown();
                }
            }
        })) return;
        pipe(client, up, counted ? sent : null);
        try {
            done.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void pipe(Socket from, Socket to, AtomicLong counter) {
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            byte[] buffer = new byte[STREAM_BUFFER];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
                if (counter != null) counter.addAndGet(n);
            }
            to.shutdownOutput();
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            close(from);
            close(to);
        }
    }

    private final class Association {
        final DatagramSocket relay;
        final ConcurrentHashMap<String, DatagramSocket> flows = new ConcurrentHashMap<>();
        volatile SocketAddress client;

        Association() throws IOException {
            relay = new DatagramSocket(new InetSocketAddress(HOST, 0));
        }

        void relayLoop() {
            byte[] buffer = new byte[DATAGRAM_BUFFER];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            while (running && !relay.isClosed()) {
                try {
                    packet.setLength(buffer.length);
                    relay.receive(packet);
                    client = packet.getSocketAddress();
                    forward(buffer, packet.getLength());
                } catch (IOException e) {
                    if (relay.isClosed()) return;
                } catch (RuntimeException e) {
                    return;
                }
            }
        }

        private void forward(byte[] d, int length) throws IOException {
            if (length < 10 || d[0] != 0 || d[1] != 0 || d[2] != 0) return;
            int type = d[3] & 0xFF;
            int offset = type == 1 ? 10 : type == 4 ? 22 : type == 3 ? 7 + (d[4] & 0xFF) : 0;
            if (offset == 0 || length <= offset) return;
            int port = ((d[offset - 2] & 0xFF) << 8) | (d[offset - 1] & 0xFF);
            if (port == 443) return;

            byte[] header = Arrays.copyOf(d, offset);
            byte[] payload = Arrays.copyOfRange(d, offset, length);
            InetAddress target;
            int targetPort = port;
            if (port == 53) {
                InetAddress plain = discordOnly ? plainDns : null;
                boolean bypass = !discordOnly || Discord.owns(queryName(payload));
                byte[] empty = emptyReply(payload, 28);
                if (empty == null && discordOnly && bypass) empty = emptyReply(payload, 65);
                if (empty != null) {
                    answer(header, empty, empty.length);
                    return;
                }
                if (!bypass && plain != null) {
                    target = plain;
                } else {
                    target = InetAddress.getByName(dnsHost);
                    targetPort = dnsPort;
                }
            } else if (type == 3) {
                target = resolve(new String(d, 5, d[4] & 0xFF, "US-ASCII"));
                if (target == null) return;
            } else {
                target = InetAddress.getByAddress(Arrays.copyOfRange(d, 4, type == 1 ? 8 : 20));
            }

            String key = new String(header, "ISO-8859-1");
            DatagramSocket flow = flows.get(key);
            if (flow == null) flow = openFlow(key, header, port == 53);
            if (flow != null) {
                flow.send(new DatagramPacket(payload, payload.length, target, targetPort));
                sent.addAndGet(payload.length);
                if (port == 53 && targetPort == dnsPort && target.getHostAddress().equals(dnsHost)) watchDns();
            }
        }

        private DatagramSocket openFlow(final String key, final byte[] header, final boolean dns) throws IOException {
            if (flows.size() >= MAX_FLOWS) return null;
            final DatagramSocket flow = new DatagramSocket();
            if (!track(flow)) return null;
            protector.protect(flow);
            flow.setSoTimeout(dns ? 10000 : 90000);
            flows.put(key, flow);
            if (!spawn(new Runnable() {
                public void run() {
                    try {
                        byte[] buffer = new byte[DATAGRAM_BUFFER];
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        while (running) {
                            packet.setLength(buffer.length);
                            flow.receive(packet);
                            answer(header, buffer, packet.getLength());
                            received.addAndGet(packet.getLength());
                            if (dns && packet.getAddress().getHostAddress().equals(dnsHost)) {
                                dnsReplies.incrementAndGet();
                            }
                        }
                    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
                    } finally {
                        flows.remove(key, flow);
                        release(flow);
                    }
                }
            })) {
                flows.remove(key, flow);
                release(flow);
                return null;
            }
            return flow;
        }

        private void answer(byte[] header, byte[] payload, int length) throws IOException {
            SocketAddress back = client;
            if (back == null) return;
            byte[] out = Arrays.copyOf(header, header.length + length);
            System.arraycopy(payload, 0, out, header.length, length);
            relay.send(new DatagramPacket(out, out.length, back));
        }

        void shutdown() {
            release(relay);
            for (DatagramSocket flow : flows.values()) release(flow);
            flows.clear();
        }
    }

    private void associate(Socket control, OutputStream out) throws IOException {
        final Association association = new Association();
        try {
            if (!track(association.relay)) return;
            reply(out, 0, association.relay.getLocalPort());
            if (!spawn(new Runnable() {
                public void run() { association.relayLoop(); }
            })) return;
            InputStream in = control.getInputStream();
            byte[] sink = new byte[64];
            while (in.read(sink) >= 0) {
                if (!running) return;
            }
        } finally {
            association.shutdown();
        }
    }

    private InetAddress resolve(String host) {
        try (DatagramSocket s = new DatagramSocket()) {
            protector.protect(s);
            byte[] query = dnsQuery(host);
            DatagramPacket question = new DatagramPacket(query, query.length, InetAddress.getByName(dnsHost), dnsPort);
            byte[] response = new byte[1500];
            DatagramPacket packet = new DatagramPacket(response, response.length);
            for (int wait : new int[]{800, 1700}) {
                s.setSoTimeout(wait);
                s.send(question);
                try {
                    s.receive(packet);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                InetAddress a = parseA(response, packet.getLength());
                if (a != null) return a;
                break;
            }
        } catch (IOException | RuntimeException ignored) {
        }
        try {
            return InetAddress.getByName(host);
        } catch (IOException e) {
            return null;
        }
    }

    static byte[] dnsQuery(String host) throws IOException {
        java.io.ByteArrayOutputStream q = new java.io.ByteArrayOutputStream();
        q.write(new byte[]{0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0});
        for (String part : host.split("\\.")) {
            byte[] label = part.getBytes("US-ASCII");
            q.write(label.length);
            q.write(label);
        }
        q.write(new byte[]{0, 0, 1, 0, 1});
        return q.toByteArray();
    }

    static String serverName(byte[] d, int n) {
        int[] sni = Desync.findSni(d, n);
        return sni == null ? null : new String(d, sni[0], sni[1], java.nio.charset.Charset.forName("US-ASCII"));
    }

    static String queryName(byte[] q) {
        if (q.length < 17 || q[4] != 0 || q[5] != 1) return null;
        StringBuilder name = new StringBuilder();
        int p = 12;
        while (p < q.length && q[p] != 0) {
            int length = q[p] & 0xFF;
            if ((length & 0xC0) != 0 || p + 1 + length > q.length) return null;
            if (name.length() > 0) name.append('.');
            for (int i = p + 1; i <= p + length; i++) name.append((char) (q[i] & 0xFF));
            p += 1 + length;
        }
        return p < q.length ? name.toString() : null;
    }

    static byte[] emptyReply(byte[] q, int recordType) {
        if (q.length < 17 || q[4] != 0 || q[5] != 1) return null;
        int p = 12;
        while (p < q.length && q[p] != 0) {
            if ((q[p] & 0xC0) != 0) return null;
            p += 1 + (q[p] & 0xFF);
        }
        if (p + 5 > q.length || q[p + 1] != 0 || (q[p + 2] & 0xFF) != recordType) return null;
        byte[] r = Arrays.copyOf(q, p + 5);
        r[2] = (byte) 0x81;
        r[3] = (byte) 0x80;
        for (int i = 6; i < 12; i++) r[i] = 0;
        return r;
    }

    static InetAddress parseA(byte[] d, int len) {
        try {
            if (len < 12) return null;
            int questions = ((d[4] & 0xFF) << 8) | (d[5] & 0xFF);
            int answers = ((d[6] & 0xFF) << 8) | (d[7] & 0xFF);
            int p = 12;
            for (int i = 0; i < questions; i++) p = skipName(d, p, len) + 4;
            for (int i = 0; i < answers; i++) {
                p = skipName(d, p, len);
                if (p + 10 > len) return null;
                int type = ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF);
                int size = ((d[p + 8] & 0xFF) << 8) | (d[p + 9] & 0xFF);
                p += 10;
                if (type == 1 && size == 4 && p + 4 <= len) {
                    return InetAddress.getByAddress(Arrays.copyOfRange(d, p, p + 4));
                }
                p += size;
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    private static int skipName(byte[] d, int p, int len) {
        while (p < len) {
            int l = d[p] & 0xFF;
            if (l == 0) return p + 1;
            if ((l & 0xC0) == 0xC0) return p + 2;
            p += 1 + l;
        }
        return len;
    }

    private static void reply(OutputStream out, int code, int port) throws IOException {
        out.write(new byte[]{5, (byte) code, 0, 1, 127, 0, 0, 1, (byte) (port >> 8), (byte) port});
        out.flush();
    }

    private static void close(Closeable c) {
        try {
            if (c != null) c.close();
        } catch (IOException ignored) {
        }
    }
}
