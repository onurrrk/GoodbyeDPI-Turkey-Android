package tr.goodbyedpi.app;

import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

@TargetApi(24)
public class GoodbyeTile extends TileService {
    private static GoodbyeTile last;

    static void refresh() {
        if (last != null) last.sync();
    }

    @Override public void onTileAdded() {
        last = this;
        sync();
    }

    @Override public void onStartListening() {
        last = this;
        sync();
    }

    @Override public void onTileRemoved() {
        last = null;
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
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
            } else {
                startActivityAndCollapse(i);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void sync() {
        show(GoodbyeVpnService.state());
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
        try {
            t.updateTile();
        } catch (RuntimeException ignored) {
        }
    }
}
