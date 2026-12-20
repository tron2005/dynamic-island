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
import android.hardware.display.DisplayManager;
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
import java.util.Map;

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
    private boolean charging, mediaExpanded, fullscreen, calibrating;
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
        registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        getSystemService(DisplayManager.class).registerDisplayListener(displayListener, handler);
        displayListenerRegistered = true;
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(this);

        mediaTracker = new MediaTracker(this, this);
        mediaTracker.start();
        NotificationListener l = NotificationListener.get();
        if (l != null) l.rescanCalls();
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

    private Mode computeMode() {
        if (!prefs.enabled || !screenOn || cutout == null || !cutout.portrait) return Mode.HIDDEN;
        if (incomingCall != null && prefs.calls) return Mode.CALL_INCOMING;
        if (fullscreen && prefs.hideFullscreen && !calibrating) return Mode.HIDDEN;
        if (popup != null) return Mode.NOTIFICATION;
        if (charging) return Mode.CHARGING;
        MediaInfo mi = currentMedia();
        if (mediaExpanded && mediaVisible(mi)) return Mode.MEDIA_EXPANDED;
        if (ongoingCall != null && prefs.calls
                && (ongoingCall.test || !ongoingCall.packageName.equals(foregroundPkg))) {
            return Mode.CALL_COMPACT;
        }
        if (mediaVisible(mi)) return Mode.MEDIA_COMPACT;
        if (prefs.alwaysShow || calibrating) return Mode.IDLE;
        return Mode.HIDDEN;
    }

    private void updateState() {
        if (island == null) return;
        Mode m = computeMode();
        if (m != Mode.MEDIA_EXPANDED && mediaExpanded && !mediaVisible(currentMedia())) mediaExpanded = false;
        island.setMode(m);
        handler.removeCallbacks(progressTick);
        if (m == Mode.MEDIA_EXPANDED) handler.post(progressTick);
    }

    void setCalibrating(boolean on) {
        calibrating = on;
        updateState();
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
        if (l != null) l.rescanCalls();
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

    void onNotificationRemoved(String key) {
        boolean changed = false;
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
            default:
                break;
        }
    }

    @Override
    public void onOutsideTouch(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED) collapseMedia();
    }

    @Override
    public void onUserInteraction(Mode mode) {
        if (mode == Mode.MEDIA_EXPANDED) scheduleCollapse();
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
        return getString(R.string.diag_status,
                modeLabel(island != null ? island.getMode() : Mode.HIDDEN),
                mediaText,
                appLabel(foregroundPkg),
                getString(fullscreen ? R.string.diag_yes : R.string.diag_no));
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
}
