package cz.dynamicisland;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Stav služby ostrůvku: kdy se spustila, kdy ji systém ukončil a kdy se sama vrátila.
 * Spuštění a vypnutí si zapisujeme sami (vlastní soubor, do zálohy nepatří), ukončení procesu
 * a jeho důvod si pamatuje Android ({@link ActivityManager#getHistoricalProcessExitReasons}).
 */
final class ServiceLog {
    /** Spuštění služby, spuštění po restartu telefonu, vypnutí služby přístupnosti. */
    static final int START = 0, BOOT = 1, OFF = 2;
    /** Ukončení procesu: systémem, chybou aplikace, aktualizací, ručně (Vynutit ukončení). */
    static final int SYSTEM = 3, CRASH = 4, UPDATE = 5, USER = 6;

    static final long WEEK_MS = 7L * 24 * 3600_000;
    private static final long BOOT_WINDOW_MS = 5 * 60_000L;
    private static final String FILE = "service_log";
    private static final String KEY = "events";
    private static final int KEEP = 100;

    static final class Event {
        final long time;
        final int kind;
        /** Důvod podle {@link ApplicationExitInfo#getReason()}, u vlastních záznamů −1. */
        final int reason;

        Event(long time, int kind, int reason) {
            this.time = time;
            this.kind = kind;
            this.reason = reason;
        }

        boolean isStart() {
            return kind == START || kind == BOOT;
        }

        /** Ostrůvek skončil, aniž by o to uživatel stál (systém ho ukončil nebo aplikace spadla). */
        boolean isUnwanted() {
            return kind == SYSTEM || kind == CRASH;
        }
    }

    private ServiceLog() {
    }

    /** Služba se právě spustila (onServiceConnected). */
    static void started(Context c) {
        long now = System.currentTimeMillis();
        long boot = now - SystemClock.elapsedRealtime();
        // Po restartu: hned po zapnutí, nebo poprvé od zapnutí (telefon mohl ležet zamčený a služba čeká na odemknutí).
        List<Event> own = own(c.getSharedPreferences(FILE, Context.MODE_PRIVATE));
        boolean firstSinceBoot = !own.isEmpty() && own.get(own.size() - 1).time < boot;
        boolean afterBoot = SystemClock.elapsedRealtime() < BOOT_WINDOW_MS || firstSinceBoot;
        add(c, new Event(now, afterBoot ? BOOT : START, -1));
    }

    /** Služba přístupnosti se vypnula (onUnbind). Zapisuje se hned: proces může vzápětí skončit. */
    static void turnedOff(Context c) {
        add(c, new Event(System.currentTimeMillis(), OFF, -1));
    }

    @android.annotation.SuppressLint("ApplySharedPref")   // zapsat hned: po vypnutí služby může proces skončit
    private static synchronized void add(Context c, Event e) {
        SharedPreferences sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        List<Event> own = own(sp);
        own.add(e);
        while (own.size() > KEEP) own.remove(0);
        StringBuilder b = new StringBuilder();
        for (Event x : own) {
            if (b.length() > 0) b.append(';');
            b.append(x.time).append(':').append(x.kind);
        }
        sp.edit().putString(KEY, b.toString()).commit();
    }

    private static List<Event> own(SharedPreferences sp) {
        List<Event> out = new ArrayList<>();
        String raw = sp.getString(KEY, "");
        if (raw.isEmpty()) return out;
        for (String part : raw.split(";")) {
            int i = part.indexOf(':');
            if (i <= 0) continue;
            try {
                out.add(new Event(Long.parseLong(part.substring(0, i)), Integer.parseInt(part.substring(i + 1)), -1));
            } catch (NumberFormatException ignored) {
                // poškozený záznam přeskočit
            }
        }
        return out;
    }

    /** Události za posledních 7 dní, nejnovější první. */
    static List<Event> history(Context c) {
        long since = System.currentTimeMillis() - WEEK_MS;
        List<Event> out = new ArrayList<>();
        for (Event e : own(c.getSharedPreferences(FILE, Context.MODE_PRIVATE))) {
            if (e.time >= since) out.add(e);
        }
        ActivityManager am = c.getSystemService(ActivityManager.class);
        if (am != null) {
            try {
                for (ApplicationExitInfo x : am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 0)) {
                    if (x.getTimestamp() < since || !c.getPackageName().equals(x.getProcessName())) continue;
                    out.add(new Event(x.getTimestamp(), kindOf(x.getReason()), x.getReason()));
                }
            } catch (RuntimeException ignored) {
                // některé systémy historii nevydají – pak jen vlastní záznamy
            }
        }
        out.sort((a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    private static int kindOf(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_CRASH:
            case ApplicationExitInfo.REASON_CRASH_NATIVE:
            case ApplicationExitInfo.REASON_ANR:
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
                return CRASH;
            case ApplicationExitInfo.REASON_PACKAGE_UPDATED:
            case ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE:
                return UPDATE;
            case ApplicationExitInfo.REASON_USER_REQUESTED:
            case ApplicationExitInfo.REASON_USER_STOPPED:
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE:
                return USER;   // Vynutit ukončení nebo odebrané povolení v nastavení telefonu
            default:
                return SYSTEM;   // málo paměti, úspora baterie, zmrazení na pozadí, jiný důvod systému
        }
    }

    /** Poslední nechtěné ukončení za 7 dní, nebo null. */
    static Event lastUnwanted(List<Event> history) {
        for (Event e : history) if (e.isUnwanted()) return e;
        return null;
    }

    /**
     * První spuštění po dané události (historie je od nejnovějšího), nebo null. Null i tehdy, když vlastní
     * záznamy tak daleko nesahají: nejstarší zapsané spuštění pak nemusí být to první a čas návratu by nesouhlasil.
     */
    static Event startAfter(List<Event> history, Event stop) {
        Event found = null;
        boolean complete = false;
        for (Event e : history) {
            if (e.time > stop.time) {
                if (e.isStart()) found = e;
            } else if (e.reason < 0) {   // vlastní záznam starší než ukončení
                complete = true;
                break;
            }
        }
        return complete ? found : null;
    }

    /** Od kdy běží současná služba: poslední zapsané spuštění, jinak start procesu. */
    static long runningSince(List<Event> history) {
        if (!history.isEmpty() && history.get(0).isStart()) return history.get(0).time;
        return System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime());
    }

    // ------------------------------------------------------------------ texty

    /** „dnes v 13:58“, „včera v 13:58“, „20. 12. v 13:58“ (datum podle jazyka: anglicky „12/20“). */
    static String when(Context c, long time) {
        return format(c, time, R.string.svc_today, R.string.svc_yesterday, R.string.svc_date);
    }

    /** Pro „Běží od …“: „14:05“, „včera 23:10“, „20. 12. 14:05“. */
    static String since(Context c, long time) {
        return format(c, time, R.string.svc_since_today, R.string.svc_since_yesterday, R.string.svc_since_date);
    }

    private static String format(Context c, long time, int today, int yesterday, int date) {
        String clock = DateFormat.getTimeFormat(c).format(new Date(time));
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(time);
        int days = daysBetween(t, Calendar.getInstance());
        if (days == 0) return c.getString(today, clock);
        if (days == 1) return c.getString(yesterday, clock);
        java.util.Locale loc = c.getResources().getConfiguration().getLocales().get(0);
        String day = android.icu.text.DateFormat.getInstanceForSkeleton("dM", loc).format(new Date(time));
        return c.getString(date, day, clock);
    }

    private static int daysBetween(Calendar a, Calendar b) {
        Calendar x = (Calendar) a.clone();
        Calendar y = (Calendar) b.clone();
        for (Calendar k : new Calendar[]{x, y}) {
            k.set(Calendar.HOUR_OF_DAY, 0);
            k.set(Calendar.MINUTE, 0);
            k.set(Calendar.SECOND, 0);
            k.set(Calendar.MILLISECOND, 0);
        }
        return (int) Math.round((y.getTimeInMillis() - x.getTimeInMillis()) / 86_400_000d);
    }

    /** „za chvilku“, „za 7 min“, „za 2 h 5 min“. */
    static String after(Context c, long ms) {
        long min = ms / 60_000L;
        if (min < 1) return c.getString(R.string.svc_after_moment);
        if (min < 60) return c.getString(R.string.svc_after_min, min);
        return c.getString(R.string.svc_after_hours, min / 60, min % 60);
    }

    /** Důvod ukončení systémem, nebo prázdný text, když ho systém neřekl. */
    static String reason(Context c, Event e) {
        switch (e.reason) {
            case ApplicationExitInfo.REASON_LOW_MEMORY:
                return c.getString(R.string.svc_reason_memory);
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                return c.getString(R.string.svc_reason_battery);
            case ApplicationExitInfo.REASON_FREEZER:
                return c.getString(R.string.svc_reason_freezer);
            default:
                return "";
        }
    }

    /** Řádky historie („dnes v 14:05 · Sám se vrátil“), nejnovější první. Spuštění po aktualizaci se nevypisuje. */
    static List<String> lines(Context c, List<Event> history) {
        // Vypnutí, po kterém se služba do minuty sama připojila, bylo jen znovupřipojení systémem.
        List<Event> h = new ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            Event e = history.get(i);
            Event newer = i > 0 ? history.get(i - 1) : null;
            if (e.kind == OFF && newer != null && newer.isStart() && newer.time - e.time < 60_000L) continue;
            h.add(e);
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < h.size(); i++) {
            Event e = h.get(i);
            Event older = i + 1 < h.size() ? h.get(i + 1) : null;
            String what = describe(c, e, older);
            if (what != null) out.add(c.getString(R.string.svc_line, when(c, e.time), what));
        }
        return out;
    }

    private static String describe(Context c, Event e, Event older) {
        switch (e.kind) {
            case BOOT:
                return c.getString(R.string.svc_ev_boot);
            case START:
                if (older == null) return c.getString(R.string.svc_ev_start);
                if (older.isUnwanted()) return c.getString(R.string.svc_ev_returned);
                if (older.kind == UPDATE || older.isStart()) return null;   // po aktualizaci, nebo jen znovu připojená
                if (older.kind == OFF) return c.getString(R.string.svc_ev_on_again);
                return c.getString(R.string.svc_ev_start);
            case OFF:
                return c.getString(R.string.svc_ev_off);
            case CRASH:
                return c.getString(R.string.svc_ev_crash);
            case UPDATE:
                return c.getString(R.string.svc_ev_update);
            case USER:
                return c.getString(R.string.svc_ev_user);
            default: {
                String why = reason(c, e);
                return why.isEmpty() ? c.getString(R.string.svc_ev_system)
                        : c.getString(R.string.svc_ev_system_why, why);
            }
        }
    }

    /** Krátký výpis do údajů o telefonu (pro nahlášení problému). */
    static String report(Context c) {
        List<Event> h = history(c);
        List<String> l = lines(c, h);
        StringBuilder b = new StringBuilder("Služba: běží od ").append(since(c, runningSince(h)));
        int unwanted = 0;
        for (Event e : h) if (e.isUnwanted()) unwanted++;
        b.append(", nechtěně ukončena za 7 dní: ").append(unwanted).append('×');
        for (int i = 0; i < Math.min(8, l.size()); i++) b.append("\n  ").append(l.get(i));
        return b.toString();
    }
}
