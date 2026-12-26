package engine;

public final class Key {
    private String device;
    private String proxy;
    private long mtu;
    private String logLevel;

    public String getDevice() {
        return device;
    }

    public void setDevice(String device) {
        this.device = device;
    }

    public String getProxy() {
        return proxy;
    }

    public void setProxy(String proxy) {
        this.proxy = proxy;
    }

    public long getMTU() {
        return mtu;
    }

    public void setMTU(long mtu) {
        this.mtu = mtu;
    }

    public String getLogLevel() {
        return logLevel;
    }

    public void setLogLevel(String logLevel) {
        this.logLevel = logLevel;
    }
}
