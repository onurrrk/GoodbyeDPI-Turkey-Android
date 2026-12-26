package engine;

public final class Engine {
    private static volatile Key currentKey;

    private Engine() {}

    public static void touch() {
    }

    public static void insert(Key key) {
        currentKey = key;
    }

    public static void start() {
        if (currentKey == null) {
            throw new IllegalStateException("tun2socks key not set");
        }
        throw new UnsupportedOperationException("tun2socks");
    }

    public static void stop() {
        currentKey = null;
    }
}
