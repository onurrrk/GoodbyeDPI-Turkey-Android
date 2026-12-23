package tr.goodbyedpi.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class GoodbyeWidget extends AppWidgetProvider {
    private static final String ACTION_TOGGLE = "tr.goodbyedpi.TOGGLE";

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(c, manager, id);
    }

    private static void update(Context c, AppWidgetManager manager, int id) {
        int state = GoodbyeVpnService.state();
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_goodbye);
        views.setTextViewText(R.id.w_title, Labels.shortText(state));
        views.setInt(R.id.w_root, "setBackgroundResource", state == GoodbyeVpnService.CONNECTED || state == GoodbyeVpnService.STARTING
                ? R.drawable.widget_on : R.drawable.widget_off);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        boolean granted = c.getSharedPreferences(GoodbyeVpnService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(GoodbyeVpnService.PREF_GRANTED, false);
        PendingIntent click = state == GoodbyeVpnService.OFF && !granted
                ? PendingIntent.getActivity(c, 1, MainActivity.connectIntent(c), flags)
                : PendingIntent.getBroadcast(c, 0,
                        new Intent(c, GoodbyeWidget.class).setAction(ACTION_TOGGLE), flags);
        views.setOnClickPendingIntent(R.id.w_root, click);
        manager.updateAppWidget(id, views);
    }

    static void refreshAll(Context c) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(c);
            if (manager == null) return;
            for (int id : manager.getAppWidgetIds(new ComponentName(c, GoodbyeWidget.class))) {
                update(c, manager, id);
            }
        } catch (RuntimeException ignored) {
        }
    }

    @Override public void onReceive(final Context c, Intent intent) {
        super.onReceive(c, intent);
        if (!ACTION_TOGGLE.equals(intent.getAction())) return;
        if (GoodbyeVpnService.state() != GoodbyeVpnService.OFF) {
            GoodbyeVpnService.stop(c);
            return;
        }
        final PendingResult pending = goAsync();
        GoodbyeVpnService.connect(c, new GoodbyeVpnService.Consent() {
            public void needed(Intent permission) {
                try {
                    c.startActivity(MainActivity.connectIntent(c));
                } catch (RuntimeException ignored) {
                }
            }
        }, new Runnable() {
            public void run() {
                if (pending != null) pending.finish();
            }
        });
    }
}
