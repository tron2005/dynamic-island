package cz.dynamicisland;

import android.content.Context;
import android.os.Handler;
import android.provider.Settings;

/**
 * Hláška v ostrůvku, že něco přestalo fungovat ({@link ShizukuReminder}, {@link PermissionReminder}).
 * Řekne to jednou a počká na vhodnou chvíli: odemčený telefon, žádné video, hovor ani jiné oznámení.
 */
abstract class Reminder {
    interface Host {
        Prefs prefs();

        /** Displej svítí a telefon je odemčený. */
        boolean attentive();

        /** Ostrůvek teď nic důležitějšího neukazuje a uživatele nevyruší (video, hovor…). */
        boolean free();

        /** Balíček aplikace v popředí, nebo null. */
        String foreground();

        /** Schová hlášku s tímhle klíčem, když zrovna svítí. */
        void hide(String key);
    }

    private static final long RETRY_MS = 60_000L, AFTER_UNLOCK_MS = 4_000L;

    final Context c;
    final Handler h;
    final Host host;
    private final Runnable check = this::check;
    /** Je co říct, jen to zatím nešlo (zhasnutý displej, video, jiné oznámení). */
    private boolean due;

    Reminder(Context c, Handler h, Host host) {
        this.c = c;
        this.h = h;
        this.host = host;
    }

    /** Je co připomenout. */
    abstract boolean needed();

    /** Už to zaznělo (i když se mezitím ostrůvek sám restartoval). */
    abstract boolean told();

    /** Ukáže hlášku a zapamatuje si, že zazněla. */
    abstract void tell();

    /** V téhle aplikaci by hláška byla zbytečná (uživatel to právě řeší). */
    abstract boolean pointlessIn(String pkg);

    void stop() {
        h.removeCallbacks(check);
    }

    /** Telefon se odemkl: co čekalo, říct až za chvíli, ať to nepřebije přehled po odemčení. */
    void onUnlocked() {
        if (due) schedule(AFTER_UNLOCK_MS);
    }

    final void schedule(long delay) {
        h.removeCallbacks(check);
        h.postDelayed(check, delay);
    }

    /** Co chybělo, zase funguje. */
    final void resolved() {
        h.removeCallbacks(check);
        due = false;
    }

    private void check() {
        due = false;
        if (!needed() || told()) return;
        if (!host.free() || pointlessIn(host.foreground())) {
            due = true;
            if (host.attentive()) schedule(RETRY_MS);   // jinak se počká na odemčení
            return;
        }
        tell();
        if (needed() && !told()) schedule(RETRY_MS);      // chybí ještě něco dalšího
    }

    /** Kolikrát se telefon od koupě spustil: pozná, že od minula proběhl restart. */
    final int boot() {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    String debugState() {
        return "připomenout=" + needed() + " řečeno=" + told() + " čeká=" + due + "/" + h.hasCallbacks(check)
                + " volno=" + host.free();
    }

    /** Jen pro zkoušku přes adb: projít rozhodování hned. */
    void debugCheck() {
        h.removeCallbacks(check);
        check();
    }
}
