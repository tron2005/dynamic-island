package cz.dynamicisland;

import android.content.Context;
import android.graphics.Color;
import android.hardware.lights.Light;
import android.hardware.lights.LightState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.SystemServiceHelper;

/**
 * Zadní světlo HiLight na Pixelu 11 Pro, Pro XL a Pro Fold: osm barevných diod. Ovládá je systémová služba
 * „lights“, kterou smí otevřít jen shell, proto přes Shizuku (stejnou cestou jde HiLight Studio).
 * Rozhraní není veřejné: volá se přímo binderem s čísly metod ověřenými na Androidu 17
 * (1 getLights, 3 openSession(token, priorita), 4 closeSession(token), 5 setLightStates(token, id[], stav[])).
 * Světlo svítí jen krátce: diody samy zhasnou, když svítily víc než polovinu posledních 10 minut, a tak
 * oznámení hlídají vlastní rozpočet. Sezení se otevře jen na dobu efektu, pak se zase pustí.
 */
final class HiLight {
    private HiLight() {}

    private static final String TAG = "DynamicIsland";
    static final int FX_PULSE = 0, FX_COMET = 1, FX_RAINBOW = 2;
    /** Důležitost: silnější efekt přebije slabší, slabší silnější nepřeruší. */
    static final int LEVEL_NOTIF = 1, LEVEL_CHARGING = 2, LEVEL_ALARM = 3, LEVEL_CALL = 4, LEVEL_TEST = 5;
    static final int CALL_GREEN = 0xFF30D158, ALARM_AMBER = 0xFFFF9F0A;

    private static final String DESCRIPTOR = "android.hardware.lights.ILightsManager";
    private static final int TX_GET_LIGHTS = IBinder.FIRST_CALL_TRANSACTION;
    private static final int TX_OPEN = IBinder.FIRST_CALL_TRANSACTION + 2;
    private static final int TX_CLOSE = IBinder.FIRST_CALL_TRANSACTION + 3;
    private static final int TX_SET = IBinder.FIRST_CALL_TRANSACTION + 4;
    private static final int PRIORITY = 1;
    private static final long FRAME_MS = 40;
    /** Oznámení smí svítit nejvýš 3 minuty z posledních 10 (diody samy vypnou až nad polovinou). */
    private static final long BUDGET_WINDOW = 10 * 60_000L, BUDGET_NOTIF = 3 * 60_000L;

    /** Jeden snímek efektu: do {@code out} barvy diod podle pořadí, vrátí false, když efekt skončil. */
    interface Effect {
        boolean frame(long t, int[] out);
    }

    private static HandlerThread thread;
    private static Handler h;
    private static int[] ids;            // diody podle pořadí (ordinal)
    private static IBinder service;
    private static Binder session;
    private static volatile Effect effect;
    private static volatile int effectLevel;
    private static long effectStart, effectMax;
    private static volatile float scale = 0.5f;
    private static int[] last;
    private static PowerManager.WakeLock wake;
    private static long litSince;
    private static final ArrayDeque<long[]> lit = new ArrayDeque<>();
    private static volatile String lastError;

    /** Telefon, který zadní světlo má (Pixel 11 Pro, Pro XL, Pro Fold). */
    static boolean supported() {
        String m = Build.MODEL != null ? Build.MODEL.toLowerCase(Locale.ROOT) : "";
        return "google".equalsIgnoreCase(Build.MANUFACTURER) && m.contains("pixel 11 pro");
    }

    /** Android, na kterém jsou čísla metod systémové služby ověřená. */
    private static final int TESTED_SDK = 37;

    /**
     * Rozhraní světel není veřejné a s novým Androidem se může změnit. Na neověřené verzi se proto světlo
     * nepoužívá; volba uživatele zůstane uložená a po ověření v nové verzi aplikace zase platí.
     */
    static boolean tested() {
        return Build.VERSION.SDK_INT == TESTED_SDK;
    }

    static boolean usable() {
        return supported() && tested() && ShizukuSupport.permitted();
    }

    /** Jas 0 nízký, 1 střední, 2 vysoký. */
    static void setLevel(int level) {
        scale = level <= 0 ? 0.22f : level == 1 ? 0.5f : 1f;
    }

    /**
     * Přehrát efekt. Slabší efekt silnější nepřeruší; oznámení se vynechá, když už světlo v posledních
     * 10 minutách svítilo moc dlouho.
     */
    static void play(Context c, Effect e, int level, long maxMs) {
        if (!usable()) return;
        ensureThread(c);
        h.post(() -> {
            if (effect != null && effectLevel > level) return;
            if (level == LEVEL_NOTIF && litLastWindow() > BUDGET_NOTIF) return;
            effect = e;
            effectLevel = level;
            effectStart = SystemClock.uptimeMillis();
            effectMax = maxMs;
            if (wake != null) wake.acquire(Math.min(maxMs, 90_000L) + 500);
            h.removeCallbacks(TICK);
            h.post(TICK);
        });
    }

    /** Ukončit efekt dané důležitosti (třeba hovor přijat), slabší nebo silnější nechá být. */
    static void stop(int level) {
        if (h == null) return;
        h.post(() -> {
            if (effect != null && effectLevel == level) finish();
        });
    }

    /** Zhasnout cokoli (hlavní vypínač vypnut). */
    static void stopAll() {
        if (h == null) return;
        h.post(() -> {
            if (effect != null) finish();
        });
    }

    /** Co se při posledním pokusu pokazilo, null = rozsvítilo se. */
    static String error() {
        return lastError;
    }

    static boolean playing(int level) {
        return effect != null && effectLevel == level;
    }

    static String debugState() {
        if (!supported()) return "zadní světlo: tenhle telefon ho nemá";
        if (!tested()) return "zadní světlo: na Androidu " + Build.VERSION.SDK_INT + " zatím neověřené";
        return "zadní světlo: " + (effect != null ? "svítí (úroveň " + effectLevel + ")" : "zhasnuto")
                + ", diod=" + (ids != null ? ids.length : "?")
                + ", za 10 min svítilo " + litLastWindow() / 1000 + " s"
                + (lastError != null ? ", chyba: " + lastError : "");
    }

    // ------------------------------------------------------------------ smyčka

    private static synchronized void ensureThread(Context c) {
        if (thread != null) return;
        thread = new HandlerThread("hilight");
        thread.start();
        h = new Handler(thread.getLooper());
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm != null) {
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DynamicIsland:hilight");
            wake.setReferenceCounted(false);
        }
    }

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            Effect e = effect;
            if (e == null) return;
            try {
                if (!open()) {
                    finish();
                    return;
                }
                int[] out = new int[ids.length];
                long t = SystemClock.uptimeMillis() - effectStart;
                boolean more = t < effectMax && e.frame(t, out);
                if (!more) {
                    finish();
                    return;
                }
                for (int i = 0; i < out.length; i++) out[i] = dim(out[i]);
                send(out);
                h.postDelayed(this, FRAME_MS);
            } catch (Throwable t) {
                lastError = t.getClass().getSimpleName();
                Log.w(TAG, "zadní světlo", t);
                effect = null;
                drop();
            }
        }
    };

    private static void finish() {
        effect = null;
        h.removeCallbacks(TICK);
        try {
            if (session != null && ids != null) send(new int[ids.length]);
        } catch (Throwable ignored) {
        }
        close();
        if (wake != null && wake.isHeld()) wake.release();
    }

    // ------------------------------------------------------------------ rozpočet svícení

    private static synchronized void noteLit(boolean on) {
        long now = SystemClock.elapsedRealtime();
        if (on && litSince == 0) litSince = now;
        if (!on && litSince != 0) {
            lit.add(new long[]{litSince, now});
            litSince = 0;
        }
        while (!lit.isEmpty() && lit.peekFirst()[1] < now - BUDGET_WINDOW) lit.pollFirst();
    }

    private static synchronized long litLastWindow() {
        long now = SystemClock.elapsedRealtime(), from = now - BUDGET_WINDOW, sum = 0;
        for (long[] p : lit.toArray(new long[0][])) sum += p[1] - Math.max(p[0], from);
        if (litSince != 0) sum += now - Math.max(litSince, from);
        return Math.max(0, sum);
    }

    // ------------------------------------------------------------------ binder

    private static IBinder service() {
        if (service == null || !service.pingBinder()) {
            service = new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("lights"));
        }
        return service;
    }

    private static boolean open() throws Exception {
        if (session != null) return true;
        if (ids == null) ids = loadIds();
        if (ids == null || ids.length == 0) return false;
        Binder token = new Binder();
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESCRIPTOR);
            d.writeStrongBinder(token);
            d.writeInt(PRIORITY);
            service().transact(TX_OPEN, d, r, 0);
            r.readException();
        } finally {
            d.recycle();
            r.recycle();
        }
        session = token;
        last = null;
        lastError = null;
        return true;
    }

    private static void close() {
        Binder token = session;
        session = null;
        last = null;
        noteLit(false);
        if (token == null) return;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESCRIPTOR);
            d.writeStrongBinder(token);
            service().transact(TX_CLOSE, d, r, 0);
            r.readException();
        } catch (Throwable ignored) {
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    /** Shizuku přestala běžet: sezení na straně systému zaniklo samo. */
    private static void drop() {
        session = null;
        service = null;
        last = null;
        noteLit(false);
        if (wake != null && wake.isHeld()) wake.release();
    }

    private static int[] loadIds() throws Exception {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESCRIPTOR);
            service().transact(TX_GET_LIGHTS, d, r, 0);
            r.readException();
            List<Light> lights = r.createTypedArrayList(Light.CREATOR);
            List<Light> rgb = new ArrayList<>();
            if (lights != null) {
                for (Light l : lights) {
                    if (l.hasRgbControl()) rgb.add(l);
                }
            }
            rgb.sort((a, b) -> Integer.compare(a.getOrdinal(), b.getOrdinal()));
            int[] out = new int[rgb.size()];
            for (int i = 0; i < out.length; i++) out[i] = rgb.get(i).getId();
            return out;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private static void send(int[] colors) throws Exception {
        if (last != null && java.util.Arrays.equals(last, colors)) return;
        LightState[] states = new LightState[colors.length];
        boolean any = false;
        for (int i = 0; i < colors.length; i++) {
            states[i] = new LightState.Builder().setColor(colors[i]).build();
            if ((colors[i] & 0xFFFFFF) != 0) any = true;
        }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESCRIPTOR);
            d.writeStrongBinder(session);
            d.writeIntArray(ids);
            d.writeTypedArray(states, 0);
            service().transact(TX_SET, d, r, 0);
            r.readException();
        } finally {
            d.recycle();
            r.recycle();
        }
        last = colors;
        noteLit(any);
    }

    private static int dim(int c) {
        if ((c & 0xFFFFFF) == 0) return 0;
        int r = Math.round(Color.red(c) * scale), g = Math.round(Color.green(c) * scale), b = Math.round(Color.blue(c) * scale);
        return Color.argb(255, r, g, b);
    }

    // ------------------------------------------------------------------ efekty

    private static int scaled(int rgb, float k) {
        k = Math.max(0f, Math.min(1f, k));
        return Color.argb(255, Math.round(Color.red(rgb) * k), Math.round(Color.green(rgb) * k),
                Math.round(Color.blue(rgb) * k));
    }

    /** Všechny diody plynule rozsvítit a zhasnout ({@code times}× , 0 = pořád dokola). */
    static Effect pulse(int rgb, int times, long periodMs) {
        return (t, out) -> {
            if (times > 0 && t >= times * periodMs) return false;
            double s = Math.sin(Math.PI * (t % periodMs) / periodMs);
            java.util.Arrays.fill(out, scaled(rgb, (float) (s * s)));
            return true;
        };
    }

    /** Světlo s ocasem obíhá diody ({@code rounds}×). */
    static Effect comet(int rgb, int rounds, long roundMs) {
        return (t, out) -> {
            if (t >= rounds * roundMs) return false;
            int n = out.length;
            float head = (t % roundMs) / (float) roundMs * n;
            float fade = Math.min(1f, Math.min(t / 200f, (rounds * roundMs - t) / 200f));
            for (int i = 0; i < n; i++) {
                float d = head - i;
                if (d < 0) d += n;
                float k = d < 3.2f ? 1f - d / 3.2f : 0f;
                out[i] = scaled(rgb, k * k * fade);
            }
            return true;
        };
    }

    /** Duha, která se točí po diodách. */
    static Effect rainbow(long durMs) {
        return (t, out) -> {
            if (t >= durMs) return false;
            float env = Math.min(1f, Math.min(t / 300f, (durMs - t) / 300f));
            float[] hsv = {0f, 1f, 1f};
            for (int i = 0; i < out.length; i++) {
                hsv[0] = (i * 360f / out.length + t * 0.36f) % 360f;
                out[i] = scaled(Color.HSVToColor(hsv), env);
            }
            return true;
        };
    }

    /** Stav baterie: diody se postupně rozsvítí až po {@code count}, chvíli svítí a zhasnou. */
    static Effect fill(int rgb, int count, long holdMs) {
        return (t, out) -> {
            long grow = 90L * out.length;
            long end = grow + holdMs + 400;
            if (t >= end) return false;
            float fadeOut = t > grow + holdMs ? 1f - (t - grow - holdMs) / 400f : 1f;
            for (int i = 0; i < out.length; i++) {
                boolean on = i < count && t >= i * 90L;
                out[i] = on ? scaled(rgb, fadeOut) : 0;
            }
            return true;
        };
    }

    /** Efekt oznámení podle volby uživatele; zkouška trvá asi 6 s, ať je čas otočit telefon. */
    static Effect notification(int style, int rgb, boolean longer) {
        int n = longer ? 6 : 2;
        return style == FX_COMET ? comet(rgb, n, 900) : style == FX_RAINBOW ? rainbow(n * 1100L)
                : pulse(rgb, n, 1100);
    }

    /** Stav baterie: z osmi diod svítí tolik, kolik je nabito; pod 20 % oranžově. */
    static Effect battery(int percent) {
        int count = Math.max(1, Math.min(8, Math.round(percent * 8 / 100f)));
        return fill(percent < 20 ? ALARM_AMBER : CALL_GREEN, count, 2200);
    }

    /** Barva aplikace bývá tmavá nebo šedá: na diodách ji ukázat naplno, šedou jako bílou. */
    static int vivid(int argb) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        if (hsv[1] < 0.18f) return 0xFFFFFFFF;
        hsv[1] = Math.max(hsv[1], 0.6f);
        hsv[2] = 1f;
        return Color.HSVToColor(hsv);
    }
}
