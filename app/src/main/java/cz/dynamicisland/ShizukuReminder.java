package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.SystemClock;

import rikka.shizuku.Shizuku;

/**
 * Řekne, že Shizuku neběží. Po restartu telefonu nebo když se zastaví, by jinak zadní světlo a schování při
 * stažené liště přestaly fungovat potichu. Připomene to jednou za každý výpadek a jen tomu, komu to chybí:
 * ostatní funkce stačí přes Shizuku povolit jednou a běží dál i bez ní.
 */
final class ShizukuReminder extends Reminder {
    /** Klíč hlášky mezi oznámeními v ostrůvku. */
    static final String KEY = "system-shizuku";
    private static final String STORE = "shizuku_reminder", TOLD_BOOT = "told_boot";
    /** Po startu telefonu se Shizuku umí spustit sama, jen jí to chvíli trvá. */
    private static final long AFTER_BOOT_MS = 4 * 60_000L;
    /** Po zastavení počkat, jestli ji zase nespustí uživatel nebo ona sama. */
    private static final long AFTER_STOP_MS = 2 * 60_000L;

    private final Runnable show;
    private final Shizuku.OnBinderReceivedListener received;
    private final Shizuku.OnBinderDeadListener dead;

    ShizukuReminder(Context c, Handler h, Host host, Runnable show) {
        super(c, h, host);
        this.show = show;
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

    @Override
    void stop() {
        super.stop();
        try {
            Shizuku.removeBinderReceivedListener(received);
            Shizuku.removeBinderDeadListener(dead);
        } catch (Throwable ignored) {
        }
    }

    private void onRunning() {
        resolved();
        if (store().contains(TOLD_BOOT)) store().edit().remove(TOLD_BOOT).apply();   // příští výpadek zase říct
        host.hide(KEY);
    }

    @Override
    boolean needed() {
        Prefs p = host.prefs();
        return p != null && p.enabled && p.useShizuku && p.shizukuRemind && ShizukuSupport.installed(c)
                && ShizukuSupport.canWriteSettings(c) && !ShizukuSupport.running()
                && !ShizukuSupport.missing(c, p).isEmpty();
    }

    @Override
    boolean told() {
        return store().getInt(TOLD_BOOT, -1) == boot();
    }

    @Override
    void tell() {
        store().edit().putInt(TOLD_BOOT, boot()).apply();
        show.run();
    }

    @Override
    boolean pointlessIn(String pkg) {
        return ShizukuSupport.PACKAGE.equals(pkg);
    }

    private SharedPreferences store() {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    @Override
    String debugState() {
        Prefs p = host.prefs();
        return "Shizuku: běží=" + ShizukuSupport.running() + " chybí=" + (p != null ? ShizukuSupport.missing(c, p) : null)
                + " " + super.debugState();
    }

    /** Jen pro zkoušku přes adb: jako by se Shizuku zastavila, nebo zase spustila. */
    void debugStopped(boolean stopped) {
        ShizukuSupport.debugStopped = stopped;
        if (stopped) schedule(AFTER_STOP_MS);
        else onRunning();
    }

    /** Jen pro zkoušku přes adb: zapomenout, že už to zaznělo. */
    void debugForget() {
        store().edit().remove(TOLD_BOOT).apply();
    }
}
