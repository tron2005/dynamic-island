package cz.dynamicisland;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Nastavení ve čtyřech záložkách: Přehled, Funkce, Vzhled a O aplikaci. */
public class SettingsActivity extends Activity {

    private static final String STATE_TAB = "tab";
    /** Otevřít rovnou tuhle záložku (po změně ikony se nastavení spustí znovu). */
    static final String EXTRA_TAB = "cz.dynamicisland.TAB";
    /** Druhy povolení ({@link PermissionReminder}), o které má nastavení hned požádat. */
    private static final String EXTRA_ASK = "cz.dynamicisland.ASK", STATE_RESTORE = "restore";
    /** Po spuštění posunout Vzhled k výběru ikony. */
    static final String EXTRA_SHOW_ICON = "cz.dynamicisland.SHOW_ICON";
    private static final int REQ_BLUETOOTH = 1;
    private static final int REQ_MIC = 3;
    private static final int REQ_CALENDAR = 2, REQ_DAY_CALENDAR = 4, REQ_MISSING = 5;
    /** Volba „Ukázat předem“ je vidět jen se zapnutým kalendářem. */
    private View calendarLead;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener = (p, key) -> {
        if (Prefs.CALENDAR.equals(key)) refreshCalendarLead();
        if (Prefs.DAY_EVENTS.equals(key) || java.util.Arrays.asList(Gestures.KEYS).contains(key)) refreshDay();
        if (Pin.isPinKey(key)) refreshPin();
        if (Prefs.VOLUME.equals(key) && p.getBoolean(key, false)) withService(IslandService::testVolume);
        if (Prefs.ART_LOGO.equals(key) || Prefs.MEDIA_ACTIONS.equals(key)) {
            if (p.getBoolean(key, true)) withService(IslandService::previewPlayer);
            if (this.playerReset != null) refreshPlayer();   // „this.“: posluchač je deklarovaný dřív než pole
        }
        if (Prefs.ART_GLOW.equals(key) && this.playerReset != null) refreshPlayer();
        if (Prefs.USE_SHIZUKU.equals(key) || Prefs.SHIZUKU_OTP.equals(key)) {
            ShizukuSupport.syncOtpAsync(this, this::refreshShizuku);
        }
        if (Prefs.SHIZUKU_REMIND.equals(key)) for (Runnable r : this.switchRefreshers) r.run();   // i z ostrůvku
        if (Prefs.HIDDEN_ICONS.equals(key) && this.iconsSummary != null) refreshIconsSummary();
        if (Prefs.HILIGHT.equals(key)) refreshHiLight();
        if (Prefs.STANDBY.equals(key) || Prefs.STANDBY_CLOCK.equals(key)) refreshStandby();
        if (Prefs.USE_SHIZUKU.equals(key) || Prefs.SHIZUKU_NO_HEADSUP.equals(key)
                || Prefs.SHIZUKU_KEEP_SERVICE.equals(key) || Prefs.SHIZUKU_OTP.equals(key)
                || Prefs.SHIZUKU_HIDE_ICONS.equals(key) || Prefs.HIDDEN_ICONS.equals(key)
                || Prefs.SHIZUKU_HIDE_SHADE.equals(key)) {
            // Služba to udělá taky; tady pro případ, že zrovna neběží (vypnutí musí vrátit systém).
            ShizukuSupport.apply(this, Prefs.load(this), IslandService.get() != null);
            if (p.getBoolean(Prefs.USE_SHIZUKU, false)) ShizukuSupport.ensureAccessibility(this);
            refreshShizuku();
        }
    };

    // Pokročilé (Shizuku)
    private View shizukuBody;
    private TextView shizukuStatus, shizukuNote, shizukuRunning, shizukuOtpState, iconsSummary;
    private View hilightBody;
    private TextView hilightState;
    private Button hilightOpen;
    private Button shizukuAction;
    private final List<View> shizukuFeatureRows = new ArrayList<>();
    private int shizukuState = -1;
    private final rikka.shizuku.Shizuku.OnBinderReceivedListener shizukuReceived =
            () -> runOnUiThread(this::refreshShizuku);
    private final rikka.shizuku.Shizuku.OnBinderDeadListener shizukuDead =
            () -> runOnUiThread(this::refreshShizuku);
    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener shizukuPermission =
            (code, result) -> runOnUiThread(this::refreshShizuku);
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
    private String[] tabNames;
    private int tab = -1;
    private boolean resumed, backRegistered;
    /** Zpět z jiné záložky vrací na Přehled, teprve z Přehledu se aplikace zavře. */
    private final OnBackInvokedCallback backToHome = () -> selectTab(TAB_HOME);

    private final Button[] awakeOptions = new Button[AWAKE_OPTIONS.length];
    private Button awakeStop;
    private TextView awakeStatus;
    private int shownAwakeStep = -2;

    private SharedPreferences sp;
    private TextView statusAccessibility, statusNotifications, statusBattery, statusService, deviceInfo, diagnostics;
    private Button btnAccessibility, btnNotifications, btnBattery;
    private final Device device = Device.detect();
    private TextView eventsSummary, appsSummary;
    private final List<Runnable> switchRefreshers = new ArrayList<>();
    private final List<Groups.Group> groups = new ArrayList<>();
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
        View content = findViewById(android.R.id.content);
        content.getViewTreeObserver().addOnGlobalLayoutListener(() -> Ui.fitWords(content));

        statusAccessibility = findViewById(R.id.status_accessibility);
        statusNotifications = findViewById(R.id.status_notifications);
        deviceInfo = findViewById(R.id.device_info);
        diagnostics = findViewById(R.id.diagnostics);

        addSwitch(findViewById(R.id.master_switch), Prefs.ENABLED, R.string.opt_enabled,
                HiLight.supported() ? R.string.opt_enabled_sub_light : R.string.opt_enabled_sub);
        findViewById(R.id.btn_tile).setOnClickListener(v -> requestTile(IslandTileService.class, R.string.tile_label,
                R.drawable.ic_tile));
        btnAccessibility = findViewById(R.id.btn_accessibility);
        btnNotifications = findViewById(R.id.btn_notifications);

        btnAccessibility.setOnClickListener(v -> Permissions.explainAccessibility(this));
        btnNotifications.setOnClickListener(v -> Permissions.openNotifications(this));
        findViewById(R.id.btn_app_info).setOnClickListener(v -> Permissions.openAppInfo(this));
        statusBattery = findViewById(R.id.status_battery);
        btnBattery = findViewById(R.id.btn_battery);
        statusService = findViewById(R.id.status_service);
        findViewById(R.id.btn_service_history).setOnClickListener(v -> showServiceHistory());
        btnBattery.setOnClickListener(v -> {
            if (Permissions.background(this)) Permissions.openAppInfo(this);
            else Permissions.requestBackground(this);
        });

        // Údaje o telefonu: v Diagnostice vždy, ve Vzhledu u telefonu, který jsme ještě nezkoušeli.
        findViewById(R.id.btn_report_issue).setOnClickListener(v -> {
            try {
                startActivity(Device.reportIssue(this));
            } catch (ActivityNotFoundException e) {
                startActivity(Device.shareReport(this));   // bez prohlížeče aspoň poslat údaje
            }
        });
        findViewById(R.id.btn_report_copy).setOnClickListener(v -> Permissions.copyReport(this));
        findViewById(R.id.btn_report_send).setOnClickListener(v -> startActivity(Device.shareReport(this)));
        findViewById(R.id.btn_cal_report).setOnClickListener(v -> startActivity(Device.shareReport(this)));
        if (!device.tested) {
            findViewById(R.id.cal_untested).setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.cal_untested_text)).setText(getString(R.string.cal_untested, device.name));
        }

        setupTips();
        setupPin();

        // Funkce ve třech skupinách: hudba a oznámení, živé aktivity, telefon a systém.
        ViewGroup media = findViewById(R.id.card_media);
        ViewGroup live = findViewById(R.id.card_live);
        ViewGroup system = findViewById(R.id.card_system);
        addSwitch(media, Prefs.MEDIA, R.string.opt_media, R.string.opt_media_sub);
        switchRefreshers.add(Rows.addSwitch(this, sp, media, Prefs.AMBIENT_MUSIC, R.string.opt_ambient_music,
                R.string.opt_ambient_music_sub, on -> {
                    if (on) withService(IslandService::testAmbientMusic);   // hned ukázat, jak to vypadá
                    return true;
                }));
        addSwitch(media, Prefs.NOTIFICATIONS, R.string.opt_notifications, R.string.opt_notifications_sub);
        switchRefreshers.add(Rows.addSwitch(this, sp, media, Prefs.NOTIF_SWIPE_DELETE, R.string.opt_swipe_delete,
                R.string.opt_swipe_delete_sub, on -> {
                    if (on) withService(IslandService::previewNotification);   // ukázkové oznámení na vyzkoušení
                    return true;
                }));
        addSwitch(media, Prefs.NOTIF_PICTURES, R.string.opt_notif_pictures, R.string.opt_notif_pictures_sub);
        Runnable[] lines = new Runnable[1];
        lines[0] = addChoiceRow(media, R.string.opt_notif_lines, Prefs.NOTIF_LINES,
                new int[]{R.string.lines_2, R.string.lines_3, R.string.lines_5}, 1, () -> {
                    lines[0].run();
                    withService(IslandService::previewNotification);
                });
        lines[0].run();
        addRingSwitch(media, Prefs.CALLS, R.string.opt_calls, R.string.opt_calls_sub, R.string.opt_calls_still);
        addSwitch(live, Prefs.LIVE, R.string.opt_live, R.string.opt_live_sub);
        // Co má přednost a kde je druhá aktivita: vidět, jen když jsou dvě aktivity zapnuté.
        LinearLayout twoMore = new LinearLayout(this);
        twoMore.setOrientation(LinearLayout.VERTICAL);
        Runnable twoShow = () -> twoMore.setVisibility(
                sp.getBoolean(Prefs.TWO_ACTIVITIES, Prefs.defaultBool(Prefs.TWO_ACTIVITIES)) ? View.VISIBLE : View.GONE);
        switchRefreshers.add(Rows.addSwitch(this, sp, live, Prefs.TWO_ACTIVITIES, R.string.opt_two_activities,
                R.string.opt_two_activities_sub, on -> {
                    live.post(twoShow);
                    if (on) withService(IslandService::testTwoActivities);   // hned ukázat bublinu
                    return true;
                }));
        live.addView(twoMore);
        Runnable twoPreview = () -> withService(IslandService::testTwoActivities);
        lookRow(twoMore, R.string.two_first, Prefs.TWO_FIRST, 0, twoPreview,
                R.string.two_first_live, R.string.two_first_media);
        lookRow(twoMore, R.string.two_place, Prefs.TWO_PLACE, 0, twoPreview,
                R.string.two_place_bubble, R.string.two_place_split);
        addHint(twoMore).setText(R.string.two_place_sub);
        switchRefreshers.add(twoShow);
        twoShow.run();
        addSwitch(system, Prefs.CHARGING, R.string.opt_charging, R.string.opt_charging_sub);
        addSwitch(system, Prefs.VOLUME, R.string.opt_volume, R.string.opt_volume_sub);
        // Sluchátka a Bluetooth: zapnout jde, až když uživatel povolí Bluetooth.
        switchRefreshers.add(Rows.addSwitch(this, sp, system, Prefs.BLUETOOTH, R.string.opt_bluetooth,
                R.string.opt_bluetooth_sub, on -> {
                    if (!on || Permissions.bluetooth(this)) return true;
                    requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BLUETOOTH);
                    return false;
                }));
        addRingSwitch(live, Prefs.ALARMS, R.string.opt_alarms, R.string.opt_alarms_sub, R.string.opt_alarms_still);
        // Události z kalendáře: zapnout jde, až když uživatel povolí kalendář.
        switchRefreshers.add(Rows.addSwitch(this, sp, live, Prefs.CALENDAR, R.string.opt_calendar,
                R.string.opt_calendar_sub, on -> {
                    if (!on || Permissions.calendar(this)) return true;
                    requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CALENDAR);
                    return false;
                }));
        LinearLayout lead = new LinearLayout(this);
        lead.setOrientation(LinearLayout.VERTICAL);
        live.addView(lead);
        Rows.addSlider(this, sp, lead, Prefs.CALENDAR_LEAD, Prefs.DEF_CALENDAR_LEAD, 2, 30,
                R.string.opt_calendar_lead, v -> getString(R.string.cal_lead_value, v), IslandService.PREVIEW_NONE);
        calendarLead = lead;
        refreshCalendarLead();
        addSwitch(system, Prefs.UNLOCK_SUMMARY, R.string.opt_unlock_summary, R.string.opt_unlock_summary_sub);
        addSwitch(system, Prefs.UNLOCK_ANIM, R.string.opt_unlock_anim, R.string.opt_unlock_anim_sub);
        sp.registerOnSharedPreferenceChangeListener(prefListener);
        Pin.sp(this).registerOnSharedPreferenceChangeListener(prefListener);
        TextView[] systemSub = new TextView[1];
        switchRefreshers.add(Rows.addSwitchWithMore(this, sp, system, Prefs.SYSTEM, R.string.opt_system, systemSub,
                v -> startActivity(new Intent(this, EventsActivity.class))));
        eventsSummary = systemSub[0];
        appsSummary = Rows.addNav(this, findViewById(R.id.card_apps), R.string.opt_apps,
                v -> startActivity(new Intent(this, AppsActivity.class)));

        setupAwake();
        setupGestures();
        setupDay();
        setupPlayer();
        setupShizuku();
        setupHiLight();
        setupStandby();
        setupEdge();

        // Dřívější karta Chování ve skupinách: kdy se ukazuje, vibrace, tvar a pohyb, písmo, pozadí a obrys.
        ViewGroup show = findViewById(R.id.card_show);
        ViewGroup haptics = findViewById(R.id.card_haptics);
        ViewGroup shape = findViewById(R.id.card_shape);
        ViewGroup font = findViewById(R.id.card_font);
        ViewGroup background = findViewById(R.id.card_background);
        addSwitch(show, Prefs.HIDE_FULLSCREEN, R.string.opt_hide_fullscreen, R.string.opt_hide_fullscreen_sub);
        addSwitch(show, Prefs.HIDE_IN_APP, R.string.opt_hide_in_app, R.string.opt_hide_in_app_sub);
        addSwitch(show, Prefs.SHOW_ON_LOCK, R.string.opt_on_lock, R.string.opt_on_lock_sub);
        addSwitch(show, Prefs.ALWAYS_SHOW, R.string.opt_always_show, R.string.opt_always_show_sub);
        // Síla a „u čeho vibrovat“ jsou vidět, jen když je haptická odezva zapnutá.
        LinearLayout hapticMore = new LinearLayout(this);
        hapticMore.setOrientation(LinearLayout.VERTICAL);
        Runnable hapticShow = () -> hapticMore.setVisibility(
                sp.getBoolean(Prefs.HAPTICS, Prefs.defaultBool(Prefs.HAPTICS)) ? View.VISIBLE : View.GONE);
        switchRefreshers.add(Rows.addSwitch(this, sp, haptics, Prefs.HAPTICS, R.string.opt_haptics,
                R.string.opt_haptics_sub, on -> {
                    haptics.post(hapticShow);
                    if (on) withService(IslandService::previewHaptic);
                    return true;
                }));
        haptics.addView(hapticMore);
        Runnable[] strength = new Runnable[1];
        strength[0] = addChoiceRow(hapticMore, R.string.opt_haptic_strength, Prefs.HAPTIC_STRENGTH,
                new int[]{R.string.haptic_light, R.string.haptic_normal, R.string.haptic_strong}, 1, () -> {
                    strength[0].run();
                    withService(IslandService::previewHaptic);
                });
        strength[0].run();
        Rows.Guard preview = on -> {
            if (on) withService(IslandService::previewHaptic);
            return true;
        };
        switchRefreshers.add(Rows.addSwitch(this, sp, hapticMore, Prefs.HAPTIC_TOUCH, R.string.haptic_touch,
                R.string.haptic_touch_sub, preview));
        switchRefreshers.add(Rows.addSwitch(this, sp, hapticMore, Prefs.HAPTIC_CHARGING, R.string.haptic_charging,
                R.string.haptic_charging_sub, preview));
        switchRefreshers.add(Rows.addSwitch(this, sp, hapticMore, Prefs.HAPTIC_EVENTS, R.string.haptic_events,
                R.string.haptic_events_sub, preview));
        switchRefreshers.add(hapticShow);
        hapticShow.run();

        // Vzhled ostrůvku: každá změna se hned ukáže na ukázkovém oznámení.
        Runnable previewLook = () -> withService(IslandService::previewNotification);
        Runnable previewDay = () -> withService(svc -> svc.previewLook(false));
        Runnable previewNight = () -> withService(svc -> svc.previewLook(true));
        lookRow(shape, R.string.look_corners, Prefs.LOOK_CORNERS, 1, previewLook,
                R.string.look_corners_square, R.string.look_default, R.string.look_corners_round);
        lookRow(shape, R.string.look_speed, Prefs.LOOK_SPEED, 1, previewLook,
                R.string.look_speed_fast, R.string.look_default, R.string.look_speed_slow);
        lookRow(shape, R.string.look_motion, Prefs.LOOK_MOTION, IslandView.MOTION_DEFAULT, previewLook,
                R.string.look_motion_smooth, R.string.look_default, R.string.look_motion_bouncy);
        switchRefreshers.add(Rows.addSwitch(this, sp, shape, Prefs.LOOK_PRESS, R.string.look_press,
                R.string.look_press_sub));
        lookRow(font, R.string.look_text, Prefs.LOOK_TEXT, 1, previewLook,
                R.string.look_text_small, R.string.look_default, R.string.look_text_big);
        lookRow(font, R.string.island_font, Prefs.ISLAND_FONT, IslandView.FONT_DEFAULT, previewLook,
                R.string.look_default, R.string.font_condensed, R.string.font_serif, R.string.font_mono);
        lookRow(background, R.string.look_edge, Prefs.LOOK_EDGE, IslandView.EDGE_NONE, previewLook,
                R.string.look_edge_none, R.string.look_edge_outline, R.string.look_edge_shadow, R.string.look_edge_both);
        addHint(background).setText(R.string.look_edge_sub);
        lookRow(background, R.string.look_bg, Prefs.LOOK_BG, IslandView.ISLAND_BLACK, previewDay,
                R.string.look_bg_black, R.string.look_bg_grey, R.string.color_wallpaper);
        lookRow(background, R.string.look_opacity, Prefs.LOOK_OPACITY, 0, previewDay,
                R.string.look_opacity_full, R.string.look_opacity_90, R.string.look_opacity_75);
        // V noci jinak: noční barva a průhlednost jsou vidět, jen když je volba zapnutá.
        LinearLayout nightMore = new LinearLayout(this);
        nightMore.setOrientation(LinearLayout.VERTICAL);
        Runnable nightShow = () -> nightMore.setVisibility(
                sp.getBoolean(Prefs.LOOK_NIGHT, Prefs.defaultBool(Prefs.LOOK_NIGHT)) ? View.VISIBLE : View.GONE);
        switchRefreshers.add(Rows.addSwitch(this, sp, background, Prefs.LOOK_NIGHT, R.string.look_night,
                R.string.look_night_sub, on -> {
                    background.post(nightShow);
                    background.post(on ? previewNight : previewDay);
                    return true;
                }));
        background.addView(nightMore);
        lookRow(nightMore, R.string.look_night_from, Prefs.LOOK_NIGHT_FROM, 2, () -> { }, hours(Prefs.NIGHT_FROM_VALUES));
        lookRow(nightMore, R.string.look_night_to, Prefs.LOOK_NIGHT_TO, 2, () -> { }, hours(Prefs.NIGHT_TO_VALUES));
        lookRow(nightMore, R.string.look_bg_night, Prefs.LOOK_BG_NIGHT, IslandView.ISLAND_BLACK, previewNight,
                R.string.look_bg_black, R.string.look_bg_grey, R.string.color_wallpaper);
        lookRow(nightMore, R.string.look_opacity_night, Prefs.LOOK_OPACITY_NIGHT, 0, previewNight,
                R.string.look_opacity_full, R.string.look_opacity_90, R.string.look_opacity_75);
        switchRefreshers.add(nightShow);
        nightShow.run();

        setupColors();

        ViewGroup timing = findViewById(R.id.timing_sliders);
        Rows.addSlider(this, sp, timing, Prefs.NOTIF_SECONDS, Prefs.DEF_NOTIF_SECONDS, 2, 12,
                R.string.timing_notification, v -> v + " s", IslandService.PREVIEW_NONE);
        Rows.addSlider(this, sp, timing, Prefs.EXPANDED_SECONDS, Prefs.DEF_EXPANDED_SECONDS, 3, Prefs.EXPANDED_NEVER,
                R.string.timing_expanded,
                v -> v >= Prefs.EXPANDED_NEVER ? getString(R.string.timing_never) : v + " s", IslandService.PREVIEW_NONE);

        List<Runnable> calibrationResets = Rows.addCalibrationSliders(this, sp,
                findViewById(R.id.calibration_sliders), true);
        findViewById(R.id.btn_reset).setOnClickListener(v -> Rows.resetCalibration(sp, calibrationResets));

        findViewById(R.id.test_notification).setOnClickListener(v -> withService(IslandService::testNotification));
        findViewById(R.id.test_media).setOnClickListener(v -> withService(IslandService::testMedia));
        findViewById(R.id.test_call).setOnClickListener(v -> withService(IslandService::testCall));
        findViewById(R.id.test_charging).setOnClickListener(v -> withService(IslandService::testCharging));
        findViewById(R.id.test_two).setOnClickListener(v -> withService(IslandService::testTwoActivities));
        findViewById(R.id.test_timer).setOnClickListener(v -> withService(IslandService::testTimer));
        findViewById(R.id.test_download).setOnClickListener(v -> withService(IslandService::testDownload));
        findViewById(R.id.test_bluetooth).setOnClickListener(v -> withService(IslandService::testBluetooth));
        findViewById(R.id.test_alarm).setOnClickListener(v -> withService(IslandService::testAlarm));
        findViewById(R.id.test_meeting).setOnClickListener(v -> withService(IslandService::testMeeting));
        findViewById(R.id.test_unlock).setOnClickListener(v -> withService(IslandService::testUnlockSummary));
        findViewById(R.id.test_sport).setOnClickListener(v -> withService(IslandService::testSport));
        tabNames = new String[TAB_LABELS.length];
        for (int i = 0; i < tabNames.length; i++) tabNames[i] = getString(TAB_LABELS[i]);
        setupAbout();
        setupTabs(savedInstanceState);
        // Funkce a Vzhled ve sbalitelných skupinách, hledání nahoře na Přehledu, Funkcích a ve Vzhledu.
        groups.addAll(Groups.setup(this, (ScrollView) pages[TAB_FEATURES], TAB_FEATURES));
        groups.addAll(Groups.setup(this, (ScrollView) pages[TAB_LOOK], TAB_LOOK));
        SettingsSearch search = new SettingsSearch(this, pages, tabNames, groups, i -> {
            if (i != tab) selectTab(i);
        });
        for (int id : new int[]{R.id.search_home, R.id.search_features, R.id.search_look}) {
            View pill = findViewById(id);
            pill.setClipToOutline(true);
            pill.setOnClickListener(v -> search.open());
        }
        // Po aktualizaci může Android obnovit nastavení z posledních aplikací (s uloženým stavem):
        // okno novinek se má ukázat i tehdy, jen průvodce se znovu nespouští.
        onLaunch(savedInstanceState != null);
    }

    // ------------------------------------------------------------------ průvodce a novinky

    /**
     * Při prvním spuštění průvodce, po aktualizaci okno Co je nového (jen jednou pro každou verzi).
     * @param restored obnovení obrazovky (otočení, změna vzhledu nebo jazyka, návrat z posledních aplikací)
     */
    private void onLaunch(boolean restored) {
        String current = versionName();
        if (!sp.getBoolean(Prefs.ONBOARDING_DONE, false)) {
            if (Permissions.all(this)) {
                // Stávající uživatel, který má vše povolené – průvodce nepotřebuje.
                sp.edit().putBoolean(Prefs.ONBOARDING_DONE, true).apply();
            } else {
                if (restored) return;
                sp.edit().putString(Prefs.LAST_SEEN_VERSION, current).apply();
                startActivity(new Intent(this, WizardActivity.class));
                return;
            }
        }
        String last = sp.getString(Prefs.LAST_SEEN_VERSION, null);
        if (current.equals(last)) return;
        List<Changelog.Section> sections = Changelog.newerThan(Changelog.load(this, tabNames), last, 3);
        // Čerstvá instalace (třeba ze zálohy) novinky nepotřebuje.
        if ((last == null && !isUpdate()) || sections.isEmpty()) {
            sp.edit().putString(Prefs.LAST_SEEN_VERSION, current).apply();
            return;
        }

        Set<String> newTabs = new HashSet<>(sp.getStringSet(Prefs.NEW_TABS, Collections.emptySet()));
        for (Changelog.Section sec : sections) {
            for (Changelog.Item item : sec.items) {
                if (item.tab >= 0 && item.tab != tab) newTabs.add(String.valueOf(item.tab));
            }
        }
        sp.edit().putStringSet(Prefs.NEW_TABS, newTabs).apply();
        updateNavDots();
        showWhatsNew(sections, current);
    }

    /** Okno novinek; přečtené je až po zavření, takže když Android obrazovku mezitím obnoví, ukáže se znovu. */
    private AlertDialog whatsNew;

    private void showWhatsNew(List<Changelog.Section> sections, String version) {
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(pad, pad / 3, pad, pad / 3);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog[] dialog = new AlertDialog[1];
        Changelog.render(this, list, sections, null, tabNames, -1, t -> {
            dialog[0].dismiss();
            selectTab(t);
        });
        dialog[0] = new AlertDialog.Builder(this)
                .setTitle(R.string.whats_new_title)
                .setView(scroll)
                .setPositiveButton(R.string.whats_new_ok, null)
                .setOnDismissListener(d -> {
                    whatsNew = null;
                    sp.edit().putString(Prefs.LAST_SEEN_VERSION, version).apply();
                })
                .create();
        whatsNew = dialog[0];
        dialog[0].show();
    }

    private boolean isUpdate() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.lastUpdateTime > pi.firstInstallTime;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v != null ? v : "?";
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Tečka u záložky, ve které je novinka a kterou uživatel ještě neotevřel. */
    private void updateNavDots() {
        Set<String> newTabs = sp.getStringSet(Prefs.NEW_TABS, Collections.emptySet());
        for (int i = 0; i < navItems.length; i++) {
            boolean dot = newTabs.contains(String.valueOf(i));
            navItems[i].findViewById(R.id.dot).setVisibility(dot ? View.VISIBLE : View.GONE);
            navItems[i].setContentDescription(dot ? getString(R.string.tab_new, tabNames[i]) : tabNames[i]);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_MIC) {
            onMicResult(results);
            return;
        }
        if (requestCode == REQ_MISSING) {
            onMissingResult(permissions, results);
            return;
        }
        if (requestCode == REQ_DAY_CALENDAR) refreshDay();
        boolean calendar = requestCode == REQ_CALENDAR || requestCode == REQ_DAY_CALENDAR;
        if (requestCode != REQ_BLUETOOTH && !calendar) return;
        String permission = calendar ? Manifest.permission.READ_CALENDAR : Manifest.permission.BLUETOOTH_CONNECT;
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            if (requestCode != REQ_DAY_CALENDAR) {
                sp.edit().putBoolean(calendar ? Prefs.CALENDAR : Prefs.BLUETOOTH, true).apply();
            }
            for (Runnable r : switchRefreshers) r.run();
        } else if (shouldShowRequestPermissionRationale(permission)) {
            Toast.makeText(this, calendar ? R.string.cal_denied : R.string.bt_denied, Toast.LENGTH_LONG).show();
        } else {
            // Systém se už znovu nezeptá – poradíme, kde povolení najít.
            new AlertDialog.Builder(this)
                    .setTitle(calendar ? R.string.cal_denied_title : R.string.bt_denied_title)
                    .setMessage(calendar ? R.string.cal_denied_forever : R.string.bt_denied_forever)
                    .setPositiveButton(R.string.bt_open_settings, (d, w) -> Permissions.openAppInfo(this))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }
    }

    // ---- Zmizelé povolení (tlačítko Povolit v hlášce ostrůvku) ----

    /** Povolení a volby, které ho potřebují; podle {@link PermissionReminder}. */
    private static final String[][] ASK = {
            {PermissionReminder.CALENDAR, Manifest.permission.READ_CALENDAR, Prefs.CALENDAR},
            {PermissionReminder.BLUETOOTH, Manifest.permission.BLUETOOTH_CONNECT, Prefs.BLUETOOTH},
            {PermissionReminder.MIC, Manifest.permission.RECORD_AUDIO, Prefs.PLAYER_VIZ_REAL}};
    /** Volby, které byly zapnuté, než povolení zmizelo; po povolení se zase zapnou. */
    private ArrayList<String> restore = new ArrayList<>();

    static Intent askFor(android.content.Context c, ArrayList<String> kinds) {
        return new Intent(c, SettingsActivity.class).putStringArrayListExtra(EXTRA_ASK, kinds)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private void askMissing(Intent intent) {
        List<String> kinds = intent != null ? intent.getStringArrayListExtra(EXTRA_ASK) : null;
        if (kinds == null) return;
        List<String> ask = new ArrayList<>();
        restore.clear();
        for (String[] a : ASK) {
            if (!kinds.contains(a[0]) || checkSelfPermission(a[1]) == PackageManager.PERMISSION_GRANTED) continue;
            ask.add(a[1]);
            if (sp.getBoolean(a[2], false)) restore.add(a[2]);   // onResume ji bez povolení hned vypne
        }
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), REQ_MISSING);
    }

    private void onMissingResult(String[] permissions, int[] results) {
        SharedPreferences.Editor e = sp.edit();
        boolean forever = false;
        for (int i = 0; i < results.length; i++) {
            if (results[i] != PackageManager.PERMISSION_GRANTED) {
                forever |= !shouldShowRequestPermissionRationale(permissions[i]);
                continue;
            }
            for (String[] a : ASK) if (a[1].equals(permissions[i]) && restore.contains(a[2])) e.putBoolean(a[2], true);
        }
        e.apply();
        restore.clear();
        for (Runnable r : switchRefreshers) r.run();
        if (!forever) return;
        // Systém se už znovu nezeptá – poradíme, kde povolení najít.
        new AlertDialog.Builder(this)
                .setTitle(R.string.perm_title)
                .setMessage(R.string.perm_denied_forever)
                .setPositiveButton(R.string.bt_open_settings, (d, w) -> Permissions.openAppInfo(this))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onMicResult(int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            sp.edit().putBoolean(Prefs.PLAYER_VIZ_REAL, true).apply();
            for (Runnable r : switchRefreshers) r.run();
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Toast.makeText(this, R.string.mic_denied, Toast.LENGTH_LONG).show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.mic_denied_title)
                    .setMessage(R.string.mic_denied_forever)
                    .setPositiveButton(R.string.bt_open_settings, (d, w) -> Permissions.openAppInfo(this))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }
    }

    private static final int[] EDGE_OPTIONS = {R.id.edge_opt_0, R.id.edge_opt_1, R.id.edge_opt_2, R.id.edge_opt_3,
            R.id.edge_opt_4, R.id.edge_opt_5};
    private static final int[] EDGE_DESC = {R.string.edge_desc_off, R.string.edge_desc_thor, R.string.edge_desc_neon,
            R.string.edge_desc_rainbow, R.string.edge_desc_fire, R.string.edge_desc_aurora};
    private View edgeTest, edgeTriggers, edgeColor;
    private Runnable edgeColorRefresh;
    private TextView edgeDesc;

    // ------------------------------------------------------------------ špendlík (Sdílet → Připnout)

    private void setupPin() {
        findViewById(R.id.pin_try).setOnClickListener(v -> withService(IslandService::testPin));
        findViewById(R.id.pin_unpin).setOnClickListener(v -> {
            Pin.clear(this);
            Toast.makeText(this, R.string.pin_unpinned, Toast.LENGTH_SHORT).show();
        });
        refreshPin();
    }

    /** Co je teď připnuté; Odepnout jen když něco je. */
    private void refreshPin() {
        TextView status = findViewById(R.id.pin_status);
        if (status == null) return;
        Pin pin = Pin.load(this);
        status.setText(pin == null ? getString(R.string.pin_none) : getString(R.string.pin_current, pin.title(this)));
        findViewById(R.id.pin_unpin).setVisibility(pin == null ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------------ tipy na Přehledu

    /** Karta s jednou radou; při každém otevření aplikace jiná. Jde skrýt natrvalo. */
    private void setupTips() {
        View card = findViewById(R.id.card_tip);
        TextView text = findViewById(R.id.tip_text);
        String[] tips = getResources().getStringArray(R.array.tips);
        int index = sp.getInt(Prefs.TIP_INDEX, 0);
        sp.edit().putInt(Prefs.TIP_INDEX, index + 1).apply();   // příště další
        Runnable show = () -> text.setText(tips[Math.floorMod(sp.getInt(Prefs.TIP_INDEX, 1) - 1, tips.length)]);
        show.run();
        findViewById(R.id.tip_next).setOnClickListener(v -> {
            sp.edit().putInt(Prefs.TIP_INDEX, sp.getInt(Prefs.TIP_INDEX, 1) + 1).apply();
            show.run();
        });
        findViewById(R.id.tip_hide).setOnClickListener(v -> {
            sp.edit().putBoolean(Prefs.TIPS_HIDDEN, true).apply();
            card.setVisibility(View.GONE);
            Toast.makeText(this, R.string.tip_hidden, Toast.LENGTH_SHORT).show();
        });
        refreshTips();
    }

    /** Tipy až po nastavení oprávnění (do té doby je důležitější dokončit nastavení). */
    private void refreshTips() {
        View card = findViewById(R.id.card_tip);
        card.setVisibility(!sp.getBoolean(Prefs.TIPS_HIDDEN, false) && Permissions.all(this) ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ přehrávač hudby

    private static final int[] SKIN_NAMES = {R.string.player_skin_default, R.string.player_skin_retro,
            R.string.player_skin_cassette, R.string.player_skin_vinyl};
    private static final int[] SKIN_DESC = {R.string.player_desc_default, R.string.player_desc_retro,
            R.string.player_desc_cassette, R.string.player_desc_vinyl};
    private TextView playerDesc;
    private View playerDefaultOpts, playerReset;
    private Runnable logoRefresher, actionsRefresher, glowRefresher;
    private final List<Runnable> playerRefreshers = new ArrayList<>();

    private void setupPlayer() {
        ViewGroup card = findViewById(R.id.card_player);
        playerRefreshers.add(addChoiceRow(card, R.string.player_style, Prefs.PLAYER_SKIN, SKIN_NAMES));
        playerDesc = new TextView(this, null, 0, R.style.RowSubtitle);
        playerDesc.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(playerDesc);

        LinearLayout opts = new LinearLayout(this);
        opts.setOrientation(LinearLayout.VERTICAL);
        card.addView(opts);
        playerDefaultOpts = opts;
        playerRefreshers.add(addChoiceRow(opts, R.string.player_shape, Prefs.ART_SHAPE,
                new int[]{R.string.shape_rounded, R.string.shape_circle, R.string.shape_cookie, R.string.shape_flower}));
        playerRefreshers.add(addChoiceRow(opts, R.string.player_bg, Prefs.PLAYER_BG,
                new int[]{R.string.bg_black, R.string.bg_blur, R.string.bg_color}));
        logoRefresher = Rows.addSwitch(this, sp, opts, Prefs.ART_LOGO, R.string.art_logo, R.string.art_logo_sub);
        switchRefreshers.add(logoRefresher);
        // Tohle platí pro všechny skiny (malý ostrůvek), nebo pro výchozí a desku (osa, barva).
        playerRefreshers.add(addChoiceRow(card, R.string.player_viz, Prefs.PLAYER_VIZ,
                new int[]{R.string.viz_bars, R.string.viz_wave, R.string.viz_dots, R.string.viz_title, R.string.viz_none}));
        // Skutečná hudba: Android k tomu chce povolení k mikrofonu – zeptáme se až při zapnutí.
        switchRefreshers.add(Rows.addSwitch(this, sp, card, Prefs.PLAYER_VIZ_REAL, R.string.viz_real,
                R.string.viz_real_sub, on -> {
                    if (!on || Permissions.mic(this)) return true;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    return false;
                }));
        // Texty písní: po zapnutí hned ukázat rozbalený přehrávač, ať je vidět, kde se text objeví.
        switchRefreshers.add(Rows.addSwitch(this, sp, card, Prefs.PLAYER_LYRICS, R.string.lyrics,
                R.string.lyrics_sub, on -> {
                    if (on) handler.postDelayed(() -> withService(IslandService::previewPlayer), 150);
                    return true;
                }));
        playerRefreshers.add(addChoiceRow(card, R.string.player_timeline, Prefs.PLAYER_TIMELINE,
                new int[]{R.string.timeline_wavy, R.string.timeline_straight}));
        playerRefreshers.add(addChoiceRow(card, R.string.player_color, Prefs.PLAYER_COLOR,
                new int[]{R.string.color_art, R.string.color_wallpaper, R.string.color_white, R.string.edge_color_custom}));
        LinearLayout playerSwatchRow = new LinearLayout(this);
        Runnable playerSwatches = addSwatchRow(card, playerSwatchRow, Prefs.PLAYER_CUSTOM_COLOR,
                IslandGlow.SWATCHES.length - 1, () -> {
                    refreshPlayer();
                    withService(IslandService::previewPlayer);
                });
        playerRefreshers.add(() -> {
            playerSwatchRow.setVisibility(sp.getInt(Prefs.PLAYER_COLOR, IslandView.COLOR_ART)
                    == IslandView.COLOR_CUSTOM ? View.VISIBLE : View.GONE);
            playerSwatches.run();
        });
        glowRefresher = Rows.addSwitch(this, sp, card, Prefs.ART_GLOW, R.string.opt_art_glow,
                R.string.opt_art_glow_sub, on -> {
                    handler.postDelayed(() -> withService(IslandService::previewPlayer), 150);
                    return true;
                });
        switchRefreshers.add(glowRefresher);
        // Platí pro všechny skiny, proto mimo úpravy výchozího vzhledu.
        actionsRefresher = Rows.addSwitch(this, sp, card, Prefs.MEDIA_ACTIONS, R.string.media_actions,
                R.string.media_actions_sub);
        switchRefreshers.add(actionsRefresher);

        // Náhled a vedle něj „Obnovit původní vzhled“ (jen když je něco změněné).
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        card.addView(buttons, lp);
        Button preview = new Button(this, null, 0, R.style.TonalButton);
        preview.setText(R.string.player_preview);
        buttons.addView(preview);
        preview.setOnClickListener(v -> withService(IslandService::previewPlayer));
        Button reset = new Button(this, null, 0, R.style.LinkButton);
        reset.setText(R.string.player_reset);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(Ui.dp(this, 12));
        buttons.addView(reset, rlp);
        reset.setOnClickListener(v -> resetPlayer());
        playerReset = reset;
        refreshPlayer();
    }

    /** Vrátí přehrávač do původního vzhledu (jako po instalaci) a hned ho ukáže. */
    private void resetPlayer() {
        sp.edit()
                .putInt(Prefs.PLAYER_SKIN, IslandView.SKIN_DEFAULT)
                .putInt(Prefs.ART_SHAPE, IslandView.SHAPE_ROUNDED)
                .putInt(Prefs.PLAYER_BG, IslandView.BG_BLACK)
                .putBoolean(Prefs.ART_LOGO, false)
                .putBoolean(Prefs.ART_GLOW, false)
                .putBoolean(Prefs.MEDIA_ACTIONS, true)
                .putInt(Prefs.PLAYER_VIZ, IslandView.VIZ_BARS)
                .putInt(Prefs.PLAYER_TIMELINE, 0)
                .putInt(Prefs.PLAYER_COLOR, IslandView.COLOR_ART)
                .apply();
        logoRefresher.run();
        actionsRefresher.run();
        glowRefresher.run();
        refreshPlayer();
        withService(IslandService::previewPlayer);
        Toast.makeText(this, R.string.player_reset_done, Toast.LENGTH_SHORT).show();
    }

    /** Liší se vzhled přehrávače od původního? */
    private boolean playerChanged() {
        return sp.getInt(Prefs.PLAYER_SKIN, IslandView.SKIN_DEFAULT) != IslandView.SKIN_DEFAULT
                || sp.getInt(Prefs.ART_SHAPE, IslandView.SHAPE_ROUNDED) != IslandView.SHAPE_ROUNDED
                || sp.getInt(Prefs.PLAYER_BG, IslandView.BG_BLACK) != IslandView.BG_BLACK
                || sp.getBoolean(Prefs.ART_LOGO, false)
                || sp.getBoolean(Prefs.ART_GLOW, false)
                || !sp.getBoolean(Prefs.MEDIA_ACTIONS, true)
                || sp.getInt(Prefs.PLAYER_VIZ, IslandView.VIZ_BARS) != IslandView.VIZ_BARS
                || sp.getInt(Prefs.PLAYER_TIMELINE, 0) != 0
                || sp.getInt(Prefs.PLAYER_COLOR, IslandView.COLOR_ART) != IslandView.COLOR_ART;
    }

    private void refreshPlayer() {
        for (Runnable r : playerRefreshers) r.run();
        int skin = sp.getInt(Prefs.PLAYER_SKIN, IslandView.SKIN_DEFAULT);
        if (skin < 0 || skin >= SKIN_NAMES.length) skin = IslandView.SKIN_DEFAULT;
        playerDesc.setText(SKIN_DESC[skin]);
        playerDefaultOpts.setVisibility(skin == IslandView.SKIN_DEFAULT ? View.VISIBLE : View.GONE);
        playerReset.setVisibility(playerChanged() ? View.VISIBLE : View.GONE);
    }

    /**
     * Popisek a řada tlačítek, z nichž je vybrané jedno (uložené jako číslo pod {@code key}).
     * Výběr hned ukáže náhled přehrávače.
     * @return obnovení zvýraznění vybraného tlačítka
     */
    private Runnable addChoiceRow(ViewGroup parent, int label, String key, int[] names) {
        return addChoiceRow(parent, label, key, names, 0, () -> {
            refreshPlayer();
            // Volba pro malý ostrůvek se ukáže na malém ostrůvku, ostatní na rozbaleném přehrávači.
            withService(Prefs.PLAYER_VIZ.equals(key) ? IslandService::previewPlayerCompact
                    : IslandService::previewPlayer);
        });
    }

    /** Řada voleb vzhledu ostrůvku: po výběru se hned ukáže náhled. */
    private void lookRow(ViewGroup parent, int label, String key, int def, Runnable preview, int... names) {
        CharSequence[] texts = new CharSequence[names.length];
        for (int i = 0; i < names.length; i++) texts[i] = getText(names[i]);
        lookRow(parent, label, key, def, preview, texts);
    }

    /** Celé hodiny podle zvyklostí jazyka aplikace (20:00, nebo 8:00 PM). */
    private CharSequence[] hours(int[] values) {
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter
                .ofLocalizedTime(java.time.format.FormatStyle.SHORT)
                .withLocale(getResources().getConfiguration().getLocales().get(0));
        CharSequence[] out = new CharSequence[values.length];
        for (int i = 0; i < values.length; i++) out[i] = java.time.LocalTime.of(values[i], 0).format(f);
        return out;
    }

    private void lookRow(ViewGroup parent, int label, String key, int def, Runnable preview, CharSequence[] names) {
        Runnable[] row = new Runnable[1];
        row[0] = addChoiceRow(parent, label, key, names, def, () -> {
            row[0].run();
            preview.run();
        });
        row[0].run();
    }

    /** Totéž s vlastní výchozí hodnotou a s tím, co se má stát po výběru. */
    private Runnable addChoiceRow(ViewGroup parent, int label, String key, int[] names, int def, Runnable onPick) {
        CharSequence[] texts = new CharSequence[names.length];
        for (int i = 0; i < names.length; i++) texts[i] = getText(names[i]);
        return addChoiceRow(parent, label, key, texts, def, onPick);
    }

    /** Totéž s hotovými popisky (třeba časy). */
    private Runnable addChoiceRow(ViewGroup parent, int label, String key, CharSequence[] names, int def,
                                  Runnable onPick) {
        // Název a tlačítka v jednom obalu: hledání v nastavení pak najde a zvýrazní celou volbu.
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setTag(R.id.ends_with_buttons, Boolean.TRUE);
        Rows.addRow(parent, box);
        TextView title = new TextView(this, null, 0, R.style.RowSubtitle);
        title.setId(R.id.title);
        title.setText(label);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 8));
        box.addView(title);
        LinearLayout row = null;
        int perRow = names.length > 4 ? 3 : names.length;   // pět vedle sebe už je na delší názvy těsné
        Button[] buttons = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            int value = i;
            boolean first = i % perRow == 0;
            if (first) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                // Delší název se zalomí na dva řádky: bez tohohle by se tlačítko srovnalo podle textu a sjelo níž.
                row.setBaselineAligned(false);
                if (i > 0) row.setPadding(0, Ui.dp(this, 8), 0, 0);
                box.addView(row);
            }
            Button b = new Button(this, null, 0, R.style.ChoiceButton);
            b.setText(names[i]);
            // Všechna tlačítka v řadě stejně vysoká, i když má jedno text na dva řádky.
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (!first) lp.setMarginStart(Ui.dp(this, 8));
            row.addView(b, lp);
            buttons[i] = b;
            b.setOnClickListener(v -> {
                sp.edit().putInt(key, value).apply();
                onPick.run();
            });
        }
        return () -> {
            int sel = sp.getInt(key, def);
            for (int i = 0; i < buttons.length; i++) {
                boolean selected = i == sel;
                buttons[i].setSelected(selected);
                buttons[i].setBackgroundResource(selected ? R.drawable.bg_button : R.drawable.bg_button_tonal);
                buttons[i].setTextColor(getColor(selected ? R.color.on_accent : R.color.on_tonal));
            }
        };
    }

    /** Karta Barvy: barvy ostrůvku (s náhledem na nabíjení) a světlý nebo tmavý vzhled nastavení. */
    private void setupColors() {
        ViewGroup card = findViewById(R.id.card_colors);
        Runnable[] palette = new Runnable[1];
        TextView[] paletteSub = new TextView[1];
        Runnable paletteRow = addChoiceRow(card, R.string.colors_island, Prefs.ISLAND_COLORS,
                new int[]{R.string.colors_vivid, R.string.color_wallpaper}, Palette.VIVID, () -> {
                    palette[0].run();
                    withService(IslandService::previewColors);
                });
        paletteSub[0] = addHint(card);
        palette[0] = () -> {
            paletteRow.run();
            paletteSub[0].setText(sp.getInt(Prefs.ISLAND_COLORS, Palette.VIVID) == Palette.WALLPAPER
                    ? R.string.colors_wallpaper_sub : R.string.colors_vivid_sub);
        };
        palette[0].run();

        Runnable[] theme = new Runnable[1];
        theme[0] = addChoiceRow(card, R.string.app_theme, Prefs.APP_THEME,
                new int[]{R.string.app_theme_system, R.string.app_theme_light, R.string.app_theme_dark}, 0, () -> {
                    theme[0].run();
                    // Systém pak nastavení sám překreslí ve zvoleném vzhledu (záložka zůstane otevřená).
                    Ui.applyTheme(this, sp.getInt(Prefs.APP_THEME, 0));
                });
        addHint(card).setText(R.string.app_theme_sub);
        theme[0].run();

        // Jazyk drží systém (dá se změnit i v nastavení aplikace), volba se jen srovná podle něj.
        sp.edit().putInt(Prefs.APP_LANGUAGE, Ui.language(this)).apply();
        Runnable[] lang = new Runnable[1];
        lang[0] = addChoiceRow(card, R.string.app_language, Prefs.APP_LANGUAGE,
                new int[]{R.string.app_language_system, R.string.lang_cs, R.string.lang_en}, 0, () -> {
                    lang[0].run();
                    // Nastavení se pak samo překreslí v novém jazyce (záložka zůstane otevřená).
                    Ui.applyLanguage(this, sp.getInt(Prefs.APP_LANGUAGE, 0));
                });
        addHint(card).setText(R.string.app_language_sub);
        lang[0].run();

        setupAppIcon(card);
    }

    /** Řada ikon s náhledem; vybraná má zvýrazněný rámeček. */
    private void setupAppIcon(ViewGroup card) {
        TextView title = new TextView(this, null, 0, R.style.RowSubtitle);
        title.setText(R.string.app_icon);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 8));
        card.addView(title);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(row);
        int current = AppIcon.current(this);
        for (int i = 0; i < AppIcon.ICONS.length; i++) {
            int icon = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            int pad = Ui.dp(this, 6);
            cell.setPadding(pad, pad, pad, pad);
            cell.setBackgroundResource(i == current ? R.drawable.bg_button_tonal : 0);
            cell.setSelected(i == current);
            cell.setContentDescription(getString(AppIcon.NAMES[i]));
            ImageView img = new ImageView(this);
            img.setImageResource(AppIcon.ICONS[i]);
            int size = Ui.dp(this, 52);
            cell.addView(img, new LinearLayout.LayoutParams(size, size));
            TextView label = new TextView(this, null, 0, R.style.RowSubtitle);
            label.setText(AppIcon.NAMES[i]);
            label.setGravity(android.view.Gravity.CENTER);
            label.setPadding(0, Ui.dp(this, 4), 0, 0);
            cell.addView(label);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 6));
            row.addView(cell, lp);
            cell.setOnClickListener(v -> {
                if (icon != AppIcon.current(this)) confirmAppIcon(icon);
            });
        }
        addHint(card).setText(R.string.app_icon_sub);
        if (getIntent().getBooleanExtra(EXTRA_SHOW_ICON, false)) {
            getIntent().removeExtra(EXTRA_SHOW_ICON);
            row.post(() -> {
                Groups.Group g = Groups.of(row, groups);   // karta Barvy, ikona a jazyk může být sbalená
                if (g != null) Groups.open(g);
                SettingsSearch.reveal((ScrollView) pages[TAB_LOOK], row, false);
                Toast.makeText(this, R.string.app_icon_done, Toast.LENGTH_SHORT).show();
            });
        }
    }

    /**
     * Změna ikony: systém nastavení otevřené přes starou ikonu zavře, proto ho hned otevřeme přes novou
     * na stejném místě. Na plochu upozornit předem: Pixel tam starou ikonu smaže.
     */
    private void confirmAppIcon(int icon) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.app_icon_confirm_title)
                .setMessage(R.string.app_icon_confirm)
                .setPositiveButton(R.string.app_icon_change, (d, w) -> {
                    AppIcon.set(this, icon);
                    startActivity(AppIcon.launch(this, icon).putExtra(EXTRA_TAB, TAB_LOOK)
                            .putExtra(EXTRA_SHOW_ICON, true));
                    finish();
                })
                .setNegativeButton(R.string.backup_cancel, null)
                .show();
    }

    /**
     * Hovory a budík: s volbou Bez dvojitých oznámení zvonění ukáže ostrůvek i po vypnutí, jinak by ho neukázal
     * nikdo. Ať to nevypadá jako chyba, napíše to pod vypnutým přepínačem.
     */
    private void addRingSwitch(ViewGroup parent, String key, int title, int subtitle, int still) {
        TextView[] note = new TextView[1];
        Runnable show = () -> note[0].setVisibility(!sp.getBoolean(key, Prefs.defaultBool(key))
                && ShizukuSupport.popupsTakenOver(this) ? View.VISIBLE : View.GONE);
        switchRefreshers.add(Rows.addSwitch(this, sp, parent, key, title, subtitle, on -> {
            parent.post(show);
            return true;
        }));
        note[0] = addHint(parent);
        note[0].setText(still);
        switchRefreshers.add(show);
        show.run();
    }

    /** Vysvětlivka pod řadou voleb. */
    private TextView addHint(ViewGroup parent) {
        TextView hint = new TextView(this, null, 0, R.style.RowSubtitle);
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        parent.addView(hint);
        return hint;
    }

    /** Animace lemu: výběr stylu, popis, Vyzkoušet a kdy se má spouštět. */
    private void setupEdge() {
        edgeDesc = findViewById(R.id.edge_desc);
        edgeTest = findViewById(R.id.edge_test);
        edgeTriggers = findViewById(R.id.edge_triggers);
        for (int i = 0; i < EDGE_OPTIONS.length; i++) {
            int style = i;
            findViewById(EDGE_OPTIONS[i]).setOnClickListener(v -> {
                sp.edit().putInt(Prefs.EDGE_STYLE, style).apply();
                refreshEdge();
                if (style != IslandGlow.OFF) withService(s -> s.testEdge(style));   // hned ukázat, jak vypadá
            });
        }
        edgeTest.setOnClickListener(v -> withService(s -> s.testEdge(sp.getInt(Prefs.EDGE_STYLE, IslandGlow.OFF))));
        setupEdgeColor();
        ViewGroup triggers = (ViewGroup) edgeTriggers;
        addSwitch(triggers, Prefs.EDGE_ON_NOTIF, R.string.edge_on_notif, R.string.edge_on_notif_sub);
        addSwitch(triggers, Prefs.EDGE_ON_CHARGING, R.string.edge_on_charging, R.string.edge_on_charging_sub);
        addSwitch(triggers, Prefs.EDGE_ON_MUSIC, R.string.edge_on_music, R.string.edge_on_music_sub);
        addSwitch(triggers, Prefs.EDGE_ON_ALARM, R.string.edge_on_alarm, R.string.edge_on_alarm_sub);
        addSwitch(triggers, Prefs.EDGE_ON_CALL, R.string.edge_on_call, R.string.edge_on_call_sub);
        refreshEdge();
    }

    /** Barva lemu: původní, podle tapety, nebo vlastní z kroužků. Každá změna lem hned přehraje. */
    private void setupEdgeColor() {
        ViewGroup box = findViewById(R.id.edge_color);
        edgeColor = box;
        Runnable test = () -> withService(s -> s.testEdge(sp.getInt(Prefs.EDGE_STYLE, IslandGlow.OFF)));
        Runnable[] mode = new Runnable[1];
        mode[0] = addChoiceRow(box, R.string.edge_color, Prefs.EDGE_COLOR_MODE,
                new int[]{R.string.edge_color_original, R.string.color_wallpaper, R.string.edge_color_custom}, 0, () -> {
                    edgeColorRefresh.run();
                    test.run();
                });
        LinearLayout row = new LinearLayout(this);
        Runnable swatches = addSwatchRow(box, row, Prefs.EDGE_COLOR, IslandGlow.SWATCHES.length, () -> {
            edgeColorRefresh.run();
            test.run();
        });
        edgeColorRefresh = () -> {
            mode[0].run();
            boolean custom = sp.getInt(Prefs.EDGE_COLOR_MODE, 0) == 2;
            row.setVisibility(custom ? View.VISIBLE : View.GONE);
            swatches.run();
        };
        edgeColorRefresh.run();
        switchRefreshers.add(edgeColorRefresh);
    }

    /** Řada barevných koleček uložená jako pořadí barvy pod {@code key}; viditelnost řídí volající. */
    private Runnable addSwatchRow(ViewGroup parent, LinearLayout row, String key, int count, Runnable onPick) {
        row.setTag(R.id.ends_with_buttons, Boolean.TRUE);
        parent.addView(row);
        return Rows.addSwatches(this, row, count, false, () -> sp.getInt(key, 0), i -> {
            sp.edit().putInt(key, i).apply();
            onPick.run();
        });
    }

    private void refreshEdge() {
        int style = sp.getInt(Prefs.EDGE_STYLE, IslandGlow.OFF);
        if (style < 0 || style >= IslandGlow.COUNT) style = IslandGlow.OFF;
        for (int i = 0; i < EDGE_OPTIONS.length; i++) {
            Button b = findViewById(EDGE_OPTIONS[i]);
            boolean selected = i == style;
            b.setSelected(selected);
            b.setBackgroundResource(selected ? R.drawable.bg_button : R.drawable.bg_button_tonal);
            b.setTextColor(getColor(selected ? R.color.on_accent : R.color.on_tonal));
        }
        edgeDesc.setText(EDGE_DESC[style]);
        boolean on = style != IslandGlow.OFF;
        edgeTest.setVisibility(on ? View.VISIBLE : View.GONE);
        edgeTriggers.setVisibility(on ? View.VISIBLE : View.GONE);
        edgeColor.setVisibility(IslandGlow.tintable(style) ? View.VISIBLE : View.GONE);
    }

    private void setupShizuku() {
        ViewGroup card = findViewById(R.id.card_shizuku);
        switchRefreshers.add(Rows.addSwitch(this, sp, card, Prefs.USE_SHIZUKU, R.string.shizuku_use,
                R.string.shizuku_use_sub));
        Button what = new Button(this, null, 0, R.style.LinkButton);
        what.setText(R.string.shizuku_what);
        what.setOnClickListener(v -> ShizukuSupport.explain(this));
        LinearLayout.LayoutParams whatParams = buttonParams(0, 4);
        whatParams.setMarginStart(-Ui.dp(this, 8));   // text odkazu zarovnat s ostatními texty karty
        card.addView(what, whatParams);
        shizukuBody = getLayoutInflater().inflate(R.layout.shizuku_body, card, false);
        card.addView(shizukuBody);
        shizukuStatus = shizukuBody.findViewById(R.id.shizuku_status);
        shizukuAction = shizukuBody.findViewById(R.id.shizuku_action);
        shizukuNote = shizukuBody.findViewById(R.id.shizuku_note);
        shizukuRunning = shizukuBody.findViewById(R.id.shizuku_running);
        shizukuAction.setOnClickListener(v -> onShizukuAction());
        ViewGroup features = shizukuBody.findViewById(R.id.shizuku_features);
        Rows.Guard ready = on -> {
            if (!on || ShizukuSupport.canWriteSettings(this)) return true;
            Toast.makeText(this, R.string.shizuku_finish_first, Toast.LENGTH_SHORT).show();
            return false;
        };
        switchRefreshers.add(Rows.addSwitch(this, sp, features, Prefs.SHIZUKU_NO_HEADSUP, R.string.shizuku_no_headsup,
                R.string.shizuku_no_headsup_sub, ready));
        TextView[] iconsSub = new TextView[1];
        switchRefreshers.add(Rows.addSwitchWithMore(this, sp, features, Prefs.SHIZUKU_HIDE_ICONS, R.string.shizuku_icons,
                iconsSub, v -> pickHiddenIcons(), ready));
        iconsSummary = iconsSub[0];
        refreshIconsSummary();
        switchRefreshers.add(Rows.addSwitch(this, sp, features, Prefs.SHIZUKU_KEEP_SERVICE, R.string.shizuku_keep,
                R.string.shizuku_keep_sub, ready));
        if (ShizukuSupport.otpNeeded()) {
            switchRefreshers.add(Rows.addSwitch(this, sp, features, Prefs.SHIZUKU_OTP, R.string.shizuku_otp,
                    R.string.shizuku_otp_sub, ready));
            shizukuOtpState = new TextView(this, null, 0, R.style.RowSubtitle);
            shizukuOtpState.setPadding(0, 0, 0, Ui.dp(this, 8));
            features.addView(shizukuOtpState);
        }
        // Druhá skupina: bez běžící Shizuku nefunguje, proto je u ní i připomenutí.
        ViewGroup running = shizukuBody.findViewById(R.id.shizuku_features_running);
        switchRefreshers.add(Rows.addSwitch(this, sp, running, Prefs.SHIZUKU_HIDE_SHADE, R.string.shizuku_shade,
                R.string.shizuku_shade_sub, ready));
        switchRefreshers.add(Rows.addSwitch(this, sp, running, Prefs.SHIZUKU_REMIND, R.string.shizuku_remind_opt,
                R.string.shizuku_remind_sub, ready));
        Button remindTest = new Button(this, null, 0, R.style.TonalButton);
        remindTest.setText(R.string.edge_test);
        remindTest.setOnClickListener(v -> withService(IslandService::showShizukuReminder));
        running.addView(remindTest, buttonParams(4, 12));
        for (int i = 0; i < running.getChildCount(); i++) shizukuFeatureRows.add(running.getChildAt(i));
        for (int i = 0; i < features.getChildCount(); i++) shizukuFeatureRows.add(features.getChildAt(i));
        try {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(shizukuReceived);
            rikka.shizuku.Shizuku.addBinderDeadListener(shizukuDead);
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuPermission);
        } catch (Throwable ignored) {
        }
        refreshShizuku();
    }

    // ------------------------------------------------------------------ gesta

    private void setupGestures() {
        ViewGroup card = findViewById(R.id.card_gestures);
        for (int i = 0; i < Gestures.KEYS.length; i++) {
            String key = Gestures.KEYS[i];
            TextView[] sub = new TextView[1];
            sub[0] = Rows.addNav(this, card, Gestures.TITLES[i], v -> chooseGesture(key, sub[0]));
            sub[0].setText(Gestures.label(this, Gestures.get(sp, key)));
            sub[0].setVisibility(View.VISIBLE);
            switchRefreshers.add(() -> sub[0].setText(Gestures.label(this, Gestures.get(sp, key))));
        }
        TextView note = new TextView(this, null, 0, R.style.RowSubtitle);
        note.setText(R.string.gestures_note);
        note.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        card.addView(note);
    }

    // ------------------------------------------------------------------ přehled dne

    private View dayBody, dayAllow;
    private android.widget.Switch dayToggle;

    /** Přehled dne: vypínač (je to gesto Podržení), co v něm má být, a Vyzkoušet. */
    private void setupDay() {
        ViewGroup card = findViewById(R.id.card_day);
        Rows.addToggle(this, card, R.string.day_on, R.string.day_on_sub, Gestures.opensDay(sp), this::setDay);
        dayToggle = card.getChildAt(card.getChildCount() - 1).findViewById(R.id.toggle);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body);
        dayBody = body;
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.DAY_EVENTS, R.string.day_events,
                R.string.day_events_sub));
        Button allow = new Button(this, null, 0, R.style.TonalButton);
        allow.setText(R.string.day_allow_calendar);
        allow.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},
                REQ_DAY_CALENDAR));
        body.addView(allow, buttonParams(4, 8));
        dayAllow = allow;
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.DAY_NOTIFS, R.string.day_notifs_opt,
                R.string.day_notifs_opt_sub));
        Button test = new Button(this, null, 0, R.style.TonalButton);
        test.setText(R.string.edge_test);
        test.setOnClickListener(v -> withService(IslandService::testDay));
        body.addView(test, buttonParams(12, 0));
        TextView note = new TextView(this, null, 0, R.style.RowSubtitle);
        note.setText(R.string.day_note);
        note.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
        body.addView(note);
        switchRefreshers.add(this::refreshDay);
        refreshDay();
    }

    private LinearLayout.LayoutParams buttonParams(int top, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, top);
        lp.bottomMargin = Ui.dp(this, bottom);
        return lp;
    }

    /** Zapnout = Podržení otevře přehled (když tam byla jiná akce, říct to); vypnout = uvolnit gesta, která ho otvírají. */
    private void setDay(boolean on) {
        SharedPreferences.Editor e = sp.edit();
        if (on) {
            String before = Gestures.get(sp, Gestures.LONG);
            e.putString(Gestures.LONG, Gestures.DAY);
            Toast.makeText(this, Gestures.NONE.equals(before) ? getString(R.string.day_try)
                    : getString(R.string.day_replaced, Gestures.label(this, before)), Toast.LENGTH_LONG).show();
        } else {
            for (String k : Gestures.KEYS) {
                if (Gestures.DAY.equals(Gestures.get(sp, k))) e.putString(k, Gestures.NONE);
            }
        }
        e.apply();
        for (Runnable r : switchRefreshers) r.run();
    }

    private void refreshDay() {
        if (dayBody == null) return;
        boolean on = Gestures.opensDay(sp);
        dayToggle.setChecked(on);
        dayBody.setVisibility(on ? View.VISIBLE : View.GONE);
        dayAllow.setVisibility(sp.getBoolean(Prefs.DAY_EVENTS, true) && !Permissions.calendar(this)
                ? View.VISIBLE : View.GONE);
    }

    /** Výběr akce pro jedno gesto; „Otevřít aplikaci…“ pokračuje výběrem aplikace. */
    private void chooseGesture(String key, TextView subtitle) {
        String current = Gestures.get(sp, key);
        String[] labels = new String[Gestures.ACTIONS.length];
        int checked = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = getString(Gestures.ACTION_NAMES[i]);
            boolean isApp = Gestures.APP.equals(Gestures.ACTIONS[i]) && current.startsWith(Gestures.APP_PREFIX);
            if (Gestures.ACTIONS[i].equals(current) || isApp) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Gestures.TITLES[java.util.Arrays.asList(Gestures.KEYS).indexOf(key)])
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    String action = Gestures.ACTIONS[which];
                    if (Gestures.APP.equals(action)) chooseGestureApp(key, subtitle);
                    else saveGesture(key, action, subtitle);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void chooseGestureApp(String key, TextView subtitle) {
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<android.content.pm.ResolveInfo> found = pm.queryIntentActivities(launcher, 0);
        java.util.Map<String, CharSequence> apps = new java.util.TreeMap<>();
        java.util.Map<String, android.content.pm.ResolveInfo> info = new java.util.HashMap<>();
        for (android.content.pm.ResolveInfo r : found) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || info.containsKey(pkg)) continue;
            info.put(pkg, r);
            apps.put(pkg, r.loadLabel(pm));
        }
        List<String> pkgs = new ArrayList<>(apps.keySet());
        java.text.Collator col = java.text.Collator.getInstance(getResources().getConfiguration().getLocales().get(0));
        pkgs.sort((a, b) -> col.compare(apps.get(a).toString(), apps.get(b).toString()));
        int size = Ui.dp(this, 32), gap = Ui.dp(this, 16);
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(this,
                android.R.layout.select_dialog_item, pkgs) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convertView, parent);
                String pkg = getItem(position);
                t.setText(apps.get(pkg));
                android.graphics.drawable.Drawable icon = info.get(pkg).loadIcon(pm);
                icon.setBounds(0, 0, size, size);
                t.setCompoundDrawablesRelative(icon, null, null, null);
                t.setCompoundDrawablePadding(gap);
                return t;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.gesture_pick_app)
                .setAdapter(adapter, (d, which) -> saveGesture(key, Gestures.APP_PREFIX + pkgs.get(which), subtitle))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void saveGesture(String key, String action, TextView subtitle) {
        sp.edit().putString(key, action).apply();
        subtitle.setText(Gestures.label(this, action));
        if (!Gestures.NONE.equals(action)) Toast.makeText(this, R.string.gestures_try, Toast.LENGTH_LONG).show();
    }

    /** Stav Shizuku jednou větou a jedno tlačítko, které vede k dalšímu kroku. */
    private void refreshShizuku() {
        if (shizukuBody == null) return;
        boolean on = sp.getBoolean(Prefs.USE_SHIZUKU, false);
        shizukuBody.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) {
            refreshHiLight();
            return;
        }
        int st = ShizukuSupport.state(this);
        if (st == ShizukuSupport.PREPARING) startShizukuGrant();
        shizukuState = st;
        int text, button = 0;
        switch (st) {
            case ShizukuSupport.NOT_INSTALLED:
                text = R.string.shizuku_not_installed;
                button = R.string.shizuku_get;
                break;
            case ShizukuSupport.NOT_RUNNING:
                text = R.string.shizuku_not_running;
                button = R.string.shizuku_open;
                break;
            case ShizukuSupport.NO_PERMISSION:
                boolean denied = ShizukuSupport.deniedForever();
                text = denied ? R.string.shizuku_denied : R.string.shizuku_no_permission;
                button = denied ? R.string.shizuku_open : R.string.shizuku_allow;
                break;
            case ShizukuSupport.PREPARING:
                text = R.string.shizuku_preparing;
                break;
            case ShizukuSupport.GRANT_FAILED:
                text = R.string.shizuku_failed;
                button = R.string.shizuku_retry;
                break;
            default:
                text = R.string.shizuku_ready;
        }
        shizukuStatus.setText(text);
        boolean isReady = st == ShizukuSupport.READY;
        shizukuStatus.setTextColor(getColor(isReady ? R.color.ok
                : st == ShizukuSupport.GRANT_FAILED ? R.color.error : R.color.text_primary));
        // Po prvním povolení už ostrůvek běžící Shizuku nepotřebuje – „neběží“ je jen šedá informace.
        shizukuRunning.setVisibility(isReady ? View.VISIBLE : View.GONE);
        if (isReady) {
            boolean running = ShizukuSupport.running();
            boolean shadeOn = sp.getBoolean(Prefs.SHIZUKU_HIDE_SHADE, true);
            shizukuRunning.setText(running ? R.string.shizuku_running_yes
                    : shadeOn ? R.string.shizuku_running_no_shade : R.string.shizuku_running_no);
            shizukuRunning.setTextColor(getColor(running ? R.color.ok : R.color.text_secondary));
            // Schovávání při stažené liště potřebuje běžící Shizuku: nabídnout, ať ji jde rovnou spustit.
            if (!running && shadeOn) button = R.string.shizuku_open;
        }
        shizukuAction.setVisibility(button == 0 ? View.GONE : View.VISIBLE);
        if (button != 0) shizukuAction.setText(button);
        boolean ready = st == ShizukuSupport.READY;
        for (View row : shizukuFeatureRows) row.setAlpha(ready ? 1f : 0.4f);
        shizukuNote.setVisibility(ready ? View.GONE : View.VISIBLE);
        refreshOtpState(ready);
        refreshHiLight();
    }

    /** Zadní světlo HiLight (jen Pixel 11 Pro): hlavní vypínač, u čeho svítit, efekt, jas a zkouška. */
    private void setupHiLight() {
        ViewGroup card = findViewById(R.id.card_hilight);
        View section = findViewById(R.id.section_hilight);
        if (!HiLight.supported()) {
            ((ViewGroup) card.getParent()).removeView(card);
            ((ViewGroup) section.getParent()).removeView(section);
            return;
        }
        if (!HiLight.tested()) {
            // Místo zmizelé karty říct proč: po velké aktualizaci Androidu světlo čeká na ověření.
            TextView wait = new TextView(this, null, 0, R.style.RowSubtitle);
            wait.setText(R.string.hilight_untested);
            wait.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            card.addView(wait);
            return;
        }
        // Bez Shizuku se diody ovládat nedají: zapnout až po jejím povolení výše.
        Rows.Guard shizuku = on -> {
            if (!on || (sp.getBoolean(Prefs.USE_SHIZUKU, false) && ShizukuSupport.state(this) == ShizukuSupport.READY)) {
                return true;
            }
            Toast.makeText(this, R.string.hilight_need_shizuku, Toast.LENGTH_LONG).show();
            return false;
        };
        switchRefreshers.add(Rows.addSwitch(this, sp, card, Prefs.HILIGHT, R.string.hilight_on, R.string.hilight_on_sub,
                shizuku));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body);
        hilightBody = body;
        hilightState = new TextView(this, null, 0, R.style.RowSubtitle);
        hilightState.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        body.addView(hilightState);
        hilightOpen = new Button(this, null, 0, R.style.TonalButton);
        hilightOpen.setText(R.string.shizuku_open);
        hilightOpen.setOnClickListener(v -> ShizukuSupport.open(this));
        body.addView(hilightOpen, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.HILIGHT_NOTIF, R.string.hilight_notif,
                R.string.hilight_notif_sub));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.HILIGHT_CALLS, R.string.hilight_calls,
                R.string.hilight_calls_sub));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.HILIGHT_ALARMS, R.string.hilight_alarms,
                R.string.hilight_alarms_sub));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.HILIGHT_CHARGING, R.string.hilight_charging,
                R.string.hilight_charging_sub));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.HILIGHT_NIGHT, R.string.hilight_night,
                R.string.hilight_night_sub));
        lookRow(body, R.string.hilight_fx, Prefs.HILIGHT_FX, HiLight.FX_PULSE, this::testHiLight,
                R.string.hilight_fx_pulse, R.string.hilight_fx_comet, R.string.hilight_fx_rainbow);
        lookRow(body, R.string.hilight_level, Prefs.HILIGHT_LEVEL, 1, this::testHiLight,
                R.string.hilight_low, R.string.hilight_mid, R.string.hilight_high);
        Button test = new Button(this, null, 0, R.style.TonalButton);
        test.setText(R.string.edge_test);
        test.setOnClickListener(v -> testHiLight());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        body.addView(test, lp);
        TextView note = new TextView(this, null, 0, R.style.RowSubtitle);
        note.setText(R.string.hilight_note);
        note.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        body.addView(note);
        refreshHiLight();
    }

    private View standbyBody;

    /** Spořič při nabíjení: hlavní vypínač, kdy se spustí, noc, jiný spořič a Vyzkoušet. */
    private void setupStandby() {
        ViewGroup card = findViewById(R.id.card_standby);
        switchRefreshers.add(Rows.addSwitch(this, sp, card, Prefs.STANDBY, R.string.standby_on, R.string.standby_on_sub));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        card.addView(body);
        standbyBody = body;
        addClockPicker(body);
        TextView playerNote = new TextView(this, null, 0, R.style.RowSubtitle);
        playerNote.setText(R.string.standby_player_note);
        playerNote.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        body.addView(playerNote);
        lookRow(body, R.string.standby_when, Prefs.STANDBY_WHEN, StandbyActivity.WHEN_ALWAYS, () -> { },
                R.string.standby_when_always, R.string.standby_when_stand);
        TextView whenNote = new TextView(this, null, 0, R.style.RowSubtitle);
        whenNote.setText(R.string.standby_when_note);
        whenNote.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        body.addView(whenNote);
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.STANDBY_NIGHT, R.string.standby_night,
                R.string.standby_night_sub));
        switchRefreshers.add(Rows.addSwitch(this, sp, body, Prefs.STANDBY_NOTIFS, R.string.standby_notifs,
                R.string.standby_notifs_sub));
        dreamNote = new TextView(this, null, 0, R.style.RowSubtitle);
        dreamNote.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        body.addView(dreamNote);
        Button dreams = new Button(this, null, 0, R.style.LinkButton);
        dreams.setText(R.string.standby_other_open);
        dreams.setOnClickListener(v -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_DREAM_SETTINGS));
            } catch (Exception e) {
                startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS));
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.setMarginStart(-dreams.getPaddingStart());   // text odkazu v jedné linii s textem nad ním
        body.addView(dreams, dlp);
        Button test = new Button(this, null, 0, R.style.TonalButton);
        test.setText(R.string.edge_test);
        test.setOnClickListener(v -> startActivity(new Intent(this, StandbyActivity.class)
                .putExtra(StandbyActivity.EXTRA_TEST, true).putExtra(StandbyActivity.EXTRA_DEMO, true)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        body.addView(test, lp);
        refreshStandby();
    }

    private TextView dreamNote;

    /** Je spořič obrazovky Androidu náš? Podle toho buď potvrzení, nebo krátký návod. */
    private void refreshDream() {
        if (dreamNote != null) dreamNote.setText(StandbyDream.selected(this)
                ? R.string.standby_dream_on : R.string.standby_dream_off);
    }

    private void refreshStandby() {
        if (standbyBody != null) standbyBody.setVisibility(sp.getBoolean(Prefs.STANDBY, false) ? View.VISIBLE : View.GONE);
        refreshClockTiles();
    }

    private final List<View> clockTiles = new ArrayList<>();

    /**
     * Vzhled hodin spořiče: vodorovná řada malých živých náhledů (poměr stran jako telefon na šířku),
     * klepnutím vybereš. Ve spořiči se přepínají i přejetím do strany.
     */
    private void addClockPicker(ViewGroup parent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        Rows.addRow(parent, box);
        TextView title = new TextView(this, null, 0, R.style.RowSubtitle);
        title.setId(R.id.title);
        title.setText(R.string.standby_clock);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 2));
        box.addView(title);
        TextView sub = new TextView(this, null, 0, R.style.RowSubtitle);
        sub.setText(R.string.standby_clock_sub);
        sub.setPadding(0, 0, 0, Ui.dp(this, 8));
        box.addView(sub);
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(row);
        box.addView(scroll);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float ratio = Math.max(dm.widthPixels, dm.heightPixels) / (float) Math.min(dm.widthPixels, dm.heightPixels);
        int w = Ui.dp(this, 168), h = Math.round(w / ratio);
        java.util.Date now = new java.util.Date();
        java.util.Locale loc = getResources().getConfiguration().getLocales().get(0);
        CharSequence date = android.text.format.DateFormat.format(
                android.text.format.DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), now);
        CharSequence weekday = android.text.format.DateFormat.format("EEEE", now);
        CharSequence dayMonth = android.text.format.DateFormat.format(
                android.text.format.DateFormat.getBestDateTimePattern(loc, "dMMMM"), now);
        clockTiles.clear();
        for (int i = 0; i < StandbyClock.COUNT; i++) {
            int style = i;
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
            int pad = Ui.dp(this, 3);
            frame.setPadding(pad, pad, pad, pad);
            StandbyClock clock = new StandbyClock(this);
            clock.setPreview(true);
            clock.setStyle(i);
            clock.setAccent(getColor(android.R.color.system_accent1_200));
            clock.setInfo(weekday, dayMonth, date, 80, true, "", "");
            clock.setBackgroundColor(0xFF000000);
            Ui.round(clock, Ui.dp(this, 10));
            frame.addView(clock, new android.widget.FrameLayout.LayoutParams(w, h));
            tile.addView(frame);
            TextView name = new TextView(this, null, 0, R.style.RowSubtitle);
            name.setText(StandbyClock.NAMES[i]);
            name.setGravity(android.view.Gravity.CENTER);
            name.setPadding(0, Ui.dp(this, 4), 0, 0);
            tile.addView(name);
            tile.setContentDescription(getText(StandbyClock.NAMES[i]));
            tile.setTag(frame);
            tile.setOnClickListener(v -> {
                sp.edit().putInt(Prefs.STANDBY_CLOCK, style).apply();
                refreshClockTiles();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 10));
            row.addView(tile, lp);
            clockTiles.add(tile);
        }
        refreshClockTiles();
    }

    /** Vybraný náhled orámovat barvou systému. */
    private void refreshClockTiles() {
        int sel = sp.getInt(Prefs.STANDBY_CLOCK, StandbyClock.SIMPLE);
        for (int i = 0; i < clockTiles.size(); i++) {
            View tile = clockTiles.get(i);
            View frame = (View) tile.getTag();
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setCornerRadius(Ui.dp(this, 13));
            d.setColor(0x00000000);
            if (i == sel) d.setStroke(Ui.dp(this, 2), getColor(android.R.color.system_accent1_400));
            frame.setBackground(d);
            tile.setSelected(i == sel);
        }
    }

    private void refreshHiLight() {
        if (hilightBody == null) return;
        boolean on = sp.getBoolean(Prefs.HILIGHT, false);
        hilightBody.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        boolean use = sp.getBoolean(Prefs.USE_SHIZUKU, false), running = ShizukuSupport.running();
        boolean ok = use && ShizukuSupport.permitted();
        hilightState.setText(ok ? R.string.hilight_ready : running || !use ? R.string.hilight_need_shizuku
                : R.string.hilight_not_running);
        hilightState.setTextColor(getColor(ok ? R.color.ok : R.color.text_secondary));
        hilightOpen.setVisibility(use && !running && ShizukuSupport.installed(this) ? View.VISIBLE : View.GONE);
    }

    /** Krátce přehraje efekt oznámení se zvoleným jasem (o kolo déle, ať je čas otočit telefon). */
    private void testHiLight() {
        boolean use = sp.getBoolean(Prefs.USE_SHIZUKU, false);
        if (!use || !HiLight.usable()) {
            Toast.makeText(this, ShizukuSupport.running() || !use ? R.string.hilight_need_shizuku : R.string.hilight_not_running,
                    Toast.LENGTH_LONG).show();
            return;
        }
        HiLight.setLevel(sp.getInt(Prefs.HILIGHT_LEVEL, 1));
        int color = HiLight.vivid(getColor(android.R.color.system_accent1_300));
        HiLight.play(this, HiLight.notification(sp.getInt(Prefs.HILIGHT_FX, HiLight.FX_PULSE), color, true),
                HiLight.LEVEL_TEST, 8000);
        hilightState.postDelayed(() -> {
            if (!isDestroyed() && HiLight.error() != null) {
                Toast.makeText(this, R.string.hilight_failed, Toast.LENGTH_LONG).show();
            }
        }, 900);
    }

    /** Pod volbou Ověřovací kódy jedna věta: odemčené, odemykám, nebo co je potřeba. */
    private void refreshOtpState(boolean ready) {
        if (shizukuOtpState == null) return;
        boolean want = sp.getBoolean(Prefs.SHIZUKU_OTP, true);
        boolean allowed = ShizukuSupport.otpAllowed(this);
        if (ready && want && !allowed && ShizukuSupport.permitted() && !ShizukuSupport.otpFailed()
                && !ShizukuSupport.otpWorking()) {
            ShizukuSupport.syncOtpAsync(this, this::refreshShizuku);
        }
        int text, color = R.color.text_secondary;
        if (!ready || !want) {
            shizukuOtpState.setVisibility(View.GONE);
            return;
        } else if (allowed) {
            text = R.string.shizuku_otp_ok;
            color = R.color.ok;
        } else if (ShizukuSupport.otpWorking()) {
            text = R.string.shizuku_otp_working;
        } else if (ShizukuSupport.otpFailed()) {
            text = R.string.shizuku_otp_failed;
            color = R.color.error;
        } else {
            text = R.string.shizuku_otp_wait;
        }
        shizukuOtpState.setVisibility(View.VISIBLE);
        shizukuOtpState.setText(text);
        shizukuOtpState.setTextColor(getColor(color));
    }

    private void onShizukuAction() {
        switch (shizukuState) {
            case ShizukuSupport.NOT_INSTALLED:
                new AlertDialog.Builder(this)
                        .setTitle(R.string.shizuku_get_title)
                        .setMessage(R.string.shizuku_get_text)
                        .setPositiveButton(R.string.shizuku_store, (d, w) -> ShizukuSupport.openStore(this))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                break;
            case ShizukuSupport.NO_PERMISSION:
                if (!ShizukuSupport.deniedForever()) {
                    ShizukuSupport.requestPermission();
                    break;
                }
                ShizukuSupport.open(this);
                break;
            case ShizukuSupport.GRANT_FAILED:
                startShizukuGrant();
                refreshShizuku();
                break;
            default:
                ShizukuSupport.open(this);
        }
    }

    private void refreshIconsSummary() {
        java.util.Set<String> keys = Prefs.load(this).hiddenIcons;
        iconsSummary.setText(keys.isEmpty() ? getString(R.string.shizuku_icons_none)
                : getString(R.string.shizuku_icons_sub, ShizukuSupport.iconNames(this, keys)));
    }

    /**
     * Výběr ikon ke schování. Každá změna se hned projeví ve stavovém řádku (to je náhled);
     * kdo něco vybere a přepínač ještě nemá zapnutý, tomu ho Hotovo zapne.
     */
    private void pickHiddenIcons() {
        java.util.Set<String> chosen = new java.util.HashSet<>(Prefs.load(this).hiddenIcons);
        String[] keys = ShizukuSupport.ICON_KEYS;
        CharSequence[] names = new CharSequence[keys.length];
        boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            names[i] = getString(ShizukuSupport.ICON_NAMES[i]);
            checked[i] = chosen.contains(keys[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.shizuku_icons_pick)
                .setMultiChoiceItems(names, checked, (d, which, on) -> {
                    if (on) chosen.add(keys[which]);
                    else chosen.remove(keys[which]);
                    sp.edit().putStringSet(Prefs.HIDDEN_ICONS, new java.util.HashSet<>(chosen)).apply();
                })
                .setPositiveButton(R.string.app_done, (d, w) -> {
                    if (!chosen.isEmpty() && ShizukuSupport.canWriteSettings(this)
                            && !sp.getBoolean(Prefs.SHIZUKU_HIDE_ICONS, false)) {
                        sp.edit().putBoolean(Prefs.SHIZUKU_HIDE_ICONS, true).apply();
                        for (Runnable r : switchRefreshers) r.run();
                    }
                })
                .show();
    }

    /** Jednou přes Shizuku povolit změnu systémových nastavení; potom už Shizuku není potřeba. */
    private void startShizukuGrant() {
        ShizukuSupport.grantAsync(this, () -> {
            if (isDestroyed()) return;
            for (Runnable r : switchRefreshers) r.run();
            refreshShizuku();
        });
    }

    private void refreshCalendarLead() {
        calendarLead.setVisibility(sp.getBoolean(Prefs.CALENDAR, false) ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        if (whatsNew != null) {
            // Obrazovka zaniká (otočení, obnovení…): okno zavřít, ale novinky nechat nepřečtené.
            whatsNew.setOnDismissListener(null);
            whatsNew.dismiss();
            whatsNew = null;
        }
        sp.unregisterOnSharedPreferenceChangeListener(prefListener);
        Pin.sp(this).unregisterOnSharedPreferenceChangeListener(prefListener);
        try {
            rikka.shizuku.Shizuku.removeBinderReceivedListener(shizukuReceived);
            rikka.shizuku.Shizuku.removeBinderDeadListener(shizukuDead);
            rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuPermission);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, tab);
        out.putStringArrayList(STATE_RESTORE, restore);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        refreshTips();
        // Povolení Bluetooth šlo mezitím odebrat v nastavení systému – pak funkci vypneme.
        if (sp.getBoolean(Prefs.BLUETOOTH, false) && !Permissions.bluetooth(this)) {
            sp.edit().putBoolean(Prefs.BLUETOOTH, false).apply();
        }
        if (sp.getBoolean(Prefs.CALENDAR, false) && !Permissions.calendar(this)) {
            sp.edit().putBoolean(Prefs.CALENDAR, false).apply();
        }
        if (sp.getBoolean(Prefs.PLAYER_VIZ_REAL, false) && !Permissions.mic(this)) {
            sp.edit().putBoolean(Prefs.PLAYER_VIZ_REAL, false).apply();
        }
        for (Runnable r : switchRefreshers) r.run();   // mohlo se přepnout dlaždicí
        refreshDream();                                   // spořič obrazovky šel vybrat v nastavení systému
        refreshShizuku();
        eventsSummary.setText(getString(R.string.opt_system_summary, Prefs.enabledEvents(this), Prefs.EVENT_KEYS.length));
        int customApps = Prefs.customizedApps(sp).size();
        appsSummary.setText(customApps == 0 ? getString(R.string.opt_apps_all)
                : getString(R.string.opt_apps_all) + "\n" + getResources().getQuantityString(R.plurals.opt_apps_custom, customApps, customApps));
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
        selectTab(state != null ? state.getInt(STATE_TAB, TAB_HOME) : getIntent().getIntExtra(EXTRA_TAB, TAB_HOME));
        if (state == null) {
            showDreamSettings(getIntent());
            askMissing(getIntent());
        } else if (state.getStringArrayList(STATE_RESTORE) != null) {
            restore = state.getStringArrayList(STATE_RESTORE);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showDreamSettings(intent);
        askMissing(intent);
    }

    /** Tlačítko Nastavení u spořiče obrazovky v systému: rovnou karta Spořič při nabíjení. */
    private void showDreamSettings(Intent intent) {
        if (intent == null || intent.getComponent() == null
                || !intent.getComponent().getClassName().endsWith(".DreamSettings") || dreamNote == null) return;
        selectTab(TAB_FEATURES);
        dreamNote.post(() -> {
            Groups.Group g = Groups.of(dreamNote, groups);
            if (g != null) Groups.open(g);
            SettingsSearch.reveal((ScrollView) pages[TAB_FEATURES], findViewById(R.id.card_standby), false);
        });
    }

    private void selectTab(int index) {
        if (index < 0 || index >= pages.length) index = TAB_HOME;
        if (index == tab) {
            ((ScrollView) pages[index]).smoothScrollTo(0, 0);   // druhé klepnutí na záložku = nahoru
            return;
        }
        boolean animate = tab >= 0;
        tab = index;
        Set<String> newTabs = sp.getStringSet(Prefs.NEW_TABS, Collections.emptySet());
        if (newTabs.contains(String.valueOf(index))) {
            Set<String> rest = new HashSet<>(newTabs);
            rest.remove(String.valueOf(index));
            sp.edit().putStringSet(Prefs.NEW_TABS, rest).apply();
        }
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
        updateNavDots();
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
        boolean acc = Permissions.accessibility(this);
        statusAccessibility.setText(acc ? R.string.status_accessibility_on : R.string.status_accessibility_off);
        statusAccessibility.setTextColor(getColor(acc ? R.color.ok : R.color.error));
        btnAccessibility.setText(acc ? R.string.open : R.string.enable);

        boolean notif = Permissions.notifications(this);
        statusNotifications.setText(notif ? R.string.status_notifications_on : R.string.status_notifications_off);
        statusNotifications.setTextColor(getColor(notif ? R.color.ok : R.color.error));
        btnNotifications.setText(notif ? R.string.open : R.string.enable);
        // Rada „systém povolení blokuje“ je potřeba jen do chvíle, než je vše povolené.
        findViewById(R.id.setup_help).setVisibility(acc && notif ? View.GONE : View.VISIBLE);

        boolean bg = Permissions.background(this);
        statusBattery.setText(bg ? R.string.status_battery_on : R.string.status_battery_off);
        statusBattery.setTextColor(getColor(bg ? R.color.ok : R.color.error));
        btnBattery.setText(bg ? R.string.open : R.string.allow);
        refreshService(acc, bg);

        Cutout c = Cutout.detect(this);
        deviceInfo.setText(getString(R.string.two_lines, device.summary(this), getString(R.string.device_info,
                Build.VERSION.RELEASE, Math.round(c.cx), Math.round(c.cy), Math.round(c.radius * 2), c.source)));
    }

    /**
     * Stav ostrůvku na Přehledu: od kdy běží a kdy ho systém naposledy ukončil. Běh na pozadí se ukáže
     * na telefonech, které aplikace uspávají, a na ostatních, jakmile systém ostrůvek ukončil.
     */
    private void refreshService(boolean acc, boolean bg) {
        List<ServiceLog.Event> h = ServiceLog.history(this);
        ServiceLog.Event stop = ServiceLog.lastUnwanted(h);
        findViewById(R.id.row_battery).setVisibility(Device.strictBattery() || stop != null ? View.VISIBLE : View.GONE);
        boolean running = acc && IslandService.get() != null;
        findViewById(R.id.row_service).setVisibility(running ? View.VISIBLE : View.GONE);
        if (!running) return;
        String since = ServiceLog.since(this, ServiceLog.runningSince(h));
        if (stop == null) {
            statusService.setText(getString(R.string.svc_ok, since));
            statusService.setTextColor(getColor(R.color.ok));
            return;
        }
        ServiceLog.Event back = ServiceLog.startAfter(h, stop);
        String at = ServiceLog.when(this, stop.time);
        String after = back != null ? ServiceLog.after(this, back.time - stop.time) : null;
        StringBuilder t = new StringBuilder(getString(R.string.svc_running, since)).append(' ');
        if (stop.kind == ServiceLog.CRASH) {
            t.append(back != null ? getString(R.string.svc_crash_back, at, after) : getString(R.string.svc_crash, at));
        } else {
            String why = ServiceLog.reason(this, stop);
            why = why.isEmpty() ? "" : getString(R.string.svc_why, why);
            t.append(back != null ? getString(R.string.svc_system_back, at, why, after)
                    : getString(R.string.svc_system, at, why));
        }
        int count = 0;
        for (ServiceLog.Event e : h) if (e.isUnwanted()) count++;
        if (count > 1) t.append(' ').append(getString(R.string.svc_times, count));
        if (!bg && stop.kind == ServiceLog.SYSTEM) t.append(' ').append(getString(R.string.svc_battery_hint));
        statusService.setText(t);
        statusService.setTextColor(getColor(R.color.text_secondary));
    }

    /** Okno Historie: spuštění, ukončení a návraty ostrůvku za 7 dní, případně tlačítko pro běh na pozadí. */
    private void showServiceHistory() {
        List<String> lines = ServiceLog.lines(this, ServiceLog.history(this));
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.svc_history_title)
                .setMessage(lines.isEmpty() ? getString(R.string.svc_history_empty) : String.join("\n", lines))
                .setPositiveButton(R.string.pin_close, null);
        if (!Permissions.background(this)) {
            b.setNeutralButton(R.string.svc_history_allow, (d, w) -> Permissions.requestBackground(this));
        }
        b.show();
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
            Permissions.explainAccessibility(this);
            return;
        }
        action.accept(s);
    }

    // ------------------------------------------------------------------ O aplikaci

    private void setupAbout() {
        String version = versionName();
        ((TextView) findViewById(R.id.about_version)).setText(getString(R.string.about_version, version));
        String repo = getString(R.string.repo_url);
        findViewById(R.id.btn_github).setOnClickListener(v -> openUrl(repo));
        findViewById(R.id.btn_issue).setOnClickListener(v -> openUrl(repo + "/issues/new"));
        findViewById(R.id.btn_wizard).setOnClickListener(v -> startActivity(new Intent(this, WizardActivity.class)));
        setupBackup();
        setupLicenses();
        setupChangelog(version);
    }

    // ------------------------------------------------------------------ záloha nastavení

    /** Kolik posledních verzí se v O aplikaci ukáže hned; ostatní až na klepnutí, ať pod nimi nezapadne zbytek stránky. */
    private static final int CHANGELOG_SHOWN = 3;

    private void setupChangelog(String version) {
        ViewGroup list = findViewById(R.id.changelog);
        java.util.List<Changelog.Section> all = Changelog.load(this, tabNames);
        int shown = Math.min(CHANGELOG_SHOWN, all.size());
        Changelog.render(this, list, all.subList(0, shown), version, tabNames, TAB_ABOUT, this::selectTab);
        if (shown == all.size()) return;
        TextView more = new TextView(this, null, 0, R.style.LinkButton);
        more.setText(getString(R.string.changelog_older, all.size() - shown));
        more.setPaddingRelative(0, 0, more.getPaddingEnd(), 0);   // text na stejném okraji jako čísla verzí
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
        more.setOnClickListener(v -> {
            list.removeView(more);
            Changelog.render(this, list, all.subList(shown, all.size()), version, tabNames, TAB_ABOUT, this::selectTab);
        });
        list.addView(more, lp);
    }

    /** Licence cizího kódu a ikon: jejich text musí být podle podmínek u aplikace. */
    private void setupLicenses() {
        ViewGroup card = findViewById(R.id.card_licenses);
        Rows.addNav(this, card, R.string.license_shizuku,
                v -> showLicense(R.string.license_shizuku, R.raw.license_shizuku)).setText(R.string.license_shizuku_sub);
        Rows.addNav(this, card, R.string.license_icons,
                v -> showLicense(R.string.license_icons, R.raw.license_material_icons)).setText(R.string.license_icons_sub);
    }

    private void showLicense(int title, int file) {
        String text;
        try (java.io.InputStream in = getResources().openRawResource(file)) {
            text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return;
        }
        // Soubory jsou zalomené na 80 znaků: na úzkém displeji by se každý řádek lámal dvakrát.
        text = text.replaceAll("[ \\t]*\\n[ \\t]*", "\n").replaceAll("(?<!\n)\n(?!\n)", " ").trim();
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(R.string.pin_close, null)
                .show();
    }

    private static final int REQ_BACKUP_SAVE = 41, REQ_BACKUP_LOAD = 42;

    private void setupBackup() {
        findViewById(R.id.btn_backup_save).setOnClickListener(v -> {
            String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date());
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, getString(R.string.backup_file_name, day));
            startPicker(i, REQ_BACKUP_SAVE);
        });
        findViewById(R.id.btn_backup_load).setOnClickListener(v -> {
            // Disk Google a jiná úložiště JSON někdy hlásí jako obecný soubor – proto širší výběr.
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES,
                            new String[]{"application/json", "application/octet-stream", "text/plain"});
            startPicker(i, REQ_BACKUP_LOAD);
        });
        refreshBackup();
    }

    private void startPicker(Intent i, int request) {
        try {
            startActivityForResult(i, request);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.backup_read_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshBackup() {
        long last = sp.getLong(Prefs.LAST_BACKUP, 0);
        ((TextView) findViewById(R.id.backup_status)).setText(last == 0 ? getString(R.string.backup_never)
                : getString(R.string.backup_last, android.text.format.DateUtils.formatDateTime(this, last,
                        android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_SHOW_TIME)));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri uri = data != null ? data.getData() : null;
        if (resultCode != RESULT_OK || uri == null) return;
        if (requestCode == REQ_BACKUP_SAVE) saveBackup(uri);
        else if (requestCode == REQ_BACKUP_LOAD) loadBackup(uri);
    }

    private void saveBackup(Uri uri) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new java.io.IOException("no stream");
            out.write(Backup.toJson(this).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | org.json.JSONException | RuntimeException e) {
            Toast.makeText(this, R.string.backup_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        sp.edit().putLong(Prefs.LAST_BACKUP, System.currentTimeMillis()).apply();
        refreshBackup();
        Toast.makeText(this, R.string.backup_saved, Toast.LENGTH_SHORT).show();
    }

    private void loadBackup(Uri uri) {
        String json;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("no stream");
            byte[] bytes = in.readNBytes(Backup.MAX_BYTES + 1);
            if (bytes.length > Backup.MAX_BYTES) throw new java.io.IOException("too big");
            json = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException e) {
            Toast.makeText(this, R.string.backup_read_failed, Toast.LENGTH_LONG).show();
            return;
        }
        Backup.Parsed p;
        try {
            p = Backup.parse(this, json);
        } catch (org.json.JSONException e) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.backup_confirm_title)
                    .setMessage(R.string.backup_invalid)
                    .setPositiveButton(R.string.backup_ok, null)
                    .show();
            return;
        }
        String when = p.created > 0 ? android.text.format.DateUtils.formatDateTime(this, p.created,
                android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_SHOW_TIME) : "?";
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_confirm_title)
                .setMessage(getString(R.string.backup_confirm_text, when, p.device, p.version))
                .setPositiveButton(R.string.backup_confirm_ok, (d, w) -> restoreBackup(p))
                .setNegativeButton(R.string.backup_cancel, null)
                .show();
    }

    private void restoreBackup(Backup.Parsed p) {
        Backup.Result r;
        try {
            r = Backup.apply(this, p);
        } catch (org.json.JSONException e) {
            Toast.makeText(this, R.string.backup_invalid, Toast.LENGTH_LONG).show();
            return;
        }
        StringBuilder msg = new StringBuilder(getString(R.string.backup_done_text));
        if (r.calibrationKept) msg.append("\n\n").append(getString(R.string.backup_note_calibration));
        if (!r.needPermission.isEmpty()) {
            msg.append("\n\n").append(getString(R.string.backup_note_permission, String.join(", ", r.needPermission)));
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_done_title)
                .setMessage(msg)
                .setPositiveButton(R.string.backup_ok, null)
                .setOnDismissListener(d -> recreate())   // celé nastavení znovu načíst do obrazovek
                .show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ignored) {
        }
    }

    private void addSwitch(ViewGroup parent, String key, int title, int subtitle) {
        switchRefreshers.add(Rows.addSwitch(this, sp, parent, key, title, subtitle));
    }
}
