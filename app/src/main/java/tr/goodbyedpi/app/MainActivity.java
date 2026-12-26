package tr.goodbyedpi.app;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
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
    private static final String PREF_THEME = "theme", PREF_NOTIF = "notif_asked";
    private static final String ACTION_CONNECT = "tr.goodbyedpi.app.CONNECT";

    private int bgColor, surfaceColor, subtleColor, borderColor, textPrimary, textSecondary;
    private int accentGreen, accentGreenTint, accentAmber, accentAmberTint, accentRed, accentRedTint;
    private boolean darkMode, resumed, settingsOpen, wideLayout;

    private Typeface sansFont, monoFont;
    private FrameLayout screen;
    private LinearLayout rootContent;
    private Orb orb;
    private View statusDot, overlay, telemetryDivider, telemetryRow;
    private LinearLayout statusPill, errorCard, settingsSheet;
    private TextView statusBadge, headline, hint, timerView, errorText;
    private TextView scopeValue, dnsValue, speedDown, speedUp, strategyValue;
    private ScrollView panel;
    private int settingsScroll;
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
                    timerView.setText(DateUtils.formatElapsedTime((SystemClock.elapsedRealtime() - start) / 1000));
                    timerView.setVisibility(View.VISIBLE);
                } else {
                    timerView.setText(R.string.timer_zero);
                    timerView.setVisibility(View.INVISIBLE);
                }
            }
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
        build();
        GoodbyeVpnService.warm();
        if (saved == null && !connectRequested(getIntent())) firstPrompts();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        build();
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
        if (Build.VERSION.SDK_INT < 33) return;
        SharedPreferences prefs = preferences();
        try {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                    && !prefs.getBoolean(PREF_NOTIF, false)) {
                prefs.edit().putBoolean(PREF_NOTIF, true).apply();
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQUEST_NOTIFICATIONS);
            }
        } catch (RuntimeException ignored) {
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
        Configuration cfg = getResources().getConfiguration();
        wideLayout = isWideMode();
        boolean shortScreen = cfg.screenHeightDp < 460;

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(bgColor);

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
        hero.setPadding(0, dp(shortScreen ? 4 : 12), 0, dp(shortScreen ? 4 : 12));

        buildStatusPill();
        hero.addView(statusPill, marginLp(-2, -2, 0, 0, 0, dp(shortScreen ? 14 : 26)));

        orb = new Orb(this);
        orb.setContentDescription("Bağlantıyı aç veya kapat");
        orb.setPreferredDp(shortScreen ? 172 : 240);
        orb.setPalette(surfaceColor, borderColor, darkMode ? 0xFF39424E : 0xFFC5CCD6, textPrimary);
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
        timerView.setBackground(bordered(surfaceColor, borderColor, 999, 1));
        timerView.setVisibility(View.INVISIBLE);
        hero.addView(timerView, new LinearLayout.LayoutParams(-2, -2));

        errorCard = buildErrorCard();
        hero.addView(errorCard, marginLp(-1, -2, 0, dp(14), 0, 0));

        body.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1f));
        body.addView(buildTelemetryCard(), new LinearLayout.LayoutParams(-1, -2));
        return body;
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

        errorCard = buildErrorCard();
        controlBay.addView(errorCard, marginLp(-1, -2, 0, dp(10), 0, 0));

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, -1, 1.05f);
        leftLp.setMargins(0, 0, dp(16), 0);
        columns.addView(controlBay, leftLp);

        ScrollView rightScroll = new ScrollView(this);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setFillViewport(true);

        LinearLayout sidePane = new LinearLayout(this);
        sidePane.setOrientation(LinearLayout.VERTICAL);
        sidePane.setGravity(Gravity.CENTER_VERTICAL);

        sidePane.addView(buildTelemetryCard(), marginLp(-1, -2, 0, 0, 0, dp(12)));
        sidePane.addView(buildQuickControlCard(), new LinearLayout.LayoutParams(-1, -2));

        rightScroll.addView(sidePane, new FrameLayout.LayoutParams(-1, -2));
        columns.addView(rightScroll, new LinearLayout.LayoutParams(0, -1, 0.95f));
        return columns;
    }

    private void buildStatusPill() {
        statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        statusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.setMargins(0, 0, dp(8), 0);
        statusPill.addView(statusDot, dotLp);
        statusBadge = monoText("", 11, textSecondary, true);
        statusBadge.setLetterSpacing(0.08f);
        statusPill.addView(statusBadge);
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
        TextView title = sansText("GoodbyeDPI", 19, textPrimary, true);
        title.setLetterSpacing(-0.02f);
        brand.addView(title);
        TextView badge = monoText("TR", 10, textSecondary, true);
        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
        badge.setBackground(bordered(surfaceColor, borderColor, 6, 1));
        brand.addView(badge, marginLp(-2, -2, dp(8), dp(1), 0, 0));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));

        if (wideLayout) {
            buildStatusPill();
            top.addView(statusPill, marginLp(-2, -2, 0, 0, dp(10), 0));
        }

        FrameLayout themeBtn = new FrameLayout(this);
        themeBtn.setMinimumWidth(dp(48));
        themeBtn.setMinimumHeight(dp(48));
        themeBtn.setBackground(ripple(bordered(surfaceColor, borderColor, 24, 1), darkMode ? 0x22FFFFFF : 0x18000000));
        themeBtn.setContentDescription(darkMode ? "Açık tema" : "Koyu tema");
        themeBtn.setFocusable(true);
        themeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int next = darkMode ? 1 : 2;
                preferences().edit().putInt(PREF_THEME, next).apply();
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
        gearBtn.setBackground(ripple(bordered(surfaceColor, borderColor, 24, 1), darkMode ? 0x22FFFFFF : 0x18000000));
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

    private LinearLayout buildErrorCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(10), dp(4), dp(10));
        card.setBackground(bordered(accentRedTint, darkMode ? 0x55EF4444 : 0x44DC2626, 14, 1));
        card.setVisibility(View.GONE);

        card.addView(icon(R.drawable.ic_alert, accentRed, 18),
                marginLp(dp(18), dp(18), 0, 0, dp(10), 0));

        errorText = sansText("", 13, accentRed, false);
        errorText.setLineSpacing(dp(2), 1f);
        card.addView(errorText, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout dismiss = new FrameLayout(this);
        dismiss.setContentDescription("Hatayı kapat");
        dismiss.setBackground(ripple(round(0x00000000, 24), darkMode ? 0x22FFFFFF : 0x14000000));
        dismiss.addView(icon(R.drawable.ic_close, accentRed, 16),
                new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        dismiss.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                GoodbyeVpnService.clearError();
                refresh();
            }
        });
        card.addView(dismiss, new LinearLayout.LayoutParams(dp(48), dp(48)));

        return card;
    }

    private View buildTelemetryCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(bordered(surfaceColor, borderColor, 18, 1));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout scopeCell = new LinearLayout(this);
        scopeCell.setOrientation(LinearLayout.VERTICAL);
        scopeCell.setPadding(dp(16), dp(14), dp(12), dp(14));
        scopeCell.setMinimumHeight(dp(48));
        scopeCell.setBackground(ripple(round(0x00000000, 18), darkMode ? 0x18FFFFFF : 0x10000000));
        scopeCell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSettings(true); }
        });
        scopeCell.addView(metaLabel(R.drawable.ic_apps, "KAPSAM"));
        scopeValue = sansText("", 13, textPrimary, true);
        scopeValue.setSingleLine(true);
        scopeValue.setEllipsize(TextUtils.TruncateAt.END);
        scopeCell.addView(scopeValue, marginLp(-1, -2, 0, dp(5), 0, 0));
        topRow.addView(scopeCell, new LinearLayout.LayoutParams(0, -2, 1f));

        View vLine = new View(this);
        vLine.setBackgroundColor(borderColor);
        topRow.addView(vLine, new LinearLayout.LayoutParams(dp(1), dp(36)));

        LinearLayout dnsCell = new LinearLayout(this);
        dnsCell.setOrientation(LinearLayout.VERTICAL);
        dnsCell.setPadding(dp(16), dp(14), dp(16), dp(14));
        dnsCell.addView(metaLabel(R.drawable.ic_dns, "DNS"));
        dnsValue = monoText(GoodbyeVpnService.dnsLabel(), 12, textPrimary, true);
        dnsValue.setSingleLine(true);
        dnsValue.setEllipsize(TextUtils.TruncateAt.END);
        dnsCell.addView(dnsValue, marginLp(-1, -2, 0, dp(6), 0, 0));
        topRow.addView(dnsCell, new LinearLayout.LayoutParams(0, -2, 1f));

        card.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

        telemetryDivider = new View(this);
        telemetryDivider.setBackgroundColor(borderColor);
        card.addView(telemetryDivider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setGravity(Gravity.CENTER_VERTICAL);
        stats.setPadding(dp(16), dp(11), dp(16), dp(11));

        stats.addView(icon(R.drawable.ic_arrow_down, accentGreen, 14),
                marginLp(dp(14), dp(14), 0, 0, dp(5), 0));
        speedDown = monoText("", 11, textPrimary, false);
        stats.addView(speedDown, marginLp(-2, -2, 0, 0, dp(12), 0));

        stats.addView(icon(R.drawable.ic_arrow_up, textSecondary, 14),
                marginLp(dp(14), dp(14), 0, 0, dp(5), 0));
        speedUp = monoText("", 11, textPrimary, false);
        stats.addView(speedUp, new LinearLayout.LayoutParams(0, -2, 1f));

        strategyValue = monoText("", 11, textSecondary, false);
        stats.addView(strategyValue);

        telemetryRow = stats;
        card.addView(stats, new LinearLayout.LayoutParams(-1, -2));

        return card;
    }

    private View buildQuickControlCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(bordered(surfaceColor, borderColor, 18, 1));

        TextView scopeTitle = monoText("YÖNLENDİRME", 10, textSecondary, true);
        scopeTitle.setLetterSpacing(0.10f);
        card.addView(scopeTitle, marginLp(-1, -2, dp(2), 0, 0, dp(8)));

        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);
        LinearLayout scopeTrack = new LinearLayout(this);
        scopeTrack.setOrientation(LinearLayout.HORIZONTAL);
        scopeTrack.setPadding(dp(4), dp(4), dp(4), dp(4));
        scopeTrack.setBackground(bordered(subtleColor, borderColor, 13, 1));
        scopeTrack.addView(segmentTab("Discord", discordOnly, scopeAction(true, false)),
                new LinearLayout.LayoutParams(0, dp(48), 1f));
        scopeTrack.addView(segmentTab("Tüm uygulamalar", !discordOnly, scopeAction(false, false)),
                new LinearLayout.LayoutParams(0, dp(48), 1f));
        card.addView(scopeTrack, marginLp(-1, -2, 0, 0, 0, dp(14)));

        TextView themeTitle = monoText("GÖRÜNÜM", 10, textSecondary, true);
        themeTitle.setLetterSpacing(0.10f);
        card.addView(themeTitle, marginLp(-1, -2, dp(2), 0, 0, dp(8)));

        card.addView(buildThemeSegment(), new LinearLayout.LayoutParams(-1, -2));
        return card;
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
        tab.setBackground(ripple(tabBg, darkMode ? 0x18FFFFFF : 0x12000000));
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
        final int previousBg = bgColor;
        change.run();
        if (screen == null) return;
        final View cover = new View(this);
        cover.setBackgroundColor(previousBg);
        cover.setClickable(false);
        cover.setFocusable(false);
        final FrameLayout host = screen;
        host.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        cover.animate().alpha(0f).setDuration(190).setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        host.removeView(cover);
                    }
                });
    }

    private void showSettings(boolean animate) {
        if (panel != null) settingsScroll = panel.getScrollY();
        if (overlay != null && screen != null) screen.removeView(overlay);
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
        closeBtn.setBackground(ripple(round(subtleColor, 24), darkMode ? 0x22FFFFFF : 0x14000000));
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
        sectionHeader(box, "GÖRÜNÜM");
        box.addView(buildThemeSegment(), new LinearLayout.LayoutParams(-1, -2));

        sectionHeader(box, "YÖNLENDİRME KAPSAMI");
        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);

        LinearLayout scopeCard = new LinearLayout(this);
        scopeCard.setOrientation(LinearLayout.VERTICAL);
        scopeCard.setBackground(bordered(bgColor, borderColor, 16, 1));
        scopeCard.addView(optionRow(R.drawable.ic_apps, "Yalnızca Discord",
                "Discord, Canary ve PTB uygulamaları", discordOnly, scopeAction(true, true)));
        View divider = new View(this);
        divider.setBackgroundColor(borderColor);
        scopeCard.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        scopeCard.addView(optionRow(R.drawable.ic_globe, "Tüm uygulamalar",
                "Yerel ağ adresleri hariç tüm cihaz trafiği", !discordOnly, scopeAction(false, true)));
        box.addView(scopeCard, new LinearLayout.LayoutParams(-1, -2));

        sectionHeader(box, "SİSTEM");
        LinearLayout sysCard = new LinearLayout(this);
        sysCard.setOrientation(LinearLayout.VERTICAL);
        sysCard.setBackground(bordered(bgColor, borderColor, 16, 1));

        boolean exempt = batteryFree();
        sysCard.addView(actionRow(R.drawable.ic_battery, "Pil kısıtlaması",
                exempt ? "Kısıtlanmamış olarak ayarlandı" : "Arka planda kesilmeyi önlemek için izin ver",
                exempt ? "AÇIK" : "İZİN VER",
                exempt ? accentGreen : textPrimary,
                exempt ? null : new Runnable() {
                    public void run() { askBattery(); }
                }));

        View sysDiv = new View(this);
        sysDiv.setBackgroundColor(borderColor);
        sysCard.addView(sysDiv, new LinearLayout.LayoutParams(-1, dp(1)));

        sysCard.addView(actionRow(R.drawable.ic_external, "Kaynak kodu",
                "onurrrk / GoodbyeDPI-Turkey-Android",
                "GitHub",
                textSecondary,
                new Runnable() {
                    public void run() { openGithub(); }
                }));
        box.addView(sysCard, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        infoCard.setBackground(bordered(subtleColor, borderColor, 14, 1));
        TextView info = sansText(
                "Bu uygulama uzak bir VPN sunucusu kullanmaz ve IP adresini gizlemez. "
                        + "Android VPN iznini yalnızca paketleri cihaz içinde işlemek için kullanır. "
                        + "DNS sorguları 77.88.8.8:1253 (Yandex) adresine gönderilir.",
                12, textSecondary, false);
        info.setLineSpacing(dp(3), 1f);
        infoCard.addView(info);
        box.addView(infoCard, marginLp(-1, -2, 0, dp(16), 0, 0));

        TextView version = centered(monoText(getString(R.string.version_format, appVersion()), 11, textSecondary, false));
        version.setPadding(0, dp(16), 0, dp(4));
        box.addView(version);
    }

    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (info != null && info.versionName != null) return info.versionName;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        return "1.0.1-beta";
    }

    private View optionRow(int iconRes, String title, String subtitle, boolean selected, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setMinimumHeight(dp(56));
        row.setBackground(ripple(round(0x00000000, 12), darkMode ? 0x18FFFFFF : 0x10000000));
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
        TextView sub = sansText(subtitle, 12, textSecondary, false);
        texts.addView(sub, marginLp(-1, -2, 0, dp(2), 0, 0));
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

    private View actionRow(int iconRes, String title, String subtitle, String pillLabel,
                           int pillColor, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(13));
        row.setMinimumHeight(dp(56));
        if (action != null) {
            row.setBackground(ripple(round(0x00000000, 12), darkMode ? 0x18FFFFFF : 0x10000000));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { action.run(); }
            });
        }

        FrameLayout lead = new FrameLayout(this);
        lead.setBackground(round(subtleColor, 10));
        lead.addView(icon(iconRes, textSecondary, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        row.addView(lead, marginLp(dp(34), dp(34), 0, 0, dp(12), 0));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(sansText(title, 14, textPrimary, true));
        TextView sub = sansText(subtitle, 12, textSecondary, false);
        texts.addView(sub, marginLp(-1, -2, 0, dp(2), 0, 0));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pill = monoText(pillLabel, 10, pillColor, true);
        pill.setPadding(dp(8), dp(4), dp(8), dp(4));
        pill.setBackground(bordered(surfaceColor, borderColor, 8, 1));
        row.addView(pill, marginLp(-2, -2, dp(8), 0, 0, 0));

        return row;
    }

    private void sectionHeader(LinearLayout box, String title) {
        TextView t = monoText(title, 10, textSecondary, true);
        t.setLetterSpacing(0.10f);
        t.setPadding(dp(2), dp(18), 0, dp(8));
        box.addView(t);
    }

    private Runnable scopeAction(final boolean discordOnly, final boolean fromSettings) {
        return new Runnable() {
            public void run() {
                if (preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true) == discordOnly) return;
                preferences().edit().putBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, discordOnly).apply();
                GoodbyeVpnService.restart(MainActivity.this);
                if (fromSettings) {
                    refresh();
                    showSettings(false);
                } else {
                    build();
                }
            }
        };
    }

    private void openGithub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB)));
        } catch (RuntimeException e) {
            toast("Tarayıcı bulunamadı.");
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
            toast("Ayar ekranı açılamadı.");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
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
            toast("Bu cihaz VPN bağlantısına izin vermiyor.");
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
        boolean hasErr = err != null && state == GoodbyeVpnService.OFF;

        int dotColor = textSecondary;
        int pillBg = surfaceColor;
        int pillBorder = borderColor;
        int orbMode = Orb.MODE_IDLE;
        int orbAccent = textSecondary;
        int orbTint = wideLayout ? bgColor : surfaceColor;
        String detail = "Bağlantıyı başlatmak için düğmeye dokun.";

        if (state == GoodbyeVpnService.STARTING) {
            dotColor = accentAmber;
            pillBg = accentAmberTint;
            pillBorder = darkMode ? 0x55F59E0B : 0x44D97706;
            orbMode = Orb.MODE_BUSY;
            orbAccent = accentAmber;
            orbTint = accentAmberTint;
            detail = "Uygun TLS yöntemi test ediliyor.";
        } else if (state == GoodbyeVpnService.CONNECTED) {
            dotColor = accentGreen;
            pillBg = accentGreenTint;
            pillBorder = darkMode ? 0x5510B981 : 0x44059669;
            orbMode = Orb.MODE_ACTIVE;
            orbAccent = accentGreen;
            orbTint = accentGreenTint;
            detail = "Durdurmak için düğmeye tekrar dokun.";
        } else if (state == GoodbyeVpnService.PROBLEM) {
            dotColor = accentAmber;
            pillBg = accentAmberTint;
            pillBorder = darkMode ? 0x55F59E0B : 0x44D97706;
            orbMode = Orb.MODE_BUSY;
            orbAccent = accentAmber;
            orbTint = accentAmberTint;
            detail = "Otomatik olarak yeniden deneniyor.";
        } else if (state == GoodbyeVpnService.OFFLINE) {
            dotColor = accentRed;
            pillBg = accentRedTint;
            pillBorder = darkMode ? 0x55EF4444 : 0x44DC2626;
            orbMode = Orb.MODE_ERROR;
            orbAccent = accentRed;
            orbTint = accentRedTint;
            detail = "İnternet bağlantısı geldiğinde devam edecek.";
        } else if (hasErr) {
            dotColor = accentRed;
            pillBg = accentRedTint;
            pillBorder = darkMode ? 0x55EF4444 : 0x44DC2626;
            orbMode = Orb.MODE_ERROR;
            orbAccent = accentRed;
            orbTint = accentRedTint;
            detail = "Tekrar denemek için düğmeye dokun.";
        }

        statusPill.setBackground(bordered(pillBg, pillBorder, 999, 1));
        statusDot.setBackground(round(dotColor, 999));
        statusBadge.setTextColor(dotColor);
        statusBadge.setText(Labels.badge(state, hasErr));

        orb.setState(orbMode, orbAccent, orbTint);
        headline.setText(Labels.headline(state));
        hint.setText(detail);

        if (hasErr) {
            errorText.setText(err);
            errorCard.setVisibility(View.VISIBLE);
        } else {
            errorCard.setVisibility(View.GONE);
        }

        boolean discordOnly = preferences().getBoolean(GoodbyeVpnService.PREF_DISCORD_ONLY, true);
        scopeValue.setText(discordOnly ? "Yalnızca Discord" : "Tüm uygulamalar");
        dnsValue.setText(GoodbyeVpnService.dnsLabel());

        boolean showLive = state == GoodbyeVpnService.CONNECTED;
        telemetryDivider.setVisibility(showLive ? View.VISIBLE : View.GONE);
        telemetryRow.setVisibility(showLive ? View.VISIBLE : View.GONE);
        if (showLive) {
            speedDown.setText(getString(R.string.rate_total_format,
                    GoodbyeVpnService.size(GoodbyeVpnService.receivedSpeed()),
                    GoodbyeVpnService.size(GoodbyeVpnService.receivedBytes())));
            speedUp.setText(getString(R.string.speed_format,
                    GoodbyeVpnService.size(GoodbyeVpnService.sentSpeed())));
            strategyValue.setText(Labels.strategyName(GoodbyeVpnService.activeStrategy()));
        }

        tick.run();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        GoodbyeVpnService.observe(changed);
        GoodbyeWidget.refreshAll(this);
        if (settingsOpen && overlay == null) showSettings(false);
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
        if (settingsOpen) closeSettings();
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

    private RippleDrawable ripple(GradientDrawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    private LinearLayout.LayoutParams marginLp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(l, t, r, b);
        return lp;
    }
}
