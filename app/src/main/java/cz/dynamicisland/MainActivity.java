package cz.dynamicisland;

import android.app.Activity;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/** Nastavení ve čtyřech záložkách: Přehled, Funkce, Vzhled a O aplikaci. */
public class MainActivity extends Activity {

    private static final String STATE_TAB = "tab";
    private static final int TAB_HOME = 0, TAB_FEATURES = 1, TAB_LOOK = 2, TAB_ABOUT = 3;
    private static final int[] TAB_PAGES = {R.id.page_home, R.id.page_features, R.id.page_look, R.id.page_about};
    private static final int[] TAB_LABELS = {R.string.tab_home, R.string.tab_features, R.string.tab_look,
            R.string.tab_about};
    private static final int[] TAB_ICONS = {R.drawable.ic_nav_home, R.drawable.ic_nav_features,
            R.drawable.ic_nav_look, R.drawable.ic_nav_about};
    private static final int[] AWAKE_OPTIONS = {R.id.awake_opt_0, R.id.awake_opt_1, R.id.awake_opt_2,
            R.id.awake_opt_3, R.id.awake_opt_4};

    private final View[] pages = new View[TAB_PAGES.length];
    private final View[] navItems = new View[TAB_PAGES.length];
    private int tab = -1;
    private boolean resumed, backRegistered;
    /** Zpět z jiné záložky vrací na Přehled, teprve z Přehledu se aplikace zavře. */
    private final OnBackInvokedCallback backToHome = () -> selectTab(TAB_HOME);

    private final Button[] awakeOptions = new Button[AWAKE_OPTIONS.length];
    private Button awakeStop;
    private TextView awakeStatus;
    private int shownAwakeStep = -2;

    private SharedPreferences sp;
    private TextView statusAccessibility, statusNotifications, deviceInfo, diagnostics;
    private Button btnAccessibility, btnNotifications;
    private final List<Runnable> calibrationResets = new ArrayList<>();
    private TextView eventsSummary;
    private final List<Runnable> switchRefreshers = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            IslandService s = IslandService.get();
            if (tab == TAB_ABOUT) diagnostics.setText(s != null ? s.debugStatus() : getString(R.string.diag_service_off));
            refreshAwake();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sp = Prefs.sp(this);

        statusAccessibility = findViewById(R.id.status_accessibility);
        statusNotifications = findViewById(R.id.status_notifications);
        deviceInfo = findViewById(R.id.device_info);
        diagnostics = findViewById(R.id.diagnostics);

        addSwitch(findViewById(R.id.master_switch), Prefs.ENABLED, R.string.opt_enabled, R.string.opt_enabled_sub);
        findViewById(R.id.btn_tile).setOnClickListener(v -> requestTile(IslandTileService.class, R.string.tile_label,
                R.drawable.ic_tile));
        btnAccessibility = findViewById(R.id.btn_accessibility);
        btnNotifications = findViewById(R.id.btn_notifications);

        btnAccessibility.setOnClickListener(v -> openAccessibilitySettings());
        btnNotifications.setOnClickListener(v -> openNotificationSettings());
        findViewById(R.id.btn_app_info).setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));

        ViewGroup features = findViewById(R.id.card_features);
        addSwitch(features, Prefs.MEDIA, R.string.opt_media, R.string.opt_media_sub);
        addSwitch(features, Prefs.NOTIFICATIONS, R.string.opt_notifications, R.string.opt_notifications_sub);
        addSwitch(features, Prefs.CALLS, R.string.opt_calls, R.string.opt_calls_sub);
        addSwitch(features, Prefs.LIVE, R.string.opt_live, R.string.opt_live_sub);
        addSwitch(features, Prefs.CHARGING, R.string.opt_charging, R.string.opt_charging_sub);
        TextView[] systemSub = new TextView[1];
        switchRefreshers.add(Rows.addSwitchWithMore(this, sp, features, Prefs.SYSTEM, R.string.opt_system, systemSub,
                v -> startActivity(new Intent(this, EventsActivity.class))));
        eventsSummary = systemSub[0];

        setupAwake();

        ViewGroup behavior = findViewById(R.id.card_behavior);
        addSwitch(behavior, Prefs.HIDE_FULLSCREEN, R.string.opt_hide_fullscreen, R.string.opt_hide_fullscreen_sub);
        addSwitch(behavior, Prefs.HIDE_IN_APP, R.string.opt_hide_in_app, R.string.opt_hide_in_app_sub);
        addSwitch(behavior, Prefs.SHOW_ON_LOCK, R.string.opt_on_lock, R.string.opt_on_lock_sub);
        addSwitch(behavior, Prefs.ALWAYS_SHOW, R.string.opt_always_show, R.string.opt_always_show_sub);
        addSwitch(behavior, Prefs.HAPTICS, R.string.opt_haptics, R.string.opt_haptics_sub);

        ViewGroup timing = findViewById(R.id.timing_sliders);
        addSlider(timing, Prefs.NOTIF_SECONDS, Prefs.DEF_NOTIF_SECONDS, 2, 12, R.string.timing_notification,
                v -> v + " s", IslandService.PREVIEW_NONE);
        addSlider(timing, Prefs.EXPANDED_SECONDS, Prefs.DEF_EXPANDED_SECONDS, 3, Prefs.EXPANDED_NEVER,
                R.string.timing_expanded,
                v -> v >= Prefs.EXPANDED_NEVER ? getString(R.string.timing_never) : v + " s", IslandService.PREVIEW_NONE);

        ViewGroup sliders = findViewById(R.id.calibration_sliders);
        IntFunction<String> px = v -> (v > 0 ? "+" : "") + v + " px";
        int circle = IslandService.PREVIEW_CIRCLE, compact = IslandService.PREVIEW_COMPACT;
        calibrationResets.add(addSlider(sliders, Prefs.OFFSET_X, 0, -60, 60, R.string.cal_x, px, circle));
        calibrationResets.add(addSlider(sliders, Prefs.OFFSET_Y, 0, -60, 60, R.string.cal_y, px, circle));
        calibrationResets.add(addSlider(sliders, Prefs.SIZE, 0, -24, 48, R.string.cal_size, px, circle));
        calibrationResets.add(addSlider(sliders, Prefs.COMPACT_WIDTH, Prefs.DEF_COMPACT_WIDTH, 36, 110, R.string.cal_width, v -> v + " dp",
                compact));
        findViewById(R.id.btn_reset).setOnClickListener(v -> {
            SharedPreferences.Editor e = sp.edit();
            for (String k : Prefs.CALIBRATION_KEYS) e.remove(k);
            e.apply();
            for (Runnable r : calibrationResets) r.run();
        });

        findViewById(R.id.test_notification).setOnClickListener(v -> withService(IslandService::testNotification));
        findViewById(R.id.test_media).setOnClickListener(v -> withService(IslandService::testMedia));
        findViewById(R.id.test_call).setOnClickListener(v -> withService(IslandService::testCall));
        findViewById(R.id.test_charging).setOnClickListener(v -> withService(IslandService::testCharging));
        findViewById(R.id.test_timer).setOnClickListener(v -> withService(IslandService::testTimer));
        findViewById(R.id.test_download).setOnClickListener(v -> withService(IslandService::testDownload));
        setupAbout();
        setupTabs(savedInstanceState);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        for (Runnable r : switchRefreshers) r.run();   // mohlo se přepnout dlaždicí
        eventsSummary.setText(getString(R.string.opt_system_summary, Prefs.enabledEvents(this), Prefs.EVENT_KEYS.length));
        resumed = true;
        updateCalibrating();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        resumed = false;
        updateCalibrating();
        super.onPause();
    }

    // ------------------------------------------------------------------ záložky

    private void setupTabs(Bundle state) {
        getWindow().setNavigationBarColor(getColor(R.color.nav_bar));
        ViewGroup nav = findViewById(R.id.nav);
        for (int i = 0; i < pages.length; i++) {
            pages[i] = findViewById(TAB_PAGES[i]);
            View item = getLayoutInflater().inflate(R.layout.nav_item, nav, false);
            ((ImageView) item.findViewById(R.id.icon)).setImageResource(TAB_ICONS[i]);
            ((TextView) item.findViewById(R.id.label)).setText(TAB_LABELS[i]);
            int index = i;
            item.setOnClickListener(v -> selectTab(index));
            nav.addView(item);
            navItems[i] = item;
        }
        selectTab(state != null ? state.getInt(STATE_TAB, TAB_HOME) : TAB_HOME);
    }

    private void selectTab(int index) {
        if (index < 0 || index >= pages.length) index = TAB_HOME;
        if (index == tab) {
            ((ScrollView) pages[index]).smoothScrollTo(0, 0);   // druhé klepnutí na záložku = nahoru
            return;
        }
        boolean animate = tab >= 0;
        tab = index;
        for (int i = 0; i < pages.length; i++) {
            boolean on = i == index;
            pages[i].setVisibility(on ? View.VISIBLE : View.GONE);
            View item = navItems[i];
            item.setSelected(on);
            item.findViewById(R.id.indicator).setBackgroundResource(on ? R.drawable.bg_nav_indicator : 0);
            ((ImageView) item.findViewById(R.id.icon)).setImageTintList(
                    ColorStateList.valueOf(getColor(on ? R.color.on_tonal : R.color.text_secondary)));
            ((TextView) item.findViewById(R.id.label)).setTextColor(
                    getColor(on ? R.color.text_primary : R.color.text_secondary));
        }
        if (animate) {
            pages[index].setAlpha(0f);
            pages[index].animate().alpha(1f).setDuration(160).start();
        }
        updateBackHandling();
        updateCalibrating();
        if (resumed) {
            handler.removeCallbacks(tick);
            handler.post(tick);
        }
    }

    private void updateBackHandling() {
        boolean need = tab != TAB_HOME;
        if (need == backRegistered) return;
        OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (need) d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backToHome);
        else d.unregisterOnBackInvokedCallback(backToHome);
        backRegistered = need;
    }

    /** Zvýrazněný ostrůvek pro kalibraci jen na záložce Vzhled; jinde se chová normálně. */
    private void updateCalibrating() {
        IslandService s = IslandService.get();
        if (s != null) s.setCalibrating(resumed && tab == TAB_LOOK);
    }

    // ------------------------------------------------------------------ nezhasínat displej

    private void setupAwake() {
        awakeStatus = findViewById(R.id.awake_status);
        for (int i = 0; i < AWAKE_OPTIONS.length; i++) {
            int step = i;
            awakeOptions[i] = findViewById(AWAKE_OPTIONS[i]);
            awakeOptions[i].setOnClickListener(v -> withService(s -> {
                s.startKeepAwake(step);
                refreshAwake();
            }));
        }
        awakeStop = findViewById(R.id.awake_stop);
        awakeStop.setOnClickListener(v -> {
            IslandService s = IslandService.get();
            if (s != null) s.stopKeepAwake();
            refreshAwake();
        });
        findViewById(R.id.btn_awake_tile).setOnClickListener(v -> requestTile(KeepAwakeTileService.class,
                R.string.awake_tile, R.drawable.ic_coffee));
        refreshAwake();
    }

    private void refreshAwake() {
        IslandService s = IslandService.get();
        int step = s != null ? s.keepAwakeStep() : -1;
        long until = s != null ? s.keepAwakeUntil() : 0;
        if (step < 0) {
            awakeStatus.setText(R.string.awake_status_off);
        } else if (until == Long.MAX_VALUE) {
            awakeStatus.setText(R.string.awake_status_forever);
        } else {
            long left = Math.max(0, until - System.currentTimeMillis());
            awakeStatus.setText(getString(R.string.awake_status_left, (int) Math.max(1, (left + 59_999) / 60_000)));
        }
        if (step == shownAwakeStep) return;
        shownAwakeStep = step;
        for (int i = 0; i < awakeOptions.length; i++) {
            boolean selected = i == step;
            awakeOptions[i].setSelected(selected);
            awakeOptions[i].setBackgroundResource(selected ? R.drawable.bg_button : R.drawable.bg_button_tonal);
            awakeOptions[i].setTextColor(getColor(selected ? R.color.on_accent : R.color.on_tonal));
        }
        awakeStop.setEnabled(step >= 0);
        awakeStop.setAlpha(step >= 0 ? 1f : 0.4f);
        awakeStatus.setTextColor(getColor(step >= 0 ? R.color.accent : R.color.text_primary));
    }

    private void refreshStatus() {
        boolean acc = isAccessibilityEnabled();
        statusAccessibility.setText(acc ? R.string.status_accessibility_on : R.string.status_accessibility_off);
        statusAccessibility.setTextColor(getColor(acc ? R.color.ok : R.color.error));
        btnAccessibility.setText(acc ? R.string.open : R.string.enable);

        boolean notif = getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(this, NotificationListener.class));
        statusNotifications.setText(notif ? R.string.status_notifications_on : R.string.status_notifications_off);
        statusNotifications.setTextColor(getColor(notif ? R.color.ok : R.color.error));
        btnNotifications.setText(notif ? R.string.open : R.string.enable);
        // Rada „systém povolení blokuje“ je potřeba jen do chvíle, než je vše povolené.
        findViewById(R.id.setup_help).setVisibility(acc && notif ? View.GONE : View.VISIBLE);

        Cutout c = Cutout.detect(this);
        String model = Build.MODEL;
        String info = getString(R.string.device_info, model, Build.VERSION.RELEASE,
                Math.round(c.cx), Math.round(c.cy), Math.round(c.radius * 2), c.source);
        if (model != null && model.contains("Pixel 11 Pro")) {
            info = getString(R.string.device_pixel11pro) + "\n" + info;
        }
        deviceInfo.setText(info);
    }

    private boolean isAccessibilityEnabled() {
        if (IslandService.get() != null) return true;
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabled)) return false;
        ComponentName me = new ComponentName(this, IslandService.class);
        for (String s : enabled.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (me.equals(cn)) return true;
        }
        return false;
    }

    private void openAccessibilitySettings() {
        Intent detail = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, new ComponentName(this, IslandService.class).flattenToString());
        try {
            startActivity(detail);
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    private void openNotificationSettings() {
        Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        new ComponentName(this, NotificationListener.class).flattenToString());
        try {
            startActivity(detail);
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    private void requestTile(Class<?> service, int label, int icon) {
        StatusBarManager sbm = getSystemService(StatusBarManager.class);
        sbm.requestAddTileService(new ComponentName(this, service),
                getString(label), Icon.createWithResource(this, icon),
                getMainExecutor(), result -> {
                    int msg;
                    if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) msg = R.string.tile_added;
                    else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) msg = R.string.tile_already;
                    else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) return;
                    else msg = R.string.tile_failed;
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                });
    }

    private void withService(Consumer<IslandService> action) {
        if (!sp.getBoolean(Prefs.ENABLED, true)) {
            Toast.makeText(this, R.string.island_off, Toast.LENGTH_SHORT).show();
            return;
        }
        IslandService s = IslandService.get();
        if (s == null) {
            Toast.makeText(this, R.string.need_service, Toast.LENGTH_SHORT).show();
            openAccessibilitySettings();
            return;
        }
        action.accept(s);
    }

    // ------------------------------------------------------------------ O aplikaci

    private void setupAbout() {
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            version = "?";
        }
        ((TextView) findViewById(R.id.about_version)).setText(getString(R.string.about_version, version));
        String repo = getString(R.string.repo_url);
        findViewById(R.id.btn_github).setOnClickListener(v -> openUrl(repo));
        findViewById(R.id.btn_issue).setOnClickListener(v -> openUrl(repo + "/issues/new"));
        renderChangelog(findViewById(R.id.changelog), version);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ignored) {
        }
    }

    /** Vykreslí CHANGELOG.md (přibalený při sestavení): „## verze — datum“ a odrážky „- …“. */
    private void renderChangelog(ViewGroup parent, String installed) {
        float d = getResources().getDisplayMetrics().density;
        int bulletColor = getColor(R.color.accent);
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(getAssets().open("CHANGELOG.md"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("## ")) {
                    String title = line.substring(3);
                    if (title.startsWith(installed + " ")) title += " · " + getString(R.string.about_installed);
                    TextView h = new TextView(this, null, 0, R.style.RowTitle);
                    h.setText(title);
                    h.setTextSize(15);
                    ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = Math.round(14 * d);
                    parent.addView(h, lp);
                } else if (line.startsWith("- ")) {
                    SpannableString s = new SpannableString(line.substring(2));
                    s.setSpan(new BulletSpan(Math.round(10 * d), bulletColor, Math.round(2.5f * d)),
                            0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    TextView b = new TextView(this, null, 0, R.style.RowSubtitle);
                    b.setText(s);
                    ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = Math.round(4 * d);
                    lp.setMarginStart(Math.round(4 * d));
                    parent.addView(b, lp);
                }
            }
        } catch (IOException e) {
            parent.setVisibility(View.GONE);
        }
    }

    /** Během tažení jezdce ukáže zvýrazněný ostrůvek (kroužek kolem kamery nebo kompaktní šířku). */
    private void showPreview(int preview, boolean dragging) {
        IslandService s = IslandService.get();
        if (s != null && preview != IslandService.PREVIEW_NONE) s.setCalibrationPreview(preview, dragging);
    }

    private void addSwitch(ViewGroup parent, String key, int title, int subtitle) {
        switchRefreshers.add(Rows.addSwitch(this, sp, parent, key, title, subtitle));
    }

    /** @return návrat jezdce na výchozí hodnotu */
    private Runnable addSlider(ViewGroup parent, String key, int def, int min, int max, int title,
                               IntFunction<String> fmt, int preview) {
        View row = LayoutInflater.from(this).inflate(R.layout.row_slider, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView value = row.findViewById(R.id.value);
        SeekBar seek = row.findViewById(R.id.seek);
        seek.setMin(min);
        seek.setMax(max);
        int current = sp.getInt(key, def);
        seek.setProgress(current);
        value.setText(fmt.apply(current));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                value.setText(fmt.apply(progress));
                if (fromUser) sp.edit().putInt(key, progress).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                showPreview(preview, true);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                showPreview(preview, false);
            }
        });
        parent.addView(row);
        return () -> seek.setProgress(def);
    }
}
