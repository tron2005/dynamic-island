package cz.dynamicisland;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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

    /** Jen pro zkoušku přes adb: tvářit se, že Shizuku neběží, aniž by se musela doopravdy zastavit. */
    static volatile boolean debugStopped;

    static boolean running() {
        try {
            return !debugStopped && Shizuku.pingBinder();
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

    private static final AtomicBoolean granting = new AtomicBoolean();

    /** {@link #grantWriteSettings} na pozadí, pak srovná funkce. {@code done} se zavolá na hlavním vlákně. */
    static void grantAsync(Context c, Runnable done) {
        if (!granting.compareAndSet(false, true)) return;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            boolean ok;
            try {
                ok = grantWriteSettings(app);
            } finally {
                granting.set(false);
            }
            new Handler(Looper.getMainLooper()).post(() -> {
                if (ok) apply(app, Prefs.load(app), IslandService.get() != null);
                done.run();
            });
        }, "shizuku-grant").start();
    }

    // ------------------------------------------------------------------ pro uživatele

    /** Zapnuté funkce, které právě teď nefungují, protože Shizuku neběží (názvy do věty „Nefunguje teď: …“). */
    static List<String> missing(Context c, Prefs p) {
        List<String> out = new ArrayList<>();
        if (!p.useShizuku || running()) return out;
        if (p.hilight) out.add(c.getString(R.string.shizuku_miss_light));
        if (p.shizukuHideShade) out.add(c.getString(R.string.shizuku_miss_shade));
        if (otpWanted(p) && !otpAllowed(c)) out.add(c.getString(R.string.shizuku_miss_otp));
        return out;
    }

    /** Otevře Shizuku; kdo ji nemá, tomu Obchod Play. */
    static void open(Activity a) {
        Intent i = a.getPackageManager().getLaunchIntentForPackage(PACKAGE);
        if (i != null) a.startActivity(i);
        else openStore(a);
    }

    static void openStore(Activity a) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + PACKAGE)));
        } catch (ActivityNotFoundException e) {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")));
        }
    }

    /** Co je Shizuku a co s ní Puntík umí navíc. Stejné v průvodci i v Pokročilém. */
    static void explain(Activity a) {
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(R.string.shizuku_what)
                .setMessage(a.getString(R.string.shizuku_what_text) + "\n\n" + extras(a) + "\n\n"
                        + a.getString(R.string.shizuku_what_rest))
                .setNegativeButton(R.string.shizuku_what_close, null);
        if (!installed(a)) b.setPositiveButton(R.string.shizuku_store, (d, w) -> openStore(a));
        b.show();
    }

    /** Dvě odrážky: čemu stačí Shizuku jednou a co ji potřebuje pořád (zadní světlo jen na telefonu, který ho má). */
    static String extras(Context c) {
        return c.getString(R.string.shizuku_extras_once) + "\n\n"
                + c.getString(HiLight.supported() ? R.string.shizuku_extras_light : R.string.shizuku_extras_running);
    }

    /** Spustí povel s právy Shizuku (jako adb shell) a počká na něj. Volat mimo hlavní vlákno. */
    private static void exec(String... cmd) {
        try {
            Process p = spawn(cmd);
            if (p != null) p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Spustí povel s právy Shizuku a nečeká na něj (výstup čte volající). Null, když Shizuku neběží
     * nebo to nedovolila. Proces Shizuku sama ukončí, když skončí ostrůvek. Volat mimo hlavní vlákno.
     */
    static Process spawn(String... cmd) {
        if (!permitted()) return null;
        try {
            Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            return (Process) m.invoke(null, cmd, null, null);
        } catch (Throwable e) {
            Log.w(TAG, "Shizuku: povel " + cmd[0] + " selhal", e);
            return null;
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
     * v ostrůvku jsou zapnutá a povolená a telefon není na šířku). Jinak je vrátí, aby žádné oznámení nezapadlo.
     */
    static void apply(Context c, Prefs p, boolean serviceRunning) {
        SharedPreferences st = c.getSharedPreferences(HEADS_UP_STORE, Context.MODE_PRIVATE);
        if (!st.contains("ours")) {
            // Poprvé: starší verze si vypnutí nepamatovaly – když je funkce zapnutá, vypnul je ostrůvek.
            st.edit().putBoolean("ours", p.useShizuku && p.shizukuNoHeadsUp && headsUpHidden(c)).apply();
        }
        if (!canWriteSettings(c)) return;
        boolean active = p.useShizuku && p.enabled && serviceRunning;
        boolean island = active && p.shizukuNoHeadsUp && p.notifications && Permissions.notifications(c);
        setHeadsUp(c, !island || IslandService.systemPopupsNow());
        setHiddenIcons(c, active && p.shizukuHideIcons ? slots(p.hiddenIcons) : Collections.emptySet());
    }

    // ---- Ikony stavového řádku ----

    /** Systémový seznam skrytých ikon (ten samý mění i System UI Tuner). */
    private static final String ICON_LIST = "icon_blacklist";
    /** Co Android skrývá, dokud seznam nikdo nenastavil. */
    private static final Set<String> ICON_LIST_DEFAULT = Set.of("rotate", "headset");
    /** Kde si pamatujeme, které ikony jsme do seznamu přidali my (nezálohuje se). */
    private static final String ICON_STORE = "hidden_icons_state";

    /** Skupiny ikon na výběr, v pořadí v nabídce. */
    static final String[] ICON_KEYS = {"zen", "ringer", "alarm", "bluetooth", "headset", "location", "work",
            "vpn", "hotspot", "data_saver", "wifi", "mobile"};
    static final int[] ICON_NAMES = {R.string.icon_zen, R.string.icon_ringer, R.string.icon_alarm,
            R.string.icon_bluetooth, R.string.icon_headset, R.string.icon_location, R.string.icon_work,
            R.string.icon_vpn, R.string.icon_hotspot, R.string.icon_data_saver, R.string.icon_wifi,
            R.string.icon_mobile};
    private static final String[][] ICON_SLOTS = {{"zen"}, {"volume", "mute"}, {"alarm_clock"}, {"bluetooth"},
            {"headset"}, {"location"}, {"managed_profile"}, {"vpn"}, {"hotspot"}, {"data_saver"}, {"wifi"},
            {"mobile", "stacked_mobile"}};
    /** Výchozí výběr: Nerušit a vibrace ukazuje při změně i ostrůvek, budík svítí často zbytečně. */
    static final Set<String> ICON_DEFAULTS = Set.of("zen", "ringer", "alarm");

    private static Set<String> slots(Set<String> keys) {
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < ICON_KEYS.length; i++) {
            if (keys.contains(ICON_KEYS[i])) Collections.addAll(out, ICON_SLOTS[i]);
        }
        return out;
    }

    /** Názvy vybraných skupin v pořadí nabídky, oddělené čárkou. */
    static String iconNames(Context c, Set<String> keys) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < ICON_KEYS.length; i++) {
            if (keys.contains(ICON_KEYS[i])) names.add(c.getString(ICON_NAMES[i]));
        }
        return TextUtils.join(", ", names);
    }

    /**
     * Do systémového seznamu přidá jen ikony, které v něm ještě nejsou, a zapamatuje si je. Při vracení
     * odebere zase jen ty své: co si uživatel skryl sám (třeba Tunerem), zůstane, jak bylo.
     */
    private static synchronized void setHiddenIcons(Context c, Set<String> want) {
        SharedPreferences st = c.getSharedPreferences(ICON_STORE, Context.MODE_PRIVATE);
        Set<String> ours = new HashSet<>(st.getStringSet("added", Collections.emptySet()));
        if (ours.isEmpty() && want.isEmpty()) return;   // funkci nikdo nepoužívá: seznamu se vůbec nedotknout
        ContentResolver cr = c.getContentResolver();
        String raw = Settings.Secure.getString(cr, ICON_LIST);
        boolean wasDefault = ours.isEmpty() ? raw == null : st.getBoolean("was_default", false);
        Set<String> list = new LinkedHashSet<>();
        for (String s : (raw == null ? TextUtils.join(",", ICON_LIST_DEFAULT) : raw).split(",")) {
            if (!s.trim().isEmpty()) list.add(s.trim());
        }
        for (Iterator<String> it = ours.iterator(); it.hasNext(); ) {
            String s = it.next();
            if (!want.contains(s)) {
                list.remove(s);
                it.remove();
            }
        }
        for (String s : want) if (list.add(s)) ours.add(s);
        // Seznam, který dřív nebyl nastavený, vrátit na „nenastaveno“, ať se dál řídí výchozím chováním Androidu.
        String out = ours.isEmpty() && wasDefault && list.equals(ICON_LIST_DEFAULT) ? null : TextUtils.join(",", list);
        if (!Objects.equals(out, raw)) {
            try {
                Settings.Secure.putString(cr, ICON_LIST, out);
                Log.i(TAG, "Skryté ikony stavového řádku: " + out);
            } catch (RuntimeException e) {
                Log.w(TAG, "Nelze změnit skryté ikony", e);
                return;
            }
        }
        if (ours.isEmpty()) st.edit().clear().apply();
        else st.edit().putStringSet("added", ours).putBoolean("was_default", wasDefault).apply();
    }

    static boolean headsUpHidden(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), HEADS_UP, 1) == 0;
    }

    /** Vyskakovací oznámení teď neukazuje systém, protože je za něj převzal ostrůvek (Bez dvojitých oznámení). */
    static boolean popupsTakenOver(Context c) {
        return headsUpHidden(c) && c.getSharedPreferences(HEADS_UP_STORE, Context.MODE_PRIVATE).getBoolean("ours", false);
    }

    /** Kde si pamatujeme, že systémová vyskakovací oznámení jsme vypnuli my (nezálohuje se). */
    private static final String HEADS_UP_STORE = "heads_up_state";

    /** Vypne systémová vyskakovací oznámení, nebo je vrátí – ale jen když je vypnul ostrůvek, ne uživatel. */
    @android.annotation.SuppressLint("ApplySharedPref")   // zapsat hned: jinak by po pádu zůstala vypnutá napořád
    private static synchronized void setHeadsUp(Context c, boolean on) {
        SharedPreferences st = c.getSharedPreferences(HEADS_UP_STORE, Context.MODE_PRIVATE);
        boolean hidden = headsUpHidden(c);
        if (on) {
            if (!st.getBoolean("ours", false)) return;
            if (!hidden || writeHeadsUp(c, true)) st.edit().putBoolean("ours", false).apply();
        } else if (!hidden) {
            st.edit().putBoolean("ours", true).commit();   // napřed zapamatovat, pak teprve vypnout
            writeHeadsUp(c, false);
        }
    }

    private static boolean writeHeadsUp(Context c, boolean on) {
        try {
            Settings.Global.putInt(c.getContentResolver(), HEADS_UP, on ? 1 : 0);
            Log.i(TAG, "Systémová vyskakovací oznámení: " + (on ? "zapnuta" : "vypnuta"));
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze změnit vyskakovací oznámení", e);
            return false;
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
                + ", schovat ikony: " + (p.shizukuHideIcons ? TextUtils.join("+", slots(p.hiddenIcons)) : "ne")
                + " (systém: " + Settings.Secure.getString(c.getContentResolver(), ICON_LIST) + ")"
                + ", schovat při liště: " + (p.shizukuHideShade ? "ano" : "ne")
                + ", ověřovací kódy: " + (p.shizukuOtp ? "ano" : "ne")
                + (otpNeeded() ? " (" + (otpAllowed(c) ? "odemčené" : "skryté") + ")" : "");
    }
}
