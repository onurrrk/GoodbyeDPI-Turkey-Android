package tr.goodbyedpi.app;

import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class Probe {
    private static final String[] HOSTS = {"gateway.discord.gg", "discord.com"};

    private Probe() {}

    static int find(final Socks5Server server, final int port, int preferred) {
        ExecutorService pool = Executors.newCachedThreadPool();
        CompletionService<Integer> results = new ExecutorCompletionService<>(pool);
        try {
            results.submit(attempt(server, port, preferred));
            int pending = 1;
            Future<Integer> first = results.poll(800, TimeUnit.MILLISECONDS);
            if (first != null) {
                pending = 0;
                try {
                    Integer result = first.get();
                    if (result != null && result >= 0) return result;
                } catch (ExecutionException ignored) {
                }
            }
            for (int i = 1; i < Desync.COUNT; i++) {
                if (Thread.currentThread().isInterrupted()) return -1;
                results.submit(attempt(server, port, (preferred + i) % Desync.COUNT));
                pending++;
            }
            while (pending-- > 0) {
                if (Thread.currentThread().isInterrupted()) return -1;
                try {
                    Integer found = results.take().get();
                    if (found != null && found >= 0) return found;
                } catch (ExecutionException ignored) {
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            pool.shutdownNow();
        }
        return -1;
    }

    private static Callable<Integer> attempt(final Socks5Server server, final int port, final int strategy) {
        return new Callable<Integer>() {
            public Integer call() {
                return check(server, port, strategy) ? strategy : -1;
            }
        };
    }

    static boolean check(Socks5Server server, int port, int strategy) {
        for (String host : HOSTS) {
            if (Thread.currentThread().isInterrupted()) return false;
            if (handshake(server, port, strategy, host)) return true;
        }
        return false;
    }

    private static boolean handshake(Socks5Server server, int port, int strategy, String host) {
        int local = 0;
        try (Socket s = new Socket()) {
            s.bind(new InetSocketAddress(Socks5Server.HOST, 0));
            local = s.getLocalPort();
            server.override(local, strategy);
            s.connect(new InetSocketAddress(Socks5Server.HOST, port), 3000);
            s.setSoTimeout(5000);
            OutputStream out = s.getOutputStream();
            DataInputStream in = new DataInputStream(s.getInputStream());
            out.write(new byte[]{5, 1, 0});
            out.flush();
            byte[] auth = new byte[2];
            in.readFully(auth);
            if (auth[0] != 5 || auth[1] != 0) return false;
            byte[] name = host.getBytes("US-ASCII");
            byte[] request = new byte[7 + name.length];
            request[0] = 5;
            request[1] = 1;
            request[3] = 3;
            request[4] = (byte) name.length;
            System.arraycopy(name, 0, request, 5, name.length);
            request[5 + name.length] = 1;
            request[6 + name.length] = (byte) 0xBB;
            out.write(request);
            out.flush();
            byte[] response = new byte[10];
            in.readFully(response);
            if (response[1] != 0) return false;
            try (SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                    .createSocket(s, host, 443, true)) {
                ssl.startHandshake();
                return HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.getSession());
            }
        } catch (Exception e) {
            return false;
        } finally {
            if (local != 0) server.override(local, null);
        }
    }
}
