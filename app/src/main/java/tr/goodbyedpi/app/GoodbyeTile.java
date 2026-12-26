package tr.goodbyedpi.app;

import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

@TargetApi(24)
public class GoodbyeTile extends TileService {
    private static volatile GoodbyeTile bound;

    static void refresh() {
        GoodbyeTile active = bound;
        if (active != null) active.sync();
    }

    @Override public void onTileAdded() {
        bound = this;
        sync();
    }

    @Override public void onStartListening() {
        bound = this;
        sync();
    }

    @Override public void onStopListening() {
        if (bound == this) bound = null;
    }

    @Override public void onTileRemoved() {
        if (bound == this) bound = null;
    }

    @Override public void onDestroy() {
        if (bound == this) bound = null;
        super.onDestroy();
    }

    @Override public void onClick() {
        if (GoodbyeVpnService.state() != GoodbyeVpnService.OFF) {
            GoodbyeVpnService.stop(this);
            sync();
        } else if (getQsTile() != null && getQsTile().getState() == Tile.STATE_ACTIVE) {
            sync();
        } else if (!getSharedPreferences(GoodbyeVpnService.PREFS, MODE_PRIVATE)
                .getBoolean(GoodbyeVpnService.PREF_GRANTED, false)) {
            askPermission();
        } else {
            GoodbyeVpnService.connect(this, new GoodbyeVpnService.Consent() {
                public void needed(Intent permission) { askPermission(); }
            }, null);
        }
    }

    private void askPermission() {
        Intent i = MainActivity.connectIntent(this);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startLegacy(i);
            }
        } catch (RuntimeException ignored) {
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void startLegacy(Intent i) {
        startActivityAndCollapse(i);
    }

    private void sync() {
        try {
            show(GoodbyeVpnService.state());
        } catch (RuntimeException ignored) {
        }
    }

    private void show(int state) {
        Tile t = getQsTile();
        if (t == null) return;
        boolean starting = state == GoodbyeVpnService.STARTING;
        String text = Labels.shortText(state);
        t.setState(state == GoodbyeVpnService.OFF ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        if (Build.VERSION.SDK_INT >= 29) {
            t.setLabel(starting ? text : "GoodbyeDPI");
            t.setSubtitle(starting ? "GoodbyeDPI" : text);
        } else {
            t.setLabel(starting ? text : state == GoodbyeVpnService.OFF ? "GoodbyeDPI" : "GoodbyeDPI · " + text);
        }
        t.updateTile();
    }
}
