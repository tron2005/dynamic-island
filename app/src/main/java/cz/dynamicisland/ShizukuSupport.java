package cz.dynamicisland;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import rikka.shizuku.Shizuku;

/**
 * Volitelná sekce Pokročilé (Shizuku). Shizuku je potřeba jen jednou: ostrůvek si přes ni povolí
 * změnu systémových nastavení (WRITE_SECURE_SETTINGS). Potom všechno funguje i bez běžící Shizuku
 * a po restartu telefonu. Vypnutím hlavního přepínače se systémová nastavení vrátí zpátky.
 */
final class ShizukuSupport {
    private ShizukuSupport() {}

    static final String PACKAGE = "moe.shizuku.privileged.api";
    static final int REQUEST_CODE = 7;

    static final int NOT_INSTALLED = 0, NOT_RUNNING = 1, NO_PERMISSION = 2, PREPARING = 3, GRANT_FAILED = 4, READY = 5;

    /** Systémová vyskakovací oznámení (1 = zapnutá, výchozí stav Androidu). */
    private static final String HEADS_UP = "heads_up_notifications_enabled";
    private static final String TAG = "DynamicIsland";

    private static volatile boolean grantFailed;

    /** Ostrůvek už smí měnit systémová nastavení – Shizuku k tomu už není potřeba. */
    static boolean canWriteSettings(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean running() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable e) {
            return false;
        }
    }

    /** Shizuku dovolila ostrůvku, aby ji používal. */
    static boolean permitted() {
        try {
            return running() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Uživatel v Shizuku zvolil „Nepovolit“ natrvalo – znovu se zeptat nejde. */
    static boolean deniedForever() {
        try {
            return running() && Shizuku.shouldShowRequestPermissionRationale();
        } catch (Throwable e) {
            return false;
        }
    }

    static int state(Context c) {
        if (canWriteSettings(c)) return READY;
        if (!running()) return installed(c) ? NOT_RUNNING : NOT_INSTALLED;
        if (!permitted()) return NO_PERMISSION;
        return grantFailed ? GRANT_FAILED : PREPARING;
    }

    static void requestPermission() {
        try {
            Shizuku.requestPermission(REQUEST_CODE);
        } catch (Throwable e) {
            Log.w(TAG, "Shizuku: žádost o povolení selhala", e);
        }
    }

    /**
     * Jednou přes Shizuku: „pm grant … WRITE_SECURE_SETTINGS“. Volat mimo hlavní vlákno.
     * Knihovna proces nabízí jen skrytě, proto reflexe (minifikace je vypnutá).
     */
    static boolean grantWriteSettings(Context c) {
        if (canWriteSettings(c)) return true;
        if (!permitted()) return false;
        exec("pm", "grant", c.getPackageName(), Manifest.permission.WRITE_SECURE_SETTINGS);
        grantFailed = !canWriteSettings(c);
        return !grantFailed;
    }

    /** Spustí povel s právy Shizuku (jako adb shell) a počká na něj. Volat mimo hlavní vlákno. */
    private static void exec(String... cmd) {
        try {
            Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            Process p = (Process) m.invoke(null, cmd, null, null);
            if (p != null) p.waitFor();
        } catch (Throwable e) {
            Log.w(TAG, "Shizuku: povel " + cmd[0] + " selhal", e);
        }
    }

    // ------------------------------------------------------------------ ověřovací kódy

    /**
     * Android 15 a novější skrývá ostrůvku obsah citlivých oznámení (ověřovací kódy). Povolení
     * RECEIVE_SENSITIVE_NOTIFICATIONS jde zapnout jen jako „app op“ s právy shellu – stejný povel,
     * jaký uvádí KDE Connect. Stačí jednou, vydrží i restart; potom už Shizuku běžet nemusí.
     */
    private static final String OP_SENSITIVE = "android:receive_sensitive_notifications";
    private static final AtomicBoolean otpBusy = new AtomicBoolean();
    private static volatile boolean otpAgain, otpFailed;

    /** Na Androidu 14 se kódy neskrývají, volba tam není potřeba. */
    static boolean otpNeeded() {
        return Build.VERSION.SDK_INT >= 35;
    }

    static boolean otpAllowed(Context c) {
        if (!otpNeeded()) return true;
        try {
            AppOpsManager ao = c.getSystemService(AppOpsManager.class);
            return ao.unsafeCheckOpNoThrow(OP_SENSITIVE, android.os.Process.myUid(), c.getPackageName())
                    == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean otpWanted(Prefs p) {
        return p.useShizuku && p.shizukuOtp;
    }

    static boolean otpWorking() {
        return otpBusy.get();
    }

    /** Poslední pokus o odemčení nevyšel (zkusí se znovu po změně volby). */
    static boolean otpFailed() {
        return otpFailed;
    }

    /** Srovná systémové povolení s volbou. {@code done} se zavolá na hlavním vlákně. */
    static void syncOtpAsync(Context c, Runnable done) {
        if (!otpNeeded()) return;
        Context app = c.getApplicationContext();
        if (!otpBusy.compareAndSet(false, true)) {
            otpAgain = true;   // běžící vlákno to po sobě projde ještě jednou s novou volbou
            return;
        }
        new Thread(() -> {
            try {
                do {
                    otpAgain = false;
                    syncOtp(app);
                } while (otpAgain);
            } finally {
                otpBusy.set(false);
            }
            if (done != null) new Handler(Looper.getMainLooper()).post(done);
        }, "shizuku-otp").start();
    }

    private static void syncOtp(Context c) {
        boolean want = otpWanted(Prefs.load(c));
        if (want == otpAllowed(c)) {
            otpFailed = false;
            return;
        }
        if (!permitted()) return;
        exec("appops", "set", c.getPackageName(), "RECEIVE_SENSITIVE_NOTIFICATIONS", want ? "allow" : "ignore");
        otpFailed = want != otpAllowed(c);
        Log.i(TAG, "Ověřovací kódy: " + (want ? "odemčeny" : "zase skryté") + (otpFailed ? " – nepovedlo se" : ""));
    }

    // ------------------------------------------------------------------ funkce

    /**
     * Systémová vyskakovací oznámení vypne jen tehdy, když je nahradí ostrůvek (služba běží, oznámení
     * v ostrůvku jsou zapnutá). Ve všech ostatních případech je vrátí, aby žádné oznámení nezapadlo.
     */
    static void apply(Context c, Prefs p, boolean serviceRunning) {
        if (!canWriteSettings(c)) return;
        boolean hide = p.useShizuku && p.shizukuNoHeadsUp && p.enabled && p.notifications && serviceRunning;
        setHeadsUp(c, !hide);
    }

    static boolean headsUpHidden(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), HEADS_UP, 1) == 0;
    }

    private static void setHeadsUp(Context c, boolean on) {
        ContentResolver cr = c.getContentResolver();
        int want = on ? 1 : 0;
        if (Settings.Global.getInt(cr, HEADS_UP, 1) == want) return;
        try {
            Settings.Global.putInt(cr, HEADS_UP, want);
            Log.i(TAG, "Systémová vyskakovací oznámení: " + (on ? "zapnuta" : "vypnuta"));
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze změnit vyskakovací oznámení", e);
        }
    }

    /**
     * Když systém službu ostrůvku vypnul (po aktualizaci, pádu nebo úspoře baterie), zase ji zapne.
     * Jen pokud je ostrůvek v aplikaci zapnutý – vypnout se má hlavním vypínačem.
     */
    static boolean ensureAccessibility(Context c) {
        Prefs p = Prefs.load(c);
        if (!p.useShizuku || !p.shizukuKeepService || !p.enabled || !canWriteSettings(c)) return false;
        if (Permissions.accessibility(c)) return false;
        ContentResolver cr = c.getContentResolver();
        String me = new ComponentName(c, IslandService.class).flattenToString();
        String list = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        try {
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    TextUtils.isEmpty(list) ? me : list + ":" + me);
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            Log.i(TAG, "Služba ostrůvku byla vypnutá – znovu zapnuta");
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze znovu zapnout službu přístupnosti", e);
            return false;
        }
    }

    /** Řádek do údajů o telefonu. */
    static String report(Context c) {
        String[] names = {"není nainstalovaná", "neběží", "nepovolila přístup", "nastavuje se", "povolení selhalo",
                "připraveno"};
        Prefs p = Prefs.load(c);
        return "Shizuku: " + (p.useShizuku ? "zapnuto" : "vypnuto") + ", stav: " + names[state(c)]
                + ", bez dvojitých oznámení: " + (p.shizukuNoHeadsUp ? "ano" : "ne")
                + " (systémová " + (headsUpHidden(c) ? "vypnutá" : "zapnutá") + ")"
                + ", hlídat službu: " + (p.shizukuKeepService ? "ano" : "ne")
                + ", ověřovací kódy: " + (p.shizukuOtp ? "ano" : "ne")
                + (otpNeeded() ? " (" + (otpAllowed(c) ? "odemčené" : "skryté") + ")" : "");
    }
}
