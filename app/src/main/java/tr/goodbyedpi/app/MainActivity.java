package tr.goodbyedpi.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final String GITHUB = "https://github.com/onurrrk/GoodbyeDPI-Turkey-Android";
    private static final int ACCENT = 0xFF7C5CFF, MINT = 0xFF2EE6A8, AMBER = 0xFFFFB648;
    private static final int REQUEST_VPN = 100, REQUEST_NOTIFICATIONS = 101;
    private static final String PREF_THEME = "theme", PREF_BATTERY = "battery_asked";

    private static final String ACTION_CONNECT = "tr.goodbyedpi.app.CONNECT";

    private int background, card, foreground, secondary;
    private boolean resumed, settingsOpen;
    private TextView status, hint, timer;
    private Orb orb;
    private FrameLayout screen;
    private View overlay;
    private ScrollView panel;
    private int settingsScroll;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable changed = new Runnable() {
        public void run() { refresh(); }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        settingsOpen = saved != null && saved.getBoolean("settings");
        settingsScroll = saved == null ? 0 : saved.getInt("scroll");
        build();
        GoodbyeVpnService.warm();
        if (saved == null && !connectRequested(getIntent())) firstPrompts();
    }

    static Intent connectIntent(Context c) {
        return new Intent(c, MainActivity.class).setAction(ACTION_CONNECT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        connectRequested(intent);
    }

    private boolean connectRequested(Intent intent) {
        if (intent == null || !ACTION_CONNECT.equals(intent.getAction())
                || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
            return false;
        }
        intent.setAction(Intent.ACTION_MAIN);
        if (GoodbyeVpnService.state() != GoodbyeVpnService.OFF) return false;
        power();
        return true;
    }

    private void firstPrompts() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQUEST_NOTIFICATIONS);
        } else {
            firstBatteryAsk();
        }
    }

    private SharedPreferences preferences() {
        return getSharedPreferences(GoodbyeVpnService.PREFS, MODE_PRIVATE);
    }

    private void build() {
        int mode = preferences().getInt(PREF_THEME, 0);
        boolean dark = mode == 2 || mode == 0 && (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        background = dark ? 0xFF0B0D17 : 0xFFF3F4FB;
        card = dark ? 0xFF171A2A : 0xFFFFFFFF;
        foreground = dark ? 0xFFF4F5FF : 0xFF14162B;
        secondary = dark ? 0xFF9397B5 : 0xFF62667F;
        int bars = Build.VERSION.SDK_INT >= 23 || dark ? background : 0xFF000000;
        getWindow().setStatusBarColor(bars);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 26 || dark ? background : 0xFF000000);
        int flags = 0;
        if (!dark && Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!dark && Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        LinearLayout root = column(22);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{dark ? 0xFF1A1540 : 0xFFE6E0FF, background, background}));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text("GoodbyeDPI", 24, foreground, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView gear = text("⚙", 24, foreground, false);
        gear.setGravity(Gravity.CENTER);
        gear.setBackground(round(card, 24));
        gear.setContentDescription("Ayarlar");
        gear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        top.addView(gear, dp(48), dp(48));
        root.addView(top);

        orb = new Orb(this);
        orb.setContentDescription("Bağlantıyı aç veya kapat");
        orb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { power(); }
        });
        root.addView(orb, new LinearLayout.LayoutParams(-1, 0, 1));
        status = centered(text("", 24, foreground, true));
        hint = centered(text("", 14, secondary, false));
        timer = centered(text("", 17, dark ? MINT : 0xFF087F5B, true));
        timer.setPadding(0, dp(10), 0, dp(10));
        root.addView(status);
        root.addView(hint);
        root.addView(timer);
        screen = new FrameLayout(this);
        screen.addView(root);
        setContentView(screen);
        overlay = null;
        if (settingsOpen) showSettings(false);
        orb.run(resumed);
        refresh();
    }

    private void crossfade(Runnable change) {
        int oldStatus = getWindow().getStatusBarColor();
        int oldNavigation = getWindow().getNavigationBarColor();
        Bitmap before = null;
        if (screen.getWidth() > 0 && screen.getHeight() > 0) {
            before = Bitmap.createBitmap(screen.getWidth(), screen.getHeight(), Bitmap.Config.ARGB_8888);
            screen.draw(new Canvas(before));
        }
        change.run();
        if (before == null) return;
        final ImageView cover = new ImageView(this);
        cover.setImageBitmap(before);
        cover.setScaleType(ImageView.ScaleType.FIT_XY);
        final FrameLayout host = screen;
        host.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        cover.animate().alpha(0).setDuration(150).withEndAction(new Runnable() {
            public void run() { host.removeView(cover); }
        });
        final int newStatus = getWindow().getStatusBarColor();
        final int newNavigation = getWindow().getNavigationBarColor();
        final int fromStatus = oldStatus, fromNavigation = oldNavigation;
        final ArgbEvaluator mix = new ArgbEvaluator();
        ValueAnimator bars = ValueAnimator.ofFloat(0, 1);
        bars.setDuration(150);
        bars.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float f = a.getAnimatedFraction();
                getWindow().setStatusBarColor((Integer) mix.evaluate(f, fromStatus, newStatus));
                getWindow().setNavigationBarColor((Integer) mix.evaluate(f, fromNavigation, newNavigation));
            }
        });
        bars.start();
    }

    private void showSettings(boolean animate) {
        if (panel != null) settingsScroll = panel.getScrollY();
        if (overlay != null) screen.removeView(overlay);
        settingsOpen = true;
        FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(0x99000000);
        dim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeSettings(); }
        });
        LinearLayout box = column(20);
        fillSettings(box);
        final ScrollView scroll = new ScrollView(this);
        scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private final int target = settingsScroll;

            public boolean onPreDraw() {
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                scroll.scrollTo(0, target);
                return true;
            }
        });
        scroll.setClickable(true);
        scroll.setBackground(round(card, 28));
        scroll.addView(box);
        int width = Math.min(dp(320), getResources().getDisplayMetrics().widthPixels * 85 / 100);
        dim.addView(scroll, new FrameLayout.LayoutParams(width, -1, Gravity.RIGHT));
        panel = scroll;
        overlay = dim;
        screen.addView(dim);
        if (animate) {
            dim.setAlpha(0);
            dim.animate().alpha(1).setDuration(220);
            scroll.setTranslationX(width);
            scroll.animate().translationX(0).setDuration(220).setInterpolator(new DecelerateInterpolator());
        }
    }

    private void closeSettings() {
        if (!settingsOpen) return;
        settingsOpen = false;
        final View old = overlay;
        old.setOnClickListener(null);
        panel.animate().translationX(panel.getWidth()).setDuration(200).setInterpolator(new AccelerateInterpolator());
        panel = null;
        overlay = null;
        settingsScroll = 0;
        old.animate().alpha(0).setDuration(200).withEndAction(new Runnable() {
            public void run() { screen.removeView(old); }
        });
    }

    private void fillSettings(LinearLayout box) {
        box.addView(text("Ayarlar", 24, foreground, true));

        section(box, "Görünüm");
        String[] themes = {"Sistem", "Açık", "Koyu"};
        int theme = preferences().getInt(PREF_THEME, 0);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < themes.length; i++) {
            final int choice = i;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            row.addView(button(themes[i], i == theme, new Runnable() {
                public void run() {
                    if (preferences().getInt(PREF_THEME, 0) == choice) return;
                    preferences().edit().putInt(PREF_THEME, choice).apply();
                    crossfade(new Runnable() {
                        public void run() { build(); }
                    });
                }
            }), p);
        }
        box.addView(row);

        section(box, "Kapsam");
        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);
        stacked(box, button("Tüm uygulamalar", !discordOnly, scope(false)));
        stacked(box, button("Yalnızca Discord", discordOnly, scope(true)));

        section(box, "Diğer");
        if (!batteryFree()) {
            stacked(box, button("Pil kısıtlamasını kaldır", false, new Runnable() {
                public void run() { askBattery(); }
            }));
        }
        stacked(box, button("GitHub  ↗", false, new Runnable() {
            public void run() { openGithub(); }
        }));
        note(box, "Bu uygulama bir VPN hizmeti değildir; IP adresini değiştirmez veya gizlemez. "
                + "Android’in VPN iznini yalnızca trafiği cihazının içinde işlemek için kullanır. "
                + "DNS sorguları 77.88.8.8 (Yandex) sunucusuna gönderilir.");
        note(box, "Pil izni neden istenir? Android, pil tasarrufu için ekran kapalıyken arka plandaki "
                + "uygulamaları durdurabilir. Bu izin, bağlantının kendiliğinden kesilmesini önlemek içindir. "
                + "Vermesen de uygulama çalışır, ancak bağlantı zaman zaman kopabilir.");
        TextView version = centered(text("Sürüm 1.0.0-beta", 12, secondary, false));
        version.setPadding(0, dp(14), 0, 0);
        box.addView(version);
    }

    private Runnable scope(final boolean discordOnly) {
        return new Runnable() {
            public void run() {
                if (preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true) == discordOnly) return;
                preferences().edit().putBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, discordOnly).apply();
                GoodbyeVpnService.restart(MainActivity.this);
                crossfade(new Runnable() {
                    public void run() { showSettings(false); }
                });
            }
        };
    }

    private void note(LinearLayout box, String message) {
        TextView info = text(message, 13, secondary, false);
        info.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable frame = round(card, 18);
        frame.setStroke(dp(1), 0x557C5CFF);
        info.setBackground(frame);
        stacked(box, info);
    }

    private void section(LinearLayout box, String title) {
        TextView t = text(title, 13, secondary, true);
        t.setPadding(0, dp(20), 0, dp(8));
        box.addView(t);
    }

    private void stacked(LinearLayout box, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(3), 0, dp(3), dp(8));
        box.addView(v, p);
    }

    private void openGithub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB)));
        } catch (RuntimeException e) {
            toast("Tarayıcı bulunamadı");
        }
    }

    private boolean batteryFree() {
        return Build.VERSION.SDK_INT < 23
                || ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBattery() {
        if (batteryFree()) return;
        try {
            startActivity(new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            toast("Ayar ekranı açılamadı");
        }
    }

    private void firstBatteryAsk() {
        if (preferences().getBoolean(PREF_BATTERY, false)) return;
        preferences().edit().putBoolean(PREF_BATTERY, true).apply();
        askBattery();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == REQUEST_NOTIFICATIONS) firstBatteryAsk();
    }

    private void power() {
        if (GoodbyeVpnService.state() != GoodbyeVpnService.OFF) {
            GoodbyeVpnService.stop(this);
            return;
        }
        GoodbyeVpnService.connect(this, new GoodbyeVpnService.Consent() {
            public void needed(Intent permission) { askVpn(permission); }
        }, null);
    }

    private void askVpn(Intent permission) {
        if (isFinishing()) return;
        try {
            startActivityForResult(permission, REQUEST_VPN);
        } catch (RuntimeException e) {
            toast("Bu cihaz VPN bağlantısına izin vermiyor");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != REQUEST_VPN) return;
        if (result == RESULT_OK) {
            preferences().edit().putBoolean(GoodbyeVpnService.PREF_GRANTED, true).apply();
            GoodbyeVpnService.start(this);
        }
        else toast(getString(R.string.perm_needed));
        firstPrompts();
    }

    private void refresh() {
        int state = GoodbyeVpnService.state();
        int color = ACCENT;
        String title = "Bağlı değil", detail = "Başlatmak için daireye dokun";
        if (GoodbyeVpnService.error() != null) detail = GoodbyeVpnService.error();
        if (state == GoodbyeVpnService.STARTING) {
            color = AMBER;
            title = "Bağlanıyor…";
            detail = "Bağlantı doğrulanıyor";
        } else if (state == GoodbyeVpnService.CONNECTED) {
            color = MINT;
            title = "Bağlısınız";
            detail = "Bağlantıyı kesmek için daireye dokun";
        } else if (state == GoodbyeVpnService.PROBLEM) {
            color = AMBER;
            title = "Bağlantı doğrulanamadı";
            detail = "Otomatik olarak yeniden deneniyor";
        } else if (state == GoodbyeVpnService.OFFLINE) {
            color = AMBER;
            title = "İnternet bekleniyor";
            detail = "Bağlantı gelince devam edecek";
        }
        orb.set(color);
        status.setText(title);
        hint.setText(detail);
        tick.run();
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            ui.removeCallbacks(this);
            long start = GoodbyeVpnService.since();
            boolean live = GoodbyeVpnService.state() == GoodbyeVpnService.CONNECTED && start > 0;
            timer.setText(live ? DateUtils.formatElapsedTime((SystemClock.elapsedRealtime() - start) / 1000)
                    + " süredir bağlı" : "");
            if (live && resumed) ui.postDelayed(this, 1000 - (SystemClock.elapsedRealtime() - start) % 1000);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        GoodbyeVpnService.observe(changed);
        GoodbyeWidget.refreshAll(this);
        if (settingsOpen) showSettings(false);
        orb.run(true);
        refresh();
    }

    @Override protected void onPause() {
        resumed = false;
        GoodbyeVpnService.forget(changed);
        ui.removeCallbacks(tick);
        orb.run(false);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (settingsOpen) closeSettings();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("settings", settingsOpen);
        out.putInt("scroll", panel != null ? panel.getScrollY() : 0);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column(int padding) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        return l;
    }

    private TextView centered(TextView t) {
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private TextView button(String s, boolean selected, final Runnable action) {
        TextView t = centered(text(s, 15, selected ? 0xFFFFFFFF : foreground, true));
        t.setMinHeight(dp(52));
        GradientDrawable g = round(selected ? ACCENT : card, 18);
        if (!selected) g.setStroke(dp(1), 0x557C5CFF);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x447C5CFF), g, null));
        t.setFocusable(true);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { action.run(); }
        });
        return t;
    }
}
