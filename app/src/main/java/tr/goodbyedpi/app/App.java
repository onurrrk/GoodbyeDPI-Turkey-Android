package tr.goodbyedpi.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        GoodbyeVpnService.migrateDns(this);
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() { GoodbyeWidget.refreshAll(App.this); }
        });
    }
}
