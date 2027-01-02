package cz.dynamicisland;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.service.quicksettings.TileService;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.dynamicisland.IslandView.Mode;

/**
 * Srdce aplikace. Služba přístupnosti smí přidat okno typu TYPE_ACCESSIBILITY_OVERLAY,
 * které jako jediné běžné aplikaci dovolí kreslit přes stavový řádek a výřez kamery.
 * Služba skládá stav z hudby, oznámení, hovorů a nabíjení a říká IslandView, co ukázat.
 */
public class IslandService extends AccessibilityService implements IslandView.Host,
        MediaTracker.Listener, SharedPreferences.OnSharedPreferenceChangeListener, BubbleView.Listener {

    private static final String TAG = "DynamicIsland";
    private static volatile IslandService instance;

    static IslandService get() {
        return instance;
    }

    /** Vykreslovací okno: přes celou šířku displeje, nikdy nepřijímá dotyky. */
    private static final int RENDER_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;

    /** Okno bubliny s druhou aktivitou: malé, dotyky bere samo. */
    private static final int BUBBLE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;

    /** Neviditelné dotykové okno přesně přes ostrůvek. */
    private static final int TOUCH_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;

    /** Náhled při posouvání jezdců kalibrace. */
    static final int PREVIEW_NONE = 0, PREVIEW_CIRCLE = 1, PREVIEW_COMPACT = 2;
    private static final String TORCH_KEY = "system-torch";
    private static final String AWAKE_KEY = "system-awake";
    /** Kamera nebo mikrofon v použití. */
    private static final String PRIVACY_KEY = "system-privacy";
    /** Špendlík přes Sdílet (viz {@link Pin}). */
    private static final String PIN_KEY = "system-pin";
    /** Skrytá systémová zpráva o hotspotu (stav 13 = zapnut, 11 = vypnut). */
    private static final String ACTION_HOTSPOT = "android.net.wifi.WIFI_AP_STATE_CHANGED";
    private static final int HOTSPOT_ON = 13, HOTSPOT_OFF = 11;
    /** Zdroj zvuku „klíčové slovo“ (Hej Google) – systémová tečka ho taky neukazuje. */
    private static final int SOURCE_HOTWORD = 1999;
    private static final long PAUSE_GRACE = 1800;
    /** Délky pro Nezhasínat displej; dlaždice je prochází postupně, poslední je bez omezení. */
    static final long[] AWAKE_STEPS = {5 * 60_000L, 15 * 60_000L, 30 * 60_000L, 60 * 60_000L, Long.MAX_VALUE};
    /** Krátké výpadky Wi-Fi a VPN (přepnutí sítě) se neohlašují. */
    private static final long NETWORK_SETTLE = 4000;
    private static final long STATUS_MS = 2200;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lp, touchLp, bubbleLp;
    private IslandView island;
    private View touchView;
    private boolean attached, touchAttached, receiverRegistered, displayListenerRegistered;
    /** Druhá aktivita vedle ostrůvku (Dvě aktivity naráz): co ukazuje – MediaInfo, nebo NotifInfo. */
    private BubbleView bubble;
    private boolean bubbleAttached;
    private Object bubbleFor;
    private Drawable bubbleIconSource;
    private int bubbleIconTint;
    private android.animation.ValueAnimator bubbleMove;
    private Prefs prefs;
    private Cutout cutout;
    private String geometryKey;
    private MediaTracker mediaTracker;

    private MediaInfo media, testMedia;
    private long lastPlayingAt;
    private NotifInfo popup, incomingCall, ongoingCall;
    private static final String SUMMARY_KEY = "system-summary";
    /** Oznámení, která přišla při zamčeném nebo zhasnutém telefonu (pro přehled po odemknutí). */
    private final LinkedHashMap<String, NotifInfo> missed = new LinkedHashMap<>();
    /** Kdy telefon zhasl (elapsedRealtime), 0 = svítí. */
    private long lockedAt;
    private final Runnable unlockSummary = () -> showUnlockSummary(false);
    /**
     * Oznámení, která přišla za sebou, dokud ostrůvek nějaké ukazuje (od nejstaršího po nejnovější).
     * {@link #popup} je to, které je právě vidět. Přejetím do strany ho uživatel odhodí a ukáže se další.
     */
    private final java.util.ArrayList<NotifInfo> popups = new java.util.ArrayList<>();
    private static final int MAX_POPUPS = 6;
    /** Podržením připnuté oznámení – nezavře se samo, ani když přijde další. */
    private boolean popupPinned;
    /**
     * Oznámení odhozená do strany, která se za chvíli smažou i z lišty. Vrátit cizí oznámení Android neumí,
     * proto se maže až po zmizení nabídky Vrátit zpět.
     */
    private final java.util.ArrayList<NotifInfo> tossed = new java.util.ArrayList<>();
    /** Ostrůvek právě ukazuje „Smazáno – Vrátit zpět“. */
    private boolean undoShowing;
    private static final long UNDO_MS = 4000;
    private boolean charging, mediaExpanded, liveExpanded, statusShowing, fullscreen, calibrating;
    private int calibrationPreview = PREVIEW_NONE;
    /** Živé aktivity podle klíče oznámení, v pořadí, v jakém začaly. */
    private final Map<String, NotifInfo> live = new LinkedHashMap<>();
    private NotifInfo boundLive;
    private boolean boundLiveBrief;
    private int boundLiveColor;
    private CameraManager cameraManager;
    private final Set<String> torchesOn = new HashSet<>();
    private int lastBatteryLevel = -1;
    private boolean batteryFull, batteryPlugged, batteryKnown;
    private int lastDnd = -1;
    private long lastDndAt, lastAirplaneAt;
    private int awakeStep = -1;
    private long awakeUntil;
    private int chargeEstimateTries;
    private ConnectivityManager connectivity;
    private boolean networkCallbacksRegistered;
    private long networkSince;
    private final Set<Network> wifiNets = new HashSet<>(), vpnNets = new HashSet<>();
    private boolean wifiShown, vpnShown;
    private final List<Runnable> demoSteps = new ArrayList<>();
    private BluetoothWatcher bluetooth;
    private CalendarWatcher calendarWatcher;
    /** Hláška, že Shizuku neběží a něco kvůli tomu nefunguje. */
    private ShizukuReminder shizukuReminder;
    /** Hláška, že ostrůvku zmizelo povolení. */
    private PermissionReminder permissionReminder;
    /** Stažená lišta oznámení (Pokročilé, přes Shizuku). */
    private ShadeWatcher shade;
    /** Zvonící budík je rozbalený, dokud ho uživatel nezavře nebo nepřestane zvonit. */
    private boolean alarmOpen;
    /** Adresa zařízení, jehož připojení právě ukazuje pilulka (aby se do ní doplnila baterie). */
    private String btShowing;
    private boolean screenOn = true;
    /** Běží systémový spořič obrazovky (displej při nabíjení zhasl sám, místo zhasnutí spořič). */
    private boolean dreaming;
    /** Běží náš spořič obrazovky {@link StandbyDream} (i jako náhled z nastavení). */
    private boolean ourDream;
    private String foregroundPkg, homePkg;
    private final Map<String, Boolean> activityCache = new HashMap<>();

    // ------------------------------------------------------------------ časovače

    private final Runnable popupTimeout = this::dismissPopup;
    private final Runnable chargingTimeout = () -> {
        charging = false;
        updateState();
    };
    private final Runnable collapseTimeout = () -> {
        mediaExpanded = false;
        liveExpanded = false;
        dayShown = false;
        updateState();
    };
    /** Přehled dne je otevřený. */
    private boolean dayShown;
    private boolean daySample;
    private static final long DAY_MIN_MS = 10_000;
    private final Runnable dayTick = this::refreshDay;
    private final Runnable statusTimeout = this::dismissStatus;
    private boolean volumeShowing;
    private final Runnable volumeTimeout = () -> {
        volumeShowing = false;
        updateState();
    };
    private final Runnable clearPreview = () -> {
        calibrationPreview = PREVIEW_NONE;
        updateState();
    };
    private final Runnable recheck = this::updateState;
    private final Runnable showChargingRunnable = () -> showCharging(false);
    private final Runnable clearTestMedia = () -> {
        testMedia = null;
        mediaExpanded = false;
        if (media != null && island != null) island.bindMedia(media);
        StandbyActivity.refresh();
        updateState();
    };
    private final Runnable clearTestCall = () -> {
        if (incomingCall != null && incomingCall.test) incomingCall = null;
        if (ongoingCall != null && ongoingCall.test) ongoingCall = null;
        updateState();
    };
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            MediaInfo mi = currentMedia();
            if (island != null && mi != null) island.updateMediaProgress(mi);
            updateLyrics();
            handler.postDelayed(this, 500);
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_OFF:
                    screenOn = false;
                    if (lockedAt == 0) lockedAt = SystemClock.elapsedRealtime();
                    clearPopups();
                    commitTossed();
                    charging = false;
                    mediaExpanded = false;
                    liveExpanded = false;
                    dayShown = false;
                    stopDemo();
                    // Zhasnutí tlačítkem je jasný povel „už nepotřebuju svítit“.
                    stopKeepAwake();
                    updateShadeWatch();
                    updateState();
                    handler.removeCallbacks(standbyCheck);
                    handler.postDelayed(standbyCheck, 500);
                    break;
                case Intent.ACTION_DREAMING_STARTED:
                    // Displej na nabíječce zhasl sám a Android pustil systémový spořič: náš má přednost.
                    dreaming = true;
                    handler.removeCallbacks(standbyCheck);
                    handler.postDelayed(standbyCheck, 800);
                    break;
                case Intent.ACTION_DREAMING_STOPPED:
                    dreaming = false;
                    break;
                case Intent.ACTION_SCREEN_ON:
                case Intent.ACTION_USER_PRESENT:
                    screenOn = true;
                    if (calendarWatcher != null) calendarWatcher.refresh();   // při zhasnutém displeji mohl spát
                    if (Intent.ACTION_USER_PRESENT.equals(a) || !isKeyguardLocked()) onUnlocked();
                    updateShadeWatch();
                    updateState();
                    break;
                case Intent.ACTION_POWER_CONNECTED:
                    handler.removeCallbacks(showChargingRunnable);
                    handler.postDelayed(showChargingRunnable, 600);
                    handler.removeCallbacks(hlCharging);
                    handler.postDelayed(hlCharging, 700);
                    handler.removeCallbacks(standbyCheck);
                    handler.postDelayed(standbyCheck, 1500);
                    break;
                case Intent.ACTION_POWER_DISCONNECTED:
                    handler.removeCallbacks(showChargingRunnable);
                    handler.removeCallbacks(hlCharging);
                    HiLight.stop(HiLight.LEVEL_CHARGING);
                    handler.removeCallbacks(chargingTimeout);
                    handler.removeCallbacks(chargeEstimate);
                    charging = false;
                    updateState();
                    if (prefs.evUnplugged) presentUnplugged(batteryLevel());
                    break;
                case AudioManager.RINGER_MODE_CHANGED_ACTION:
                    // Při registraci přijde „lepkavý“ aktuální stav – ten není změna.
                    if (!isInitialStickyBroadcast()) {
                        onRingerMode(intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL));
                    }
                    break;
                case Intent.ACTION_BATTERY_CHANGED:
                    onBattery(intent, isInitialStickyBroadcast());
                    break;
                case ACTION_HOTSPOT:
                    if (!isInitialStickyBroadcast()) onHotspot(intent.getIntExtra("wifi_state", 0));
                    break;
                case Intent.ACTION_AIRPLANE_MODE_CHANGED:
                    lastAirplaneAt = SystemClock.elapsedRealtime();
                    if (prefs.evAirplane) presentAirplane(intent.getBooleanExtra("state", false));
                    break;
                case NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED:
                    onDndChanged();
                    break;
                case Intent.ACTION_PACKAGE_ADDED:
                    onPackageAdded(intent);
                    break;
                case Intent.ACTION_PACKAGE_REMOVED:
                    if (!intent.getBooleanExtra(Intent.EXTRA_REPLACING, false) && intent.getData() != null) {
                        NotifKinds.forget(IslandService.this, intent.getData().getSchemeSpecificPart());
                    }
                    break;
                default:
                    break;
            }
        }
    };

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
        }

        @Override
        public void onDisplayRemoved(int displayId) {
        }

        @Override
        public void onDisplayChanged(int displayId) {
            if (displayId == Display.DEFAULT_DISPLAY) relayout(false);
        }
    };

    // ------------------------------------------------------------------ životní cyklus

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        ServiceLog.started(this);
        // Pojistka k accessibility_config.xml: bez zpoždění, ať se neztrácí, která aplikace je otevřená.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null && info.notificationTimeout != 0) {
            info.notificationTimeout = 0;
            setServiceInfo(info);
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = Prefs.load(this);
        HiLight.setLevel(prefs.hlLevel);
        updateKeyFilter();
        handler.post(() -> refreshPin(false));
        handler.post(this::restoreKeepAwake);
        PowerManager pm = getSystemService(PowerManager.class);
        screenOn = pm == null || pm.isInteractive();

        createOverlay();
        relayout(true);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_DREAMING_STARTED);
        f.addAction(Intent.ACTION_DREAMING_STOPPED);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(ACTION_HOTSPOT);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        IntentFilter packages = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packages.addDataScheme("package");
        registerReceiver(receiver, packages, Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        lastDnd = dndState();
        registerNetworkCallbacks();
        bluetooth = new BluetoothWatcher(this, handler, btListener);
        try {
            bluetooth.start();
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze sledovat Bluetooth", e);
            bluetooth = null;
        }
        calendarWatcher = new CalendarWatcher(this, handler, calendarListener);
        calendarWatcher.update(prefs.calendar, prefs.calendarLead);
        ShizukuSupport.apply(this, prefs, true);
        try {
            Lyrics.setVersion(getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
        }
        shade = new ShadeWatcher(handler, open -> {
            // Kdo stáhne lištu, odešel jinam: rozbalený ostrůvek se po návratu ukáže zase malý.
            if (open && shadeHides()) {
                mediaExpanded = false;
                liveExpanded = false;
            }
            updateState();
        });
        updateShadeWatch();
        try {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(shizukuReady);
        } catch (Throwable ignored) {
        }
        shizukuReminder = new ShizukuReminder(this, handler, reminderHost, this::showShizukuReminder);
        shizukuReminder.start();
        permissionReminder = new PermissionReminder(this, handler, reminderHost, this::showPermissionReminder);
        permissionReminder.start();
        cameraManager = getSystemService(CameraManager.class);
        if (cameraManager != null) {
            try {
                cameraManager.registerTorchCallback(torchCallback, handler);
                cameraManager.registerAvailabilityCallback(cameraUse, handler);
            } catch (RuntimeException e) {
                cameraManager = null;
            }
        }
        AudioManager audio = getSystemService(AudioManager.class);
        if (audio != null) {
            audio.registerAudioRecordingCallback(micUse, handler);
            micUse.onRecordingConfigChanged(audio.getActiveRecordingConfigurations());
        }
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, handler);
        displayListenerRegistered = true;
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(this);
        Pin.sp(this).registerOnSharedPreferenceChangeListener(this);

        mediaTracker = new MediaTracker(this, this);
        mediaTracker.start();
        NotificationListener l = NotificationListener.get();
        if (l != null) l.rescanOngoing();
        updateState();
    }

    @android.annotation.SuppressLint("RtlHardcoded")
    private static WindowManager.LayoutParams overlayParams(int width, int flags, String title) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        // LEFT záměrně: x je absolutní pozice od levého okraje displeje (kamera se v RTL nepřesouvá).
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = 0;
        p.y = 0;
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setFitInsetsTypes(0);
        p.setFitInsetsSides(0);
        p.setTitle(title);
        return p;
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void createOverlay() {
        island = new IslandView(new android.view.ContextThemeWrapper(this, R.style.IslandLighting), this);
        lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, RENDER_FLAGS, "DynamicIsland");

        // Dotyky z neviditelného okna se přepočtou do souřadnic displeje (= vykreslovacího okna,
        // které začíná v 0,0) a předají ostrůvku – tlačítka, gesta i „dotyk mimo“.
        touchView = new View(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (island == null) return false;
                MotionEvent e = MotionEvent.obtain(ev);
                if (ev.getActionMasked() != MotionEvent.ACTION_OUTSIDE) {
                    e.offsetLocation(ev.getRawX() - ev.getX(), ev.getRawY() - ev.getY());
                }
                boolean handled = island.dispatchTouchEvent(e);
                e.recycle();
                return handled || ev.getActionMasked() == MotionEvent.ACTION_DOWN;
            }
        };
        touchLp = overlayParams(1, TOUCH_FLAGS | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, "DynamicIslandTouch");

        try {
            wm.addView(island, lp);
            attached = true;
            wm.addView(touchView, touchLp);
            touchAttached = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Overlay se nepodařilo přidat", e);
        }
        bubble = new BubbleView(this, this);
        bubbleLp = overlayParams(1, BUBBLE_FLAGS | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, "DynamicIslandBubble");
        try {
            wm.addView(bubble, bubbleLp);
            bubbleAttached = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Bublinu se nepodařilo přidat", e);
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
        // Při aktualizaci aplikace systém službu jen odpojí a znovu připojí – to není vypnutí.
        if (!Permissions.accessibility(this)) ServiceLog.turnedOff(this);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private void cleanup() {
        if (instance == this) instance = null;
        handler.removeCallbacksAndMessages(null);
        if (awakeStep >= 0) {
            awakeStep = -1;
            // Android službu při aktualizaci aplikace odpojí a hned zase připojí: stav nemazat,
            // jen poznamenat kdy, ať se Nezhasínat obnoví (ale ne po hodinách vypnuté služby).
            awakeStore().edit().putLong("paused", System.currentTimeMillis()).apply();
            holdScreen(false);
            refreshAwakeTile();
        }
        if (bluetooth != null) {
            bluetooth.stop();
            bluetooth = null;
        }
        systemPopups = false;
        // Bez běžícího ostrůvku musí vyskakovací oznámení zase ukazovat systém.
        if (prefs != null) ShizukuSupport.apply(this, prefs, false);
        HiLight.stopAll();   // bez služby by nikdo nezhasl světlo po přijatém hovoru
        try {
            rikka.shizuku.Shizuku.removeBinderReceivedListener(shizukuReady);
        } catch (Throwable ignored) {
        }
        if (shizukuReminder != null) {
            shizukuReminder.stop();
            shizukuReminder = null;
        }
        if (permissionReminder != null) {
            permissionReminder.stop();
            permissionReminder = null;
        }
        if (shade != null) {
            shade.setWanted(false);
            shade = null;
        }
        AudioViz.stop();
        if (calendarWatcher != null) {
            CalendarWatcher w = calendarWatcher;
            calendarWatcher = null;
            w.stop();
        }
        if (networkCallbacksRegistered) {
            try {
                connectivity.unregisterNetworkCallback(wifiCallback);
                connectivity.unregisterNetworkCallback(vpnCallback);
            } catch (RuntimeException ignored) {
            }
            networkCallbacksRegistered = false;
        }
        if (mediaTracker != null) {
            mediaTracker.stop();
            mediaTracker = null;
        }
        if (receiverRegistered) {
            try {
                unregisterReceiver(receiver);
            } catch (RuntimeException ignored) {
            }
            receiverRegistered = false;
        }
        AudioManager audioOff = getSystemService(AudioManager.class);
        if (audioOff != null) audioOff.unregisterAudioRecordingCallback(micUse);
        if (displayListenerRegistered) {
            getSystemService(DisplayManager.class).unregisterDisplayListener(displayListener);
            displayListenerRegistered = false;
        }
        if (cameraManager != null) {
            try {
                cameraManager.unregisterTorchCallback(torchCallback);
                cameraManager.unregisterAvailabilityCallback(cameraUse);
            } catch (RuntimeException ignored) {
            }
            cameraManager = null;
        }
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(this);
        Pin.sp(this).unregisterOnSharedPreferenceChangeListener(this);
        if (bubbleMove != null) bubbleMove.cancel();
        if (bubbleAttached) {
            try {
                wm.removeViewImmediate(bubble);
            } catch (RuntimeException ignored) {
            }
            bubbleAttached = false;
        }
        if (touchAttached) {
            try {
                wm.removeViewImmediate(touchView);
            } catch (RuntimeException ignored) {
            }
            touchAttached = false;
        }
        if (attached) {
            try {
                wm.removeViewImmediate(island);
            } catch (RuntimeException ignored) {
            }
            attached = false;
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        relayout(true);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (Pin.isPinKey(key)) {
            // Špendlík se ukládá po několika klíčích – obnovit jednou, až budou všechny.
            handler.removeCallbacks(pinChanged);
            handler.post(pinChanged);
            return;
        }
        boolean hadBluetooth = prefs != null && prefs.bluetooth;
        prefs = Prefs.load(this);
        HiLight.setLevel(prefs.hlLevel);
        if (!prefs.hilight || !prefs.enabled) HiLight.stopAll();
        if (Prefs.ENABLED.equals(key) && !prefs.enabled) StandbyActivity.close();   // vypínač platí i pro spořič
        if (Prefs.VOLUME.equals(key)) updateKeyFilter();
        // Povolení Bluetooth je čerstvě udělené – zapamatovat si, co už je připojené.
        if (prefs.bluetooth && !hadBluetooth && bluetooth != null) bluetooth.seedConnected();
        if (calendarWatcher != null) calendarWatcher.update(prefs.calendar, prefs.calendarLead);
        ShizukuSupport.apply(this, prefs, true);
        if (Prefs.USE_SHIZUKU.equals(key) || Prefs.SHIZUKU_OTP.equals(key)) ShizukuSupport.syncOtpAsync(this, null);
        updateShadeWatch();
        if (Prefs.PLAYER_VIZ_REAL.equals(key)) AudioViz.resetRetry();
        relayout(true);
        updateState();
    }

    // ------------------------------------------------------------------ Shizuku neběží, chybí povolení

    private final Reminder.Host reminderHost = new Reminder.Host() {
        @Override
        public Prefs prefs() {
            return prefs;
        }

        @Override
        public boolean attentive() {
            return screenOn && !isKeyguardLocked();
        }

        @Override
        public boolean free() {
            return island != null && attentive() && cutout != null && cutout.portrait && !calibrating
                    && popup == null && !statusShowing && incomingCall == null && ongoingCall == null
                    && !alarmRings(currentLive()) && !StandbyActivity.visible() && !shadeHides()
                    && !hiddenInForegroundApp()
                    && !(prefs.hideFullscreen && askFullscreen());
        }

        @Override
        public String foreground() {
            return foregroundPkg;
        }

        @Override
        public void hide(String key) {
            onNotificationRemoved(key);
        }
    };

    /** Shizuku neběží: co kvůli tomu nefunguje, otevřít ji, nebo už nepřipomínat. I jako ukázka z nastavení. */
    void showShizukuReminder() {
        if (island == null) return;
        List<String> missing = ShizukuSupport.missing(this, prefs);
        if (missing.isEmpty()) {
            missing.add(getString(HiLight.supported() ? R.string.shizuku_miss_light : R.string.shizuku_miss_shade));
        }
        NotifInfo n = new NotifInfo();
        n.key = ShizukuReminder.KEY;
        n.system = true;
        n.packageName = ShizukuSupport.PACKAGE;
        n.appName = appLabel(ShizukuSupport.PACKAGE);
        try {
            n.appIcon = getPackageManager().getApplicationIcon(ShizukuSupport.PACKAGE);
        } catch (PackageManager.NameNotFoundException e) {
            n.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        }
        n.icon = n.appIcon;
        n.title = getString(R.string.shizuku_remind_title);
        n.text = getString(R.string.shizuku_remind_text, TextUtils.join(", ", missing));
        n.actions.add(new NotifInfo.Action(getString(R.string.shizuku_open), null, this::openShizuku));
        n.actions.add(new NotifInfo.Action(getString(R.string.shizuku_remind_never), null, () -> {
            Prefs.sp(this).edit().putBoolean(Prefs.SHIZUKU_REMIND, false).apply();
            reminderOff(R.string.shizuku_remind_off);
        }));
        showPopup(n);
    }

    /** Hláška „Už nepřipomínat“ se zavře a ostrůvek krátce potvrdí, co se vypnulo. */
    private void reminderOff(int what) {
        dismissShownPopup();
        showStatus(R.drawable.ic_bell_off, GREY, getString(what), getString(R.string.shizuku_remind_off_value),
                WHITE, 2500);
    }

    /** Ostrůvku zmizelo povolení: co kvůli tomu nefunguje a tlačítko, které ho vrátí. */
    void showPermissionReminder(List<String> kinds) {
        if (island == null || kinds.isEmpty()) return;
        boolean access = kinds.contains(PermissionReminder.ACCESS);
        NotifInfo n = new NotifInfo();
        n.key = PermissionReminder.KEY;
        n.system = true;
        n.packageName = getPackageName();
        n.appName = getString(R.string.app_name);
        n.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        n.icon = n.appIcon;
        n.title = getString(access ? R.string.perm_access_title : R.string.perm_title);
        if (access) {
            n.text = getString(R.string.perm_access_text);
        } else {
            List<String> features = new ArrayList<>();
            if (kinds.contains(PermissionReminder.CALENDAR)) features.add(getString(R.string.perm_miss_calendar));
            if (kinds.contains(PermissionReminder.BLUETOOTH)) features.add(getString(R.string.perm_miss_bluetooth));
            if (kinds.contains(PermissionReminder.MIC)) features.add(getString(R.string.perm_miss_mic));
            n.text = getString(R.string.perm_text, TextUtils.join(", ", features));
        }
        permissionFix = () -> {
            dismissShownPopup();
            startFromIsland(access ? Permissions.notificationSettings(this)
                    : SettingsActivity.askFor(this, new ArrayList<>(kinds)));
        };
        n.actions.add(new NotifInfo.Action(getString(R.string.allow), null, permissionFix));
        n.actions.add(new NotifInfo.Action(getString(R.string.shizuku_remind_never), null, () -> {
            if (permissionReminder != null) permissionReminder.never(kinds);
            reminderOff(R.string.perm_remind_off);
        }));
        showPopup(n);
    }

    /** Co udělá klepnutí na hlášku o chybějícím povolení. */
    private Runnable permissionFix;

    /**
     * Android ostrůvku vzal přístup k oznámením (při pouhém přepojení zůstává). Co z nich ostrůvek ukazoval,
     * by zamrzlo, a s volbou Bez dvojitých oznámení by zprávy nevyskočily nikde – proto je vrátí systému.
     */
    void onNotificationAccessLost() {
        if (Permissions.notifications(this)) return;
        if (mediaTracker != null) mediaTracker.stop();
        onMediaChanged(null);
        List<String> keys = new ArrayList<>();
        for (NotifInfo n : live.values()) if (!n.system && !n.test) keys.add(n.key);
        if (incomingCall != null && !incomingCall.test) keys.add(incomingCall.key);
        if (ongoingCall != null && !ongoingCall.test) keys.add(ongoingCall.key);
        for (String k : keys) onNotificationRemoved(k);
        ShizukuSupport.apply(this, prefs, true);
        if (permissionReminder != null) permissionReminder.onAccessChanged();
    }

    private void openShizuku() {
        dismissShownPopup();
        Intent i = getPackageManager().getLaunchIntentForPackage(ShizukuSupport.PACKAGE);
        if (i != null) startFromIsland(i);
    }

    /**
     * Shizuku se právě spustila: když ještě nejsou odemčené ověřovací kódy, odemknout je (stačí jednou),
     * a začít hlídat staženou lištu.
     */
    private final rikka.shizuku.Shizuku.OnBinderReceivedListener shizukuReady = () -> {
        ShizukuSupport.syncOtpAsync(this, null);
        ShadeWatcher w = shade;
        if (w != null) w.onShizukuReady();
    };

    /**
     * Vizualizér podle skutečné hudby běží, jen když jsou sloupce vidět a hudba hraje – jinak se
     * snímání hned vypne (šetří baterii). Ukázky v nastavení nehrají, tam zůstává animace naslepo.
     */
    private void updateViz(Mode m) {
        MediaInfo mi = currentMedia();
        boolean bars = m == Mode.MEDIA_EXPANDED
                || (m == Mode.MEDIA_COMPACT && splitSecond(m) == null && prefs.playerViz <= IslandView.VIZ_DOTS);
        boolean want = prefs.playerVizReal && bars && screenOn && mi != null && mi.playing && !mi.test
                && Permissions.mic(this);
        if (want) AudioViz.start();
        else AudioViz.stop();
    }

    /**
     * Texty písní: jen v rozbaleném přehrávači a se zapnutou volbou. Text se stahuje až teď (při
     * rozbalení), ne u každé písničky – na internet tak jde co nejméně. Ukázka v nastavení má vlastní řádky.
     */
    private void updateLyrics() {
        if (island == null || prefs == null) return;
        MediaInfo mi = currentMedia();
        if (!prefs.playerLyrics || mi == null || island.getMode() != Mode.MEDIA_EXPANDED) {
            island.setLyrics(null, null, false);
            return;
        }
        if (mi.test) {
            island.setLyrics(getString(R.string.lyrics_sample_now), getString(R.string.lyrics_sample_next), false);
            return;
        }
        String key = Lyrics.key(mi);
        if (key == null) {
            island.setLyrics(null, null, false);
            return;
        }
        Lyrics.Track t = Lyrics.get(key);
        if (t == null) {
            Lyrics.fetch(mi, handler, (k, track) -> updateLyrics());
            t = Lyrics.get(key);
        }
        if (t == null) {
            island.setLyrics(getString(R.string.lyrics_failed), null, true);
            return;
        }
        switch (t.state) {
            case Lyrics.FOUND: {
                // Kousek dopředu: řádek se ukáže, když se ho zpěvák chystá zpívat, ne až po něm.
                int i = t.lineAt(mi.currentPosition() + 300);
                island.setLyrics(i < 0 ? "♪" : t.lines[i], i + 1 < t.lines.length ? t.lines[i + 1] : "", false);
                break;
            }
            case Lyrics.SEARCHING:
                island.setLyrics(getString(R.string.lyrics_searching), null, true);
                break;
            case Lyrics.NO_SYNC:
                island.setLyrics(getString(R.string.lyrics_nosync), null, true);
                break;
            case Lyrics.INSTRUMENTAL:
                island.setLyrics(getString(R.string.lyrics_instrumental), null, true);
                break;
            case Lyrics.NOT_FOUND:
                island.setLyrics(getString(R.string.lyrics_none), null, true);
                break;
            default:
                island.setLyrics(getString(R.string.lyrics_failed), null, true);
        }
    }

    /** Lištu hlídat jen při rozsvíceném displeji a zapnuté volbě (proces jinak zbytečně běží). */
    private void updateShadeWatch() {
        if (shade == null || prefs == null) return;
        shade.setWanted(prefs.enabled && prefs.useShizuku && prefs.shizukuHideShade && screenOn);
    }

    /** Lišta je stažená a ostrůvek se má schovat (na zamčené obrazovce je lišta pořád „stažená“). */
    private boolean shadeHides() {
        return shade != null && shade.isOpen() && prefs.useShizuku && prefs.shizukuHideShade && !isKeyguardLocked();
    }

    // ------------------------------------------------------------------ špendlík (Sdílet → Připnout)

    private long pinTime;
    private final Runnable pinChanged = () -> refreshPin(true);

    /**
     * Načte špendlík a ukáže ho jako tichou živou aktivitu (ustoupí hudbě i ostatním aktivitám).
     * @param announce nově připnutý obsah na chvíli rozbalit, ať je vidět, že se připnul
     */
    private void refreshPin(boolean announce) {
        if (island == null) return;
        Pin p = Pin.load(this);
        if (p == null) {
            pinTime = 0;
            if (live.remove(PIN_KEY) != null) updateState();
            return;
        }
        boolean fresh = p.time != pinTime;
        pinTime = p.time;
        NotifInfo n = new NotifInfo();
        n.system = true;
        n.lowPriority = true;
        n.key = PIN_KEY;
        n.packageName = getPackageName();
        n.appName = getString(R.string.pin_title);
        n.appIcon = getDrawable(R.drawable.ic_pin);
        if (p.source != null) {
            try {
                n.appIcon = getPackageManager().getApplicationIcon(p.source);   // odkud se sdílelo
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            }
        }
        n.smallIcon = getDrawable(R.drawable.ic_pin);
        n.accent = getColor(R.color.island_red);
        n.title = p.title(this);
        n.text = p.body();
        n.compactValue = p.preview(this);
        n.valueColor = 0xFFFFFFFF;
        n.headerValue = DateFormat.getTimeFormat(this).format(new Date(p.time));
        android.graphics.Bitmap thumb = p.loadImage(this, 256);
        if (thumb != null) n.icon = new android.graphics.drawable.BitmapDrawable(getResources(), thumb);
        Uri link = p.link();
        if (link != null) {
            n.actions.add(new NotifInfo.Action(getString(R.string.pin_open), null,
                    () -> startFromIsland(PinActivity.view(link))));
        }
        if (!TextUtils.isEmpty(p.text)) {
            n.actions.add(new NotifInfo.Action(getString(R.string.pin_copy), null, () -> copyPin(p)));
        } else {
            n.actions.add(new NotifInfo.Action(getString(R.string.pin_show), null, this::showPin));
        }
        n.actions.add(new NotifInfo.Action(getString(R.string.pin_unpin), null, () -> {
            Pin.clear(this);
            haptic(HapticFeedbackConstants.CONFIRM);
        }));
        live.put(PIN_KEY, n);
        if (announce && fresh && screenOn && currentLive() == n) {
            liveExpanded = true;
            scheduleCollapse();
            playEdge(prefs.edgeStyle, 140);
        }
        updateState();
    }

    /** Celý obsah špendlíku v okně nad aktuální aplikací. */
    private void showPin() {
        startFromIsland(PinActivity.intent(this));
    }

    private void copyPin(Pin p) {
        try {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            cm.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.pin_title), p.text));
        } catch (RuntimeException e) {
            Log.w(TAG, "Špendlík nejde zkopírovat", e);
            return;
        }
        haptic(HapticFeedbackConstants.CONFIRM);
        if (island == null || !screenOn) return;
        int green = tone(R.color.island_green);
        island.bindStatus(R.drawable.ic_copy, green, getString(R.string.pin_copied), p.preview(this), green);
        presentStatus(STATUS_MS);
    }

    /** Vyzkoušet v nastavení: připne ukázkový text. */
    void testPin() {
        Pin.save(this, getString(R.string.pin_sample), null, null, false);
    }

    // ------------------------------------------------------------------ ověřovací kódy

    /** Tlačítko Kopírovat: kód do schránky jako citlivý (systém ho neukáže v náhledu) a krátké potvrzení. */
    void copyOtp(String code) {
        dismissPopup();
        try {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            android.content.ClipData clip = android.content.ClipData.newPlainText(getString(R.string.otp_clip_label), code);
            android.os.PersistableBundle extras = new android.os.PersistableBundle();
            extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
            cm.setPrimaryClip(clip);
        } catch (RuntimeException e) {
            Log.w(TAG, "Kód nejde zkopírovat", e);
            return;
        }
        if (island == null || !screenOn) return;
        int green = tone(R.color.island_green);
        island.bindStatus(R.drawable.ic_copy, green, getString(R.string.otp_copied), code, green);
        presentStatus(STATUS_MS);
    }

    /** Skrytý kód: stáhnout lištu oznámení, kde ho systém ukáže. */
    void openShade() {
        dismissPopup();
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    /** Spočítá polohu ostrůvku z výřezu kamery a kalibrace. */
    private void relayout(boolean force) {
        if (island == null) return;
        Cutout c = Cutout.detect(this);
        String key = c.key() + "|" + prefs.offsetX + "," + prefs.offsetY + "," + prefs.sizeAdjust + ","
                + prefs.compactWidthDp + "," + prefs.calRef;
        if (!force && key.equals(geometryKey)) return;
        boolean portraitChanged = cutout == null || cutout.portrait != c.portrait;
        geometryKey = key;
        cutout = c;

        float d = getResources().getDisplayMetrics().density;
        // Kalibrace v px platí pro rozlišení, ve kterém vznikla – po přepnutí rozlišení se přepočítá.
        float k = prefs.calScale(c.shortSide());
        float baseH = Math.max(16 * d, 2 * c.radius + 2 * Math.round(5.5f * d) + prefs.sizeAdjust * k);
        // Kalibrace sedí na kameru. Na šířku je kamera stranou: hovor a budík jsou uprostřed, kousek od horní hrany.
        float topY = c.portrait ? c.cy - baseH / 2f + prefs.offsetY * k : 8 * d;
        float centerX = c.portrait ? c.cx + prefs.offsetX * k : c.screenW / 2f;
        int expandedW = Math.min(c.screenW - Math.round(20 * d), Math.round(440 * d));
        island.setGeometry(centerX, topY, baseH, expandedW, Math.round(prefs.compactWidthDp * d),
                Math.round(88 * d), 36 * d);
        if (portraitChanged) updateState();
    }

    // ------------------------------------------------------------------ okno

    @Override
    public void onRenderHeight(int height) {
        if (lp == null) return;
        lp.height = height;
        if (attached) {
            try {
                wm.updateViewLayout(island, lp);
            } catch (RuntimeException e) {
                Log.w(TAG, "updateViewLayout", e);
            }
        }
    }

    @Override
    public void onTouchBounds(int left, int top, int width, int height, boolean touchable) {
        // Ostrůvek mění šířku (delší text vpravo…) – bublina se posune s ním.
        if (bubble != null && bubble.isUp()) positionBubble(true);
        if (touchLp == null) return;
        touchLp.x = left;
        touchLp.y = top;
        touchLp.width = width;
        touchLp.height = height;
        touchLp.flags = touchable ? TOUCH_FLAGS : TOUCH_FLAGS | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (touchAttached) {
            try {
                wm.updateViewLayout(touchView, touchLp);
            } catch (RuntimeException e) {
                Log.w(TAG, "updateViewLayout(touch)", e);
            }
        }
    }

    // ------------------------------------------------------------------ stav

    private MediaInfo currentMedia() {
        return testMedia != null ? testMedia : media;
    }

    private boolean mediaVisible(MediaInfo mi) {
        if (mi == null || !prefs.media) return false;
        if (!mi.test && mi.packageName != null && prefs.noActivity.contains(mi.packageName)) return false;
        boolean recentlyPlaying = mi.playing || SystemClock.elapsedRealtime() - lastPlayingAt < PAUSE_GRACE;
        if (!recentlyPlaying && !mediaExpanded) return false;
        if (!mi.test && !mediaExpanded && prefs.hideInApp && mi.packageName != null
                && mi.packageName.equals(foregroundPkg)) {
            return false;
        }
        return true;
    }

    /** Nejdůležitější živá aktivita (navigace > odpočet > stopky > průběh), při shodě ta novější. */
    private NotifInfo currentLive() {
        NotifInfo best = null;
        for (NotifInfo n : live.values()) {
            if (TORCH_KEY.equals(n.key)) {
                if (!prefs.system || !prefs.evTorch) continue;
            } else if (PRIVACY_KEY.equals(n.key)) {
                if (!prefs.system || !prefs.evPrivacy) continue;
            } else if (PIN_KEY.equals(n.key)) {
                if (isKeyguardLocked()) continue;   // obsah špendlíku nepatří na zamčenou obrazovku
            } else if (n.calendar) {
                if (!prefs.calendar && !n.test) continue;
            } else if (n.alarm) {
                if (!n.test && (!prefs.alarms || prefs.noActivity.contains(n.packageName)) && !onlyIslandRings(n)) continue;
            } else if (!AWAKE_KEY.equals(n.key)) {    // Nezhasínat zapnul uživatel sám, ukazuje se vždy
                if (n.system ? !prefs.system : !prefs.live) continue;
                if (!n.system && !n.test && prefs.noActivity.contains(n.packageName)) continue;
            }
            if (best == null || n.liveScore() >= best.liveScore()) best = n;
        }
        return best;
    }

    /**
     * Na zamčeném telefonu z živé aktivity (minutka, navigace, událost z kalendáře…) ukázat jen ikonu, čas
     * a průběh. Název, místo a text až po odemčení. Zvonící budík potřebuje svá tlačítka, ten zůstává celý.
     */
    private boolean briefWhenLocked(NotifInfo n) {
        return n != null && !n.system && !n.test && !n.alarm && isKeyguardLocked();
    }

    /** Po odemčení ({@link UnlockActivity}) rozbalí živou aktivitu, na kterou uživatel klepl. */
    void expandLive(String key) {
        NotifInfo lv = currentLive();
        if (island == null || lv == null || !lv.key.equals(key)) return;
        liveExpanded = true;
        scheduleCollapse();
        updateState();
    }

    private boolean liveVisible(NotifInfo n) {
        if (n == null) return false;
        if (n.system || n.test || n.calendar || liveExpanded) return true;
        return !(prefs.hideInApp && n.packageName.equals(foregroundPkg));
    }

    private Mode computeMode() {
        nothingToShow = false;
        if (!prefs.enabled || !screenOn || cutout == null) return Mode.HIDDEN;
        NotifInfo lv = currentLive();
        // Zvonící budík má přednost; v otevřených Hodinách je vidět i bez ostrůvku.
        boolean alarmRings = alarmRings(lv);
        if (!cutout.portrait && !ringsSideways(alarmRings)) return Mode.HIDDEN;
        if (!prefs.showOnLock && !calibrating && isKeyguardLocked()) return Mode.HIDDEN;
        if (calibrating && calibrationPreview == PREVIEW_COMPACT) return Mode.CALIBRATE;
        if (calibrating && calibrationPreview == PREVIEW_CIRCLE) return Mode.IDLE;
        if (callRings()) return Mode.CALL_INCOMING;
        if (StandbyActivity.visible() && !calibrating) return Mode.HIDDEN;   // spořič ukazuje totéž v celé velikosti
        // Video a hru nic neruší, jen zvonící budík (ať jde vypnout) a zpráva při navigaci přes celou obrazovku.
        if (fullscreen && prefs.hideFullscreen && !calibrating && !alarmRings
                && !(popup != null && navigationInFront())) {
            return Mode.HIDDEN;
        }
        if (shadeHides() && !calibrating) return Mode.HIDDEN;
        if (hiddenInForegroundApp() && !calibrating && !(alarmRings && onlyIslandRings(lv))) return Mode.HIDDEN;
        if (volumeShowing && !calibrating) return Mode.VOLUME;
        if (alarmRings) return Mode.LIVE_EXPANDED;
        if (popup != null) return Mode.NOTIFICATION;
        if (statusShowing) return Mode.STATUS;
        if (charging) return Mode.CHARGING;
        if (dayShown && !isKeyguardLocked()) return Mode.DAY;      // události a oznámení na zámek nepatří
        if (liveExpanded && lv != null && !briefWhenLocked(lv)) return Mode.LIVE_EXPANDED;
        MediaInfo mi = currentMedia();
        if (mediaExpanded && mediaVisible(mi)) return Mode.MEDIA_EXPANDED;
        if (ongoingCall != null && prefs.calls
                && (ongoingCall.test || !ongoingCall.packageName.equals(foregroundPkg))) {
            return Mode.CALL_COMPACT;
        }
        boolean media = mediaVisible(mi);
        // Dvě aktivity naráz s předností hudby: minutka a další jdou do bubliny nebo na druhou stranu.
        if (media && prefs.twoActivities && prefs.mediaFirst) return Mode.MEDIA_COMPACT;
        if (liveVisible(lv) && !(lv.lowPriority && media)) return Mode.LIVE_COMPACT;
        if (media) return Mode.MEDIA_COMPACT;
        nothingToShow = !calibrating && !isKeyguardLocked();
        if (prefs.alwaysShow || calibrating) return Mode.IDLE;
        return Mode.HIDDEN;
    }

    /** Poslední výpočet režimu skončil u prázdného ostrůvku (ne kvůli zámku, hře nebo skryté aplikaci). */
    private boolean nothingToShow;

    private boolean alarmRings(NotifInfo lv) {
        return lv != null && lv.alarm && alarmOpen && (lv.test || !lv.packageName.equals(foregroundPkg));
    }

    private boolean callRings() {
        return incomingCall != null && (prefs.calls || onlyIslandRings(incomingCall));
    }

    /**
     * Hovor nebo budík by teď neukázal nikdo jiný: vyskakovací oznámení systému převzal ostrůvek (Bez dvojitých
     * oznámení). Pak ho ukáže, i když má hovory nebo budík vypnuté, jinak by telefon jen zvonil. Na zamčeném
     * telefonu a v otevřené aplikaci je vidět celý i bez ostrůvku.
     */
    private boolean onlyIslandRings(NotifInfo n) {
        return !n.test && !n.packageName.equals(foregroundPkg) && !isKeyguardLocked()
                && ShizukuSupport.popupsTakenOver(this);
    }

    // ------------------------------------------------------------------ celá obrazovka

    /** Jak často se ptát, když je v aplikaci vidět ostrůvek nebo je telefon na šířku. */
    private static final long FULLSCREEN_TICK = 1000;
    private long fullscreenReadAt;
    private final Runnable fullscreenChanged = this::updateState;
    private final Runnable fullscreenTick = () -> {
        if (island == null) return;
        readFullscreen(0);
        watchFullscreen(island.getMode());
    };

    /** Zjistí celou obrazovku znovu, když je poslední odpověď starší než {@code maxAge}. Při změně ostrůvek srovná. */
    private void readFullscreen(long maxAge) {
        long now = SystemClock.elapsedRealtime();
        if (maxAge > 0 && now - fullscreenReadAt < maxAge) return;
        fullscreenReadAt = now;
        boolean fs = askFullscreen();
        if (fs == fullscreen) return;
        Log.d(TAG, "celá obrazovka " + fs + " (popředí " + foregroundPkg + ")");
        fullscreen = fs;
        handler.removeCallbacks(fullscreenChanged);
        handler.post(fullscreenChanged);
    }

    /**
     * Celá obrazovka (video, hra): stavový řádek existuje, ale je schovaný. Okno ostrůvku leží nad stavovým
     * řádkem a systém mu jeho schování nehlásí, proto se na něj ostrůvek ptá sám (trvá to pod milisekundu).
     */
    private boolean askFullscreen() {
        if (!screenOn || wm == null || homePackage().equals(foregroundPkg)) return false;
        try {
            WindowInsets in = wm.getCurrentWindowMetrics().getWindowInsets();
            int bar = WindowInsets.Type.statusBars();
            return in.getInsetsIgnoringVisibility(bar).top > 0 && !in.isVisible(bar);
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze zjistit celou obrazovku", e);
            return false;
        }
    }

    /** Ptát se dál jen tehdy, když na odpovědi záleží: ostrůvek je vidět nebo bere gesta. Na ploše ne (šetří baterii). */
    private void watchFullscreen(Mode m) {
        boolean sideways = cutout != null && !cutout.portrait;
        boolean want = prefs.enabled && prefs.hideFullscreen && screenOn
                && !homePackage().equals(foregroundPkg) && !StandbyActivity.visible()
                && (sideways || fullscreen || m != Mode.HIDDEN || prefs.gesturesActive && nothingToShow);
        if (!want) handler.removeCallbacks(fullscreenTick);
        else if (!handler.hasCallbacks(fullscreenTick)) handler.postDelayed(fullscreenTick, FULLSCREEN_TICK);
    }

    // ------------------------------------------------------------------ telefon na šířku

    /**
     * Na šířku je ostrůvek schovaný. Když vypnul vyskakovací oznámení systému (Bez dvojitých oznámení),
     * neukázal by se na šířku nikde ani hovor. Proto je po tu dobu systému vrátí; u videa a hry zůstane klid.
     */
    private boolean systemPopups;
    private final Runnable systemPopupsOn = () -> {
        readFullscreen(0);
        if (wantSystemPopups()) setSystemPopups(true);
    };

    /** Vyskakovací oznámení má teď ukazovat systém, i když je zapnuté Bez dvojitých oznámení. */
    static boolean systemPopupsNow() {
        IslandService s = instance;
        return s != null && s.systemPopups;
    }

    private boolean wantSystemPopups() {
        if (prefs == null || !prefs.enabled || !screenOn || cutout == null || cutout.portrait) return false;
        if (StandbyActivity.visible() || hiddenInForegroundApp()) return false;   // spořič má oznámení vlastní
        if (fullscreen && prefs.hideFullscreen && !navigationInFront()) return false;
        // Co už zvoní v ostrůvku, tam i zůstane: systém by to podruhé neukázal.
        return systemPopups || (incomingCall == null && !alarmRings(currentLive()));
    }

    private void syncSystemPopups() {
        boolean want = wantSystemPopups();
        if (!want) handler.removeCallbacks(systemPopupsOn);
        if (want == systemPopups) return;
        // S vrácením chvíli počkat: video se po otočení na šířku teprve roztahuje přes celou obrazovku.
        if (!want) setSystemPopups(false);
        else if (!handler.hasCallbacks(systemPopupsOn)) handler.postDelayed(systemPopupsOn, 600);
    }

    private void setSystemPopups(boolean on) {
        systemPopups = on;
        ShizukuSupport.apply(this, prefs, true);
    }

    /** Hovor a budík zvoní i přes video na šířku. Když je umí ukázat systém, ostrůvek je nezdvojuje. */
    private boolean ringsSideways(boolean alarmRings) {
        boolean call = callRings()
                && (incomingCall.test || !incomingCall.packageName.equals(foregroundPkg));
        return (call || alarmRings) && !calibrating && ShizukuSupport.headsUpHidden(this);
    }

    /** Navigace přes celou obrazovku není video: kdo jede, chce o zprávách vědět. */
    private boolean navigationInFront() {
        if (foregroundPkg == null) return false;
        for (NotifInfo n : live.values()) {
            if (n.isNavigation() && foregroundPkg.equals(n.packageName)) return true;
        }
        if (!foregroundPkg.equals(mapsCheckedPkg)) {
            mapsCheckedPkg = foregroundPkg;
            try {
                mapsChecked = getPackageManager().getApplicationInfo(foregroundPkg,
                        PackageManager.ApplicationInfoFlags.of(0)).category == ApplicationInfo.CATEGORY_MAPS;
            } catch (PackageManager.NameNotFoundException e) {
                mapsChecked = false;
            }
        }
        return mapsChecked;
    }

    private String mapsCheckedPkg;
    private boolean mapsChecked;

    /** Uživatel chce, aby se ostrůvek v otevřené aplikaci schoval (Výběr aplikací). */
    private boolean hiddenInForegroundApp() {
        return foregroundPkg != null && prefs.hideIn.contains(foregroundPkg);
    }

    private void updateState() {
        hlSync();
        if (island == null) return;
        if (prefs.hideFullscreen) readFullscreen(FULLSCREEN_TICK / 2);
        syncSystemPopups();
        island.setPlayerStyle(prefs.playerSkin, prefs.artShape, prefs.playerBg, prefs.artLogo);
        island.setPlayerExtras(prefs.playerViz, prefs.playerTimeline == 1, prefs.playerColor, prefs.playerCustomColor);
        island.setNotificationStyle(prefs.notifLines, prefs.notifPictures);
        island.setLook(prefs.lookCorners, prefs.lookSpeed, prefs.lookOpacity, prefs.lookText, prefs.artGlow);
        island.setFont(prefs.islandFont);
        island.setLookExtras(prefs.lookEdge, prefs.lookMotion, prefs.lookBg, prefs.lookNight, prefs.lookBgNight,
                prefs.lookOpacityNight, prefs.nightFrom, prefs.nightTo);
        island.setPressEffect(prefs.lookPress);
        island.setGlowTint(currentEdgeTint());
        island.setAppActions(prefs.mediaActions);
        NotifInfo lv = currentLive();
        if (lv == null) liveExpanded = false;
        int lvColor = lv != null && !lv.system ? prefs.appColorArgb(lv.packageName) : 0;
        boolean lvBrief = briefWhenLocked(lv);
        if (lv != boundLive || lvColor != boundLiveColor || lvBrief != boundLiveBrief) {
            boundLive = lv;
            boundLiveColor = lvColor;
            boundLiveBrief = lvBrief;
            if (lv != null) {
                lv.appColor = lvColor;
                island.bindLive(lv, lvBrief);
            }
        }
        Mode m = computeMode();
        if (m != Mode.MEDIA_EXPANDED && mediaExpanded && !mediaVisible(currentMedia())) mediaExpanded = false;
        island.setCalibrationTint(calibrating);
        if (m != island.getMode()) Log.d(TAG, "režim " + island.getMode() + " → " + m + " (popředí " + foregroundPkg + ")");
        island.setMode(m, splitSecond(m));
        updateViz(m);
        updateLyrics();
        island.setEmptyGestures(prefs.gesturesActive && nothingToShow,
                !Gestures.NONE.equals(prefs.gesture(Gestures.DOUBLE)));
        if (m == Mode.LIVE_EXPANDED) island.refreshSize();
        handler.removeCallbacks(progressTick);
        if (m == Mode.MEDIA_EXPANDED) handler.post(progressTick);
        updateBubble(m);
        watchFullscreen(m);
    }

    // ------------------------------------------------------------------ dvě aktivity naráz

    private static boolean isCompact(Mode m) {
        return m == Mode.MEDIA_COMPACT || m == Mode.LIVE_COMPACT || m == Mode.CALL_COMPACT;
    }

    /** Co ustoupilo tomu, co ukazuje malý ostrůvek: hudba, nebo živá aktivita (minutka, špendlík…). */
    private Object secondActivity(Mode m) {
        MediaInfo mi = currentMedia();
        NotifInfo lv = currentLive();
        boolean media = mediaVisible(mi);
        boolean liveOk = liveVisible(lv);
        switch (m) {
            case CALL_COMPACT:
                return liveOk ? lv : media ? mi : null;
            case LIVE_COMPACT:
                return media ? mi : null;
            case MEDIA_COMPACT:
                return liveOk ? lv : null;
            default:
                return null;
        }
    }

    /** Druhá aktivita na druhé straně kamery (volba Dvě aktivity naráz → Na druhé straně kamery). */
    private Mode splitSecond(Mode m) {
        if (!prefs.twoActivities || !prefs.twoSplit || !isCompact(m)) return null;
        Object second = secondActivity(m);
        return second instanceof MediaInfo ? Mode.MEDIA_COMPACT : second instanceof NotifInfo ? Mode.LIVE_COMPACT : null;
    }

    private void updateBubble(Mode m) {
        if (bubble == null) return;
        Object second = prefs.twoActivities && !prefs.twoSplit && isCompact(m) ? secondActivity(m) : null;
        bubbleFor = second;
        if (second == null) {
            setBubbleShown(false);
            return;
        }
        if (second instanceof MediaInfo) {
            bubble.bindMedia((MediaInfo) second);
        } else {
            NotifInfo n = (NotifInfo) second;
            CharSequence label = !TextUtils.isEmpty(n.title) && !briefWhenLocked(n) ? n.title : n.appName;
            bubble.bindLive(label, bubbleIcon(n), n.hasProgress() ? n.progressFraction() : -1f,
                    tone(R.color.island_blue));
        }
        positionBubble(bubble.isUp());
        setBubbleShown(true);
    }

    /** Ikona živé aktivity pro bublinu: vlastní kopie, ať obarvení nezmění ikonu v ostrůvku. */
    private Drawable bubbleIcon(NotifInfo n) {
        Drawable src;
        boolean tint;
        if (n.isNavigation() && n.icon != null) {
            src = n.icon;
            tint = false;
        } else if (n.smallIcon != null) {
            src = n.smallIcon;
            tint = true;
        } else {
            src = n.appIcon;
            tint = false;
        }
        int color = !tint ? 0 : n.accent != 0 ? n.accent : n.chrono ? tone(R.color.island_orange)
                : n.system ? tone(R.color.island_yellow) : WHITE;
        if (src == bubbleIconSource && color == bubbleIconTint && bubbleIconCopy != null) return bubbleIconCopy;
        Drawable.ConstantState cs = src != null ? src.getConstantState() : null;
        Drawable d = cs != null ? cs.newDrawable(getResources()).mutate() : src;
        if (d != null && tint && cs != null) d.setTint(color);
        bubbleIconSource = src;
        bubbleIconTint = color;
        bubbleIconCopy = d;
        return d;
    }

    private Drawable bubbleIconCopy;

    private void setBubbleShown(boolean show) {
        if (!bubbleAttached || show == bubble.isUp()) return;
        bubble.setShown(show, 240);
        bubbleLp.flags = show ? BUBBLE_FLAGS : BUBBLE_FLAGS | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        updateBubbleWindow();
    }

    /** Bublina vpravo vedle malého ostrůvku (když tam není místo, vlevo), stejně vysoká jako ostrůvek. */
    private void positionBubble(boolean animate) {
        if (!bubbleAttached || island == null || !isCompact(island.getMode())) return;
        float[] b = island.targetBounds();
        int size = Math.max(1, Math.round(b[3] - b[1]));
        int gap = Ui.dp(this, 6);
        int screenW = island.getWidth() > 0 ? island.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int x = Math.round(b[2]) + gap;
        if (x + size > screenW - Ui.dp(this, 2)) x = Math.round(b[0]) - gap - size;
        boolean resized = bubbleLp.width != size || bubbleLp.height != size;
        bubbleLp.width = size;
        bubbleLp.height = size;
        bubbleLp.y = Math.round(b[1]);
        if (bubbleMove != null) bubbleMove.cancel();
        if (animate && !resized && bubbleLp.x != x) {
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(bubbleLp.x, x);
            a.setDuration(Math.round(300 * prefs.lookSpeed));
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            a.addUpdateListener(v -> {
                bubbleLp.x = (int) v.getAnimatedValue();
                updateBubbleWindow();
            });
            bubbleMove = a;
            a.start();
        } else {
            bubbleLp.x = x;
            updateBubbleWindow();
        }
    }

    private void updateBubbleWindow() {
        if (!bubbleAttached) return;
        try {
            wm.updateViewLayout(bubble, bubbleLp);
        } catch (RuntimeException e) {
            Log.w(TAG, "updateViewLayout(bubble)", e);
        }
    }

    /** Klepnutí na bublinu rozbalí její aktivitu, jako by byla v ostrůvku. */
    @Override
    public void onBubbleTap() {
        if (bubbleFor instanceof MediaInfo) onIslandTap(Mode.MEDIA_COMPACT);
        else if (bubbleFor instanceof NotifInfo) onIslandTap(Mode.LIVE_COMPACT);
    }

    /** Podržení otevře aplikaci druhé aktivity. */
    @Override
    public void onBubbleLongPress() {
        Object f = bubbleFor;
        if (f == null) return;
        haptic(HapticFeedbackConstants.LONG_PRESS);
        onIslandLongPress(f instanceof MediaInfo ? Mode.MEDIA_COMPACT : Mode.LIVE_COMPACT);
    }

    /** Ukázka: hraje hudba a k tomu běží minutka – minutka v ostrůvku, hudba v bublině vedle. */
    void testTwoActivities() {
        testMedia();
        handler.postDelayed(this::testTimer, 600);
    }

    void setCalibrating(boolean on) {
        calibrating = on;
        if (!on) {
            handler.removeCallbacks(clearPreview);
            calibrationPreview = PREVIEW_NONE;
        }
        updateState();
    }

    /** Volá nastavení při tažení jezdce kalibrace; náhled zmizí chvíli po puštění. */
    void setCalibrationPreview(int preview, boolean dragging) {
        handler.removeCallbacks(clearPreview);
        if (dragging) {
            calibrationPreview = preview;
            updateState();
        } else {
            handler.postDelayed(clearPreview, 1500);
        }
    }

    private boolean isKeyguardLocked() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        return km != null && km.isKeyguardLocked();
    }

    // ------------------------------------------------------------------ zdroje událostí

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = event.getPackageName(), c = event.getClassName();
        if (p == null || c == null) return;
        String pkg = p.toString(), cls = c.toString();
        boolean accepted = isActivity(pkg, cls);
        logWindow(pkg, cls, event.getContentChangeTypes(), accepted);
        if (!accepted) return;
        if (!pkg.equals(foregroundPkg)) {
            foregroundPkg = pkg;
            updateState();
        }
    }

    private static final int WINDOW_LOG_MAX = 20;
    /** Poslední události oken – do údajů o telefonu, ať jde dohledat, proč se ostrůvek (ne)schoval. */
    private final java.util.ArrayDeque<String> windowLog = new java.util.ArrayDeque<>();

    private void logWindow(String pkg, String cls, int changes, boolean accepted) {
        String verdict = !accepted ? "přeskočeno" : pkg.equals(homePackage()) ? "plocha" : "aplikace";
        String line = new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT).format(new Date())
                + "  " + pkg + " / " + cls + (changes != 0 ? " [panel " + changes + "]" : "") + "  → " + verdict;
        Log.d(TAG, "okno " + line);
        windowLog.addLast(line);
        while (windowLog.size() > WINDOW_LOG_MAX) windowLog.removeFirst();
    }

    String windowLog() {
        return String.join("\n", windowLog);
    }

    /** Stav pro ladění: adb shell dumpsys activity service cz.dynamicisland/.IslandService */
    @Override
    protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter pw, String[] args) {
        // Zkouška zadního světla bez odemykání: … IslandService hilight [pulse|comet|rainbow|battery|call|off]
        if (args != null && args.length > 0 && "hilight".equals(args[0])) {
            String what = args.length > 1 ? args[1] : "pulse";
            handler.post(() -> hlDebug(what));
            pw.println("zadní světlo: " + what + ", použitelné=" + HiLight.usable());
            return;
        }
        // Zkouška soukromí na zamčeném telefonu: … IslandService live-test (na 20 s aktivita jako od cizí aplikace)
        if (args != null && args.length > 0 && "live-test".equals(args[0])) {
            handler.post(() -> {
                NotifInfo n = testLive("debug-live", R.drawable.ic_event, R.string.test_meeting_title,
                        R.string.test_meeting_text);
                n.test = false;
                live.put(n.key, n);
                updateState();
                handler.postDelayed(() -> onLiveEnded(n.key), 20_000);
            });
            pw.println("živá aktivita: na 20 s");
            return;
        }
        // Hláška o Shizuku: … IslandService shizuku-show (ukázka), shizuku-check (podle pravidel), shizuku-again,
        // shizuku-stop / shizuku-start (jako by se zastavila a spustila)
        if (args != null && args.length > 0 && args[0].startsWith("shizuku-")) {
            String what = args[0];
            handler.post(() -> {
                if ("shizuku-show".equals(what)) showShizukuReminder();
                else if (shizukuReminder == null) return;
                else if ("shizuku-stop".equals(what) || "shizuku-start".equals(what)) {
                    shizukuReminder.debugStopped("shizuku-stop".equals(what));
                } else {
                    if ("shizuku-again".equals(what)) shizukuReminder.debugForget();
                    shizukuReminder.debugCheck();
                }
            });
            pw.println(what + ": " + (shizukuReminder != null ? shizukuReminder.debugState() : null));
            return;
        }
        // Hláška o povolení: … IslandService perm-check (podle pravidel), perm-show [access calendar…] (ukázka)
        if (args != null && args.length > 0 && args[0].startsWith("perm-")) {
            List<String> kinds = new ArrayList<>(java.util.Arrays.asList(args).subList(1, args.length));
            boolean show = "perm-show".equals(args[0]);
            handler.post(() -> {
                if (show) showPermissionReminder(kinds);
                else if (permissionReminder != null) permissionReminder.debugCheck();
            });
            pw.println(permissionReminder != null ? permissionReminder.debugState() : null);
            return;
        }
        // Volby jedné aplikace bez klepání: … IslandService app <balíček>; app-forget <balíček> zapomene její druhy oznámení
        if (args != null && args.length > 1 && args[0].startsWith("app")) {
            String pkg = args[1];
            if ("app-forget".equals(args[0])) {
                NotifKinds.forget(this, pkg);
            } else {
                startActivity(new Intent(this, AppsActivity.class).putExtra(AppsActivity.EXTRA_PKG, pkg)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            }
            pw.println(args[0] + " " + pkg + ": druhů=" + NotifKinds.list(this, pkg).size()
                    + " vypnutých=" + Prefs.kindsOff(Prefs.sp(this), pkg).size());
            return;
        }
        // Zkouška Přehledu dne bez klepání: … IslandService day (skutečný), day-sample (ukázkový), day-close
        if (args != null && args.length > 0 && args[0].startsWith("day")) {
            String what = args[0];
            if ("day-allday".equals(what) && args.length > 1) {      // jen počty: day-allday 2027-01-01
                DayInfo d = DayInfo.allDayOn(this, java.time.LocalDate.parse(args[1]));
                pw.println("celodenní " + args[1] + ": řádků=" + d.allDay.size());
                for (DayInfo.Item i : d.allDay) pw.println("  zítra=" + i.tomorrow + " barva=" + Integer.toHexString(i.color));
                return;
            }
            handler.post(() -> {
                if ("day-close".equals(what)) collapseDay();
                else showDay("day-sample".equals(what));
            });
            DayInfo d = DayInfo.load(this, prefs, false);
            pw.println("přehled dne: " + what + ", věcí na ose=" + d.items.size() + " vypsaných=" + d.rows.size()
                    + " celodenních řádků=" + d.allDay.size()
                    + " osa=" + d.spanHours + " h kalendář=" + d.calendar + " oznámení=" + d.notifCount
                    + " ikon=" + d.notifIcons.size() + " odhad baterie=" + (d.batteryNote.length() > 0));
            return;
        }
        // Zkouška spořiče: … IslandService standby (otevřít), standby-test (otevřít jako zkoušku, nezavře se
        // po odpojení), standby-check (podle pravidel), standby-close (zavřít)
        if (args != null && args.length > 0 && args[0].startsWith("standby")) {
            String what = args[0];
            handler.post(() -> {
                if ("standby-check".equals(what)) standbyCheck.run();
                else if ("standby-tilt".equals(what)) {
                    StandbyActivity.checkPose(this, pose -> Log.d(TAG, "spořič: poloha=" + pose));
                }
                else if ("standby-close".equals(what)) StandbyActivity.close();
                else if ("standby-notif-all".equals(what)) {
                    for (int k = 0; k < 5; k++) testStandbyNotification(k);
                } else if ("standby-notif-clear".equals(what)) {
                    for (int k = 0; k < 5; k++) StandbyActivity.notificationRemoved("standby-test-" + k);
                } else if (what.startsWith("standby-notif-")) {
                    testStandbyNotification(Integer.parseInt(what.substring("standby-notif-".length())));
                }
                else if (what.startsWith("standby-land") || what.startsWith("standby-port")
                        || what.startsWith("standby-night")) {
                    // Zkouška rozložení: …-clock = bez hudby, …-skin-N = ukázková hudba ve skinu N.
                    if (!what.contains("-clock")) testMedia();
                    int at = what.indexOf("-skin-");
                    int skin = at >= 0 ? Integer.parseInt(what.substring(at + "-skin-".length())) : -1;
                    Intent si = new Intent(this, StandbyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(StandbyActivity.EXTRA_TEST, true).putExtra(StandbyActivity.EXTRA_SKIN, skin);
                    if (what.startsWith("standby-port")) si.putExtra(StandbyActivity.EXTRA_PORT, true);
                    else si.putExtra(StandbyActivity.EXTRA_LAND, true);
                    if (what.startsWith("standby-night")) si.putExtra(StandbyActivity.EXTRA_NIGHT, true);
                    if (what.contains("-locked")) si.putExtra(StandbyActivity.EXTRA_LOCKED, true);
                    startActivity(si);
                } else if (what.startsWith("standby-style-")) {  // zvolit vzhled hodin (číslo)
                    Prefs.sp(this).edit().putInt(Prefs.STANDBY_CLOCK,
                            Integer.parseInt(what.substring("standby-style-".length()))).apply();
                    StandbyActivity.close();
                } else launchStandby("standby-test".equals(what), StandbyActivity.POSE_UNKNOWN);
            });
            pw.println("spořič: " + what);
            return;
        }
        pw.println("popředí=" + foregroundPkg + " plocha=" + homePackage());
        pw.println("režim=" + (island != null ? island.getMode() : null)
                + " spočítaný=" + (island != null && prefs != null ? computeMode() + " oznámení ve frontě=" + popups.size() : null));
        if (island != null) pw.println(island.debugState());
        AccessibilityServiceInfo si = getServiceInfo();
        AudioManager dumpAm = getSystemService(AudioManager.class);
        pw.println("hlasitost: " + (dumpAm == null ? "?" : String.valueOf(volumeBlock(dumpAm)))
                + " filtr kláves=" + (si != null && (si.flags & AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0));
        if (prefs != null) {
            pw.println("schovat v=" + prefs.hideIn + " bez oznámení=" + prefs.noNotif
                    + " bez aktivit=" + prefs.noActivity);
            pw.println(NotifKinds.debugState(this) + " vypnutých=" + prefs.noKind.size());
            pw.println("schovat v aplikaci obsahu=" + prefs.hideInApp + " celá obrazovka=" + fullscreen
                    + " kalibrace=" + calibrating + " displej=" + screenOn);
            long asked = System.nanoTime();
            boolean asks = askFullscreen();
            pw.println("dotaz na celou obrazovku: " + asks + " za " + (System.nanoTime() - asked) / 1000
                    + " µs, hlídá se=" + handler.hasCallbacks(fullscreenTick));
            pw.println("na šířku=" + (cutout != null && !cutout.portrait) + " mapy=" + navigationInFront()
                    + " vyskakovací systému: vrácená=" + systemPopups + " vypnutá=" + ShizukuSupport.headsUpHidden(this));
            if (shade != null) pw.println(shade.debugState());
            pw.println(AudioViz.debugState() + " (volba=" + prefs.playerVizReal + " mikrofon=" + Permissions.mic(this) + ")");
            pw.println(HiLight.debugState() + " (volba=" + prefs.hilight + ")");
            if (shizukuReminder != null) pw.println(shizukuReminder.debugState());
            if (permissionReminder != null) pw.println(permissionReminder.debugState());
            pw.println("spořič: zapnutý=" + prefs.standby + " kdy=" + prefs.standbyWhen + " hodiny=" + prefs.standbyClock + " otevřený="
                    + StandbyActivity.open() + " vidět=" + StandbyActivity.visible() + " nabíječka=" + batteryPlugged
                    + " systémový spořič=" + dreaming + " náš běží=" + ourDream
                    + " náš vybraný=" + StandbyDream.selected(this));
        }
        pw.println("budík=" + prefs.alarms + " rozbalený=" + alarmOpen + " kalendář=" + prefs.calendar
                + " předem=" + prefs.calendarLead + " min povolen=" + Permissions.calendar(this)
                + " stav=" + (calendarWatcher != null ? calendarWatcher.debugState() : "–"));
        pw.println("hudba=" + (media != null ? media.packageName + " hraje=" + media.playing : "–")
                + " živé=" + live.keySet());
        pw.println(windowLog());
    }

    String foregroundPackage() {
        return foregroundPkg;
    }

    /** Plocha (Pixel Launcher) – návrat na ni musí vždy „uvolnit“ aplikaci v popředí. */
    private String homePackage() {
        if (homePkg == null) {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(home,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY));
            homePkg = ri != null && ri.activityInfo != null ? ri.activityInfo.packageName : "";
        }
        return homePkg;
    }

    private boolean isActivity(String pkg, String cls) {
        if (pkg.equals(homePackage())) return true;
        String key = pkg + "/" + cls;
        Boolean cached = activityCache.get(key);
        if (cached != null) return cached;
        boolean result;
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, cls), PackageManager.ComponentInfoFlags.of(0));
            result = true;
        } catch (PackageManager.NameNotFoundException e) {
            result = false;
        }
        if (activityCache.size() > 500) activityCache.clear();
        activityCache.put(key, result);
        return result;
    }

    void onNotificationAccessReady() {
        if (mediaTracker != null) mediaTracker.start();
        NotificationListener l = NotificationListener.get();
        if (l != null) l.rescanOngoing();
        if (prefs != null) ShizukuSupport.apply(this, prefs, true);   // vyskakovací oznámení zase převezme ostrůvek
        if (permissionReminder != null) permissionReminder.onAccessChanged();
    }

    @Override
    public void onMediaChanged(MediaInfo info) {
        boolean wasPlaying = media != null && media.playing;
        if (info != null && info.playing && !info.test) {
            // Animace lemu při hudbě: spuštění přehrávání nebo další skladba.
            String track = info.packageName + "|" + info.title;
            if (prefs != null && prefs.edgeOnMusic && (!wasPlaying || !track.equals(lastTrack))) {
                playEdge(prefs.edgeStyle, 320);
            }
            lastTrack = track;
        }
        if (info != null && info.playing) lastPlayingAt = SystemClock.elapsedRealtime();
        else if (media != null && media.playing) lastPlayingAt = SystemClock.elapsedRealtime();
        media = info;
        if (info != null && info.playing && !info.test) RecentApps.note(this, info.packageName);
        if (testMedia == null && info != null && island != null) island.bindMedia(info);
        StandbyActivity.refresh();
        updateState();
        handler.removeCallbacks(recheck);
        handler.postDelayed(recheck, PAUSE_GRACE + 100);
    }

    void onNotificationPosted(NotifInfo n) {
        forgetTossed(n.key);
        if (!n.test) RecentApps.note(this, n.packageName);   // i když je aplikace vypnutá, ať jde najít
        hlNotification(n);
        if (prefs != null && prefs.enabled && prefs.notifications && prefs.allows(n)) {
            StandbyActivity.notification(n);
        }
        if (!n.test && (!screenOn || isKeyguardLocked()) && prefs != null && prefs.enabled && prefs.notifications
                && prefs.allows(n)) {
            n.picture = null;                     // spořič ani přehled po odemčení obrázek neukazují
            missed.remove(n.key);                 // další zpráva ve stejném vlákně – na konec
            missed.put(n.key, n);
            if (missed.size() > 50) missed.remove(missed.keySet().iterator().next());
        }
        if (island == null || !prefs.enabled || !prefs.notifications || !screenOn) return;
        if (isKeyguardLocked()) return;               // obsah oznámení nepatří na zamčenou obrazovku
        if (!prefs.allows(n) || hiddenInForegroundApp()) return;
        if (prefs.hideInApp && n.packageName.equals(foregroundPkg)) return;
        if (cutout != null && !cutout.portrait) return;   // na šířku je ukazuje systém, po otočení by přišlo podruhé
        if (prefs.hideFullscreen) readFullscreen(0);
        if (fullscreen && prefs.hideFullscreen && !navigationInFront()) return;
        showPopup(n);
    }

    private void showPopup(NotifInfo n) {
        if (n.posted == 0) n.posted = System.currentTimeMillis();   // ukázka
        boolean replacing = popup != null && island.getMode() == Mode.NOTIFICATION;
        if (popup == null) {
            popups.clear();          // nové kolo oznámení
            popupPinned = false;
        }
        if (undoShowing) {           // nabídka Vrátit zpět počká, až oznámení zmizí
            undoShowing = false;
            statusShowing = false;
            handler.removeCallbacks(statusTimeout);
        }
        // Aktualizace stejného oznámení (další zpráva v chatu) nahradí původní, jinak se přidá na konec.
        int same = indexOfPopup(n.key);
        if (same >= 0) popups.remove(same);
        popups.add(n);
        while (popups.size() > MAX_POPUPS) popups.remove(0);
        displayPopup(n, replacing);
        if (replacing) island.wobble();   // nové oznámení, zatímco už jedno svítí
        if (prefs.edgeOnNotif) playEdge(prefs.edgeStyle, 140, n.system ? 0 : prefs.appColorArgb(n.packageName));
    }

    /** Ukáže jedno z oznámení ve frontě (bez přidávání) a obnoví čas do zavření. */
    private void displayPopup(NotifInfo n, boolean replacing) {
        popup = n;
        int index = popups.indexOf(n);
        // Číslováno od nejnovějšího: „1 z 3“ = nejnovější; po zavření přijde na řadu starší.
        island.bindNotification(n, popups.size() - index, popups.size());
        handler.removeCallbacks(popupTimeout);
        if (!popupPinned) handler.postDelayed(popupTimeout, popupMillis());
        updateState();
        if (replacing) {
            island.refreshSize();
            island.replayContent();
        }
    }

    /** Jak dlouho oznámení vydrží. Hláška, že něco nefunguje, přijde jen jednou, tak ať ji stihneš přečíst. */
    private long popupMillis() {
        boolean reminder = popup != null
                && (ShizukuReminder.KEY.equals(popup.key) || PermissionReminder.KEY.equals(popup.key));
        return Math.max(prefs.notifSeconds, reminder ? 12 : 0) * 1000L;
    }

    private int indexOfPopup(String key) {
        for (int i = 0; i < popups.size(); i++) if (popups.get(i).key.equals(key)) return i;
        return -1;
    }

    private void clearPopups() {
        handler.removeCallbacks(popupTimeout);
        popups.clear();
        popup = null;
        popupPinned = false;
    }

    /**
     * Zavře právě ukázané oznámení (v ostrůvku, ne v liště). Když ve frontě zbývá další,
     * ukáže ho – nejdřív starší, jinak novější.
     */
    private void dismissShownPopup() {
        int index = popup == null ? -1 : popups.indexOf(popup);
        if (index < 0 || popups.size() <= 1) {
            dismissPopup();
            return;
        }
        popups.remove(index);
        popupPinned = false;                      // připnuté bylo to zavřené, další se zase zavře samo
        NotifInfo next = popups.get(Math.max(0, index - 1));
        displayPopup(next, true);
    }

    /** Přejetí do strany: podle volby jen zavřít, nebo za chvíli smazat i z lišty. */
    private void tossShownPopup() {
        NotifInfo n = popup;
        if (n == null || !prefs.notifSwipeDelete || SUMMARY_KEY.equals(n.key) || !(n.clearable || n.test)) {
            dismissShownPopup();
            return;
        }
        tossed.add(n);
        dismissShownPopup();         // po posledním z fronty se ukáže nabídka Vrátit zpět
    }

    /** „Smazáno – Vrátit zpět“: klepnutí oznámení vrátí, jinak se po chvíli smažou z lišty. */
    private void offerUndo() {
        if (island == null || !screenOn) {
            commitTossed();
            updateState();
            return;
        }
        int count = tossed.size();
        island.bindStatus(R.drawable.ic_delete, GREY,
                count > 1 ? getString(R.string.notif_deleted_count, count) : getString(R.string.notif_deleted),
                getString(R.string.undo), tone(R.color.island_blue));
        showStatusFor(UNDO_MS);
        undoShowing = true;
    }

    private void commitTossed() {
        undoShowing = false;
        if (tossed.isEmpty()) return;
        List<NotifInfo> list = new ArrayList<>(tossed);
        tossed.clear();
        NotificationListener.delete(list);
    }

    private void undoToss() {
        handler.removeCallbacks(statusTimeout);
        undoShowing = false;
        statusShowing = false;
        List<NotifInfo> back = new ArrayList<>(tossed);
        tossed.clear();
        if (back.isEmpty()) {
            updateState();
            return;
        }
        haptic(HapticFeedbackConstants.CONFIRM);
        java.util.Collections.reverse(back);      // odhazovalo se od nejnovějšího, fronta je od nejstaršího
        clearPopups();
        popups.addAll(back);
        displayPopup(popups.get(popups.size() - 1), false);
    }

    /** Oznámení mezitím zmizelo, nebo v něm přibylo něco nového: už se nemaže ani nevrací. */
    private void forgetTossed(String key) {
        if (!tossed.removeIf(t -> t.key.equals(key))) return;
        if (undoShowing && tossed.isEmpty()) dismissStatus();
    }

    private int edgeStyle;
    private String lastTrack;
    /** Barva aplikace pro právě hrající lem (ARGB), 0 = barva z nastavení. */
    private int edgeAppColor;
    private final Runnable edgeRunnable = () -> {
        if (island == null) return;
        island.setGlowTint(currentEdgeTint());
        island.playGlow(edgeStyle);
    };

    /** Lem oznámení od aplikace s vlastní barvou má její barvu, jinak barvu z nastavení. */
    private int currentEdgeTint() {
        return edgeAppColor != 0 ? edgeAppColor & 0xFFFFFF : edgeTint();
    }

    /** Barva lemu z nastavení (RGB), -1 = původní barvy stylu. */
    private int edgeTint() {
        if (prefs == null || prefs.edgeColorMode == 0) return -1;
        if (prefs.edgeColorMode == 1) return getColor(android.R.color.system_accent1_300) & 0xFFFFFF;   // sytější než barvy ostrůvku, ať je lem vidět
        int i = prefs.edgeColor;
        return IslandGlow.SWATCHES[i >= 0 && i < IslandGlow.SWATCHES.length ? i : 0];
    }

    /** Animovaný lem – chvilku po rozbalení, ať obkreslí už větší ostrůvek. */
    private void playEdge(int style, long delayMs) {
        playEdge(style, delayMs, 0);
    }

    private void playEdge(int style, long delayMs, int appColor) {
        if (style == IslandGlow.OFF || island == null) return;
        edgeStyle = style;
        edgeAppColor = appColor;
        handler.removeCallbacks(edgeRunnable);
        handler.postDelayed(edgeRunnable, delayMs);
    }

    /** Vyzkoušet ve Vzhledu: krátce ukáže název stylu a přehraje lem. */
    void testEdge(int style) {
        if (island == null || style == IslandGlow.OFF) return;
        String[] names = getResources().getStringArray(R.array.edge_styles);
        island.bindStatus(R.drawable.ic_bolt, tone(R.color.island_blue), getString(R.string.edge_title),
                names[style], WHITE);
        presentStatus(IslandGlow.duration(style) + 900);
        playEdge(style, 380);
    }

    void onCallNotification(NotifInfo n) {
        if (island == null) return;
        if (n.callType == NotifInfo.CALL_INCOMING) {
            if (ongoingCall != null && ongoingCall.key.equals(n.key)) ongoingCall = null;
            boolean replacing = incomingCall != null && island.getMode() == Mode.CALL_INCOMING;
            boolean fresh = incomingCall == null || !incomingCall.key.equals(n.key);
            incomingCall = n;
            island.bindIncomingCall(n);
            updateState();
            if (replacing) island.refreshSize();
            if (fresh && prefs.edgeOnCall && prefs.calls) playEdge(prefs.edgeStyle, 140);
            if (fresh && prefs.enabled && prefs.hilight && prefs.hlCalls) {
                HiLight.play(this, HiLight.pulse(HiLight.CALL_GREEN, 0, 1200), HiLight.LEVEL_CALL, 60_000);
            }
        } else {
            if (incomingCall != null && incomingCall.key.equals(n.key)) incomingCall = null;
            boolean isNew = ongoingCall == null || !ongoingCall.key.equals(n.key);
            ongoingCall = n;
            if (isNew) island.bindOngoingCall(n);
            updateState();
        }
    }

    void onLiveNotification(NotifInfo n) {
        if (!n.system && !n.test) RecentApps.note(this, n.packageName);
        if (island == null) return;
        NotifInfo prev = live.put(n.key, n);   // u existujícího klíče zůstává původní pořadí
        if (n.alarm && (prev == null || !prev.alarm) && prefs.edgeOnAlarm) playEdge(prefs.edgeStyle, 200);
        if (n.alarm && (prev == null || !prev.alarm) && prefs.enabled && prefs.hilight && prefs.hlAlarms) {
            HiLight.play(this, HiLight.pulse(HiLight.ALARM_AMBER, 0, 900), HiLight.LEVEL_ALARM, 60_000);
        }
        if (n.alarm && (prev == null || !prev.alarm)) {
            alarmOpen = true;                    // nově zvoní – rozbalit s tlačítky
            handler.removeCallbacks(collapseTimeout);
        }
        // Výběr aplikací: živou aktivitu téhle aplikace hned rozbalit (ne v ní samé, tam ji uživatel vidí).
        if (prev == null && !n.system && !n.alarm && prefs.expandApps.contains(n.packageName) && screenOn
                && !n.packageName.equals(foregroundPkg) && currentLive() == n && !briefWhenLocked(n)) {
            liveExpanded = true;
            scheduleCollapse();
        }
        updateState();
    }

    private final CalendarWatcher.Listener calendarListener = event -> {
        if (event == null) onLiveEnded(CalendarWatcher.KEY);
        else onLiveNotification(event);
    };

    void onLiveEnded(String key) {
        if (live.remove(key) != null) updateState();
    }

    void onNotificationRemoved(String key) {
        missed.remove(key);                       // přečtené nebo zavřené na zamčené obrazovce se nepočítá
        StandbyActivity.notificationRemoved(key);
        forgetTossed(key);
        boolean changed = live.remove(key) != null;
        if (incomingCall != null && key.equals(incomingCall.key)) {
            incomingCall = null;
            changed = true;
        }
        if (ongoingCall != null && key.equals(ongoingCall.key)) {
            ongoingCall = null;
            changed = true;
        }
        int queued = indexOfPopup(key);
        if (queued >= 0) {
            boolean shown = popup != null && key.equals(popup.key);
            if (shown) {
                dismissShownPopup();     // ukáže další z fronty, nebo ostrůvek zavře
                return;
            }
            popups.remove(queued);
            if (popup != null) island.setNotificationCount(popups.size() - popups.indexOf(popup), popups.size());
        }
        if (changed) updateState();
    }

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            boolean wasOn = !torchesOn.isEmpty();
            if (enabled) torchesOn.add(cameraId);
            else torchesOn.remove(cameraId);
            boolean on = !torchesOn.isEmpty();
            if (on == wasOn) return;
            if (on) {
                NotifInfo t = new NotifInfo();
                t.system = true;
                t.key = TORCH_KEY;
                t.packageName = getPackageName();
                t.appName = getString(R.string.torch_title);
                t.appIcon = getDrawable(R.drawable.ic_flashlight);
                t.smallIcon = getDrawable(R.drawable.ic_flashlight);
                t.title = getString(R.string.torch_on);
                t.text = getString(R.string.torch_text);
                live.put(TORCH_KEY, t);
            } else {
                live.remove(TORCH_KEY);
            }
            updateState();
        }

        @Override
        public void onTorchModeUnavailable(String cameraId) {
            if (torchesOn.remove(cameraId) && torchesOn.isEmpty() && live.remove(TORCH_KEY) != null) updateState();
        }
    };

    // ------------------------------------------------------------------ kamera a mikrofon

    private final java.util.Set<String> camerasInUse = new java.util.HashSet<>();
    private boolean micInUse, privacyDemo;

    private final CameraManager.AvailabilityCallback cameraUse = new CameraManager.AvailabilityCallback() {
        @Override
        public void onCameraUnavailable(String cameraId) {
            if (camerasInUse.add(cameraId)) privacyChanged();
        }

        @Override
        public void onCameraAvailable(String cameraId) {
            if (camerasInUse.remove(cameraId)) privacyChanged();
        }
    };

    private final AudioManager.AudioRecordingCallback micUse = new AudioManager.AudioRecordingCallback() {
        @android.annotation.SuppressLint("WrongConstant")   // HOTWORD je skrytý zdroj, v seznamu konstant chybí
        @Override
        public void onRecordingConfigChanged(List<android.media.AudioRecordingConfiguration> configs) {
            boolean inUse = false;
            if (configs != null) {
                for (android.media.AudioRecordingConfiguration c : configs) {
                    if (c.getClientAudioSource() != SOURCE_HOTWORD && !c.isClientSilenced()) inUse = true;
                }
            }
            if (inUse != micInUse) {
                micInUse = inUse;
                privacyChanged();
            }
        }
    };

    private final Runnable showPrivacy = this::refreshPrivacy;

    /**
     * Ukázat až po chvilce: odemčení obličejem nebo krátký test kamery se nepočítá.
     * Zmizí hned, jak kameru i mikrofon všechny aplikace pustí.
     */
    private void privacyChanged() {
        handler.removeCallbacks(showPrivacy);
        boolean inUse = !camerasInUse.isEmpty() || micInUse;
        if (inUse && !live.containsKey(PRIVACY_KEY)) handler.postDelayed(showPrivacy, 1500);
        else refreshPrivacy();
    }

    private void refreshPrivacy() {
        boolean cam = !camerasInUse.isEmpty() || privacyDemo, mic = micInUse;
        if (!cam && !mic) {
            if (live.remove(PRIVACY_KEY) != null) updateState();
            return;
        }
        NotifInfo p = new NotifInfo();
        p.system = true;
        p.lowPriority = true;   // hudba, minutka i navigace mají přednost
        p.key = PRIVACY_KEY;
        p.packageName = getPackageName();
        // Stejné barvy jako systémový indikátor kamery a mikrofonu – nemění se podle tapety.
        int color = getColor(cam ? R.color.island_green : R.color.island_orange);
        int icon = cam ? R.drawable.ic_videocam : R.drawable.ic_mic;
        p.appName = getString(R.string.privacy_title);
        p.appIcon = getDrawable(icon);
        p.smallIcon = getDrawable(icon);
        p.accent = color;
        p.compactValue = "●";
        p.valueColor = color;
        p.title = getString(cam && mic ? R.string.privacy_both : cam ? R.string.privacy_camera : R.string.privacy_mic);
        p.text = getString(R.string.privacy_text);
        live.put(PRIVACY_KEY, p);
        updateState();
    }

    private void demoPrivacy() {
        privacyDemo = true;
        refreshPrivacy();
        handler.postDelayed(() -> {
            privacyDemo = false;
            refreshPrivacy();
        }, 1800);
    }

    // ------------------------------------------------------------------ hotspot

    private int lastHotspot = HOTSPOT_OFF;

    private void onHotspot(int state) {
        if (state != HOTSPOT_ON && state != HOTSPOT_OFF) return;   // zapínání/vypínání – počkat na výsledek
        if (state == lastHotspot) return;
        lastHotspot = state;
        if (prefs.evHotspot) presentHotspot(state == HOTSPOT_ON);
    }

    /** Barva události: pestrá, nebo podle tapety (Vzhled → Barvy). Červená varování se nemění. */
    private int tone(int res) {
        return Palette.get(this, res);
    }

    private void presentHotspot(boolean on) {
        int c = on ? tone(R.color.island_blue) : GREY;
        showStatus(R.drawable.ic_hotspot, c, getString(R.string.st_hotspot),
                getString(on ? R.string.state_on : R.string.state_off), c, STATUS_MS);
    }

    private void turnTorchOff() {
        if (cameraManager == null) return;
        for (String id : new HashSet<>(torchesOn)) {
            try {
                cameraManager.setTorchMode(id, false);
            } catch (Exception e) {
                Log.w(TAG, "Svítilnu nelze vypnout", e);
            }
        }
    }

    // ------------------------------------------------------------------ přehled po odemknutí

    /** Telefon je odemčený: po delší pauze nebo když mezitím něco přišlo, ukázat přehled. */
    private void onUnlocked() {
        if (shizukuReminder != null) shizukuReminder.onUnlocked();
        if (permissionReminder != null) permissionReminder.onUnlocked();
        long away = lockedAt == 0 ? 0 : SystemClock.elapsedRealtime() - lockedAt;
        boolean fresh = lockedAt != 0;
        lockedAt = 0;
        boolean anim = fresh && prefs != null && prefs.unlockAnim;
        if (anim) playUnlockAnim();
        if (prefs != null && prefs.unlockSummary && (!missed.isEmpty() || away >= 60_000)) {
            handler.removeCallbacks(unlockSummary);
            handler.postDelayed(unlockSummary, anim ? UNLOCK_ANIM_MS + 150 : 600);   // až doběhne odemknutí
        } else {
            missed.clear();
        }
    }

    private static final String AMBIENT_KEY = "system-ambient";
    private String lastAmbient;

    /** Pixel rozpoznal skladbu z okolí: na chvíli ji ukaž (jen jednou za skladbu). */
    void onAmbientMusic(NotifInfo src) {
        if (island == null || prefs == null || !prefs.enabled || !prefs.ambientMusic || !screenOn) return;
        if (TextUtils.isEmpty(src.title)) return;
        String id = src.title + "|" + src.text;
        if (id.equals(lastAmbient)) return;
        lastAmbient = id;
        showAmbient(src.title, src.text, src.contentIntent, false);
    }

    void testAmbientMusic() {
        showAmbient(getString(R.string.ambient_sample_title), getString(R.string.ambient_sample_artist), null, true);
    }

    private void showAmbient(CharSequence title, CharSequence text, android.app.PendingIntent open, boolean sample) {
        if (island == null) return;
        NotifInfo n = new NotifInfo();
        n.system = true;
        n.test = sample;
        n.key = AMBIENT_KEY;
        n.packageName = getPackageName();
        n.appName = getString(R.string.ambient_title);
        n.appIcon = getDrawable(R.drawable.ic_music);
        n.icon = getDrawable(R.drawable.ic_music);
        n.title = title;
        n.text = text;
        n.contentIntent = open;
        showPopup(n);
        haptic(HapticFeedbackConstants.CLOCK_TICK, HAPTIC_EVENT);
    }

    /** Tlačítko Vyzkoušet: animace zámku a přehled s ukázkovými oznámeními (schůzka a baterie skutečné). */
    void testUnlockSummary() {
        playUnlockAnim();
        handler.removeCallbacks(unlockSummary);
        handler.postDelayed(() -> showUnlockSummary(true), UNLOCK_ANIM_MS + 150);
    }

    private static final long UNLOCK_ANIM_MS = 1300;

    /** Zavřený zámek se po chvíli otevře a zezelená („Odemčeno“), pak ostrůvek zmizí. */
    private void playUnlockAnim() {
        if (island == null || !prefs.enabled || !screenOn) return;
        island.bindStatus(R.drawable.ic_lock, WHITE, null, "", WHITE);
        presentStatus(UNLOCK_ANIM_MS);
        handler.postDelayed(() -> {
            if (!statusShowing || island.getMode() != Mode.STATUS) return;
            int green = tone(R.color.island_green);
            island.bindStatus(R.drawable.ic_unlock, green, null, getString(R.string.unlocked), green);
            island.refreshSize();
            island.wobble();
        }, 380);
    }

    /** Ukázka síly vibrací po výběru v nastavení (nová hodnota se načte až po uložení). */
    void previewHaptic() {
        handler.postDelayed(() -> haptic(HapticFeedbackConstants.CONFIRM, HAPTIC_ALWAYS), 150);
    }

    private void showUnlockSummary(boolean sample) {
        if (island == null || !screenOn || isKeyguardLocked()) return;
        int count;
        List<String> apps = new ArrayList<>();
        if (sample) {
            count = 3;
            apps.add(getString(R.string.summary_sample_apps));
        } else {
            count = missed.size();
            // Aplikace od nejnovější: „WhatsApp 2 · Gmail“, nejvýš tři.
            LinkedHashMap<String, Integer> byApp = new LinkedHashMap<>();
            List<NotifInfo> list = new ArrayList<>(missed.values());
            for (int i = list.size() - 1; i >= 0; i--) {
                String name = list.get(i).appName != null ? list.get(i).appName.toString() : list.get(i).packageName;
                Integer c = byApp.get(name);
                byApp.put(name, c == null ? 1 : c + 1);
            }
            for (Map.Entry<String, Integer> e : byApp.entrySet()) {
                if (apps.size() == 3) {
                    apps.add(getString(R.string.summary_more));
                    break;
                }
                apps.add(e.getValue() > 1 ? e.getKey() + " " + e.getValue() : e.getKey());
            }
        }
        NotifInfo latest = null;
        for (NotifInfo m : missed.values()) latest = m;
        missed.clear();

        NotifInfo n = new NotifInfo();
        n.system = true;
        n.test = sample;
        n.key = SUMMARY_KEY;
        n.packageName = getPackageName();
        n.appName = getString(R.string.summary_title);
        n.appIcon = getDrawable(R.drawable.ic_unlock);
        n.icon = !sample && latest != null && latest.appIcon != null ? latest.appIcon : getDrawable(R.drawable.ic_unlock);
        n.title = count > 0 ? getResources().getQuantityString(R.plurals.summary_count, count, count)
                : getString(R.string.summary_nothing);
        List<String> lines = new ArrayList<>();
        if (!apps.isEmpty()) lines.add(TextUtils.join(" · ", apps));
        if (prefs.calendar && Permissions.calendar(this)) {
            CalendarWatcher.Next ev = CalendarWatcher.next(this, 12 * 3600_000L);
            if (ev != null) {
                String title = TextUtils.isEmpty(ev.title) ? getString(R.string.summary_event) : ev.title;
                long min = (ev.begin - System.currentTimeMillis() + 59_999) / 60_000;
                lines.add(min < 60 ? getString(R.string.summary_event_in, title, min)
                        : getString(R.string.summary_event_at, title, DateFormat.getTimeFormat(this).format(ev.begin)));
            }
        }
        BatteryManager bm = getSystemService(BatteryManager.class);
        boolean charging = bm != null && bm.isCharging();
        lines.add(getString(charging ? R.string.summary_battery_charging : R.string.summary_battery, batteryLevel()));
        n.text = TextUtils.join("\n", lines);
        if (count > 0) {
            n.actions.add(new NotifInfo.Action(getString(R.string.summary_show), null, () -> {
                dismissShownPopup();
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            }));
        }
        showPopup(n);
        haptic(HapticFeedbackConstants.CLOCK_TICK, HAPTIC_EVENT);
    }

    // ------------------------------------------------------------------ systémové události

    private boolean canShowStatus() {
        return island != null && prefs.system && screenOn;
    }

    private void presentStatus(long durationMs) {
        if (undoShowing) commitTossed();          // jiná hláška nabídku Vrátit zpět nahradila
        showStatusFor(durationMs);
    }

    private void showStatusFor(long durationMs) {
        boolean replacing = statusShowing && island.getMode() == Mode.STATUS;
        statusShowing = true;
        handler.removeCallbacks(statusTimeout);
        handler.postDelayed(statusTimeout, durationMs);
        updateState();
        if (replacing) {
            island.refreshSize();
            island.replayContent();
        }
    }

    private void showStatus(int iconRes, int iconTint, CharSequence label, CharSequence value, int valueColor,
                            long durationMs) {
        if (!canShowStatus()) return;
        island.bindStatus(iconRes, iconTint, label, value, valueColor);
        presentStatus(durationMs);
    }

    private void showStatus(Drawable icon, CharSequence label, CharSequence value, int valueColor, long durationMs) {
        if (!canShowStatus()) return;
        island.bindStatus(icon, label, value, valueColor);
        presentStatus(durationMs);
    }

    private static final int WHITE = 0xFFFFFFFF, GREY = 0xFF9AA0A6;

    private void onRingerMode(int mode) {
        if (!prefs.evRinger) return;
        // Zapnutí Nerušit často přepne i zvonění – ukážeme jen Nerušit.
        if (SystemClock.elapsedRealtime() - lastDndAt < 1500) return;
        presentRinger(mode);
    }

    private void presentRinger(int mode) {
        int icon, color;
        String value;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            icon = R.drawable.ic_bell_off;
            color = getColor(R.color.island_red);
            value = getString(R.string.ringer_silent);
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            icon = R.drawable.ic_vibrate;
            color = tone(R.color.island_orange);
            value = getString(R.string.ringer_vibrate);
        } else {
            icon = R.drawable.ic_bell;
            color = WHITE;
            value = getString(R.string.ringer_normal);
        }
        showStatus(icon, color, null, value, color, STATUS_MS);
        haptic(HapticFeedbackConstants.CLOCK_TICK, HAPTIC_EVENT);
    }

    private int dndState() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return 0;
        int f = nm.getCurrentInterruptionFilter();
        return f == NotificationManager.INTERRUPTION_FILTER_ALL || f == NotificationManager.INTERRUPTION_FILTER_UNKNOWN
                ? 0 : 1;
    }

    private void onDndChanged() {
        int s = dndState();
        if (s == lastDnd) return;          // např. jen změna z „Priorita“ na „Jen budíky“
        lastDnd = s;
        lastDndAt = SystemClock.elapsedRealtime();
        if (prefs.evDnd) presentDnd(s == 1);
    }

    private void presentDnd(boolean on) {
        int c = on ? tone(R.color.island_purple) : WHITE;
        showStatus(R.drawable.ic_dnd, c, getString(R.string.st_dnd),
                getString(on ? R.string.state_on : R.string.state_off), c, STATUS_MS);
        haptic(HapticFeedbackConstants.CLOCK_TICK, HAPTIC_EVENT);
    }

    private void presentAirplane(boolean on) {
        int c = on ? tone(R.color.island_orange) : WHITE;
        showStatus(R.drawable.ic_airplane, c, getString(R.string.st_airplane),
                getString(on ? R.string.state_on : R.string.state_off), c, STATUS_MS);
    }

    private int batteryLevel() {
        BatteryManager bm = getSystemService(BatteryManager.class);
        return bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : 0;
    }

    private void onBattery(Intent intent, boolean initial) {
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        if (raw < 0 || scale <= 0) return;
        int level = Math.round(raw * 100f / scale);
        boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

        boolean full = plugged && (status == BatteryManager.BATTERY_STATUS_FULL || level >= 100);
        // „Nabito“ jen když se baterie dobila na nabíječce, ne při připojení k už plné baterii.
        boolean wasFull = batteryFull, wasPlugged = batteryPlugged, known = batteryKnown;
        batteryFull = full;
        batteryPlugged = plugged;
        batteryKnown = true;
        if (!initial && known && wasPlugged && full && !wasFull && prefs.evBatteryFull) presentBatteryFull(level);

        int prev = lastBatteryLevel;
        lastBatteryLevel = level;
        if (initial || plugged || prev < 0 || level >= prev || !prefs.evBatteryLow) return;
        for (int threshold : new int[]{20, 10, 5}) {
            if (prev > threshold && level <= threshold) {
                presentBatteryLow(level);
                break;
            }
        }
    }

    private void presentBatteryLow(int level) {
        int red = getColor(R.color.island_red);
        showStatus(R.drawable.ic_battery_alert, red, getString(R.string.battery_low),
                getString(R.string.battery_level, level), red, 4000);
        haptic(HapticFeedbackConstants.REJECT, HAPTIC_EVENT);
    }

    private void presentBatteryFull(int level) {
        int green = tone(R.color.island_green);
        showStatus(R.drawable.ic_battery_full, green, getString(R.string.st_full),
                getString(R.string.battery_level, level), green, 3000);
        haptic(HapticFeedbackConstants.CONFIRM, HAPTIC_CHARGING);
    }

    private void presentUnplugged(int level) {
        showStatus(R.drawable.ic_power_plug, WHITE, getString(R.string.st_unplugged),
                getString(R.string.battery_level, level), WHITE, STATUS_MS);
    }

    private void onPackageAdded(Intent intent) {
        if (!prefs.evApps) return;
        Uri data = intent.getData();
        String pkg = data != null ? data.getSchemeSpecificPart() : null;
        if (pkg == null || pkg.equals(getPackageName())) return;
        // Jen aplikace s ikonou na ploše – ne knihovny a služby, které se aktualizují na pozadí.
        if (getPackageManager().getLaunchIntentForPackage(pkg) == null) return;
        presentApp(pkg, intent.getBooleanExtra(Intent.EXTRA_REPLACING, false));
    }

    private void presentApp(String pkg, boolean update) {
        Drawable icon;
        try {
            icon = getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }
        showStatus(icon, appLabel(pkg), getString(update ? R.string.st_app_updated : R.string.st_app_installed),
                tone(R.color.island_green), 3000);
    }

    // Wi-Fi a VPN: hlásí se jen ustálená změna, ne krátké přepnutí sítě.

    private final ConnectivityManager.NetworkCallback wifiCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            if (wifiNets.add(network) && wifiNets.size() == 1) onNetworkChanged(true);
        }

        @Override
        public void onLost(Network network) {
            if (wifiNets.remove(network) && wifiNets.isEmpty()) onNetworkChanged(true);
        }
    };

    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            if (vpnNets.add(network) && vpnNets.size() == 1) onNetworkChanged(false);
        }

        @Override
        public void onLost(Network network) {
            if (vpnNets.remove(network) && vpnNets.isEmpty()) onNetworkChanged(false);
        }
    };

    private final Runnable wifiSettle = () -> settleNetwork(true);
    private final Runnable vpnSettle = () -> settleNetwork(false);

    private void registerNetworkCallbacks() {
        connectivity = getSystemService(ConnectivityManager.class);
        if (connectivity == null) return;
        networkSince = SystemClock.elapsedRealtime();
        try {
            connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifiCallback, handler);
            connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), vpnCallback, handler);
            networkCallbacksRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze sledovat sítě", e);
        }
    }

    private void onNetworkChanged(boolean wifi) {
        Runnable settle = wifi ? wifiSettle : vpnSettle;
        boolean up = !(wifi ? wifiNets : vpnNets).isEmpty();
        handler.removeCallbacks(settle);
        // Hned po spuštění přijde aktuální stav – to není změna.
        if (SystemClock.elapsedRealtime() - networkSince < 2000) {
            if (wifi) wifiShown = up;
            else vpnShown = up;
            return;
        }
        if (up) settle.run();
        else handler.postDelayed(settle, NETWORK_SETTLE);
    }

    private void settleNetwork(boolean wifi) {
        boolean up = !(wifi ? wifiNets : vpnNets).isEmpty();
        if (up == (wifi ? wifiShown : vpnShown)) return;
        if (wifi) wifiShown = up;
        else vpnShown = up;
        // Při zapnutí režimu letadlo by Wi-Fi a VPN jen opakovaly to samé.
        if (SystemClock.elapsedRealtime() - lastAirplaneAt < 8000) return;
        if (wifi ? prefs.evWifi : prefs.evVpn) presentNetwork(wifi, up);
    }

    private void presentNetwork(boolean wifi, boolean up) {
        int on = tone(wifi ? R.color.island_blue : R.color.island_green);
        int icon = wifi ? (up ? R.drawable.ic_wifi : R.drawable.ic_wifi_off) : R.drawable.ic_vpn;
        showStatus(icon, up ? on : GREY, getString(wifi ? R.string.st_wifi : R.string.st_vpn),
                getString(up ? R.string.st_connected : R.string.st_disconnected), up ? on : GREY, STATUS_MS);
    }

    // ------------------------------------------------------------------ sluchátka a Bluetooth

    private final BluetoothWatcher.Listener btListener = new BluetoothWatcher.Listener() {
        @Override
        public void onConnected(BluetoothWatcher.Info d) {
            if (prefs.bluetooth) presentBluetooth(d, true, false, 3200);
        }

        @Override
        public void onDisconnected(BluetoothWatcher.Info d) {
            if (prefs.bluetooth) presentBluetooth(d, false, false, STATUS_MS);
        }

        @Override
        public void onBattery(BluetoothWatcher.Info d, int level, boolean low) {
            if (!prefs.bluetooth) return;
            // Baterie většinou přijde chvíli po připojení – doplní se do právě ukázané pilulky.
            boolean showing = statusShowing && !undoShowing && island != null && island.getMode() == Mode.STATUS
                    && d.address.equals(btShowing);
            if (showing || low) presentBluetooth(d, true, low && !showing, low ? 3200 : STATUS_MS);
        }
    };

    /** @param low upozornění na slabou baterii sluchátek („Slabá 20 %“) */
    private void presentBluetooth(BluetoothWatcher.Info d, boolean connected, boolean low, long durationMs) {
        if (island == null || !screenOn) return;
        int blue = tone(R.color.island_blue);
        CharSequence value;
        int color;
        if (!connected) {
            value = getString(R.string.st_disconnected);
            color = GREY;
        } else if (d.battery >= 0) {
            value = getString(low ? R.string.bt_low : R.string.battery_level, d.battery);
            color = d.battery <= 20 ? getColor(R.color.island_orange) : tone(R.color.island_green);
        } else {
            value = getString(R.string.st_connected);
            color = blue;
        }
        island.bindStatus(d.icon, connected ? blue : GREY, d.name, value, color);
        presentStatus(durationMs);
        btShowing = connected ? d.address : null;
    }

    /** Ukázka: připojení sluchátek a za chvíli jejich baterie. */
    void testBluetooth() {
        BluetoothWatcher.Info d = new BluetoothWatcher.Info("test", getString(R.string.test_bt_name),
                R.drawable.ic_headphones);
        presentBluetooth(d, true, false, 3200);
        handler.postDelayed(() -> {
            d.battery = 85;
            if (statusShowing && "test".equals(btShowing)) presentBluetooth(d, true, false, STATUS_MS);
        }, 1300);
    }

    // ------------------------------------------------------------------ nabíjení

    // ------------------------------------------------------------------ spořič při nabíjení

    /** Spořič se otevřel, schoval nebo zavřel: ostrůvek nahoře se podle toho schová nebo vrátí. */
    void onStandbyChanged() {
        updateState();
    }

    /** Hudba pro spořič: stejná jako v ostrůvku (i ukázková, bez aplikací, které ostrůvek nemá ukazovat). */
    MediaInfo standbyMedia() {
        MediaInfo mi = currentMedia();
        return prefs != null && mi != null && mediaVisible(mi) ? mi : null;
    }

    /**
     * Zhasnutý nebo zamčený telefon na nabíječce (nebo se právě spustil systémový spořič): otevřít náš spořič.
     * Displejem dolů nikdy; u volby „Jen ve stojánku“ ne naplocho na stole. Při hovoru a zvonícím budíku nic.
     */
    private final Runnable standbyCheck = () -> {
        if (!standbyAllowed()) return;
        StandbyActivity.checkPose(this, pose -> {
            Log.d(TAG, "spořič: poloha=" + pose + " kdy=" + (prefs != null ? prefs.standbyWhen : -1));
            if (pose == StandbyActivity.POSE_FACE_DOWN) return;
            if (prefs == null || prefs.standbyWhen == StandbyActivity.WHEN_STAND && pose == StandbyActivity.POSE_FLAT) return;
            if (standbyAllowed()) launchStandby(false, pose);   // mezitím jsi ho mohl odemknout nebo odpojit
        });
    };

    /**
     * Náš spořič obrazovky se spustil (i jako náhled, kdy Android zprávu o spořiči nepošle):
     * stejně jako u jiného spořiče přes něj otevřít plný spořič, když telefon nabíjíš.
     */
    void ourDreamStarted() {
        ourDream = true;
        handler.removeCallbacks(standbyCheck);
        handler.postDelayed(standbyCheck, 800);
    }

    /**
     * Náš spořič obrazovky skončil (náhled zprávu o konci také nepošle). Zvlášť od zpráv Androidu:
     * když ho vystřídá jiný spořič (Pixel ve tmě pouští vlastní hodiny), ten pořád běží.
     */
    void ourDreamStopped() {
        ourDream = false;
    }

    /** Běží teď nějaký spořič obrazovky (náš, Pixelu nebo hodiny při slabém světle)? */
    boolean dreamingNow() {
        return dreaming || ourDream;
    }

    private boolean standbyAllowed() {
        if (prefs == null || !prefs.enabled || !prefs.standby || !batteryPlugged || StandbyActivity.open()) return false;
        if (screenOn && !dreamingNow() && !isKeyguardLocked()) return false;   // telefon právě používáš
        if (incomingCall != null || ongoingCall != null) return false;
        for (NotifInfo n : live.values()) if (n.alarm) return false;
        return true;
    }

    private void launchStandby(boolean test, int pose) {
        if (StandbyActivity.open()) return;
        try {
            startActivity(new Intent(this, StandbyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(StandbyActivity.EXTRA_TEST, test)
                    .putExtra(StandbyActivity.EXTRA_POSE, pose));
        } catch (Exception e) {
            Log.w(TAG, "spořič se neotevřel", e);
        }
    }

    // ------------------------------------------------------------------ zadní světlo (HiLight)

    /** Hovor přijatý nebo odmítnutý, budík vypnutý: zadní světlo hned zhasne. */
    private void hlSync() {
        if (HiLight.playing(HiLight.LEVEL_CALL) && incomingCall == null) HiLight.stop(HiLight.LEVEL_CALL);
        if (HiLight.playing(HiLight.LEVEL_ALARM)) {
            boolean ringing = false;
            for (NotifInfo n : live.values()) ringing |= n.alarm;
            if (!ringing) HiLight.stop(HiLight.LEVEL_ALARM);
        }
    }

    /** V noci (hodiny podle „Jinak v noci“) zadní světlo u oznámení a nabíjení mlčí. */
    private boolean hlNight() {
        if (prefs == null || !prefs.hlNight) return false;
        int h = java.time.LocalTime.now().getHour();
        return prefs.nightFrom > prefs.nightTo ? h >= prefs.nightFrom || h < prefs.nightTo
                : h >= prefs.nightFrom && h < prefs.nightTo;
    }

    /** Oznámení: krátce bliknout barvou aplikace, ale jen když telefon zrovna nepoužíváš. */
    private void hlNotification(NotifInfo n) {
        if (prefs == null || !prefs.enabled || !prefs.hilight || !prefs.hlNotif || n.test || n.system) return;
        if (!prefs.allows(n)) return;     // co nesmí do ostrůvku, nebliká ani vzadu
        if (screenOn && !isKeyguardLocked()) return;            // displej svítí a je odemčený: vidíš ho
        if (hlNight()) return;
        int color = prefs.appColorArgb(n.packageName);
        if (color == 0) color = n.color;
        if (color == 0) color = getColor(android.R.color.system_accent1_300);
        HiLight.play(this, HiLight.notification(prefs.hlFx, HiLight.vivid(color), false), HiLight.LEVEL_NOTIF, 4000);
    }

    private void hlDebug(String what) {
        if ("off".equals(what)) {
            HiLight.stopAll();
            return;
        }
        int accent = HiLight.vivid(getColor(android.R.color.system_accent1_300));
        HiLight.Effect e = "comet".equals(what) ? HiLight.notification(HiLight.FX_COMET, accent, true)
                : "rainbow".equals(what) ? HiLight.notification(HiLight.FX_RAINBOW, accent, true)
                : "battery".equals(what) ? HiLight.battery(batteryLevel())
                : "call".equals(what) ? HiLight.pulse(HiLight.CALL_GREEN, 0, 1200)
                : HiLight.notification(HiLight.FX_PULSE, accent, true);
        HiLight.play(this, e, HiLight.LEVEL_TEST, 8000);
    }

    /** Připojená nabíječka: kolik diod z osmi svítí, tolik je nabito. */
    private final Runnable hlCharging = () -> {
        if (prefs == null || !prefs.enabled || !prefs.hilight || !prefs.hlCharging || hlNight()) return;
        int level = batteryLevel();
        HiLight.play(this, HiLight.battery(level), HiLight.LEVEL_CHARGING, 5000);
    };

    private void showCharging(boolean test) {
        if (island == null || (!test && (!prefs.charging || !screenOn))) return;
        island.bindCharging(batteryLevel());
        charging = true;
        handler.removeCallbacks(chargingTimeout);
        handler.postDelayed(chargingTimeout, 3500);
        handler.removeCallbacks(chargeEstimate);
        chargeEstimateTries = 0;
        if (test) {
            handler.postDelayed(() -> {
                if (charging) island.setChargingLabel(fullAt(System.currentTimeMillis() + 85 * 60_000L));
            }, 1300);
        } else {
            handler.postDelayed(chargeEstimate, 500);
        }
        updateState();
        haptic(HapticFeedbackConstants.CONFIRM, HAPTIC_CHARGING);
        if (prefs.edgeOnCharging) playEdge(prefs.edgeStyle, 140);
    }

    private String fullAt(long wallTime) {
        return getString(R.string.charging_full_at, DateFormat.getTimeFormat(this).format(new Date(wallTime)));
    }

    /** Systém odhad času do nabití spočítá až chvíli po připojení – zkusíme to několikrát. */
    private final Runnable chargeEstimate = new Runnable() {
        @Override
        public void run() {
            if (!charging || island == null) return;
            BatteryManager bm = getSystemService(BatteryManager.class);
            // Pozastavené nabíjení (ochrana baterie) vrací skoro nulový zbytek – „Nabito v teď“ by mátlo.
            long ms = bm != null && bm.isCharging() ? bm.computeChargeTimeRemaining() : -1;
            if (ms >= 60_000) {
                island.setChargingLabel(fullAt(System.currentTimeMillis() + ms));
                handler.removeCallbacks(chargingTimeout);
                handler.postDelayed(chargingTimeout, 3000);   // ať je čas si ho přečíst
            } else if (++chargeEstimateTries < 5) {
                handler.postDelayed(this, 700);
            }
        }
    };

    // ------------------------------------------------------------------ nezhasínat displej

    private final Runnable awakeEnd = this::stopKeepAwake;

    /** Krok Nezhasínat displej: -1 vypnuto, jinak index do AWAKE_STEPS. */
    int keepAwakeStep() {
        return awakeStep;
    }

    /** Kdy Nezhasínat skončí (System.currentTimeMillis), Long.MAX_VALUE = bez omezení, 0 = vypnuto. */
    long keepAwakeUntil() {
        return awakeStep < 0 ? 0 : awakeUntil;
    }

    /** Dlaždice: každé klepnutí prodlouží čas, po „bez omezení“ další klepnutí vypne. */
    void cycleKeepAwake() {
        int next = awakeStep + 1;
        if (next >= AWAKE_STEPS.length) stopKeepAwake();
        else startKeepAwake(next);
    }

    void startKeepAwake(int step) {
        long dur = AWAKE_STEPS[step];
        applyKeepAwake(step, dur == Long.MAX_VALUE ? Long.MAX_VALUE : System.currentTimeMillis() + dur, true);
    }

    /** Uložený stav Nezhasínat – zvlášť od nastavení, ať zápis nespouští přepočet ostrůvku ani se nezálohuje. */
    private SharedPreferences awakeStore() {
        return getSharedPreferences("keep_awake", MODE_PRIVATE);
    }

    /**
     * Po aktualizaci aplikace (nebo když ji systém restartuje) pokračovat v Nezhasínat, pokud ještě neuplynulo.
     * Při zhasnutém displeji ne – zhasnutí je povel „už nepotřebuju svítit“.
     */
    private void restoreKeepAwake() {
        SharedPreferences s = awakeStore();
        int step = s.getInt("step", -1);
        long until = s.getLong("until", 0);
        long paused = s.getLong("paused", 0);
        boolean valid = step >= 0 && step < AWAKE_STEPS.length
                && (until == Long.MAX_VALUE || until > System.currentTimeMillis() + 1000)
                && (paused == 0 || System.currentTimeMillis() - paused < 120_000);
        // Na zamčené obrazovce (i se spořičem, který se počítá jako rozsvícený displej) neobnovovat:
        // zámek displeje by jinak držel rozsvícený zamčený telefon.
        if (valid && screenOn && island != null && !isKeyguardLocked()) applyKeepAwake(step, until, false);
        else if (step >= 0) s.edit().clear().apply();
    }

    private void applyKeepAwake(int step, long until, boolean feedback) {
        awakeStep = step;
        awakeUntil = until;
        boolean unlimited = until == Long.MAX_VALUE;
        setKeepScreenOn(true);
        handler.removeCallbacks(awakeEnd);
        if (!unlimited) handler.postDelayed(awakeEnd, Math.max(0, until - System.currentTimeMillis()));
        awakeStore().edit().putInt("step", step).putLong("until", until).remove("paused").apply();

        NotifInfo a = new NotifInfo();
        a.system = true;
        a.lowPriority = true;
        a.key = AWAKE_KEY;
        a.packageName = getPackageName();
        a.appName = getString(R.string.awake_title);
        a.appIcon = getDrawable(R.drawable.ic_coffee);
        a.smallIcon = getDrawable(R.drawable.ic_coffee);
        a.title = getString(unlimited ? R.string.awake_unlimited : R.string.awake_on);
        a.text = getString(R.string.awake_text);
        if (!unlimited) {
            a.chrono = true;
            a.chronoCountDown = true;
            a.when = awakeUntil;
        }
        live.put(AWAKE_KEY, a);
        updateState();
        if (feedback) haptic(HapticFeedbackConstants.CONFIRM);
        refreshAwakeTile();
    }

    void stopKeepAwake() {
        if (awakeStep < 0) return;
        awakeStep = -1;
        awakeStore().edit().clear().apply();
        handler.removeCallbacks(awakeEnd);
        setKeepScreenOn(false);
        live.remove(AWAKE_KEY);
        updateState();
        refreshAwakeTile();
    }

    private PowerManager.WakeLock screenLock;

    /**
     * Příznak okna ostrůvku platí, jen když je ostrůvek vidět – ve schované aplikaci nebo nastavení by
     * displej zhasl. Proto navíc zámek displeje: ten drží i bez ostrůvku (a firemní pravidla ho neruší).
     */
    @SuppressWarnings("deprecation")
    private void holdScreen(boolean on) {
        if (on) {
            if (screenLock == null) {
                PowerManager pm = getSystemService(PowerManager.class);
                if (pm == null) return;
                screenLock = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "DynamicIsland:awake");
                screenLock.setReferenceCounted(false);
            }
            long left = awakeUntil == Long.MAX_VALUE ? 24 * 3600_000L : awakeUntil - System.currentTimeMillis();
            screenLock.acquire(Math.max(1000, left));
        } else if (screenLock != null && screenLock.isHeld()) {
            screenLock.release();
        }
    }

    private void setKeepScreenOn(boolean on) {
        holdScreen(on);
        if (lp == null) return;
        if (on) lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (attached) {
            try {
                wm.updateViewLayout(island, lp);
            } catch (RuntimeException e) {
                Log.w(TAG, "updateViewLayout(keepScreenOn)", e);
            }
        }
    }

    private void refreshAwakeTile() {
        try {
            TileService.requestListeningState(this, new ComponentName(this, KeepAwakeTileService.class));
        } catch (RuntimeException ignored) {
        }
    }

    // ------------------------------------------------------------------ gesta

    @Override
    public void onIslandTap(Mode mode) {
        if (emptyGesture(mode, Gestures.TAP)) return;
        switch (mode) {
            case MEDIA_COMPACT:
                mediaExpanded = true;
                scheduleCollapse();
                haptic(HapticFeedbackConstants.CONTEXT_CLICK);
                updateState();
                break;
            case MEDIA_EXPANDED:
                openMediaApp(currentMedia());
                collapseMedia();
                break;
            case NOTIFICATION:
                NotifInfo n = popup;
                if (n != null && SUMMARY_KEY.equals(n.key)) {
                    dismissShownPopup();
                    if (!n.actions.isEmpty()) performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                    break;
                }
                if (n != null && ShizukuReminder.KEY.equals(n.key)) {
                    openShizuku();
                    break;
                }
                if (n != null && PermissionReminder.KEY.equals(n.key) && permissionFix != null) {
                    permissionFix.run();
                    break;
                }
                if (n != null && !n.test) {
                    sendPending(n.contentIntent);
                    if (n.autoCancel) NotificationListener.cancel(n.key);
                }
                dismissPopup();
                break;
            case DAY:
                collapseDay();
                break;
            case CHARGING:
                charging = false;
                handler.removeCallbacks(chargingTimeout);
                updateState();
                break;
            case CALL_COMPACT:
                if (ongoingCall != null) sendPendingDirect(ongoingCall.contentIntent);
                break;
            case CALL_INCOMING:
                if (incomingCall != null) sendPendingDirect(incomingCall.contentIntent);
                break;
            case LIVE_COMPACT: {
                NotifInfo lv = currentLive();
                if (lv != null && TORCH_KEY.equals(lv.key)) {
                    turnTorchOff();
                    haptic(HapticFeedbackConstants.CONFIRM);
                } else if (lv != null && AWAKE_KEY.equals(lv.key)) {
                    stopKeepAwake();
                    haptic(HapticFeedbackConstants.CONFIRM);
                } else if (briefWhenLocked(lv)) {
                    haptic(HapticFeedbackConstants.CONTEXT_CLICK);
                    try {
                        startActivity(UnlockActivity.forLive(this, lv.key));   // podrobnosti až po odemčení
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Odemknutí nejde vyvolat", e);
                    }
                } else {
                    liveExpanded = true;
                    scheduleCollapse();
                    haptic(HapticFeedbackConstants.CONTEXT_CLICK);
                    updateState();
                }
                break;
            }
            case LIVE_EXPANDED: {
                NotifInfo lv = currentLive();
                if (lv != null && !lv.test && !lv.system) sendPending(lv.contentIntent);
                if (lv != null && TORCH_KEY.equals(lv.key)) turnTorchOff();
                if (lv != null && AWAKE_KEY.equals(lv.key)) stopKeepAwake();
                if (lv != null && PIN_KEY.equals(lv.key)) showPin();
                collapseLive();
                break;
            }
            case STATUS:
                if (undoShowing) undoToss();
                else dismissStatus();
                break;
            case VOLUME: {
                // Klepnutí otevře systémový panel hlasitosti (výstup zvuku, další hlasitosti).
                hideVolume();
                AudioManager am = getSystemService(AudioManager.class);
                if (am != null) am.adjustStreamVolume(volumeStream(), AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
                break;
            }
            default:
                break;
        }
    }

    @Override
    public void onIslandLongPress(Mode mode) {
        if (emptyGesture(mode, Gestures.LONG)) return;
        switch (mode) {
            case MEDIA_COMPACT:
            case MEDIA_EXPANDED:
                openMediaApp(currentMedia());
                collapseMedia();
                break;
            case NOTIFICATION:
                popupPinned = true;                      // připnout, dokud ho uživatel nezavře
                handler.removeCallbacks(popupTimeout);
                break;
            case LIVE_COMPACT:
            case LIVE_EXPANDED: {
                NotifInfo lv = currentLive();
                if (lv != null && !lv.test && !lv.system) sendPending(lv.contentIntent);
                if (lv != null && PIN_KEY.equals(lv.key)) showPin();
                collapseLive();
                break;
            }
            default:
                break;
        }
    }

    @Override
    public void onIslandSwipe(Mode mode, boolean up) {
        if (!up && emptyGesture(mode, Gestures.DOWN)) return;
        switch (mode) {
            case MEDIA_COMPACT:
                if (!up) {
                    mediaExpanded = true;
                    scheduleCollapse();
                    haptic(HapticFeedbackConstants.CONTEXT_CLICK);
                    updateState();
                }
                break;
            case MEDIA_EXPANDED:
                if (up) collapseMedia();
                break;
            case NOTIFICATION:
                if (up) {                                // pryč se vším, v liště oznámení zůstanou
                    haptic(HapticFeedbackConstants.GESTURE_END);
                    dismissPopup();
                }
                break;
            case CHARGING:
                if (up) {
                    charging = false;
                    updateState();
                }
                break;
            case LIVE_COMPACT:
                if (!up) onIslandTap(mode);
                break;
            case LIVE_EXPANDED:
                if (up) collapseLive();
                break;
            case DAY:
                if (up) collapseDay();
                break;
            case STATUS:
                if (up) dismissStatus();
                break;
            case VOLUME:
                if (up) hideVolume();
                break;
            default:
                break;
        }
    }

    @Override
    public void onIslandSwipeSide(Mode mode, boolean toLeft) {
        if (emptyGesture(mode, toLeft ? Gestures.LEFT : Gestures.RIGHT)) return;
        if (mode == Mode.NOTIFICATION) {
            haptic(HapticFeedbackConstants.GESTURE_END);
            tossShownPopup();                            // jen tohle; když čekají další, ukáže se následující
            return;
        }
        if (mode == Mode.STATUS || mode == Mode.CHARGING) {
            onIslandSwipe(mode, true);                   // krátkou hlášku zavře přejetí kamkoli
            return;
        }
        if (mode != Mode.MEDIA_COMPACT && mode != Mode.MEDIA_EXPANDED) return;
        onMediaCommand(toLeft ? IslandView.CMD_NEXT : IslandView.CMD_PREV);
        haptic(HapticFeedbackConstants.GESTURE_END);
    }

    @Override
    public void onIslandDoubleTap(Mode mode) {
        emptyGesture(mode, Gestures.DOUBLE);
    }

    // ------------------------------------------------------------------ vlastní gesta

    /** Gesto na prázdném ostrůvku: provede akci, kterou si uživatel vybral. @return true = obslouženo */
    private boolean emptyGesture(Mode mode, String key) {
        if (mode != Mode.HIDDEN && mode != Mode.IDLE) return false;
        if (!prefs.gesturesActive || !nothingToShow) return false;
        runGestureAction(prefs.gesture(key));
        return true;
    }

    /** Provede akci gesta (i pro tlačítko Vyzkoušet v nastavení). */
    void runGestureAction(String action) {
        if (Gestures.NONE.equals(action)) return;
        haptic(HapticFeedbackConstants.CONFIRM);
        if (action.startsWith(Gestures.APP_PREFIX)) {
            Intent i = getPackageManager().getLaunchIntentForPackage(action.substring(Gestures.APP_PREFIX.length()));
            if (i != null) startFromIsland(i);
            return;
        }
        switch (action) {
            case Gestures.DAY:
                showDay(false);
                break;
            case Gestures.NOTIFICATIONS:
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                break;
            case Gestures.QUICK:
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                break;
            case Gestures.TORCH:
                toggleTorch();
                break;
            case Gestures.PLAY:
                mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;
            case Gestures.NEXT:
                mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case Gestures.PREV:
                mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            case Gestures.SCREENSHOT:
                // Chvilku počkat, ať na snímku není rozpracovaná animace ostrůvku.
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 250);
                break;
            case Gestures.LOCK:
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                break;
            case Gestures.AWAKE:
                cycleKeepAwake();
                break;
            case Gestures.RECENTS:
                performGlobalAction(GLOBAL_ACTION_RECENTS);
                break;
            case Gestures.CAMERA:
                startFromIsland(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ přehled dne

    /** Otevře Přehled dne. @param sample ukázkové události, ať je v nastavení co vidět */
    void showDay(boolean sample) {
        if (island == null || !prefs.enabled || !screenOn || isKeyguardLocked()) return;
        daySample = sample;
        dayShown = true;
        island.bindDay(DayInfo.load(this, prefs, sample), true);
        scheduleDayCollapse();
        scheduleDayTick();
        updateState();
    }

    /** Tlačítko Vyzkoušet: skutečný den, a když na něm nic není, ukázkový. */
    void testDay() {
        showDay(DayInfo.load(this, prefs, false).isEmpty());
    }

    /** Je víc ke čtení než u přehrávače, proto zůstane otevřený nejméně 10 vteřin. */
    private void scheduleDayCollapse() {
        handler.removeCallbacks(collapseTimeout);
        if (prefs.expandedSeconds >= Prefs.EXPANDED_NEVER) return;
        handler.postDelayed(collapseTimeout, Math.max(DAY_MIN_MS, prefs.expandedSeconds * 1000L));
    }

    /** S každou novou minutou se posune čas, osa i „za 50 min“. */
    private void scheduleDayTick() {
        handler.removeCallbacks(dayTick);
        handler.postDelayed(dayTick, 60_000 - System.currentTimeMillis() % 60_000 + 50);
    }

    private void refreshDay() {
        if (!dayShown || island == null) return;
        island.bindDay(DayInfo.load(this, prefs, daySample), false);
        scheduleDayTick();
    }

    private void collapseDay() {
        handler.removeCallbacks(collapseTimeout);
        handler.removeCallbacks(dayTick);
        dayShown = false;
        updateState();
    }

    @Override
    public void onDayItem(DayInfo.Item item) {
        haptic(HapticFeedbackConstants.CONTEXT_CLICK);
        collapseDay();
        if (item == null) {
            startFromIsland(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon()
                    .appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build()));
        } else if (item.pending != null) {
            sendPending(item.pending);
        } else if (item.view != null) {          // ukázková událost nikam nevede
            startFromIsland(item.view);
        }
    }

    @Override
    public void onDayNotifications() {
        haptic(HapticFeedbackConstants.CONTEXT_CLICK);
        collapseDay();
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    private void startFromIsland(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(isKeyguardLocked() ? UnlockActivity.forIntent(this, i) : i);
        } catch (RuntimeException e) {
            Log.w(TAG, "Gesto: aplikaci nejde otevřít", e);
        }
    }

    /** Hudba bez ohledu na to, jestli ji ostrůvek zrovna ukazuje – pokračuje i poslední pozastavená. */
    private void mediaKey(int code) {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return;
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
    }

    private void toggleTorch() {
        if (cameraManager == null) return;
        if (!torchesOn.isEmpty()) {
            turnTorchOff();
            return;
        }
        try {
            for (String id : cameraManager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics ch = cameraManager.getCameraCharacteristics(id);
                Boolean flash = ch.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = ch.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null
                        && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK) {
                    cameraManager.setTorchMode(id, true);
                    return;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Svítilnu nelze zapnout", e);
        }
    }

    @Override
    public void onOutsideTouch(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED) collapseMedia();
        if (mode == Mode.LIVE_EXPANDED) collapseLive();
        if (mode == Mode.DAY) collapseDay();
    }

    @Override
    public void onUserInteraction(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED || mode == Mode.LIVE_EXPANDED) scheduleCollapse();
        if (mode == Mode.DAY) scheduleDayCollapse();
        if (mode == Mode.NOTIFICATION && handler.hasCallbacks(popupTimeout)) {
            handler.removeCallbacks(popupTimeout);
            handler.postDelayed(popupTimeout, popupMillis());
        }
    }

    // ------------------------------------------------------------------ hlasitost v ostrůvku

    /**
     * Tlačítka hlasitosti: když je zapnutá Hlasitost v ostrůvku a ostrůvek je teď vidět, změní hlasitost
     * sám a místo systémového panelu ukáže proužek. Jinak (zamčeno, hovor, Fotoaparát, skrytý ostrůvek)
     * je pustí dál a vše funguje jako bez ostrůvku. Ostatních kláves si nevšímá.
     */
    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null || !volumeAllowed(am)) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            am.adjustStreamVolume(volumeStream(), code == KeyEvent.KEYCODE_VOLUME_UP
                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
            showVolume(am);
        }
        return true;
    }

    private boolean volumeAllowed(AudioManager am) {
        return volumeBlock(am) == null;
    }

    /** Proč si ostrůvek teď tlačítka hlasitosti nebere (null = bere). Vidět i v diagnostice. */
    private String volumeBlock(AudioManager am) {
        if (prefs == null || !prefs.volume) return "vypnuto";
        if (island == null || am.isVolumeFixed()) return "pevná hlasitost";
        if (!prefs.enabled || !screenOn) return "ostrůvek nebo displej vypnutý";
        if (cutout == null || !cutout.portrait) return "na šířku";
        if (calibrating) return "kalibrace";
        if (isKeyguardLocked()) return "zamčeno";
        if (incomingCall != null || ongoingCall != null) return "hovor";
        int audioMode = am.getMode();
        if (audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION
                || audioMode == AudioManager.MODE_RINGTONE) return "zvuk hovoru (" + audioMode + ")";
        if (prefs.hideFullscreen) readFullscreen(FULLSCREEN_TICK / 2);
        if (fullscreen && prefs.hideFullscreen) return "celá obrazovka";
        if (shadeHides()) return "stažená lišta";
        if (hiddenInForegroundApp()) return "schovaný v aplikaci";
        // Fotoaparát fotí tlačítkem hlasitosti – to mu nebereme.
        if (foregroundPkg != null && cameraApps().contains(foregroundPkg)) return "fotoaparát";
        return null;
    }

    /** Hlasitost médií (tu tlačítka na Androidu mění, když se zrovna nevolá). */
    private static int volumeStream() {
        return AudioManager.STREAM_MUSIC;
    }

    private void showVolume(AudioManager am) {
        int stream = volumeStream();
        int min = am.getStreamMinVolume(stream), max = am.getStreamMaxVolume(stream);
        int now = am.getStreamVolume(stream);
        float fraction = max > min ? (now - min) / (float) (max - min) : 0f;
        island.bindVolume(fraction, now <= min);
        boolean wasShowing = volumeShowing && island.getMode() == Mode.VOLUME;
        volumeShowing = true;
        handler.removeCallbacks(volumeTimeout);
        handler.postDelayed(volumeTimeout, 1800);
        if (!wasShowing) updateState();
    }

    private void hideVolume() {
        handler.removeCallbacks(volumeTimeout);
        volumeShowing = false;
        updateState();
    }

    /** Tah prstem po proužku hlasitosti. */
    @Override
    public void onVolumeSeek(float fraction) {
        AudioManager am = getSystemService(AudioManager.class);
        if (am == null) return;
        int stream = volumeStream();
        int min = am.getStreamMinVolume(stream), max = am.getStreamMaxVolume(stream);
        int target = min + Math.round(fraction * (max - min));
        if (target != am.getStreamVolume(stream)) am.setStreamVolume(stream, target, 0);
        showVolume(am);
    }

    /** Ukázka ve Funkcích: proužek s aktuální hlasitostí, nic se nemění. */
    void testVolume() {
        AudioManager am = getSystemService(AudioManager.class);
        if (am != null && island != null) showVolume(am);
    }

    private Set<String> cameraApps;

    /** Aplikace, které umí fotit (Fotoaparát Pixelu, Samsungu…): v nich nechat tlačítka hlasitosti být. */
    private Set<String> cameraApps() {
        if (cameraApps != null) return cameraApps;
        Set<String> s = new HashSet<>();
        PackageManager pm = getPackageManager();
        for (String action : new String[]{android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA,
                android.provider.MediaStore.ACTION_IMAGE_CAPTURE, android.provider.MediaStore.INTENT_ACTION_VIDEO_CAMERA}) {
            try {
                for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(new Intent(action), 0)) {
                    if (ri.activityInfo != null) s.add(ri.activityInfo.packageName);
                }
            } catch (RuntimeException ignored) {
            }
        }
        cameraApps = s;
        return s;
    }

    /** Odebírat klávesy jen se zapnutou Hlasitostí v ostrůvku (jinak se systému do kláves nepleteme). */
    private void updateKeyFilter() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null || prefs == null) return;
        int flags = prefs.volume ? info.flags | AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                : info.flags & ~AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        if (flags != info.flags) {
            info.flags = flags;
            setServiceInfo(info);
        }
    }


    @Override
    public void onMediaCustom(MediaInfo.Custom action) {
        scheduleCollapse();
        if (action.run != null) action.run.run();
    }

    @Override
    public void onMediaCommand(int command) {
        MediaInfo mi = currentMedia();
        if (mi == null) return;
        scheduleCollapse();
        if (mi.test) {
            long now = SystemClock.elapsedRealtime();
            if (command == IslandView.CMD_TOGGLE) {
                mi.position = mi.currentPosition();
                mi.playing = !mi.playing;
            } else {
                mi.position = 0;
            }
            mi.positionUpdateTime = now;
            island.bindMedia(mi);
            StandbyActivity.refresh();
            return;
        }
        MediaController.TransportControls tc = mi.controller.getTransportControls();
        switch (command) {
            case IslandView.CMD_PREV:
                tc.skipToPrevious();
                break;
            case IslandView.CMD_NEXT:
                tc.skipToNext();
                break;
            default:
                if (mi.playing) tc.pause();
                else tc.play();
                break;
        }
    }

    @Override
    public void onMediaSeek(float fraction) {
        MediaInfo mi = currentMedia();
        if (mi == null || mi.duration <= 0) return;
        scheduleCollapse();
        long pos = (long) (fraction * mi.duration);
        if (mi.test) {
            mi.position = pos;
            mi.positionUpdateTime = SystemClock.elapsedRealtime();
            island.updateMediaProgress(mi);
        } else {
            mi.controller.getTransportControls().seekTo(pos);
        }
    }

    @Override
    public void onNotificationAction(int index) {
        NotifInfo n = popup;
        NotifInfo.Action a = n != null && index < n.actions.size() ? n.actions.get(index) : null;
        if (a != null && a.run != null) {
            a.run.run();   // akce ostrůvku (Kopírovat kód…) se o zavření postará sama
            return;
        }
        if (a != null && a.remoteInput != null) {
            // Odpověď textem: okno na psaní (klávesnice v ostrůvku nejde, okno přístupnosti ji nedostane).
            try {
                startActivity(ReplyActivity.intent(this, n.test ? null : a.intent, a.remoteInput, n.title, n.text));
            } catch (RuntimeException e) {
                Log.w(TAG, "Okno odpovědi nejde otevřít", e);
            }
            dismissShownPopup();
            return;
        }
        if (a != null && !n.test) sendPending(a.intent);
        dismissShownPopup();   // další oznámení ve frontě zůstanou
    }

    @Override
    public void onLiveAction(int index) {
        NotifInfo lv = currentLive();
        if (lv == null) return;
        if (lv.test) {
            live.remove(lv.key);
            handler.removeCallbacks(testDownloadTick);
        } else if (index < lv.actions.size()) {
            NotifInfo.Action a = lv.actions.get(index);
            if (a.run != null) a.run.run();
            else sendPending(a.intent);
        }
        collapseLive();
    }

    @Override
    public void onCallAction(boolean answer) {
        NotifInfo c = incomingCall;
        if (c == null) return;
        if (c.test) {
            incomingCall = null;
            if (answer) {
                NotifInfo ongoing = new NotifInfo();
                ongoing.test = true;
                ongoing.key = "test-call";
                ongoing.packageName = getPackageName();
                ongoing.callType = NotifInfo.CALL_ONGOING;
                ongoing.when = System.currentTimeMillis();
                ongoingCall = ongoing;
                island.bindOngoingCall(ongoing);
                handler.removeCallbacks(clearTestCall);
                handler.postDelayed(clearTestCall, 10000);
            }
            updateState();
            return;
        }
        sendPendingDirect(answer ? c.answerIntent : (c.declineIntent != null ? c.declineIntent : c.hangUpIntent));
    }

    /** Rozbalený ostrůvek se po nastavené době sám zavře (nebo nikdy, když to uživatel chce). */
    private void scheduleCollapse() {
        handler.removeCallbacks(collapseTimeout);
        if (prefs.expandedSeconds >= Prefs.EXPANDED_NEVER) return;
        handler.postDelayed(collapseTimeout, Math.max(2, prefs.expandedSeconds) * 1000L);
    }

    private void collapseMedia() {
        handler.removeCallbacks(collapseTimeout);
        mediaExpanded = false;
        updateState();
    }

    private void collapseLive() {
        handler.removeCallbacks(collapseTimeout);
        liveExpanded = false;
        alarmOpen = false;
        updateState();
    }

    private void dismissStatus() {
        handler.removeCallbacks(statusTimeout);
        statusShowing = false;
        if (undoShowing) commitTossed();
        updateState();
    }

    private void dismissPopup() {
        clearPopups();
        if (!tossed.isEmpty() && !undoShowing) offerUndo();
        else updateState();
    }

    /** Druhy vibrací, které jdou v nastavení vypnout zvlášť (ALWAYS = ukázka síly v nastavení). */
    static final int HAPTIC_TOUCH = 0, HAPTIC_CHARGING = 1, HAPTIC_EVENT = 2, HAPTIC_ALWAYS = -1;

    /** Vibrace při ovládání ostrůvku (klepnutí, podržení, přejetí, tlačítka). */
    private void haptic(int constant) {
        haptic(constant, HAPTIC_TOUCH);
    }

    @Override
    public void onIslandHaptic(int constant) {
        haptic(constant, HAPTIC_TOUCH);
    }

    private void haptic(int constant, int kind) {
        if (prefs == null || !prefs.haptics || island == null) return;
        if (kind == HAPTIC_TOUCH && !prefs.hapticTouch || kind == HAPTIC_CHARGING && !prefs.hapticCharging
                || kind == HAPTIC_EVENT && !prefs.hapticEvents) return;
        if (prefs.hapticStrength == 0) {
            // Jemná: všechno jen jako tiknutí, odmítnutí zůstává rozpoznatelné.
            island.haptic(constant == HapticFeedbackConstants.REJECT ? constant : HapticFeedbackConstants.CLOCK_TICK);
        } else if (prefs.hapticStrength == 2) {
            android.os.VibratorManager vm = getSystemService(android.os.VibratorManager.class);
            android.os.Vibrator v = vm != null ? vm.getDefaultVibrator() : null;
            if (v == null || !v.hasVibrator()) {
                island.haptic(constant);
                return;
            }
            int effect = constant == HapticFeedbackConstants.REJECT ? android.os.VibrationEffect.EFFECT_DOUBLE_CLICK
                    : constant == HapticFeedbackConstants.CLOCK_TICK ? android.os.VibrationEffect.EFFECT_CLICK
                    : android.os.VibrationEffect.EFFECT_HEAVY_CLICK;
            // Jako dotyková odezva: řídí se systémovým nastavením síly vibrací při dotyku.
            v.vibrate(android.os.VibrationEffect.createPredefined(effect),
                    android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH));
        } else {
            island.haptic(constant);
        }
    }

    // ------------------------------------------------------------------ spouštění aplikací

    /**
     * Otevře, co PendingIntent nese. Na zamčené obrazovce jde okno aplikace přes {@link UnlockActivity}
     * (nejdřív odemknout), akce bez okna (pauza, další skladba) běží hned.
     */
    private boolean sendPending(PendingIntent pi) {
        if (pi == null) return false;
        if (pi.isActivity() && isKeyguardLocked()) {
            try {
                startActivity(UnlockActivity.forPending(this, pi));
                return true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Odemknutí nejde vyvolat", e);
            }
        }
        return sendPendingDirect(pi);
    }

    /** Oznámení, která přišla od posledního odemčení (pro spořič), od nejstaršího. */
    List<NotifInfo> standbyNotifications() {
        return new ArrayList<>(missed.values());
    }

    /**
     * Klepnutí na oznámení ve spořiči: otevřít aplikaci, na zamčeném telefonu po odemčení. Z lišty se
     * oznámení odebere, až když se opravdu otevřelo – kdo odemknutí zruší, o nepřečtené nepřijde.
     */
    void openFromStandby(NotifInfo n) {
        if (n == null || n.test) return;
        String cancelKey = n.autoCancel ? n.key : null;
        if (isKeyguardLocked()) {
            try {
                startActivity(UnlockActivity.forNotification(this, n.contentIntent, cancelKey));
            } catch (RuntimeException e) {
                Log.w(TAG, "Odemknutí nejde vyvolat", e);
            }
            return;
        }
        if (sendPendingDirect(n.contentIntent)) NotificationListener.cancel(cancelKey);
    }

    /** Ukázková oznámení pro spořič (zkouška přes adb): zpráva, e-mail, zprávy, kód, ostatní. */
    void testStandbyNotification(int kind) {
        NotifInfo n = new NotifInfo();
        n.test = true;
        n.key = "standby-test-" + kind;
        n.packageName = getPackageName() + ".test" + kind;   // každá ukázka jako jiná aplikace
        n.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        n.icon = n.appIcon;
        n.when = System.currentTimeMillis();
        switch (kind) {
            case 0:
                n.appName = getString(R.string.test_sb_app_chat);
                n.title = getString(R.string.test_sb_chat_title);
                n.text = getString(R.string.test_sb_chat_text);
                n.message = true;
                break;
            case 1:
                n.appName = getString(R.string.test_sb_app_mail);
                n.title = getString(R.string.test_sb_mail_title);
                n.text = getString(R.string.test_sb_mail_text);
                n.message = n.email = true;
                break;
            case 2:
                n.appName = getString(R.string.test_sb_app_news);
                n.title = getString(R.string.test_sb_news_title);
                n.text = getString(R.string.test_sb_news_text);
                n.news = true;
                break;
            case 3:
                n.appName = getString(R.string.test_sb_app_bank);
                n.title = getString(R.string.test_sb_code_title);
                n.text = getString(R.string.test_sb_code_text);
                n.otp = "482913";
                n.message = true;
                break;
            default:
                n.appName = getString(R.string.test_sb_app_shop);
                n.title = getString(R.string.test_sb_shop_title);
                n.text = getString(R.string.test_sb_shop_text);
        }
        StandbyActivity.notification(n);
    }

    /** Bez odemykání – pro hovory, jejichž obrazovka se ukáže i přes zámek. */
    private boolean sendPendingDirect(PendingIntent pi) {
        if (pi == null) return false;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            pi.send(this, 0, null, null, null, null, o.toBundle());
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            Log.w(TAG, "PendingIntent selhal", e);
            return false;
        }
    }

    private void openMediaApp(MediaInfo mi) {
        if (mi == null || mi.test) return;
        if (sendPending(mi.sessionActivity)) return;
        Intent i = getPackageManager().getLaunchIntentForPackage(mi.packageName);
        if (i != null) startFromIsland(i);
    }

    // ------------------------------------------------------------------ diagnostika

    private CharSequence appLabel(String pkg) {
        if (pkg == null) return "–";
        try {
            return getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private String modeLabel(Mode m) {
        switch (m) {
            case IDLE: return getString(R.string.mode_idle);
            case MEDIA_COMPACT: return getString(R.string.mode_media);
            case MEDIA_EXPANDED: return getString(R.string.mode_media_expanded);
            case NOTIFICATION: return getString(R.string.mode_notification);
            case CHARGING: return getString(R.string.mode_charging);
            case CALL_COMPACT: return getString(R.string.mode_call);
            case CALL_INCOMING: return getString(R.string.mode_call_incoming);
            case LIVE_COMPACT: return getString(R.string.mode_live);
            case LIVE_EXPANDED: return getString(R.string.mode_live_expanded);
            case STATUS: return getString(R.string.mode_status);
            case VOLUME: return getString(R.string.mode_volume);
            case DAY: return getString(R.string.ga_day);
            case CALIBRATE: return getString(R.string.mode_calibrate);
            default: return getString(R.string.mode_hidden);
        }
    }

    /** Stav pro sekci Diagnostika v nastavení – pomáhá zjistit, proč se něco (ne)zobrazuje. */
    String debugStatus() {
        String mediaText;
        if (mediaTracker == null || !mediaTracker.isStarted()) {
            mediaText = getString(R.string.diag_media_no_access);
        } else if (media == null) {
            mediaText = getString(R.string.diag_media_none);
        } else {
            mediaText = media.appName + " – " + getString(media.playing ? R.string.diag_playing : R.string.diag_paused);
            if (prefs.hideInApp && media.packageName != null && media.packageName.equals(foregroundPkg)) {
                mediaText += " " + getString(R.string.diag_hidden_in_app);
            }
        }
        StringBuilder liveText = new StringBuilder();
        for (NotifInfo n : live.values()) {
            if (liveText.length() > 0) liveText.append(", ");
            liveText.append(n.appName);
        }
        return getString(R.string.diag_status,
                modeLabel(island != null ? island.getMode() : Mode.HIDDEN),
                mediaText,
                appLabel(foregroundPkg),
                getString(fullscreen ? R.string.diag_yes : R.string.diag_no),
                liveText.length() > 0 ? liveText : getString(R.string.diag_none));
    }

    // ------------------------------------------------------------------ ukázky z nastavení

    /** Náhled po změně počtu řádků (nová hodnota se načte až po uložení). */
    void previewNotification() {
        handler.postDelayed(this::testNotification, 150);
    }

    /** Náhled barvy a průhlednosti rozbaleného ostrůvku ve dne, nebo v noci, ať je zrovna kolik chce hodin. */
    void previewLook(boolean night) {
        if (island != null) island.previewDayNight(night);
        previewNotification();
    }

    /** Náhled barev ostrůvku: nabíjení ukáže baterii i hodnotu v nové barvě. */
    void previewColors() {
        handler.postDelayed(this::testCharging, 150);
    }

    void testNotification() {
        NotifInfo n = new NotifInfo();
        n.test = true;
        n.key = "test-" + SystemClock.uptimeMillis();
        n.packageName = getPackageName();
        n.appName = getString(R.string.app_name);
        n.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        n.icon = n.appIcon;
        n.title = getString(R.string.test_notif_title);
        n.text = getString(R.string.test_notif_text);
        if (prefs.notifPictures) n.picture = sampleArt();
        NotifInfo.Action reply = new NotifInfo.Action(getString(R.string.reply), null);
        reply.remoteInput = new android.app.RemoteInput.Builder("test_reply").setLabel(getString(R.string.reply)).build();
        n.actions.add(reply);
        n.actions.add(new NotifInfo.Action(getString(R.string.test_action), null));
        showPopup(n);
    }

    void testMedia() {
        MediaInfo mi = new MediaInfo();
        mi.test = true;
        mi.packageName = getPackageName();
        mi.appName = getString(R.string.app_name);
        mi.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        mi.title = getString(R.string.test_song);
        mi.artist = getString(R.string.test_artist);
        mi.playing = true;
        mi.canSeek = true;
        mi.duration = 3 * 60_000 + 24_000;
        mi.position = 42_000;
        mi.positionUpdateTime = SystemClock.elapsedRealtime();
        mi.accent = 0xFFB98CFF;
        mi.art = sampleArt();
        // Ukázková tlačítka aplikace: náhodně (zapnout/vypnout) a oblíbit (prázdné/plné srdce).
        MediaInfo.Custom shuffle = new MediaInfo.Custom();
        shuffle.name = getString(R.string.test_action_shuffle);
        shuffle.icon = getDrawable(R.drawable.ic_shuffle);
        shuffle.dim = true;
        shuffle.run = () -> {
            shuffle.dim = !shuffle.dim;
            if (testMedia == mi) island.bindMedia(mi);
        };
        MediaInfo.Custom like = new MediaInfo.Custom();
        like.name = getString(R.string.test_action_like);
        like.icon = getDrawable(R.drawable.ic_favorite_border);
        boolean[] likedState = {false};
        like.run = () -> {
            boolean liked = likedState[0] = !likedState[0];
            like.name = getString(liked ? R.string.test_action_unlike : R.string.test_action_like);
            like.icon = getDrawable(liked ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
            if (testMedia == mi) island.bindMedia(mi);
        };
        mi.custom.add(shuffle);
        mi.custom.add(like);
        testMedia = mi;
        island.bindMedia(mi);
        StandbyActivity.refresh();
        handler.removeCallbacks(clearTestMedia);
        handler.postDelayed(clearTestMedia, 25_000);
        updateState();
    }

    private android.graphics.Bitmap sampleArt;

    /** Obal ukázkové skladby: barevný přechod s notou, ať je v náhledu vidět pozadí i tvar obalu. */
    private android.graphics.Bitmap sampleArt() {
        if (sampleArt != null) return sampleArt;
        int size = 256;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setShader(new android.graphics.LinearGradient(0, 0, size, size, 0xFF4F7BFF, 0xFFFF5FA2,
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, size, size, p);
        android.graphics.drawable.Drawable note = getDrawable(R.drawable.ic_music);
        if (note != null) {
            note.setTint(0xCCFFFFFF);
            note.setBounds(size / 4, size / 4, size * 3 / 4, size * 3 / 4);
            note.draw(c);
        }
        sampleArt = b;
        return b;
    }

    /** Náhled přehrávače ve Vzhledu: ukázková skladba rovnou v rozbaleném přehrávači na pár vteřin. */
    void previewPlayer() {
        testMedia();
        mediaExpanded = true;
        handler.removeCallbacks(collapseTimeout);
        handler.postDelayed(collapseTimeout, 10_000);
        updateState();
    }

    /** Náhled malého ostrůvku s hudbou (volba „V malém ostrůvku vpravo“). */
    void previewPlayerCompact() {
        testMedia();
        mediaExpanded = false;
        handler.removeCallbacks(collapseTimeout);
        updateState();
    }

    void testCall() {
        NotifInfo c = new NotifInfo();
        c.test = true;
        c.key = "test-call";
        c.packageName = getPackageName();
        c.callType = NotifInfo.CALL_INCOMING;
        c.appName = getString(R.string.app_name);
        c.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        c.title = getString(R.string.test_caller);
        c.text = getString(R.string.test_caller_sub);
        onCallNotification(c);
        handler.removeCallbacks(clearTestCall);
        handler.postDelayed(clearTestCall, 15_000);
    }

    void testCharging() {
        showCharging(true);
    }

    private final Runnable demoNext = new Runnable() {
        @Override
        public void run() {
            if (demoSteps.isEmpty()) return;
            demoSteps.remove(0).run();
            if (!demoSteps.isEmpty()) handler.postDelayed(this, 1900);
        }
    };

    private void stopDemo() {
        demoSteps.clear();
        handler.removeCallbacks(demoNext);
    }

    /**
     * Ukázka zapnutých systémových událostí jedna po druhé, ať uživatel vidí, co si zapnul.
     * @return false, když není zapnutá žádná událost
     */
    boolean testEvents() {
        stopDemo();
        if (prefs.evTorch) demoSteps.add(() -> showStatus(R.drawable.ic_flashlight, tone(R.color.island_yellow),
                getString(R.string.torch_title), getString(R.string.torch_on), tone(R.color.island_yellow), 2500));
        if (prefs.evRinger) demoSteps.add(() -> presentRinger(AudioManager.RINGER_MODE_VIBRATE));
        if (prefs.evDnd) demoSteps.add(() -> presentDnd(true));
        if (prefs.evHotspot) demoSteps.add(() -> presentHotspot(true));
        if (prefs.evPrivacy) demoSteps.add(this::demoPrivacy);
        if (prefs.evAirplane) demoSteps.add(() -> presentAirplane(true));
        if (prefs.evBatteryLow) demoSteps.add(() -> presentBatteryLow(15));
        if (prefs.evBatteryFull) demoSteps.add(() -> presentBatteryFull(100));
        if (prefs.evUnplugged) demoSteps.add(() -> presentUnplugged(batteryLevel()));
        if (prefs.evWifi) demoSteps.add(() -> presentNetwork(true, true));
        if (prefs.evVpn) demoSteps.add(() -> presentNetwork(false, true));
        if (prefs.evApps) demoSteps.add(() -> presentApp(getPackageName(), true));
        if (demoSteps.isEmpty()) return false;
        demoNext.run();
        return true;
    }

    private NotifInfo testLive(String key, int icon, int title, int text) {
        NotifInfo n = new NotifInfo();
        n.test = true;
        n.key = key;
        n.packageName = getPackageName();
        n.appName = getString(R.string.app_name);
        n.appIcon = getApplicationInfo().loadIcon(getPackageManager());
        n.smallIcon = getDrawable(icon);
        n.title = getString(title);
        n.text = getString(text);
        n.actions.add(new NotifInfo.Action(getString(R.string.test_cancel), null));
        return n;
    }

    private final Runnable clearTestTimer = () -> onLiveEnded("test-timer");
    private final Runnable clearTestApp = () -> onLiveEnded("test-app");

    /** Ukázka z výběru aplikací: minutka „od“ dané aplikace, v její barvě a případně hned rozbalená. */
    void previewAppLive(String pkg, CharSequence name, android.graphics.drawable.Drawable icon) {
        NotifInfo n = testLive("test-app", R.drawable.ic_timer, R.string.test_timer_title, R.string.test_timer_text);
        n.packageName = pkg;
        n.appName = name;
        if (icon != null) n.appIcon = icon;
        n.category = android.app.Notification.CATEGORY_ALARM;
        n.chrono = true;
        n.chronoCountDown = true;
        n.when = System.currentTimeMillis() + 30_000;
        live.remove(n.key);        // pokaždé jako nová, ať jde vyzkoušet i rozbalení
        liveExpanded = false;
        onLiveNotification(n);
        handler.removeCallbacks(clearTestApp);
        handler.postDelayed(clearTestApp, 15_000);
    }

    void testTimer() {
        NotifInfo n = testLive("test-timer", R.drawable.ic_timer, R.string.test_timer_title, R.string.test_timer_text);
        n.category = android.app.Notification.CATEGORY_ALARM;
        n.chrono = true;
        n.chronoCountDown = true;
        n.when = System.currentTimeMillis() + 30_000;
        onLiveNotification(n);
        handler.removeCallbacks(clearTestTimer);
        handler.postDelayed(clearTestTimer, 30_500);
    }

    private final Runnable clearTestSport = () -> onLiveEnded("test-sport");

    /** Ukázka tréninku (Strava a další): čas vlevo, vzdálenost vpravo, v rozbaleném i tempo. */
    void testSport() {
        NotifInfo n = testLive("test-sport", R.drawable.ic_run, R.string.test_sport_title, R.string.test_sport_text);
        n.chrono = true;
        n.when = System.currentTimeMillis() - (12 * 60 + 34) * 1000L;
        Sport.apply(n, true, n.title, n.text);
        onLiveNotification(n);
        handler.removeCallbacks(clearTestSport);
        handler.postDelayed(clearTestSport, 30_000);
    }

    private final Runnable clearTestAlarm = () -> onLiveEnded("test-alarm");
    private final Runnable clearTestMeeting = () -> onLiveEnded("test-meeting");

    /** Ukázka zvonícího budíku: rozbalený ostrůvek s tlačítky Odložit a Vypnout. */
    void testAlarm() {
        NotifInfo n = testLive("test-alarm", R.drawable.ic_alarm, R.string.test_alarm_title, R.string.test_alarm_text);
        n.alarm = true;
        n.accent = tone(R.color.island_orange);
        n.actions.clear();
        n.actions.add(new NotifInfo.Action(getString(R.string.test_alarm_snooze), null));
        n.actions.add(new NotifInfo.Action(getString(R.string.test_alarm_stop), null));
        live.remove(n.key);
        onLiveNotification(n);
        handler.removeCallbacks(clearTestAlarm);
        handler.postDelayed(clearTestAlarm, 20_000);
    }

    /** Ukázka schůzky: nejdřív rozbalená s tlačítkem Připojit, pak v malém ostrůvku „5 min“. */
    void testMeeting() {
        NotifInfo n = testLive("test-meeting", R.drawable.ic_event, R.string.test_meeting_title,
                R.string.test_meeting_text);
        n.calendar = true;
        n.accent = tone(R.color.island_blue);
        android.graphics.drawable.Drawable big = getDrawable(R.drawable.ic_event);
        if (big != null) {
            big = big.mutate();
            big.setTint(n.accent);
        }
        n.icon = big;
        n.compactValue = getString(R.string.cal_in_short, 5);
        n.headerValue = getString(R.string.cal_in, 5);
        n.valueColor = tone(R.color.island_orange);
        n.actions.clear();
        n.actions.add(new NotifInfo.Action(getString(R.string.cal_join), null));
        n.actions.add(new NotifInfo.Action(getString(R.string.cal_hide), null));
        onLiveNotification(n);
        liveExpanded = true;
        scheduleCollapse();
        updateState();
        handler.removeCallbacks(clearTestMeeting);
        handler.postDelayed(clearTestMeeting, 30_000);
    }

    private int testDownloadProgress;
    private final Runnable testDownloadTick = new Runnable() {
        @Override
        public void run() {
            testDownloadProgress += 4;
            if (testDownloadProgress > 100) {
                onLiveEnded("test-download");
                return;
            }
            NotifInfo n = testLive("test-download", R.drawable.ic_download,
                    R.string.test_download_title, R.string.test_download_text);
            n.category = android.app.Notification.CATEGORY_PROGRESS;
            n.progressMax = 100;
            n.progress = testDownloadProgress;
            onLiveNotification(n);
            handler.postDelayed(this, 400);
        }
    };

    void testDownload() {
        handler.removeCallbacks(testDownloadTick);
        testDownloadProgress = -4;
        testDownloadTick.run();
    }
}
