package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;

import rikka.shizuku.Shizuku;

/**
 * Řekne, že Shizuku neběží. Po restartu telefonu nebo když se zastaví, by jinak zadní světlo a schování při
 * stažené liště přestaly fungovat potichu. Připomene to jednou za každý výpadek a jen tomu, komu to chybí:
 * ostatní funkce stačí přes Shizuku povolit jednou a běží dál i bez ní.
 */
final class ShizukuReminder {
    interface Host {
        Prefs prefs();

        /** Displej svítí a telefon je odemčený. */
        boolean attentive();

        /** Ostrůvek teď nic důležitějšího neukazuje a uživatele nevyruší (video, hovor…). */
        boolean free();

        void show();

        void hide();
    }

    /** Klíč hlášky mezi oznámeními v ostrůvku. */
    static final String KEY = "system-shizuku";
    private static final String STORE = "shizuku_reminder", TOLD_BOOT = "told_boot";
    /** Po startu telefonu se Shizuku umí spustit sama, jen jí to chvíli trvá. */
    private static final long AFTER_BOOT_MS = 4 * 60_000L;
    /** Po zastavení počkat, jestli ji zase nespustí uživatel nebo ona sama. */
    private static final long AFTER_STOP_MS = 2 * 60_000L;
    private static final long RETRY_MS = 60_000L, AFTER_UNLOCK_MS = 4_000L;

    private final Context c;
    private final Handler h;
    private final Host host;
    private final Runnable check = this::check;
    /** Je co říct, jen to zatím nešlo (zhasnutý displej, video, jiné oznámení). */
    private boolean due;
    private final Shizuku.OnBinderReceivedListener received;
    private final Shizuku.OnBinderDeadListener dead;

    ShizukuReminder(Context c, Handler h, Host host) {
        this.c = c;
        this.h = h;
        this.host = host;
        received = () -> h.post(this::onRunning);
        dead = () -> h.post(() -> schedule(AFTER_STOP_MS));
    }

    void start() {
        try {
            Shizuku.addBinderReceivedListenerSticky(received);
            Shizuku.addBinderDeadListener(dead);
        } catch (Throwable ignored) {
        }
        schedule(Math.max(AFTER_STOP_MS, AFTER_BOOT_MS - SystemClock.elapsedRealtime()));
    }

    void stop() {
        h.removeCallbacks(check);
        try {
            Shizuku.removeBinderReceivedListener(received);
            Shizuku.removeBinderDeadListener(dead);
        } catch (Throwable ignored) {
        }
    }

    /** Telefon se odemkl: co čekalo, říct až za chvíli, ať to nepřebije přehled po odemčení. */
    void onUnlocked() {
        if (due) schedule(AFTER_UNLOCK_MS);
    }

    private void schedule(long delay) {
        h.removeCallbacks(check);
        h.postDelayed(check, delay);
    }

    private void onRunning() {
        h.removeCallbacks(check);
        due = false;
        if (store().contains(TOLD_BOOT)) store().edit().remove(TOLD_BOOT).apply();   // příští výpadek zase říct
        host.hide();
    }

    private void check() {
        due = false;
        if (!needed() || told()) return;
        if (!host.free()) {
            due = true;
            if (host.attentive()) schedule(RETRY_MS);   // jinak se počká na odemčení
            return;
        }
        store().edit().putInt(TOLD_BOOT, boot()).apply();
        host.show();
    }

    private boolean needed() {
        Prefs p = host.prefs();
        return p != null && p.enabled && p.useShizuku && p.shizukuRemind && ShizukuSupport.installed(c)
                && ShizukuSupport.canWriteSettings(c) && !ShizukuSupport.running()
                && !ShizukuSupport.missing(c, p).isEmpty();
    }

    /** Tenhle výpadek už ostrůvek připomněl (i když se mezitím sám restartoval). */
    private boolean told() {
        return store().getInt(TOLD_BOOT, -1) == boot();
    }

    private int boot() {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    private SharedPreferences store() {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    String debugState() {
        Prefs p = host.prefs();
        return "Shizuku: běží=" + ShizukuSupport.running() + " chybí=" + (p != null ? ShizukuSupport.missing(c, p) : null)
                + " připomenout=" + needed() + " řečeno=" + told() + " čeká=" + due + "/" + h.hasCallbacks(check)
                + " volno=" + host.free();
    }

    /** Jen pro zkoušku přes adb: jako by se Shizuku zastavila, nebo zase spustila. */
    void debugStopped(boolean stopped) {
        ShizukuSupport.debugStopped = stopped;
        if (stopped) schedule(AFTER_STOP_MS);
        else onRunning();
    }

    /** Jen pro zkoušku přes adb: projít rozhodování hned, {@code again} = i když už to zaznělo. */
    void debugCheck(boolean again) {
        if (again) store().edit().remove(TOLD_BOOT).apply();
        h.removeCallbacks(check);
        check();
    }
}
