package cz.dynamicisland;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.Locale;
import java.util.Random;
import java.util.function.IntConsumer;

/**
 * Spořič při nabíjení: velké hodiny v sedmi vzhledech, nebo – když hraje hudba – velký přehrávač ve stejném
 * vzhledu jako v ostrůvku. Funguje i na zamčeném telefonu (hudbu ovládáš bez odemčení). Spouští ho služba
 * ostrůvku, když telefon na nabíječce zamkneš nebo když zhasne sám, případně tlačítko Vyzkoušet v nastavení.
 * Přejetí do strany = jiné hodiny, nahoru = odchod. Zavře se i po odpojení nabíječky a po odemčení.
 */
public class StandbyActivity extends Activity {
    static final String EXTRA_TEST = "test";
    /** Jen pro zkoušku přes adb: na šířku bez otáčení telefonem. */
    static final String EXTRA_LAND = "land";
    /** Jak telefon leží (zjistí služba těsně před spuštěním): naplocho na stole → na šířku. */
    static final String EXTRA_POSE = "pose";
    /** Jen pro zkoušku přes adb: jiný skin přehrávače, než je nastavený (nastavení se nemění). */
    static final String EXTRA_SKIN = "skin";
    /** Jen pro zkoušku přes adb: na výšku, a noční ztlumení hned. */
    static final String EXTRA_PORT = "port", EXTRA_NIGHT = "night";
    /** Vyzkoušet z nastavení: po chvíli přijde ukázkové oznámení. */
    static final String EXTRA_DEMO = "demo";
    /** Jen pro zkoušku přes adb: oznámení jako na zamčeném telefonu, i když je odemčený. */
    static final String EXTRA_LOCKED = "locked";
    static final int WHEN_ALWAYS = 0, WHEN_STAND = 1;
    static final int POSE_UNKNOWN = 0, POSE_UPRIGHT = 1, POSE_FLAT = 2, POSE_FACE_DOWN = 3;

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

    /** Nové nebo změněné oznámení (volá služba). */
    static void notification(NotifInfo n) {
        StandbyActivity a = current.get();
        if (a != null && a.notifs != null) a.notifs.posted(n);
    }

    static void notificationRemoved(String key) {
        StandbyActivity a = current.get();
        if (a != null && a.notifs != null) a.notifs.removed(key);
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private boolean test, night, land, nightApplied;
    private int size, accent;
    private FrameLayout root, content;
    private StandbyClock face;
    private StandbyPlayer player;
    private View chip;
    /** Dole na hodinách: kulička s oznámeními a štítek s písničkou. */
    private LinearLayout bar;
    private StandbyNotifs notifs;
    /** Výřez kamery nahoře (na výšku): nové oznámení se ukáže pod ním. */
    private int cutTop;
    private ImageView chipArt;
    private TextView chipText, hint;
    /** Ukazuje se přehrávač (hraje hudba a uživatel neodešel na hodiny). */
    private boolean onPlayer;
    /** Uživatel z přehrávače přejel na hodiny: do konce téhle hudby zůstanou hodiny. */
    private boolean leftPlayer, hadMusic;
    private float downX, downY;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_POWER_DISCONNECTED.equals(a) || Intent.ACTION_USER_PRESENT.equals(a)) {
                // Odpojená nabíječka, nebo telefon odemčený otiskem: spořič už nepotřebuješ.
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
            MediaInfo mi = media();
            if (player != null && onPlayer && mi != null) player.position(mi);
            h.postDelayed(this, 1000);
        }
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
        // Naplocho na stole na šířku (podle čidla nejde poznat, jak se díváš); jinak podle polohy telefonu,
        // i se zamčeným otáčením (ve stojánku na šířku i na výšku).
        int pose = getIntent().getIntExtra(EXTRA_POSE, POSE_UNKNOWN);
        setRequestedOrientation(getIntent().getBooleanExtra(EXTRA_LAND, false)
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : getIntent().getBooleanExtra(EXTRA_PORT, false)
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                : pose == POSE_FLAT ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(lp);
        accent = getColor(android.R.color.system_accent1_200);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setOnTouchListener(this::onTouch);   // přejetí = jiné hodiny / odchod; čtečka obrazovky má Zpět
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.view.DisplayCutout dc = in.getDisplayCutout();
            cutTop = dc != null ? dc.getSafeInsetTop() : 0;
            if (notifs != null) notifs.setTopInset(cutTop);
            return in;
        });
        setContentView(root);
        hideBars();
        notifs = new StandbyNotifs(this, this::openNotification);
        IslandService s = IslandService.get();
        if (s != null) notifs.seed(s.standbyNotifications());
        if (getIntent().getBooleanExtra(EXTRA_LOCKED, false)) notifs.setForceLocked(true);
        build();
        if (getIntent().getBooleanExtra(EXTRA_DEMO, false)) {
            h.postDelayed(() -> {
                IslandService is = IslandService.get();
                if (is != null) is.testStandbyNotification(0);
            }, 2500);
        }
        // Otevřený pod spořičem obrazovky: ten skončí a tenhle se ukáže.
        IslandService service = IslandService.get();
        StandbyDream.leave(this, service != null && service.dreamingNow());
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
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        registerReceiver(receiver, f);
        refreshAll();
        notifs.resume();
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
        notifs.pause();
        notifyService();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        notifs.destroy();
        if (current.get() == this) current.clear();
        resumed = false;
        notifyService();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
        refreshAll();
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

    private boolean plugged() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private MediaInfo media() {
        IslandService s = IslandService.get();
        return s != null ? s.standbyMedia() : null;
    }

    // ------------------------------------------------------------------ rozložení

    private void build() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        size = Math.min(dm.widthPixels, dm.heightPixels);
        root.removeAllViews();
        player = null;

        // Obsah se každou minutu nepatrně posune (OLED); proto je všechno v jednom rámu.
        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        face = new StandbyClock(this);
        face.setStyle(Prefs.sp(this).getInt(Prefs.STANDBY_CLOCK, StandbyClock.SIMPLE));
        face.setAccent(accent);
        content.addView(face, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        chip = buildChip();
        notifs.build(size, land);
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable gap = new GradientDrawable();
        gap.setSize(px(0.025f), 1);
        bar.setDividerDrawable(gap);          // mezera jen mezi viditelnými
        bar.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        bar.addView(notifs.pill());
        bar.addView(chip);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        clp.bottomMargin = px(0.05f);
        content.addView(bar, clp);
        face.post(this::placeBar);

        hint = new TextView(this);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.04f);
        hint.setTypeface(Typeface.create("google-sans-text", Typeface.NORMAL));
        hint.setTextColor(0xB3FFFFFF);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(size * 0.01f, 0, 0, 0xFF000000);
        hint.setText(R.string.standby_hint);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hlp.topMargin = px(0.04f);
        root.addView(hint, hlp);
        root.addView(notifs.banner(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        notifs.setTopInset(land ? 0 : cutTop);
        root.addView(notifs.panel(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        nightApplied = false;
        bindMedia();
        showHint(null);
    }

    /** Na hodinách při hudbě: malý štítek s písničkou dole; klepnutím zpět na přehrávač. */
    private View buildChip() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        int pad = px(0.02f);
        c.setPadding(pad, pad, px(0.035f), pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1C1C1F);
        bg.setCornerRadius(size);
        c.setBackground(bg);
        chipArt = new ImageView(this);
        chipArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int s = px(0.075f);
        Ui.circle(chipArt);
        c.addView(chipArt, new LinearLayout.LayoutParams(s, s));
        chipText = new TextView(this);
        chipText.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.04f);
        chipText.setTypeface(Typeface.create("google-sans-text", Typeface.NORMAL));
        chipText.setTextColor(0xE6FFFFFF);
        chipText.setSingleLine(true);
        chipText.setEllipsize(TextUtils.TruncateAt.END);
        chipText.setMaxWidth(px(land ? 1.1f : 0.7f));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(px(0.025f));
        c.addView(chipText, tlp);
        c.setContentDescription(getString(R.string.standby_back_to_player));
        c.setOnClickListener(v -> {
            leftPlayer = false;
            bindMedia();
        });
        c.setVisibility(View.GONE);
        return c;
    }

    private int px(float fraction) {
        return Math.round(size * fraction);
    }

    /** Lišta dole tam, kde ji zvolené hodiny nezakryjí (třeba nad šestkou ciferníku). */
    private void placeBar() {
        if (bar == null || face == null || face.getWidth() == 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
        int bottom = face.barBottom();
        if (lp.bottomMargin != bottom) {
            lp.bottomMargin = bottom;
            bar.setLayoutParams(lp);
        }
        bar.setTranslationX(face.barCenterX() - face.getWidth() / 2f);
    }

    /** Klepnutí na oznámení: otevřít aplikaci (zamčený telefon se nejdřív odemkne). */
    private void openNotification(NotifInfo n) {
        IslandService s = IslandService.get();
        if (s == null || n.test) return;
        s.openFromStandby(n);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km == null || !km.isKeyguardLocked()) finish();
    }

    // ------------------------------------------------------------------ obsah

    private void refreshAll() {
        applyNight();
        notifs.setPrefs(Prefs.load(this));
        CharSequence date = fillInfo(this, face, plugged());
        Date now = new Date();
        if (player != null) {
            player.setClock(DateFormat.format(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", now), date);
        }
        bindMedia();
    }

    /**
     * Datum, baterie s časem nabití a další budík do hodin (i pro spořič obrazovky {@link StandbyDream}).
     * @return celé datum („čtvrtek 24. prosince“)
     */
    static CharSequence fillInfo(Context c, StandbyClock face, boolean plugged) {
        Date now = new Date();
        Locale loc = c.getResources().getConfiguration().getLocales().get(0);
        CharSequence date = DateFormat.format(DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), now);
        CharSequence weekday = DateFormat.format("EEEE", now);
        CharSequence dayMonth = DateFormat.format(DateFormat.getBestDateTimePattern(loc, "dMMMM"), now);
        BatteryManager bm = c.getSystemService(BatteryManager.class);
        int level = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
        CharSequence note = "";
        // Když ochrana baterie drží nabití (třeba na 80 %), systém vrací skoro nulový zbytek: pak čas nepsat.
        long ms = bm != null && bm.isCharging() ? bm.computeChargeTimeRemaining() : -1;
        if (ms >= 60_000 && level < 100) {
            note = c.getString(R.string.charging_full_at,
                    DateFormat.getTimeFormat(c).format(new Date(System.currentTimeMillis() + ms)));
        }
        face.setInfo(weekday, dayMonth, date, level, plugged, note, nextAlarm(c));
        return date;
    }

    /** Je teď noc podle hodin „Jinak v noci“ a má se spořič ztlumit? */
    static boolean nightNow(Prefs p) {
        int hour = java.time.LocalTime.now().getHour();
        boolean inNight = p.nightFrom > p.nightTo ? hour >= p.nightFrom || hour < p.nightTo
                : hour >= p.nightFrom && hour < p.nightTo;
        return p.standbyNight && inNight;
    }

    /** Noční barevný filtr: všechno tmavě červené (jedna vrstva pro celé okno). */
    static Paint nightPaint() {
        ColorMatrix m = new ColorMatrix(new float[]{
                0.25f, 0.5f, 0.1f, 0, 0,
                0.02f, 0.04f, 0.01f, 0, 0,
                0.015f, 0.03f, 0.005f, 0, 0,
                0, 0, 0, 0.85f, 0});
        Paint lp = new Paint();
        lp.setColorFilter(new ColorMatrixColorFilter(m));
        return lp;
    }

    /** Čas dalšího budíku, jen když zvoní do 24 hodin. */
    static CharSequence nextAlarm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
        long in = next != null ? next.getTriggerTime() - System.currentTimeMillis() : -1;
        if (in <= 0 || in > 24 * 3600_000L) return "";
        return DateFormat.getTimeFormat(c).format(new Date(next.getTriggerTime()));
    }

    /** Hraje hudba → přehrávač (pokud jsi z něj neodešel na hodiny), jinak hodiny a případně štítek s písničkou. */
    private void bindMedia() {
        if (face == null) return;
        MediaInfo mi = media();
        boolean music = mi != null;
        if (music && !hadMusic) leftPlayer = false;   // nová hudba: zase přehrávač
        hadMusic = music;
        boolean wantPlayer = music && !leftPlayer;
        if (wantPlayer) {
            Prefs p = Prefs.load(this);
            int skin = getIntent().getIntExtra(EXTRA_SKIN, -1);
            if (skin >= 0) p.playerSkin = skin;
            if (player == null || player.skin != StandbyPlayer.skinOf(p)) {
                if (player != null) content.removeView(player);
                player = new StandbyPlayer(this, p, land, size);
                content.addView(player, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                Date now = new Date();
                Locale loc = getResources().getConfiguration().getLocales().get(0);
                player.setClock(DateFormat.format(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", now),
                        DateFormat.format(DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), now));
            }
            player.bind(mi);
        }
        onPlayer = wantPlayer;
        if (player != null) player.setVisibility(wantPlayer ? View.VISIBLE : View.GONE);
        // Schované hodiny se nekreslí, a tak ani neanimují (šetří baterii).
        face.setVisibility(wantPlayer ? View.GONE : View.VISIBLE);
        notifs.setClockPage(!wantPlayer);
        boolean showChip = music && !wantPlayer;
        chip.setVisibility(showChip ? View.VISIBLE : View.GONE);
        if (showChip) {
            CharSequence song = !TextUtils.isEmpty(mi.title) ? mi.title : mi.appName;
            chipText.setText(TextUtils.isEmpty(mi.artist) ? song : song + " · " + mi.artist);
            if (mi.art != null) chipArt.setImageBitmap(mi.art);
            else chipArt.setImageDrawable(mi.appIcon);
        }
    }

    /** V noci všechno tmavě červené (jedním barevným filtrem pro všechny vzhledy) a jas skoro na nule. */
    private void applyNight() {
        boolean want = nightNow(Prefs.load(this)) || getIntent().getBooleanExtra(EXTRA_NIGHT, false);
        if (want == night && nightApplied) return;
        night = want;
        nightApplied = true;
        if (night) {
            root.setLayerType(View.LAYER_TYPE_HARDWARE, nightPaint());
        } else {
            root.setLayerType(View.LAYER_TYPE_NONE, null);
        }
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    /** Každou minutu celý obsah nepatrně posunout, ať se OLED nevypaluje. */
    private void shift() {
        int r = px(0.025f);
        content.animate().translationX(random.nextInt(2 * r + 1) - r).translationY(random.nextInt(2 * r + 1) - r)
                .setDuration(2000).start();
    }

    // ------------------------------------------------------------------ gesta

    /** Krátce ukáže nápovědu, nebo název právě zvolených hodin. */
    private void showHint(CharSequence text) {
        hint.setText(text != null ? text : getText(onPlayer ? R.string.standby_hint_player : R.string.standby_hint));
        hint.animate().cancel();
        hint.setAlpha(1f);
        h.removeCallbacks(hideHint);
        h.postDelayed(hideHint, text != null ? 1800 : 4000);
    }

    private boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                return true;
            case MotionEvent.ACTION_UP:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (-dy > size * 0.18f && -dy > Math.abs(dx)) leave();
                else if (Math.abs(dx) > size * 0.15f && Math.abs(dx) > Math.abs(dy)) swipe(dx < 0 ? 1 : -1);
                else showHint(null);
                v.performClick();
                return true;
            default:
                return true;
        }
    }

    /** Do strany: z přehrávače na hodiny, na hodinách další (předchozí) vzhled; volba se uloží. */
    private void swipe(int dir) {
        v(android.view.HapticFeedbackConstants.CLOCK_TICK);
        if (onPlayer) {
            leftPlayer = true;
            bindMedia();
            showHint(getText(StandbyClock.NAMES[face.style()]));
            return;
        }
        int next = (face.style() + dir + StandbyClock.COUNT) % StandbyClock.COUNT;
        face.setStyle(next);
        placeBar();
        Prefs.sp(this).edit().putInt(Prefs.STANDBY_CLOCK, next).apply();
        showHint(getText(StandbyClock.NAMES[next]));
    }

    private void v(int feedback) {
        root.performHapticFeedback(feedback);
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
     * Jak telefon leží: stojí (ve stojánku, na šířku i na výšku), leží naplocho displejem nahoru, nebo
     * displejem dolů. Krátce přečte akcelerometr, i při zhasnutém displeji.
     */
    static void checkPose(Context c, IntConsumer done) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        Sensor acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (acc == null) {
            done.accept(POSE_UNKNOWN);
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
            int pose = POSE_UNKNOWN;
            if (n[0] > 0) {
                float x = sum[0] / n[0], y = sum[1] / n[0], z = sum[2] / n[0];
                // Naplocho = odklon od vodorovné méně než asi 35°; stojánek bývá 60–80°.
                pose = z < -7f ? POSE_FACE_DOWN : z > 8f ? POSE_FLAT : POSE_UPRIGHT;
                android.util.Log.d("DynamicIsland", String.format(Locale.ROOT,
                        "spořič: poloha x=%.1f y=%.1f z=%.1f → %d", x, y, z, pose));
            }
            if (wl != null && wl.isHeld()) wl.release();
            done.accept(pose);
        };
        l[0] = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                for (int i = 0; i < 3; i++) sum[i] += e.values[i];
                if (++n[0] >= 5) h.post(finish);
            }

            @Override
            public void onAccuracyChanged(Sensor s, int a) {
            }
        };
        sm.registerListener(l[0], acc, SensorManager.SENSOR_DELAY_GAME, h);
        h.postDelayed(finish, 1200);
    }
}
