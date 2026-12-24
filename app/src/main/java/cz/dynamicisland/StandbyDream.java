package cz.dynamicisland;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.dreams.DreamService;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.util.Random;

/**
 * Ostrůvek jako spořič obrazovky Androidu (Nastavení → Displej → Spořič obrazovky → Dynamic Island).
 * Ukáže hodiny ve vzhledu zvoleném pro spořič při nabíjení, s datem, baterií a budíkem, v noci tmavě červené.
 * <p>
 * Když je v aplikaci spořič při nabíjení zapnutý, služba ostrůvku hned otevře plný spořič (přehrávač, oznámení,
 * přejetí). Android ho ale nechá pod spořičem obrazovky, proto se spořič obrazovky pak ukončí ({@link #leave}) –
 * hodiny jsou stejné, takže nic neprobliká. Bez služby (nebo když se plný nespustí) zůstanou aspoň hodiny.
 * Klepnutí spořič obrazovky ukončí, jak je u spořičů zvykem.
 */
public class StandbyDream extends DreamService {
    /** Je v nastavení systému jako spořič obrazovky vybraný tenhle (a zapnutý)? */
    static boolean selected(Context c) {
        try {
            android.content.ContentResolver cr = c.getContentResolver();
            if (android.provider.Settings.Secure.getInt(cr, "screensaver_enabled", 0) == 0) return false;
            String list = android.provider.Settings.Secure.getString(cr, "screensaver_components");
            if (list == null || list.isEmpty()) return false;
            android.content.ComponentName first = android.content.ComponentName.unflattenFromString(
                    list.split(",")[0].trim());
            return first != null && first.getPackageName().equals(c.getPackageName());
        } catch (RuntimeException e) {
            return false;   // nastavení nejde přečíst: radši ukázat návod
        }
    }

    private static WeakReference<StandbyDream> running = new WeakReference<>(null);

    /**
     * Plný spořič se otevřel pod spořičem obrazovky (Android dává spořič obrazovky vždy navrch): rozsvítit displej,
     * tím Android spořič obrazovky ukončí – náš, Pixelu i hodiny při slabém světle – a plný se ukáže. Bez rozsvícení
     * by po konci spořiče displej hned zhasl, čas zhasnutí už vypršel. Náhled našeho spořiče skončí sám.
     */
    static void leave(Context c, boolean dreaming) {
        StandbyDream d = running.get();
        if (d == null && !dreaming) return;
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm != null) {
            @SuppressWarnings("deprecation")
            PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                    | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "DynamicIsland:dream");
            wl.acquire(2000);
        }
        if (d != null) d.finish();
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private FrameLayout root;
    private StandbyClock face;
    private boolean registered;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_TIME_TICK.equals(i.getAction())) shift();
            refresh();
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(lp);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        face = new StandbyClock(this);
        face.setStyle(Prefs.sp(this).getInt(Prefs.STANDBY_CLOCK, StandbyClock.SIMPLE));
        face.setAccent(getColor(android.R.color.system_accent1_200));
        root.addView(face, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        refresh();
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        registerReceiver(receiver, f);
        registered = true;
        running = new WeakReference<>(this);
        refresh();
        IslandService s = IslandService.get();
        if (s != null) s.ourDreamStarted();   // na nabíječce hned plný spořič (přehrávač, oznámení, přejetí)
    }

    @Override
    public void onDreamingStopped() {
        super.onDreamingStopped();
        unregister();
    }

    @Override
    public void onDetachedFromWindow() {
        unregister();
        h.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private void unregister() {
        if (!registered) return;
        registered = false;
        if (running.get() == this) running.clear();
        IslandService s = IslandService.get();
        if (s != null) s.ourDreamStopped();
        try {
            unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void refresh() {
        if (face == null) return;
        Prefs p = Prefs.load(this);
        face.setStyle(p.standbyClock);
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean plugged = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        StandbyActivity.fillInfo(this, face, plugged);
        boolean night = StandbyActivity.nightNow(p);
        root.setLayerType(night ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE,
                night ? StandbyActivity.nightPaint() : null);
        setScreenBright(!night);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float want = night ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (lp.screenBrightness != want) {
            lp.screenBrightness = want;
            getWindow().setAttributes(lp);
        }
    }

    /** Každou minutu obsah nepatrně posunout, ať se OLED nevypaluje. */
    private void shift() {
        if (face == null) return;
        int r = Math.round(Math.min(root.getWidth(), root.getHeight()) * 0.025f);
        face.animate().translationX(random.nextInt(2 * r + 1) - r).translationY(random.nextInt(2 * r + 1) - r)
                .setDuration(2000).start();
    }
}
