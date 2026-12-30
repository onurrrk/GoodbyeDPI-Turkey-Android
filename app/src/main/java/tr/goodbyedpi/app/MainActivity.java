package tr.goodbyedpi.app;

import android.animation.ValueAnimator;
import android.animation.ArgbEvaluator;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.app.UiModeManager;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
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
    private static final int REQUEST_VPN = 100, REQUEST_NOTIFICATIONS = 101;
    private static final String PREF_THEME = "theme", PREF_BATTERY = "battery_asked";
    private static final String ACTION_CONNECT = "tr.goodbyedpi.app.CONNECT";
    private static final String CONNECT_ALIAS = "tr.goodbyedpi.app.ConnectAlias";

    private int bgColor, surfaceColor, subtleColor, borderColor, textPrimary, textSecondary;
    private int accentGreen, accentGreenTint, accentAmber, accentAmberTint, accentRed, accentRedTint;
    private boolean darkMode, resumed, settingsOpen, wideLayout;
    private static boolean splashShown;

    private Typeface sansFont, monoFont;
    private FrameLayout screen;
    private LinearLayout rootContent;
    private Orb orb;
    private View overlay, telemetryDivider;
    private LinearLayout settingsSheet, scopeCell;
    private TextView headline, hint, timerView;
    private TextView scopeValue, dnsValue, speedText;
    private ScrollView panel;
    private int settingsScroll, scopeShape;
    private FrameLayout dnsMenu;
    private View dnsArrow;
    private int insetLeft, insetTop, insetRight, insetBottom;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable changed = new Runnable() {
        public void run() {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                ui.post(new Runnable() {
                    public void run() { refresh(); }
                });
                return;
            }
            refresh();
        }
    };

    private final Runnable tick = new Runnable() {
        public void run() {
            ui.removeCallbacks(this);
            long start = GoodbyeVpnService.since();
            boolean live = GoodbyeVpnService.state() == GoodbyeVpnService.CONNECTED && start > 0;
            if (timerView != null) {
                if (live) {
                    timerView.setText(DateUtils.formatElapsedTime((SystemClock.elapsedRealtime() - start) / 1000)
                            + " süredir bağlısınız");
                    timerView.setVisibility(View.VISIBLE);
                } else {
                    timerView.setText(R.string.timer_zero);
                    timerView.setVisibility(View.INVISIBLE);
                }
            }
            if (live) updateStats();
            if (live && resumed) {
                ui.postDelayed(this, 1000 - (SystemClock.elapsedRealtime() - start) % 1000);
            }
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        loadFonts();
        configureEdgeToEdge();
        settingsOpen = saved != null && saved.getBoolean("settings");
        settingsScroll = saved == null ? 0 : saved.getInt("scroll");
        int theme = preferences().getInt(PREF_THEME, 0);
        if (theme != 0) applyNightMode(theme);
        build();
        ui.postDelayed(new Runnable() {
            public void run() { GoodbyeVpnService.warm(); }
        }, 500);
        boolean cold = !splashShown;
        splashShown = true;
        boolean connecting = saved == null && connectRequested(getIntent());
        Runnable next = saved == null && !connecting ? new Runnable() {
            public void run() { firstPrompts(); }
        } : null;
        if (Build.VERSION.SDK_INT < 31 && cold && saved == null && !connecting) showSplash(next);
        else if (next != null) next.run();
    }

    private void showSplash(final Runnable next) {
        final FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(bgColor);
        cover.setClickable(true);
        ImageView logo = new ImageView(this);
        logo.setImageResource(darkMode ? R.drawable.splash_icon_dark : R.drawable.splash_icon_light);
        cover.addView(logo, new FrameLayout.LayoutParams(dp(112), dp(112), Gravity.CENTER));
        screen.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        ui.postDelayed(new Runnable() {
            public void run() {
                cover.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                    public void run() {
                        ViewGroup parent = (ViewGroup) cover.getParent();
                        if (parent != null) parent.removeView(cover);
                        if (next != null && !isFinishing()) next.run();
                    }
                });
            }
        }, 600);
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (dark() != darkMode) {
            crossfade(new Runnable() {
                public void run() { build(); }
            });
        }
    }

    private void loadFonts() {
        sansFont = Typeface.create("sans-serif", Typeface.NORMAL);
        monoFont = Typeface.MONOSPACE;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Typeface loadedSans = getFontSafe(R.font.plus_jakarta_sans);
                if (loadedSans != null) sansFont = loadedSans;
            } catch (Throwable ignored) {
            }
            try {
                Typeface loadedMono = getFontSafe(R.font.jetbrains_mono);
                if (loadedMono != null) monoFont = loadedMono;
            } catch (Throwable ignored) {
            }
        }
    }

    @TargetApi(26)
    private Typeface getFontSafe(int resId) {
        return getResources().getFont(resId);
    }

    private void configureEdgeToEdge() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                setDecorFits30(false);
            }
            getWindow().setStatusBarColor(0x00000000);
            getWindow().setNavigationBarColor(0x00000000);
        } catch (Throwable ignored) {
        }
    }

    @TargetApi(30)
    private void setDecorFits30(boolean fits) {
        getWindow().setDecorFitsSystemWindows(fits);
    }

    private void applySystemBarAppearance() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                applySystemBars30(darkMode);
            } else {
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
                if (!darkMode && Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (!darkMode && Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                getWindow().getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {
        }
    }

    @TargetApi(30)
    private void applySystemBars30(boolean isDark) {
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller != null) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(isDark ? 0 : mask, mask);
        }
    }

    @TargetApi(30)
    private int[] readInsets30(WindowInsets insets) {
        Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        return new int[]{sys.left, sys.top, sys.right, sys.bottom};
    }

    static Intent connectIntent(Context c) {
        return new Intent(ACTION_CONNECT).setClassName(c, CONNECT_ALIAS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        connectRequested(intent);
    }

    private boolean connectRequested(Intent intent) {
        if (intent == null || !ACTION_CONNECT.equals(intent.getAction())
                || intent.getComponent() == null
                || !CONNECT_ALIAS.equals(intent.getComponent().getClassName())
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

    private void resolvePalette() {
        int mode = preferences().getInt(PREF_THEME, 0);
        darkMode = mode == 2 || mode == 0 && (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bgColor = darkMode ? 0xFF0E1012 : 0xFFF6F7F9;
        surfaceColor = darkMode ? 0xFF15181C : 0xFFFFFFFF;
        subtleColor = darkMode ? 0xFF1C2026 : 0xFFECEFF3;
        borderColor = darkMode ? 0xFF252B33 : 0xFFDFE3EA;
        textPrimary = darkMode ? 0xFFF2F4F7 : 0xFF111318;
        textSecondary = darkMode ? 0xFF8B949E : 0xFF5D6572;
        accentGreen = darkMode ? 0xFF10B981 : 0xFF059669;
        accentGreenTint = darkMode ? 0xFF0D241D : 0xFFE7F6F0;
        accentAmber = darkMode ? 0xFFF59E0B : 0xFFD97706;
        accentAmberTint = darkMode ? 0xFF261D0D : 0xFFFEF4E2;
        accentRed = darkMode ? 0xFFEF4444 : 0xFFDC2626;
        accentRedTint = darkMode ? 0xFF271215 : 0xFFFDECEC;
    }

    private boolean isWideMode() {
        Configuration cfg = getResources().getConfiguration();
        boolean landscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
        return cfg.screenWidthDp >= 640 || (landscape && cfg.screenWidthDp >= 500);
    }

    private void build() {
        resolvePalette();
        scopeShape = 0;
        dnsMenu = null;
        Configuration cfg = getResources().getConfiguration();
        wideLayout = isWideMode();
        boolean shortScreen = cfg.screenHeightDp < 460;

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(bgColor);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bgColor));

        rootContent = new LinearLayout(this);
        rootContent.setOrientation(LinearLayout.VERTICAL);
        rootContent.setGravity(Gravity.CENTER_HORIZONTAL);
        applyRootPadding();

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER_HORIZONTAL);

        inner.addView(buildTopBar(), marginLp(-1, -2, 0, 0, 0, wideLayout ? dp(shortScreen ? 10 : 18) : dp(4)));

        if (wideLayout) {
            inner.addView(buildWideBody(shortScreen), new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            inner.addView(buildCompactBody(shortScreen), new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        int maxWidth = wideLayout ? dp(1040) : dp(520);
        int widthPx = getResources().getDisplayMetrics().widthPixels;
        boolean constrain = widthPx > maxWidth + dp(40);
        rootContent.addView(inner, new LinearLayout.LayoutParams(constrain ? maxWidth : -1, -1));

        outer.addView(rootContent, new FrameLayout.LayoutParams(-1, -1));
        outer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int l, t, r, b;
                if (Build.VERSION.SDK_INT >= 30) {
                    int[] sys = readInsets30(insets);
                    l = sys[0];
                    t = sys[1];
                    r = sys[2];
                    b = sys[3];
                } else {
                    l = insets.getSystemWindowInsetLeft();
                    t = insets.getSystemWindowInsetTop();
                    r = insets.getSystemWindowInsetRight();
                    b = insets.getSystemWindowInsetBottom();
                }
                if (l != insetLeft || t != insetTop || r != insetRight || b != insetBottom) {
                    insetLeft = l;
                    insetTop = t;
                    insetRight = r;
                    insetBottom = b;
                    applyRootPadding();
                    applySheetPadding();
                }
                return insets;
            }
        });

        screen = outer;
        setContentView(screen);
        applySystemBarAppearance();
        overlay = null;
        panel = null;
        settingsSheet = null;
        if (settingsOpen) showSettings(false);
        orb.run(resumed);
        refresh();
        screen.requestApplyInsets();
    }

    private void applyRootPadding() {
        if (rootContent == null) return;
        int h = wideLayout ? dp(24) : dp(20);
        int t = wideLayout ? dp(12) : dp(16);
        int b = wideLayout ? dp(14) : dp(20);
        rootContent.setPadding(h + insetLeft, t + insetTop, h + insetRight, b + insetBottom);
    }

    private void applySheetPadding() {
        if (settingsSheet == null) return;
        if (wideLayout) {
            settingsSheet.setPadding(dp(22), dp(18) + insetTop, dp(22) + insetRight, dp(20) + insetBottom);
        } else {
            settingsSheet.setPadding(dp(20), dp(12), dp(20), dp(20) + insetBottom);
        }
    }

    private View buildCompactBody(boolean shortScreen) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(dp(18), dp(shortScreen ? 14 : 24), dp(18), dp(shortScreen ? 14 : 22));
        hero.setBackground(bordered(surfaceColor, borderColor, 22, 1));


        orb = new Orb(this);
        orb.setContentDescription("Bağlantıyı aç veya kapat");
        orb.setPreferredDp(shortScreen ? 172 : 240);
        orb.setPalette(bgColor, borderColor, darkMode ? 0xFF39424E : 0xFFC5CCD6, textPrimary);
        orb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { power(); }
        });
        hero.addView(orb, new LinearLayout.LayoutParams(-2, -2));

        headline = centered(sansText("", shortScreen ? 23 : 28, textPrimary, true));
        headline.setLetterSpacing(-0.025f);
        hero.addView(headline, marginLp(-1, -2, 0, dp(shortScreen ? 14 : 26), 0, dp(5)));

        hint = centered(sansText("", 14, textSecondary, false));
        hint.setLineSpacing(dp(3), 1f);
        hero.addView(hint, marginLp(-1, -2, dp(12), 0, dp(12), dp(shortScreen ? 10 : 14)));

        timerView = centered(monoText(getString(R.string.timer_zero), 14, accentGreen, true));
        timerView.setPadding(dp(14), dp(6), dp(14), dp(6));
        timerView.setBackground(bordered(bgColor, borderColor, 999, 1));
        timerView.setVisibility(View.INVISIBLE);
        hero.addView(timerView, new LinearLayout.LayoutParams(-2, -2));

        body.addView(hero, new LinearLayout.LayoutParams(-1, -2));
        body.addView(buildScopeCard(), marginLp(-1, -2, 0, dp(12), 0, 0));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body.setGravity(Gravity.CENTER_VERTICAL);
        scroll.setFillViewport(true);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        return scroll;
    }

    private View buildWideBody(boolean shortScreen) {
        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout controlBay = new LinearLayout(this);
        controlBay.setOrientation(LinearLayout.VERTICAL);
        controlBay.setGravity(Gravity.CENTER);
        controlBay.setBackground(bordered(surfaceColor, borderColor, 22, 1));
        int bayPadV = dp(shortScreen ? 14 : 28);
        int bayPadH = dp(shortScreen ? 18 : 28);
        controlBay.setPadding(bayPadH, bayPadV, bayPadH, bayPadV);

        orb = new Orb(this);
        orb.setContentDescription("Bağlantıyı aç veya kapat");
        int screenH = getResources().getConfiguration().screenHeightDp;
        int dialDp = Math.max(132, Math.min(256, screenH - (shortScreen ? 195 : 270)));
        orb.setPreferredDp(dialDp);
        orb.setPalette(bgColor, borderColor, darkMode ? 0xFF39424E : 0xFFC5CCD6, textPrimary);
        orb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { power(); }
        });
        controlBay.addView(orb, new LinearLayout.LayoutParams(-2, -2));

        headline = centered(sansText("", shortScreen ? 21 : 26, textPrimary, true));
        headline.setLetterSpacing(-0.025f);
        controlBay.addView(headline, marginLp(-1, -2, 0, dp(shortScreen ? 10 : 20), 0, dp(4)));

        hint = centered(sansText("", shortScreen ? 12 : 14, textSecondary, false));
        hint.setLineSpacing(dp(2), 1f);
        controlBay.addView(hint, marginLp(-1, -2, dp(8), 0, dp(8), dp(shortScreen ? 8 : 12)));

        timerView = centered(monoText(getString(R.string.timer_zero), 13, accentGreen, true));
        timerView.setPadding(dp(12), dp(5), dp(12), dp(5));
        timerView.setBackground(bordered(bgColor, borderColor, 999, 1));
        timerView.setVisibility(View.INVISIBLE);
        controlBay.addView(timerView, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -1, 1.05f);
        leftLp.setMargins(0, 0, dp(16), 0);
        columns.addView(controlBay, leftLp);

        ScrollView rightScroll = new ScrollView(this);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setFillViewport(true);

        LinearLayout sidePane = new LinearLayout(this);
        sidePane.setOrientation(LinearLayout.VERTICAL);
        sidePane.setGravity(Gravity.CENTER_VERTICAL);

        sidePane.addView(buildScopeCard(), new LinearLayout.LayoutParams(-1, -2));

        rightScroll.addView(sidePane, new FrameLayout.LayoutParams(-1, -2));
        columns.addView(rightScroll, new LinearLayout.LayoutParams(0, -1, 0.95f));
        return columns;
    }


    private View buildTopBar() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, dp(2), 0, dp(6));

        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(bordered(accentGreenTint, darkMode ? 0x3310B981 : 0x44059669, 10, 1));
        ImageView markIcon = icon(R.drawable.ic_apps, accentGreen, 18);
        mark.addView(markIcon, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        top.addView(mark, marginLp(dp(34), dp(34), 0, 0, dp(11), 0));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = sansText("GoodbyeDPI TR", 19, textPrimary, true);
        title.setLetterSpacing(-0.02f);
        brand.addView(title);
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout themeBtn = new FrameLayout(this);
        themeBtn.setMinimumWidth(dp(48));
        themeBtn.setMinimumHeight(dp(48));
        themeBtn.setBackground(ripple(bordered(surfaceColor, borderColor, 24, 1)));
        themeBtn.setContentDescription(darkMode ? "Açık tema" : "Koyu tema");
        themeBtn.setFocusable(true);
        themeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int next = darkMode ? 1 : 2;
                preferences().edit().putInt(PREF_THEME, next).apply();
                applyNightMode(next);
                crossfade(new Runnable() {
                    public void run() { build(); }
                });
            }
        });
        themeBtn.addView(icon(darkMode ? R.drawable.ic_sun : R.drawable.ic_moon, textPrimary, 19),
                new FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER));
        top.addView(themeBtn, marginLp(dp(48), dp(48), 0, 0, dp(8), 0));

        FrameLayout gearBtn = new FrameLayout(this);
        gearBtn.setMinimumWidth(dp(48));
        gearBtn.setMinimumHeight(dp(48));
        gearBtn.setBackground(ripple(bordered(surfaceColor, borderColor, 24, 1)));
        gearBtn.setContentDescription("Ayarlar");
        gearBtn.setFocusable(true);
        gearBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        gearBtn.addView(icon(R.drawable.ic_settings, textPrimary, 20),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        top.addView(gearBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));

        return top;
    }

    private View buildScopeCard() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(1), dp(1), dp(1), dp(1));
        info.setBackground(bordered(surfaceColor, borderColor, 18, 1));
        scopeCell = new LinearLayout(this);
        scopeCell.setOrientation(LinearLayout.VERTICAL);
        scopeCell.setPadding(dp(15), dp(13), dp(15), dp(13));
        scopeCell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        scopeCell.addView(metaLabel(R.drawable.ic_apps, "Kapsam"));
        scopeValue = sansText("", 13, textPrimary, true);
        scopeCell.addView(scopeValue, marginLp(-1, -2, 0, dp(5), 0, 0));
        LinearLayout cells = new LinearLayout(this);
        cells.setGravity(Gravity.CENTER_VERTICAL);
        cells.addView(scopeCell, new LinearLayout.LayoutParams(0, -2, 1f));
        View split = new View(this);
        split.setBackgroundColor(borderColor);
        cells.addView(split, new LinearLayout.LayoutParams(dp(1), dp(36)));
        LinearLayout dnsCell = new LinearLayout(this);
        dnsCell.setOrientation(LinearLayout.VERTICAL);
        dnsCell.setPadding(dp(15), dp(13), dp(12), dp(13));
        dnsCell.addView(metaLabel(R.drawable.ic_dns, "DNS"));
        dnsValue = sansText("", 13, textPrimary, true);
        dnsValue.setSingleLine(true);
        dnsValue.setEllipsize(TextUtils.TruncateAt.END);
        dnsCell.addView(dnsValue, marginLp(-1, -2, 0, dp(5), 0, 0));
        cells.addView(dnsCell, new LinearLayout.LayoutParams(0, -2, 1f));
        info.addView(cells, new LinearLayout.LayoutParams(-1, -2));
        telemetryDivider = new View(this);
        telemetryDivider.setBackgroundColor(borderColor);
        info.addView(telemetryDivider, new LinearLayout.LayoutParams(-1, dp(1)));
        speedText = centered(monoText("", 11, textSecondary, false));
        speedText.setPadding(dp(10), dp(12), dp(10), dp(12));
        info.addView(speedText, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.setBackground(bordered(surfaceColor, borderColor, 18, 1));
        card.addView(metaLabel(R.drawable.ic_apps, "Yönlendirme Kapsamı"), marginLp(-1, -2, dp(2), 0, 0, dp(10)));

        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);
        LinearLayout track = new LinearLayout(this);
        track.setPadding(dp(4), dp(4), dp(4), dp(4));
        track.setBackground(bordered(subtleColor, borderColor, 13, 1));
        track.addView(segmentTab("Tüm uygulamalar", !discordOnly, scopeAction(false)),
                new LinearLayout.LayoutParams(0, dp(48), 1f));
        track.addView(segmentTab("Yalnızca Discord", discordOnly, scopeAction(true)),
                new LinearLayout.LayoutParams(0, dp(48), 1f));
        card.addView(track, new LinearLayout.LayoutParams(-1, -2));
        column.addView(info, new LinearLayout.LayoutParams(-1, -2));
        column.addView(card, marginLp(-1, -2, 0, dp(12), 0, 0));

        LinearLayout dnsBox = new LinearLayout(this);
        dnsBox.setOrientation(LinearLayout.VERTICAL);
        dnsBox.setPadding(dp(14), dp(12), dp(14), dp(14));
        dnsBox.setBackground(bordered(surfaceColor, borderColor, 18, 1));
        dnsBox.addView(metaLabel(R.drawable.ic_dns, "DNS Seçimi"), marginLp(-1, -2, dp(2), 0, 0, dp(10)));
        dnsBox.addView(dnsSelector(), new LinearLayout.LayoutParams(-1, dp(50)));
        column.addView(dnsBox, marginLp(-1, -2, 0, dp(12), 0, 0));
        return column;
    }




    private LinearLayout buildThemeSegment() {
        LinearLayout segTrack = new LinearLayout(this);
        segTrack.setOrientation(LinearLayout.HORIZONTAL);
        segTrack.setPadding(dp(4), dp(4), dp(4), dp(4));
        segTrack.setBackground(bordered(subtleColor, borderColor, 13, 1));
        String[] themes = {"Sistem", "Açık", "Koyu"};
        int currentTheme = preferences().getInt(PREF_THEME, 0);
        for (int i = 0; i < themes.length; i++) {
            final int choice = i;
            boolean active = i == currentTheme;
            segTrack.addView(segmentTab(themes[i], active, new Runnable() {
                public void run() {
                    if (preferences().getInt(PREF_THEME, 0) == choice) return;
                    preferences().edit().putInt(PREF_THEME, choice).apply();
                    applyNightMode(choice);
                    crossfade(new Runnable() {
                        public void run() { build(); }
                    });
                }
            }), new LinearLayout.LayoutParams(0, dp(48), 1f));
        }
        return segTrack;
    }

    private TextView segmentTab(String label, boolean active, final Runnable onTap) {
        TextView tab = centered(sansText(label, 12, active ? textPrimary : textSecondary, active));
        tab.setSingleLine(true);
        tab.setEllipsize(TextUtils.TruncateAt.END);
        tab.setMinHeight(dp(48));
        GradientDrawable tabBg = active
                ? bordered(surfaceColor, borderColor, 9, 1)
                : round(0x00000000, 9);
        tab.setBackground(ripple(tabBg));
        tab.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onTap.run(); }
        });
        return tab;
    }

    private LinearLayout metaLabel(int iconRes, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(icon(iconRes, textSecondary, 13), marginLp(dp(13), dp(13), 0, 0, dp(6), 0));
        TextView tv = monoText(label, 10, textSecondary, true);
        tv.setLetterSpacing(0.08f);
        row.addView(tv);
        return row;
    }

    private void crossfade(Runnable change) {
        if (screen == null) change.run();
        else snapshotFade(change);
    }


    private void showSettings(boolean animate) {
        if (panel != null) settingsScroll = panel.getScrollY();
        if (overlay != null && screen != null) screen.removeView(overlay);
        if (dnsMenu != null && screen != null) {
            screen.removeView(dnsMenu);
            dnsMenu = null;
        }
        settingsOpen = true;

        FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(darkMode ? 0xAA000000 : 0x66000000);
        dim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeSettings(); }
        });

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);

        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(surfaceColor);
        if (wideLayout) {
            sheetBg.setCornerRadii(new float[]{dp(24), dp(24), 0, 0, 0, 0, dp(24), dp(24)});
            sheet.setPadding(dp(22), dp(18) + insetTop, dp(22) + insetRight, dp(20) + insetBottom);
        } else {
            sheetBg.setCornerRadii(new float[]{dp(26), dp(26), dp(26), dp(26), 0, 0, 0, 0});
            sheet.setPadding(dp(20), dp(12), dp(20), dp(20) + insetBottom);
        }
        sheetBg.setStroke(dp(1), borderColor);
        sheet.setBackground(sheetBg);

        if (!wideLayout) {
            View handle = new View(this);
            handle.setBackground(round(borderColor, 999));
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(40), dp(4));
            hLp.gravity = Gravity.CENTER_HORIZONTAL;
            hLp.setMargins(0, 0, 0, dp(12));
            sheet.addView(handle, hLp);
        }

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = sansText("Ayarlar", 20, textPrimary, true);
        title.setLetterSpacing(-0.02f);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout closeBtn = new FrameLayout(this);
        closeBtn.setContentDescription("Kapat");
        closeBtn.setBackground(ripple(round(subtleColor, 24)));
        closeBtn.addView(icon(R.drawable.ic_close, textPrimary, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeSettings(); }
        });
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(48), dp(48)));
        sheet.addView(header, marginLp(-1, -2, 0, 0, 0, dp(6)));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        fillSettings(box);

        final ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(box);
        scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private final int target = settingsScroll;

            public boolean onPreDraw() {
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                scroll.scrollTo(0, target);
                return true;
            }
        });
        sheet.addView(scroll, new LinearLayout.LayoutParams(-1, wideLayout ? 0 : -2, wideLayout ? 1f : 0f));

        FrameLayout.LayoutParams sheetLp;
        if (wideLayout) {
            int width = Math.min(dp(400), getResources().getDisplayMetrics().widthPixels * 75 / 100);
            sheetLp = new FrameLayout.LayoutParams(width, -1, Gravity.END);
        } else {
            sheetLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            sheetLp.setMargins(0, dp(48) + insetTop, 0, 0);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        }
        dim.addView(sheet, sheetLp);

        settingsSheet = sheet;
        panel = scroll;
        overlay = dim;
        screen.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        if (animate) {
            dim.setAlpha(0f);
            dim.animate().alpha(1f).setDuration(220);
            if (wideLayout) {
                sheet.setTranslationX(dp(400));
                sheet.animate().translationX(0f).setDuration(240).setInterpolator(new DecelerateInterpolator());
            } else {
                sheet.setTranslationY(dp(420));
                sheet.animate().translationY(0f).setDuration(240).setInterpolator(new DecelerateInterpolator());
            }
        }
    }

    private void closeSettings() {
        if (!settingsOpen || overlay == null) return;
        settingsOpen = false;
        final View old = overlay;
        final View oldSheet = settingsSheet;
        final boolean wide = wideLayout;
        old.setOnClickListener(null);
        overlay = null;
        panel = null;
        settingsSheet = null;
        settingsScroll = 0;
        if (oldSheet != null) {
            if (wide) {
                float dx = oldSheet.getWidth() > 0 ? oldSheet.getWidth() : dp(400);
                oldSheet.animate().translationX(dx).setDuration(200).setInterpolator(new AccelerateInterpolator());
            } else {
                float dy = oldSheet.getHeight() > 0 ? oldSheet.getHeight() : dp(420);
                oldSheet.animate().translationY(dy).setDuration(200).setInterpolator(new AccelerateInterpolator());
            }
        }
        old.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
            public void run() {
                if (screen != null) screen.removeView(old);
            }
        });
    }

    private void fillSettings(LinearLayout box) {
        sectionHeader(box, "Görünüm");
        box.addView(buildThemeSegment(), new LinearLayout.LayoutParams(-1, -2));

        sectionHeader(box, "Yönlendirme Kapsamı");
        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);
        LinearLayout scopeCard = new LinearLayout(this);
        scopeCard.setOrientation(LinearLayout.VERTICAL);
        scopeCard.setPadding(dp(1), dp(1), dp(1), dp(1));
        scopeCard.setBackground(bordered(bgColor, borderColor, 16, 1));
        scopeCard.addView(optionRow(R.drawable.ic_apps, "Tüm uygulamalar", !discordOnly, scopeAction(false)));
        View divider = new View(this);
        divider.setBackgroundColor(borderColor);
        scopeCard.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        scopeCard.addView(optionRow(R.drawable.ic_globe, "Yalnızca Discord", discordOnly, scopeAction(true)));
        corners(scopeCard.getChildAt(0), 15, true, false);
        corners(scopeCard.getChildAt(2), 15, false, true);
        box.addView(scopeCard, new LinearLayout.LayoutParams(-1, -2));

        sectionHeader(box, "DNS");
        box.addView(dnsSelector(), new LinearLayout.LayoutParams(-1, dp(50)));

        sectionHeader(box, "Diğer");
        LinearLayout sysCard = new LinearLayout(this);
        sysCard.setOrientation(LinearLayout.VERTICAL);
        sysCard.setPadding(dp(1), dp(1), dp(1), dp(1));
        sysCard.setBackground(bordered(bgColor, borderColor, 16, 1));
        if (!batteryFree()) {
            sysCard.addView(actionRow(R.drawable.ic_battery, "Pil kısıtlamasını kaldır",
                    new Runnable() {
                        public void run() { askBattery(); }
                    }));
            View sysDiv = new View(this);
            sysDiv.setBackgroundColor(borderColor);
            sysCard.addView(sysDiv, new LinearLayout.LayoutParams(-1, dp(1)));
        }
        sysCard.addView(actionRow(R.drawable.ic_external, "GitHub",
                new Runnable() {
                    public void run() { openGithub(); }
                }));
        int rows = sysCard.getChildCount();
        for (int i = 0; i < rows; i += 2) {
            corners(sysCard.getChildAt(i), 15, i == 0, i == rows - 1);
        }
        box.addView(sysCard, new LinearLayout.LayoutParams(-1, -2));

        TextView version = centered(monoText("Sürüm " + appVersion(), 11, textSecondary, false));
        version.setPadding(0, dp(16), 0, dp(4));
        box.addView(version);
    }



    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    private View optionRow(int iconRes, String title, boolean selected, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setMinimumHeight(dp(56));
        row.setBackground(ripple(round(0x00000000, 12)));
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { action.run(); }
        });

        FrameLayout lead = new FrameLayout(this);
        lead.setBackground(round(selected ? accentGreenTint : subtleColor, 10));
        lead.addView(icon(iconRes, selected ? accentGreen : textSecondary, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        row.addView(lead, marginLp(dp(34), dp(34), 0, 0, dp(12), 0));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(sansText(title, 14, textPrimary, true));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout check = new FrameLayout(this);
        if (selected) {
            check.setBackground(round(accentGreen, 999));
            check.addView(icon(R.drawable.ic_check, 0xFFFFFFFF, 14),
                    new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        } else {
            check.setBackground(bordered(0x00000000, borderColor, 999, 2));
        }
        row.addView(check, marginLp(dp(22), dp(22), dp(10), 0, 0, 0));

        return row;
    }

    private View actionRow(int iconRes, String title, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setMinimumHeight(dp(56));
        row.setBackground(ripple(round(0x00000000, 12)));
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { action.run(); }
        });

        FrameLayout lead = new FrameLayout(this);
        lead.setBackground(round(subtleColor, 10));
        lead.addView(icon(iconRes, textSecondary, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        row.addView(lead, marginLp(dp(34), dp(34), 0, 0, dp(12), 0));
        row.addView(sansText(title, 14, textPrimary, true), new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private void sectionHeader(LinearLayout box, String title) {
        TextView t = monoText(title, 10, textSecondary, true);
        t.setLetterSpacing(0.10f);
        t.setPadding(dp(2), dp(18), 0, dp(8));
        box.addView(t);
    }

    private Runnable scopeAction(final boolean discordOnly) {
        return new Runnable() {
            public void run() {
                if (preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true) == discordOnly) return;
                preferences().edit().putBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, discordOnly).apply();
                GoodbyeVpnService.restart(MainActivity.this);
                snapshotFade(new Runnable() {
                    public void run() {
                        if (panel != null) settingsScroll = panel.getScrollY();
                        panel = null;
                        build();
                    }
                });
            }
        };
    }


    private void openGithub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB)));
        } catch (RuntimeException e) {
            toast("Tarayıcı bulunamadı");
        }
    }

    private boolean batteryFree() {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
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

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == REQUEST_NOTIFICATIONS) firstBatteryAsk();
    }

    private void power() {
        if (GoodbyeVpnService.state() != GoodbyeVpnService.OFF) {
            GoodbyeVpnService.stop(this);
            return;
        }
        Intent permission = null;
        try {
            permission = android.net.VpnService.prepare(this);
        } catch (RuntimeException ignored) {
        }
        if (permission != null) {
            preferences().edit().putBoolean(GoodbyeVpnService.PREF_GRANTED, false).apply();
            askVpn(permission);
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
        } else {
            toast(getString(R.string.perm_needed));
        }
        firstPrompts();
    }

    private void refresh() {
        if (orb == null) return;
        int state = GoodbyeVpnService.state();
        String err = GoodbyeVpnService.error();

        int orbMode = Orb.MODE_IDLE;
        int orbAccent = textSecondary;
        int orbTint = bgColor;
        String title = "Bağlı değil", detail = "Başlatmak için daireye dokun";
        if (err != null) detail = err;

        if (state == GoodbyeVpnService.STARTING) {
            orbMode = Orb.MODE_BUSY;
            orbAccent = accentAmber;
            orbTint = accentAmberTint;
            title = "Bağlanıyor…";
            detail = "Bağlantı doğrulanıyor";
        } else if (state == GoodbyeVpnService.CONNECTED) {
            orbMode = Orb.MODE_ACTIVE;
            orbAccent = accentGreen;
            orbTint = accentGreenTint;
            title = "Bağlısınız";
            detail = "Bağlantıyı kesmek için daireye dokun";
        } else if (state == GoodbyeVpnService.PROBLEM) {
            orbMode = Orb.MODE_BUSY;
            orbAccent = accentAmber;
            orbTint = accentAmberTint;
            title = "Bağlantı doğrulanamadı";
            detail = "Otomatik olarak yeniden deneniyor";
        } else if (state == GoodbyeVpnService.OFFLINE) {
            orbMode = Orb.MODE_ERROR;
            orbAccent = accentRed;
            orbTint = accentRedTint;
            title = "İnternet bekleniyor";
            detail = "Bağlantı gelince devam edecek";
        } else if (err != null) {
            orbMode = Orb.MODE_ERROR;
            orbAccent = accentRed;
            orbTint = accentRedTint;
        }

        orb.setState(orbMode, orbAccent, orbTint);
        headline.setText(title);
        hint.setText(detail);

        boolean showLive = state == GoodbyeVpnService.CONNECTED;
        int dns = dnsChoice();
        if (dns < 0 && showLive) dns = GoodbyeVpnService.activeDns();
        dnsValue.setText(dnsText(dns));
        scopeValue.setText(preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true)
                ? "Yalnızca Discord" : "Tüm uygulamalar");
        if (scopeShape != (showLive ? 1 : 2)) {
            scopeShape = showLive ? 1 : 2;
            float r = dp(17), low = showLive ? 0 : r;
            GradientDrawable shape = round(0x00000000, 0);
            shape.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, low, low});
            scopeCell.setBackground(ripple(shape));
        }
        telemetryDivider.setVisibility(showLive ? View.VISIBLE : View.GONE);
        speedText.setVisibility(showLive ? View.VISIBLE : View.GONE);
        if (showLive) updateStats();

        tick.run();
    }

    private void updateStats() {
        if (speedText == null) return;
        int dns = dnsChoice();
        if (dns < 0) dns = GoodbyeVpnService.activeDns();
        dnsValue.setText(dnsText(dns));
        speedText.setText("↓ " + GoodbyeVpnService.size(GoodbyeVpnService.receivedBytes())
                + " | " + GoodbyeVpnService.size(GoodbyeVpnService.receivedSpeed()) + "/s  ↑ "
                + GoodbyeVpnService.size(GoodbyeVpnService.sentBytes())
                + " | " + GoodbyeVpnService.size(GoodbyeVpnService.sentSpeed()) + "/s");
    }



    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        GoodbyeVpnService.observe(changed);
        GoodbyeWidget.refreshAll(this);
        if (settingsOpen) showSettings(false);
        if (orb != null) orb.run(true);
        refresh();
    }

    @Override protected void onPause() {
        resumed = false;
        GoodbyeVpnService.forget(changed);
        ui.removeCallbacks(tick);
        if (orb != null) orb.run(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (dnsMenu != null) closeDnsMenu();
        else if (settingsOpen) closeSettings();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("settings", settingsOpen);
        out.putInt("scroll", panel != null ? panel.getScrollY() : settingsScroll);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView centered(TextView t) {
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView sansText(String s, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        try {
            t.setTypeface(Typeface.create(sansFont != null ? sansFont : Typeface.SANS_SERIF,
                    bold ? Typeface.BOLD : Typeface.NORMAL));
        } catch (Throwable ignored) {
            t.setTypeface(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
        }
        return t;
    }

    private TextView monoText(String s, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        try {
            t.setTypeface(Typeface.create(monoFont != null ? monoFont : Typeface.MONOSPACE,
                    bold ? Typeface.BOLD : Typeface.NORMAL));
        } catch (Throwable ignored) {
            t.setTypeface(Typeface.MONOSPACE, bold ? Typeface.BOLD : Typeface.NORMAL);
        }
        return t;
    }

    private ImageView icon(int resId, int tint, int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new ViewGroup.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable bordered(int color, int strokeColor, int radiusDp, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        return g;
    }

    private int dnsChoice() {
        int i = preferences().getInt(GoodbyeVpnService.PREF_DNS, -1);
        return i >= 0 && i < GoodbyeVpnService.DNS_NAMES.length ? i : -1;
    }

    private String dnsText(int i) {
        if (i < 0) return "\uD83C\uDF10  Otomatik";
        return GoodbyeVpnService.DNS_FLAGS[i] + "  " + GoodbyeVpnService.DNS_NAMES[i];
    }

    private View dnsSelector() {
        final LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(dp(14), 0, dp(14), 0);
        field.setBackground(ripple(bordered(subtleColor, borderColor, 13, 1)));
        field.addView(sansText(dnsText(dnsChoice()), 14, textPrimary, true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        final View arrow = icon(R.drawable.ic_chevron, textSecondary, 20);
        field.addView(arrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
        field.setFocusable(true);
        field.setContentDescription("DNS seç: " + dnsText(dnsChoice()));
        field.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openDnsMenu(field, arrow); }
        });
        return field;
    }

    private void openDnsMenu(View anchor, final View arrow) {
        if (dnsMenu != null || screen == null) return;
        int[] at = new int[2], base = new int[2];
        anchor.getLocationInWindow(at);
        screen.getLocationInWindow(base);
        int x = at[0] - base[0], y = at[1] - base[1];

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(5), dp(5), dp(5), dp(5));
        int selected = dnsChoice();
        for (int i = -1; i < GoodbyeVpnService.DNS_NAMES.length; i++) {
            final int choice = i;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), 0, dp(12), 0);
            row.setBackground(ripple(round(i == selected ? subtleColor : 0x00000000, 10)));
            row.addView(sansText(dnsText(i), 14, textPrimary, i == selected),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            if (i == selected) row.addView(icon(R.drawable.ic_check, accentGreen, 16),
                    new LinearLayout.LayoutParams(dp(16), dp(16)));
            row.setFocusable(true);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { chooseDns(choice); }
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        }

        int need = dp(48 * (GoodbyeVpnService.DNS_NAMES.length + 1) + 10);
        int below = screen.getHeight() - insetBottom - y - anchor.getHeight() - dp(12);
        int above = y - insetTop - dp(12);
        boolean down = below >= need || below >= above;
        int height = Math.min(need, down ? below : above);

        ScrollView menu = new ScrollView(this);
        menu.setVerticalScrollBarEnabled(false);
        menu.setBackground(bordered(surfaceColor, borderColor, 15, 1));
        menu.setClipToOutline(true);
        menu.setElevation(dp(10));
        menu.addView(list);

        FrameLayout catcher = new FrameLayout(this);
        catcher.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeDnsMenu(); }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(anchor.getWidth(), height);
        lp.leftMargin = x;
        lp.topMargin = down ? y + anchor.getHeight() + dp(6) : y - height - dp(6);
        catcher.addView(menu, lp);
        screen.addView(catcher, new FrameLayout.LayoutParams(-1, -1));
        dnsMenu = catcher;
        dnsArrow = arrow;

        menu.setPivotX(anchor.getWidth() / 2f);
        menu.setPivotY(down ? 0 : height);
        menu.setAlpha(0f);
        menu.setScaleX(0.94f);
        menu.setScaleY(0.6f);
        menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                .setInterpolator(new DecelerateInterpolator());
        arrow.animate().rotation(180f).setDuration(200);
    }

    private void closeDnsMenu() {
        if (dnsMenu == null) return;
        final FrameLayout old = dnsMenu;
        dnsMenu = null;
        old.setClickable(false);
        View menu = old.getChildAt(0);
        dnsArrow.animate().rotation(0f).setDuration(150);
        menu.animate().alpha(0f).scaleY(0.6f).setDuration(150).withEndAction(new Runnable() {
            public void run() { if (screen != null) screen.removeView(old); }
        });
    }

    private void chooseDns(int choice) {
        if (choice == dnsChoice()) {
            closeDnsMenu();
            return;
        }
        preferences().edit().putInt(GoodbyeVpnService.PREF_DNS, choice).apply();
        GoodbyeVpnService.restart(this);
        if (panel != null) settingsScroll = panel.getScrollY();
        panel = null;
        crossfade(new Runnable() {
            public void run() { build(); }
        });
    }

    private void corners(View row, int radius, boolean top, boolean bottom) {
        float t = top ? dp(radius) : 0, b = bottom ? dp(radius) : 0;
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0x00000000);
        shape.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        row.setBackground(ripple(shape));
    }

    private Drawable ripple(GradientDrawable content) {
        GradientDrawable over = (GradientDrawable) content.getConstantState().newDrawable().mutate();
        over.setColor(surfaceColor);
        over.setStroke(dp(1), darkMode ? 0xFF3A424E : 0xFFC5CCD6);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, over);
        states.addState(new int[]{android.R.attr.state_hovered}, over);
        states.addState(new int[]{android.R.attr.state_focused}, over);
        states.addState(new int[0], content);
        states.setEnterFadeDuration(180);
        states.setExitFadeDuration(220);
        return states;
    }



    private LinearLayout.LayoutParams marginLp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private void applyNightMode(int choice) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            getSplashScreen().setSplashScreenTheme(
                    choice == 1 ? R.style.Splash_Light : choice == 2 ? R.style.Splash_Dark : 0);
        } catch (Throwable ignored) {
        }
        try {
            ((UiModeManager) getSystemService(UI_MODE_SERVICE)).setApplicationNightMode(
                    choice == 1 ? UiModeManager.MODE_NIGHT_NO
                            : choice == 2 ? UiModeManager.MODE_NIGHT_YES : UiModeManager.MODE_NIGHT_AUTO);
        } catch (RuntimeException ignored) {
        }
    }
    private void firstBatteryAsk() {
        if (preferences().getBoolean(PREF_BATTERY, false)) return;
        preferences().edit().putBoolean(PREF_BATTERY, true).apply();
        askBattery();
    }
    private boolean dark() {
        int mode = preferences().getInt(PREF_THEME, 0);
        return mode == 2 || mode == 0 && (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void snapshotFade(Runnable change) {
        int oldStatus = getWindow().getStatusBarColor();
        int oldNavigation = getWindow().getNavigationBarColor();
        Bitmap before = null;
        if (screen.getWidth() > 0 && screen.getHeight() > 0) {
            try {
                before = Bitmap.createBitmap(screen.getWidth(), screen.getHeight(), Bitmap.Config.ARGB_8888);
                screen.draw(new Canvas(before));
            } catch (RuntimeException | OutOfMemoryError e) {
                before = null;
            }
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
}
