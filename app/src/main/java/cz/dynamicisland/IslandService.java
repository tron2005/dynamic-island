package cz.dynamicisland;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static cz.dynamicisland.IslandView.Mode;

/**
 * Srdce aplikace. Služba přístupnosti smí přidat okno typu TYPE_ACCESSIBILITY_OVERLAY,
 * které jako jediné běžné aplikaci dovolí kreslit přes stavový řádek a výřez kamery.
 * Služba skládá stav z hudby, oznámení, hovorů a nabíjení a říká IslandView, co ukázat.
 */
public class IslandService extends AccessibilityService implements IslandView.Host,
        MediaTracker.Listener, SharedPreferences.OnSharedPreferenceChangeListener {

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

    /** Neviditelné dotykové okno přesně přes ostrůvek. */
    private static final int TOUCH_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;

    private static final long MEDIA_EXPANDED_TIMEOUT = 8000;

    /** Náhled při posouvání jezdců kalibrace. */
    static final int PREVIEW_NONE = 0, PREVIEW_CIRCLE = 1, PREVIEW_COMPACT = 2;
    private static final String TORCH_KEY = "system-torch";
    private static final long PAUSE_GRACE = 1800;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lp, touchLp;
    private IslandView island;
    private View touchView;
    private boolean attached, touchAttached, receiverRegistered, displayListenerRegistered;
    private Prefs prefs;
    private Cutout cutout;
    private String geometryKey;
    private MediaTracker mediaTracker;

    private MediaInfo media, testMedia;
    private long lastPlayingAt;
    private NotifInfo popup, incomingCall, ongoingCall;
    private boolean charging, mediaExpanded, liveExpanded, statusShowing, fullscreen, calibrating;
    private int calibrationPreview = PREVIEW_NONE;
    /** Živé aktivity podle klíče oznámení, v pořadí, v jakém začaly. */
    private final Map<String, NotifInfo> live = new LinkedHashMap<>();
    private NotifInfo boundLive;
    private CameraManager cameraManager;
    private final Set<String> torchesOn = new HashSet<>();
    private int lastBatteryLevel = -1;
    private boolean screenOn = true;
    private String foregroundPkg, homePkg;
    private final Map<String, Boolean> activityCache = new HashMap<>();

    // ------------------------------------------------------------------ časovače

    private final Runnable popupTimeout = () -> {
        popup = null;
        updateState();
    };
    private final Runnable chargingTimeout = () -> {
        charging = false;
        updateState();
    };
    private final Runnable collapseTimeout = () -> {
        mediaExpanded = false;
        liveExpanded = false;
        updateState();
    };
    private final Runnable statusTimeout = () -> {
        statusShowing = false;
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
                    popup = null;
                    charging = false;
                    mediaExpanded = false;
                    updateState();
                    break;
                case Intent.ACTION_SCREEN_ON:
                case Intent.ACTION_USER_PRESENT:
                    screenOn = true;
                    updateState();
                    break;
                case Intent.ACTION_POWER_CONNECTED:
                    handler.removeCallbacks(showChargingRunnable);
                    handler.postDelayed(showChargingRunnable, 600);
                    break;
                case Intent.ACTION_POWER_DISCONNECTED:
                    handler.removeCallbacks(showChargingRunnable);
                    handler.removeCallbacks(chargingTimeout);
                    charging = false;
                    updateState();
                    break;
                case AudioManager.RINGER_MODE_CHANGED_ACTION:
                    // Při registraci přijde „lepkavý“ aktuální stav – ten není změna.
                    if (!isInitialStickyBroadcast()) {
                        showRingerMode(intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL));
                    }
                    break;
                case Intent.ACTION_BATTERY_CHANGED:
                    onBattery(intent, isInitialStickyBroadcast());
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
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = Prefs.load(this);
        PowerManager pm = getSystemService(PowerManager.class);
        screenOn = pm == null || pm.isInteractive();

        createOverlay();
        relayout(true);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        cameraManager = getSystemService(CameraManager.class);
        if (cameraManager != null) {
            try {
                cameraManager.registerTorchCallback(torchCallback, handler);
            } catch (RuntimeException e) {
                cameraManager = null;
            }
        }
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, handler);
        displayListenerRegistered = true;
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(this);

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
        island = new IslandView(this, this);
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

        // Celá obrazovka (video, hra): stavový řádek existuje, ale je skrytý.
        island.setOnApplyWindowInsetsListener((v, insets) -> {
            boolean present = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top > 0;
            boolean fs = present && !insets.isVisible(WindowInsets.Type.statusBars());
            if (fs != fullscreen) {
                fullscreen = fs;
                handler.post(this::updateState);
            }
            return insets;
        });
        try {
            wm.addView(island, lp);
            attached = true;
            wm.addView(touchView, touchLp);
            touchAttached = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Overlay se nepodařilo přidat", e);
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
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
        if (displayListenerRegistered) {
            getSystemService(DisplayManager.class).unregisterDisplayListener(displayListener);
            displayListenerRegistered = false;
        }
        if (cameraManager != null) {
            try {
                cameraManager.unregisterTorchCallback(torchCallback);
            } catch (RuntimeException ignored) {
            }
            cameraManager = null;
        }
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(this);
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
        prefs = Prefs.load(this);
        relayout(true);
        updateState();
    }

    /** Spočítá polohu ostrůvku z výřezu kamery a kalibrace. */
    private void relayout(boolean force) {
        if (island == null) return;
        Cutout c = Cutout.detect(this);
        String key = c.key() + "|" + prefs.offsetX + "," + prefs.offsetY + "," + prefs.sizeAdjust + "," + prefs.compactWidthDp;
        if (!force && key.equals(geometryKey)) return;
        boolean portraitChanged = cutout == null || cutout.portrait != c.portrait;
        geometryKey = key;
        cutout = c;

        float d = getResources().getDisplayMetrics().density;
        float baseH = Math.max(16 * d, 2 * c.radius + 2 * Math.round(5.5f * d) + prefs.sizeAdjust);
        float topY = c.cy - baseH / 2f + prefs.offsetY;
        float centerX = c.cx + prefs.offsetX;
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
            if (n.system ? !prefs.system : !prefs.live) continue;
            if (best == null || n.liveScore() >= best.liveScore()) best = n;
        }
        return best;
    }

    private boolean liveVisible(NotifInfo n) {
        if (n == null) return false;
        if (n.system || n.test || liveExpanded) return true;
        return !(prefs.hideInApp && n.packageName.equals(foregroundPkg));
    }

    private Mode computeMode() {
        if (!prefs.enabled || !screenOn || cutout == null || !cutout.portrait) return Mode.HIDDEN;
        if (calibrating && calibrationPreview == PREVIEW_COMPACT) return Mode.CALIBRATE;
        if (calibrating && calibrationPreview == PREVIEW_CIRCLE) return Mode.IDLE;
        if (incomingCall != null && prefs.calls) return Mode.CALL_INCOMING;
        if (fullscreen && prefs.hideFullscreen && !calibrating) return Mode.HIDDEN;
        if (popup != null) return Mode.NOTIFICATION;
        if (statusShowing) return Mode.STATUS;
        if (charging) return Mode.CHARGING;
        NotifInfo lv = currentLive();
        if (liveExpanded && lv != null) return Mode.LIVE_EXPANDED;
        MediaInfo mi = currentMedia();
        if (mediaExpanded && mediaVisible(mi)) return Mode.MEDIA_EXPANDED;
        if (ongoingCall != null && prefs.calls
                && (ongoingCall.test || !ongoingCall.packageName.equals(foregroundPkg))) {
            return Mode.CALL_COMPACT;
        }
        if (liveVisible(lv)) return Mode.LIVE_COMPACT;
        if (mediaVisible(mi)) return Mode.MEDIA_COMPACT;
        if (prefs.alwaysShow || calibrating) return Mode.IDLE;
        return Mode.HIDDEN;
    }

    private void updateState() {
        if (island == null) return;
        NotifInfo lv = currentLive();
        if (lv == null) liveExpanded = false;
        if (lv != boundLive) {
            boundLive = lv;
            if (lv != null) island.bindLive(lv);
        }
        Mode m = computeMode();
        if (m != Mode.MEDIA_EXPANDED && mediaExpanded && !mediaVisible(currentMedia())) mediaExpanded = false;
        island.setCalibrationTint(calibrating);
        island.setMode(m);
        if (m == Mode.LIVE_EXPANDED) island.refreshSize();
        handler.removeCallbacks(progressTick);
        if (m == Mode.MEDIA_EXPANDED) handler.post(progressTick);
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
        String pkg = p.toString();
        if (!isActivity(pkg, c.toString())) return;
        if (!pkg.equals(foregroundPkg)) {
            foregroundPkg = pkg;
            updateState();
        }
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
    }

    @Override
    public void onMediaChanged(MediaInfo info) {
        if (info != null && info.playing) lastPlayingAt = SystemClock.elapsedRealtime();
        else if (media != null && media.playing) lastPlayingAt = SystemClock.elapsedRealtime();
        media = info;
        if (testMedia == null && info != null && island != null) island.bindMedia(info);
        updateState();
        handler.removeCallbacks(recheck);
        handler.postDelayed(recheck, PAUSE_GRACE + 100);
    }

    void onNotificationPosted(NotifInfo n) {
        if (island == null || !prefs.enabled || !prefs.notifications || !screenOn) return;
        if (isKeyguardLocked()) return;               // obsah oznámení nepatří na zamčenou obrazovku
        if (prefs.hideInApp && n.packageName.equals(foregroundPkg)) return;
        if (fullscreen && prefs.hideFullscreen) return;
        showPopup(n);
    }

    private void showPopup(NotifInfo n) {
        boolean replacing = popup != null && island.getMode() == Mode.NOTIFICATION;
        popup = n;
        island.bindNotification(n);
        handler.removeCallbacks(popupTimeout);
        handler.postDelayed(popupTimeout, prefs.notifSeconds * 1000L);
        updateState();
        if (replacing) {
            island.refreshSize();
            island.replayContent();
        }
    }

    void onCallNotification(NotifInfo n) {
        if (island == null) return;
        if (n.callType == NotifInfo.CALL_INCOMING) {
            if (ongoingCall != null && ongoingCall.key.equals(n.key)) ongoingCall = null;
            boolean replacing = incomingCall != null && island.getMode() == Mode.CALL_INCOMING;
            incomingCall = n;
            island.bindIncomingCall(n);
            updateState();
            if (replacing) island.refreshSize();
        } else {
            if (incomingCall != null && incomingCall.key.equals(n.key)) incomingCall = null;
            boolean isNew = ongoingCall == null || !ongoingCall.key.equals(n.key);
            ongoingCall = n;
            if (isNew) island.bindOngoingCall(n);
            updateState();
        }
    }

    void onLiveNotification(NotifInfo n) {
        if (island == null) return;
        live.put(n.key, n);   // u existujícího klíče zůstává původní pořadí
        updateState();
    }

    void onLiveEnded(String key) {
        if (live.remove(key) != null) updateState();
    }

    void onNotificationRemoved(String key) {
        boolean changed = live.remove(key) != null;
        if (incomingCall != null && key.equals(incomingCall.key)) {
            incomingCall = null;
            changed = true;
        }
        if (ongoingCall != null && key.equals(ongoingCall.key)) {
            ongoingCall = null;
            changed = true;
        }
        if (popup != null && key.equals(popup.key)) {
            popup = null;
            handler.removeCallbacks(popupTimeout);
            changed = true;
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

    private void showStatus(int iconRes, int iconTint, CharSequence label, CharSequence value, int valueColor,
                            long durationMs) {
        if (island == null || !prefs.system || !screenOn) return;
        island.bindStatus(iconRes, iconTint, label, value, valueColor);
        boolean replacing = statusShowing && island.getMode() == Mode.STATUS;
        statusShowing = true;
        handler.removeCallbacks(statusTimeout);
        handler.postDelayed(statusTimeout, durationMs);
        updateState();
        if (replacing) island.replayContent();
    }

    private void showRingerMode(int mode) {
        int icon, color;
        String value;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            icon = R.drawable.ic_bell_off;
            color = getColor(R.color.island_red);
            value = getString(R.string.ringer_silent);
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            icon = R.drawable.ic_vibrate;
            color = getColor(R.color.island_orange);
            value = getString(R.string.ringer_vibrate);
        } else {
            icon = R.drawable.ic_bell;
            color = 0xFFFFFFFF;
            value = getString(R.string.ringer_normal);
        }
        showStatus(icon, color, null, value, color, 2200);
        haptic(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void onBattery(Intent intent, boolean initial) {
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        if (raw < 0 || scale <= 0) return;
        int level = Math.round(raw * 100f / scale);
        boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        int prev = lastBatteryLevel;
        lastBatteryLevel = level;
        if (initial || plugged || prev < 0 || level >= prev) return;
        for (int threshold : new int[]{20, 10, 5}) {
            if (prev > threshold && level <= threshold) {
                int red = getColor(R.color.island_red);
                showStatus(R.drawable.ic_battery_alert, red, getString(R.string.battery_low),
                        getString(R.string.battery_level, level), red, 4000);
                haptic(HapticFeedbackConstants.REJECT);
                break;
            }
        }
    }

    private void showCharging(boolean test) {
        if (island == null || (!test && (!prefs.charging || !screenOn))) return;
        BatteryManager bm = getSystemService(BatteryManager.class);
        int level = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : 0;
        island.bindCharging(level);
        charging = true;
        handler.removeCallbacks(chargingTimeout);
        handler.postDelayed(chargingTimeout, 3500);
        updateState();
        haptic(HapticFeedbackConstants.CONFIRM);
    }

    // ------------------------------------------------------------------ gesta

    @Override
    public void onIslandTap(Mode mode) {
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
                if (n != null && !n.test) {
                    sendPending(n.contentIntent);
                    if (n.autoCancel) NotificationListener.cancel(n.key);
                }
                dismissPopup();
                break;
            case CHARGING:
                charging = false;
                handler.removeCallbacks(chargingTimeout);
                updateState();
                break;
            case CALL_COMPACT:
                if (ongoingCall != null) sendPending(ongoingCall.contentIntent);
                break;
            case CALL_INCOMING:
                if (incomingCall != null) sendPending(incomingCall.contentIntent);
                break;
            case LIVE_COMPACT: {
                NotifInfo lv = currentLive();
                if (lv != null && TORCH_KEY.equals(lv.key)) {
                    turnTorchOff();
                    haptic(HapticFeedbackConstants.CONFIRM);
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
                collapseLive();
                break;
            }
            case STATUS:
                dismissStatus();
                break;
            default:
                break;
        }
    }

    @Override
    public void onIslandLongPress(Mode mode) {
        switch (mode) {
            case MEDIA_COMPACT:
            case MEDIA_EXPANDED:
                openMediaApp(currentMedia());
                collapseMedia();
                break;
            case NOTIFICATION:
                handler.removeCallbacks(popupTimeout);   // připnout, dokud ho uživatel nezavře
                break;
            case LIVE_COMPACT:
            case LIVE_EXPANDED: {
                NotifInfo lv = currentLive();
                if (lv != null && !lv.test && !lv.system) sendPending(lv.contentIntent);
                collapseLive();
                break;
            }
            default:
                break;
        }
    }

    @Override
    public void onIslandSwipe(Mode mode, boolean up) {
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
                if (up) dismissPopup();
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
            case STATUS:
                if (up) dismissStatus();
                break;
            default:
                break;
        }
    }

    @Override
    public void onIslandSwipeSide(Mode mode, boolean toLeft) {
        if (mode != Mode.MEDIA_COMPACT && mode != Mode.MEDIA_EXPANDED) return;
        onMediaCommand(toLeft ? IslandView.CMD_NEXT : IslandView.CMD_PREV);
        haptic(HapticFeedbackConstants.GESTURE_END);
    }

    @Override
    public void onOutsideTouch(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED) collapseMedia();
        if (mode == Mode.LIVE_EXPANDED) collapseLive();
    }

    @Override
    public void onUserInteraction(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED || mode == Mode.LIVE_EXPANDED) scheduleCollapse();
        if (mode == Mode.NOTIFICATION && handler.hasCallbacks(popupTimeout)) {
            handler.removeCallbacks(popupTimeout);
            handler.postDelayed(popupTimeout, prefs.notifSeconds * 1000L);
        }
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
        if (n != null && index < n.actions.size() && !n.test) {
            sendPending(n.actions.get(index).intent);
        }
        dismissPopup();
    }

    @Override
    public void onLiveAction(int index) {
        NotifInfo lv = currentLive();
        if (lv == null) return;
        if (lv.test) {
            live.remove(lv.key);
            handler.removeCallbacks(testDownloadTick);
        } else if (index < lv.actions.size()) {
            sendPending(lv.actions.get(index).intent);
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
        sendPending(answer ? c.answerIntent : (c.declineIntent != null ? c.declineIntent : c.hangUpIntent));
    }

    private void scheduleCollapse() {
        handler.removeCallbacks(collapseTimeout);
        handler.postDelayed(collapseTimeout, MEDIA_EXPANDED_TIMEOUT);
    }

    private void collapseMedia() {
        handler.removeCallbacks(collapseTimeout);
        mediaExpanded = false;
        updateState();
    }

    private void collapseLive() {
        handler.removeCallbacks(collapseTimeout);
        liveExpanded = false;
        updateState();
    }

    private void dismissStatus() {
        handler.removeCallbacks(statusTimeout);
        statusShowing = false;
        updateState();
    }

    private void dismissPopup() {
        handler.removeCallbacks(popupTimeout);
        popup = null;
        updateState();
    }

    private void haptic(int constant) {
        if (prefs != null && prefs.haptics && island != null) island.haptic(constant);
    }

    // ------------------------------------------------------------------ spouštění aplikací

    private boolean sendPending(PendingIntent pi) {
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
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze otevřít " + mi.packageName, e);
        }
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
        mi.accent = 0xFF8AB4F8;
        testMedia = mi;
        island.bindMedia(mi);
        handler.removeCallbacks(clearTestMedia);
        handler.postDelayed(clearTestMedia, 25_000);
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
