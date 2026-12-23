package cz.dynamicisland;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Spořič při nabíjení: velké hodiny, datum, baterie, další budík a hudba přes celou obrazovku, i na zamčeném
 * telefonu (ovládání hudby jde bez odemčení). Spouští ho služba ostrůvku, když telefon nabíjí, je zamčený
 * a leží naležato (nebo vždy, podle volby), případně tlačítko Vyzkoušet v nastavení.
 * Zavře se po odpojení nabíječky, po otočení na výšku (u volby Naležato), přejetím nahoru nebo tlačítkem Zpět.
 */
public class StandbyActivity extends Activity {
    static final String EXTRA_TEST = "test";
    /** Jen pro zkoušku přes adb: na šířku bez otáčení telefonem. */
    static final String EXTRA_LAND = "land";
    static final int WHEN_LANDSCAPE = 0, WHEN_ALWAYS = 1;

    private static java.lang.ref.WeakReference<StandbyActivity> current = new java.lang.ref.WeakReference<>(null);
    private static boolean resumed;

    /** Spořič je otevřený (i když zrovna zhasl displej): služba ho znovu nespouští. */
    static boolean open() {
        return current.get() != null;
    }

    /** Spořič je vidět: ostrůvek nahoře se schová, ať není dvakrát. */
    static boolean visible() {
        return open() && resumed;
    }

    /** Zavřít (zkouška přes adb). */
    static void close() {
        StandbyActivity a = current.get();
        if (a != null) a.finish();
    }

    /** Hudba se změnila (volá služba). */
    static void refresh() {
        StandbyActivity a = current.get();
        if (a != null) a.bindMedia();
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private boolean test, night, land;
    private int size;
    private FrameLayout root;
    private LinearLayout content;
    private TextView clock, date, battery, alarm, hint, title, artist;
    private View music;
    private ImageView art;
    private ImageButton play;
    private ProgressBar progress;
    private float downY;
    private int primary, secondary;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_POWER_DISCONNECTED.equals(a)) {
                if (!test) finish();
                return;
            }
            if (Intent.ACTION_TIME_TICK.equals(a)) shift();
            refreshAll();
        }
    };

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            bindProgress();
            h.postDelayed(this, 1000);
        }
    };

    /** U volby Naležato: když telefon zůstane na výšku, spořič skončí (vzal sis ho do ruky). */
    private final Runnable portraitCheck = () -> {
        if (!test && !isFinishing() && !land && whenMode() == WHEN_LANDSCAPE) finish();
    };

    private final Runnable hideHint = () -> {
        if (hint != null) hint.animate().alpha(0f).setDuration(600).start();
    };

    @Override
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = new java.lang.ref.WeakReference<>(this);
        test = getIntent().getBooleanExtra(EXTRA_TEST, false);
        // Otáčet podle polohy telefonu i se zamčeným otáčením (spořič ve stojánku je na šířku).
        setRequestedOrientation(getIntent().getBooleanExtra(EXTRA_LAND, false)
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(lp);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setOnTouchListener(this::onTouch);   // přejetí nahoru = odchod; čtečka obrazovky má tlačítko Zpět
        setContentView(root);
        hideBars();
        build();
        h.postDelayed(portraitCheck, 2500);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        hideBars();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        registerReceiver(receiver, f);
        refreshAll();
        h.post(progressTick);
        notifyService();
        // Mezitím se mohla odpojit nabíječka (displej byl zhasnutý).
        if (!test && !plugged()) finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        try {
            unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        h.removeCallbacks(progressTick);
        notifyService();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (current.get() == this) current.clear();
        resumed = false;
        notifyService();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
        refreshAll();
        h.removeCallbacks(portraitCheck);
        if (!land) h.postDelayed(portraitCheck, 1500);
    }

    private void notifyService() {
        IslandService s = IslandService.get();
        if (s != null) s.onStandbyChanged();
    }

    private void hideBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    private int whenMode() {
        return Prefs.sp(this).getInt(Prefs.STANDBY_WHEN, WHEN_LANDSCAPE);
    }

    private boolean plugged() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    // ------------------------------------------------------------------ rozložení

    private void build() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        size = Math.min(dm.widthPixels, dm.heightPixels);
        root.removeAllViews();

        content = new LinearLayout(this);
        content.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int pad = px(0.06f);
        content.setPadding(pad, pad, pad, pad);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        clock = text(land ? 0.36f : 0.30f, Typeface.create(Typeface.create("google-sans", Typeface.NORMAL), 300, false));
        clock.setIncludeFontPadding(false);
        clock.setLetterSpacing(-0.02f);
        date = text(0.058f, Typeface.create("google-sans-medium", Typeface.NORMAL));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER);
        battery = text(0.048f, Typeface.create("google-sans-text", Typeface.NORMAL));
        alarm = text(0.048f, Typeface.create("google-sans-text", Typeface.NORMAL));
        info.addView(battery);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = px(0.06f);
        info.addView(alarm, alp);
        left.addView(clock);
        left.addView(date, margins(0.01f));
        left.addView(info, margins(0.03f));

        music = buildMusic();
        if (land) {
            content.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = px(0.05f);
            content.addView(music, mlp);
        } else {
            content.addView(left);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = px(0.14f);
            content.addView(music, mlp);
        }

        hint = text(0.04f, Typeface.create("google-sans-text", Typeface.NORMAL));
        hint.setText(R.string.standby_hint);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hlp.bottomMargin = px(0.05f);
        root.addView(hint, hlp);
        showHint();
        bindMedia();
    }

    private View buildMusic() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(land ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        float radius = px(0.04f);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        art.setClipToOutline(true);
        int artSize = px(land ? 0.40f : 0.30f);
        box.addView(art, new LinearLayout.LayoutParams(artSize, artSize));

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(land ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        title = text(0.052f, Typeface.create("google-sans-medium", Typeface.NORMAL));
        artist = text(0.042f, Typeface.create("google-sans-text", Typeface.NORMAL));
        for (TextView t : new TextView[]{title, artist}) {
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            if (!land) t.setGravity(Gravity.START);
        }
        text.addView(title);
        text.addView(artist);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(0.012f));
        plp.topMargin = px(0.02f);
        text.addView(progress, plp);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controls.addView(control(R.drawable.ic_skip_previous, R.string.standby_prev, IslandView.CMD_PREV));
        play = control(R.drawable.ic_play, R.string.standby_play, IslandView.CMD_TOGGLE);
        controls.addView(play);
        controls.addView(control(R.drawable.ic_skip_next, R.string.standby_next, IslandView.CMD_NEXT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = px(0.01f);
        text.addView(controls, clp);

        LinearLayout.LayoutParams tlp = land
                ? new LinearLayout.LayoutParams(artSize + px(0.12f), ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (land) tlp.topMargin = px(0.03f);
        else tlp.leftMargin = px(0.05f);
        box.addView(text, tlp);
        return box;
    }

    private ImageButton control(int icon, int desc, int command) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setContentDescription(getString(desc));
        b.setBackground(null);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = px(0.025f);
        b.setPadding(p, p, p, p);
        b.setOnClickListener(v -> {
            IslandService s = IslandService.get();
            if (s != null) s.onMediaCommand(command);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
        });
        b.setLayoutParams(new LinearLayout.LayoutParams(px(0.15f), px(0.13f)));
        return b;
    }

    private TextView text(float sizeFraction, Typeface tf) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * sizeFraction);
        t.setTypeface(tf);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private LinearLayout.LayoutParams margins(float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(top);
        return lp;
    }

    private int px(float fraction) {
        return Math.round(size * fraction);
    }

    // ------------------------------------------------------------------ obsah

    private void refreshAll() {
        applyNight();
        Date now = new Date();
        clock.setText(DateFormat.format(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", now));
        Locale loc = getResources().getConfiguration().getLocales().get(0);
        date.setText(DateFormat.format(DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), now));
        bindBattery();
        bindAlarm();
        bindMedia();
    }

    private void bindBattery() {
        BatteryManager bm = getSystemService(BatteryManager.class);
        int level = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
        if (level < 0) {
            battery.setVisibility(View.GONE);
            return;
        }
        battery.setVisibility(View.VISIBLE);
        String text = level + " %";
        long ms = bm.computeChargeTimeRemaining();
        if (ms > 0 && level < 100) {
            text = getString(R.string.standby_battery, text, getString(R.string.charging_full_at,
                    DateFormat.getTimeFormat(this).format(new Date(System.currentTimeMillis() + ms))));
        }
        battery.setText(text);
        icon(battery, plugged() ? R.drawable.ic_bolt : R.drawable.ic_battery_full);
    }

    private void bindAlarm() {
        AlarmManager am = getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
        long in = next != null ? next.getTriggerTime() - System.currentTimeMillis() : -1;
        if (in <= 0 || in > 24 * 3600_000L) {
            alarm.setVisibility(View.GONE);
            return;
        }
        alarm.setVisibility(View.VISIBLE);
        alarm.setText(DateFormat.getTimeFormat(this).format(new Date(next.getTriggerTime())));
        icon(alarm, R.drawable.ic_alarm);
    }

    private void icon(TextView t, int res) {
        Drawable d = getDrawable(res);
        if (d == null) return;
        d = d.mutate();
        int s = Math.round(t.getTextSize());
        d.setBounds(0, 0, s, s);
        d.setTint(secondary);
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(Math.round(s * 0.3f));
    }

    private void bindMedia() {
        if (music == null) return;
        IslandService s = IslandService.get();
        MediaInfo mi = s != null ? s.standbyMedia() : null;
        if (mi == null) {
            music.setVisibility(View.GONE);
            return;
        }
        music.setVisibility(View.VISIBLE);
        if (mi.art != null) art.setImageBitmap(mi.art);
        else art.setImageDrawable(mi.appIcon);
        title.setText(mi.title);
        artist.setText(!TextUtils.isEmpty(mi.artist) ? mi.artist : mi.appName);
        play.setImageResource(mi.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getString(mi.playing ? R.string.standby_pause : R.string.standby_play));
        bindProgress();
        applyNight();
    }

    private void bindProgress() {
        IslandService s = IslandService.get();
        MediaInfo mi = s != null ? s.standbyMedia() : null;
        if (mi == null || mi.duration <= 0) {
            progress.setVisibility(View.INVISIBLE);
            return;
        }
        progress.setVisibility(View.VISIBLE);
        progress.setProgress((int) (mi.currentPosition() * 1000 / mi.duration));
    }

    /** V noci tmavě červené a ztlumené (hodiny podle Jinak v noci), jinak bílé s barvou systému. */
    private void applyNight() {
        Prefs p = Prefs.load(this);
        int hour = java.time.LocalTime.now().getHour();
        boolean inNight = p.nightFrom > p.nightTo ? hour >= p.nightFrom || hour < p.nightTo
                : hour >= p.nightFrom && hour < p.nightTo;
        night = p.standbyNight && inNight;
        primary = night ? 0xFFB3261E : 0xFFFFFFFF;
        secondary = night ? 0xFF7A1A14 : 0xB3FFFFFF;
        int accent = night ? primary : getColor(android.R.color.system_accent1_200);
        clock.setTextColor(primary);
        date.setTextColor(accent);
        battery.setTextColor(secondary);
        alarm.setTextColor(secondary);
        hint.setTextColor(secondary);
        title.setTextColor(primary);
        artist.setTextColor(secondary);
        ColorStateList tint = ColorStateList.valueOf(primary);
        for (int i = 0; i < ((ViewGroup) play.getParent()).getChildCount(); i++) {
            ((ImageButton) ((ViewGroup) play.getParent()).getChildAt(i)).setImageTintList(tint);
        }
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(secondary));
        if (night) {
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(0f);
            m.postConcat(new ColorMatrix(new float[]{0.7f, 0, 0, 0, 0, 0, 0.12f, 0, 0, 0, 0, 0, 0.1f, 0, 0, 0, 0, 0, 1, 0}));
            art.setColorFilter(new ColorMatrixColorFilter(m));
            art.setImageAlpha(140);
        } else {
            art.clearColorFilter();
            art.setImageAlpha(255);
        }
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        float want = night ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (lp.screenBrightness != want) {
            lp.screenBrightness = want;
            getWindow().setAttributes(lp);
        }
    }

    /** Každou minutu celý obsah nepatrně posunout, ať se OLED nevypaluje. */
    private void shift() {
        int r = px(0.025f);
        content.animate().translationX(random.nextInt(2 * r + 1) - r).translationY(random.nextInt(2 * r + 1) - r)
                .setDuration(2000).start();
    }

    // ------------------------------------------------------------------ odchod

    private void showHint() {
        hint.setAlpha(1f);
        h.removeCallbacks(hideHint);
        h.postDelayed(hideHint, 4000);
    }

    private boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = e.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (downY - e.getY() > size * 0.18f) leave();
                else showHint();
                v.performClick();
                return true;
            default:
                return true;
        }
    }

    /** Přejetí nahoru: na zamčeném telefonu nejdřív odemknout, pak spořič zavřít. */
    private void leave() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) {
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() {
                    finish();
                }
            });
        } else {
            finish();
        }
    }

    // ------------------------------------------------------------------ poloha telefonu

    /**
     * Leží telefon naležato (na šířku, třeba ve stojánku)? Krátce přečte akcelerometr, i při zhasnutém displeji.
     * Naplocho na stole se nepočítá.
     */
    static void checkLandscape(Context c, Consumer<Boolean> done) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        Sensor acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (acc == null) {
            done.accept(false);
            return;
        }
        PowerManager pm = c.getSystemService(PowerManager.class);
        PowerManager.WakeLock wl = pm != null ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DynamicIsland:standby") : null;
        if (wl != null) wl.acquire(3000);
        Handler h = new Handler(Looper.getMainLooper());
        float[] sum = new float[3];
        int[] n = {0};
        boolean[] over = {false};
        SensorEventListener[] l = new SensorEventListener[1];
        Runnable finish = () -> {
            if (over[0]) return;
            over[0] = true;
            sm.unregisterListener(l[0]);
            boolean result = false;
            if (n[0] > 0) {
                float x = Math.abs(sum[0] / n[0]), y = Math.abs(sum[1] / n[0]), z = Math.abs(sum[2] / n[0]);
                result = x > 4.5f && x > y + 1.5f && z < 8.5f;
                android.util.Log.d("DynamicIsland", String.format(Locale.ROOT,
                        "spořič: poloha x=%.1f y=%.1f z=%.1f", sum[0] / n[0], sum[1] / n[0], sum[2] / n[0]));
            }
            if (wl != null && wl.isHeld()) wl.release();
            done.accept(result);
        };
        l[0] = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                for (int i = 0; i < 3; i++) sum[i] += e.values[i];
                if (++n[0] >= 6) h.post(finish);
            }

            @Override
            public void onAccuracyChanged(Sensor s, int a) {
            }
        };
        sm.registerListener(l[0], acc, SensorManager.SENSOR_DELAY_GAME, h);
        h.postDelayed(finish, 1500);
    }
}
