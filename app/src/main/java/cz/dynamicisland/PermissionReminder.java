package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Řekne, že ostrůvku zmizelo povolení, které měl: vzal mu ho Android nebo platilo „jen tentokrát“. Bez přístupu
 * k oznámením by jinak potichu zmizela hudba, hovory i zprávy. Co ostrůvek nikdy povolené neměl, nepřipomíná.
 */
final class PermissionReminder extends Reminder {
    interface Show {
        void show(List<String> kinds);
    }

    static final String KEY = "system-permission";
    /** Druhy povolení. Přístup k oznámením je nejdůležitější, má vlastní hlášku. */
    static final String ACCESS = "access", CALENDAR = "calendar", BLUETOOTH = "bluetooth", MIC = "mic";
    private static final String[] KINDS = {ACCESS, CALENDAR, BLUETOOTH, MIC};

    private static final String STORE = "permission_reminder", HAD = "had", TOLD = "told_";
    /** „Už nepřipomínat“: platí, dokud uživatel povolení zase nevrátí. */
    private static final int NEVER = Integer.MAX_VALUE;
    private static final long AFTER_START_MS = 60_000L, AFTER_LOSS_MS = 30_000L;

    private final Show show;

    PermissionReminder(Context c, Handler h, Host host, Show show) {
        super(c, h, host);
        this.show = show;
    }

    void start() {
        schedule(AFTER_START_MS);
    }

    /** Systém ostrůvek odpojil od oznámení, nebo ho zase připojil. */
    void onAccessChanged() {
        if (Permissions.notifications(c)) {
            note();
            host.hide(KEY);
        } else {
            schedule(AFTER_LOSS_MS);
        }
    }

    /** Ostatní povolení systém odebírá bez ohlášení; stačí se podívat při odemčení. */
    @Override
    void onUnlocked() {
        super.onUnlocked();
        if (needed() && !told()) schedule(6_000L);
    }

    @Override
    boolean needed() {
        Prefs p = host.prefs();
        return p != null && p.enabled && Prefs.sp(c).getBoolean(Prefs.ONBOARDING_DONE, false) && !missing(p).isEmpty();
    }

    @Override
    boolean told() {
        return untold().isEmpty();
    }

    @Override
    void tell() {
        List<String> kinds = untold();
        if (kinds.contains(ACCESS)) kinds.retainAll(Set.of(ACCESS));
        remember(kinds, boot());
        show.show(kinds);
    }

    /** V samotném Puntíku je chybějící povolení vidět na Přehledu. */
    @Override
    boolean pointlessIn(String pkg) {
        return c.getPackageName().equals(pkg);
    }

    void never(List<String> kinds) {
        remember(kinds, NEVER);
    }

    private void remember(List<String> kinds, int value) {
        SharedPreferences.Editor e = store().edit();
        for (String k : kinds) e.putInt(TOLD + k, value);
        e.apply();
    }

    private List<String> untold() {
        List<String> out = new ArrayList<>();
        Prefs p = host.prefs();
        if (p == null) return out;
        for (String k : missing(p)) {
            int told = store().getInt(TOLD + k, -1);
            // Bez oznámení nejde skoro nic, to se po restartu telefonu řekne znovu. Ostatní stačí jednou.
            if (told == -1 || (ACCESS.equals(k) && told != NEVER && told != boot())) out.add(k);
        }
        return out;
    }

    /** Povolení, která ostrůvek měl, teď je nemá a zapnuté funkce je potřebují. */
    private List<String> missing(Prefs p) {
        note();
        Set<String> had = store().getStringSet(HAD, Set.of());
        List<String> out = new ArrayList<>();
        for (String k : KINDS) if (had.contains(k) && !granted(k) && wanted(p, k)) out.add(k);
        return out;
    }

    private boolean wanted(Prefs p, String kind) {
        switch (kind) {
            case ACCESS: return p.media || p.notifications || p.calls || p.live;
            case CALENDAR: return p.calendar || (p.dayEvents && Gestures.opensDay(Prefs.sp(c)));
            case BLUETOOTH: return p.bluetooth;
            default: return p.playerVizReal;
        }
    }

    private boolean granted(String kind) {
        switch (kind) {
            case ACCESS: return Permissions.notifications(c);
            case CALENDAR: return Permissions.calendar(c);
            case BLUETOOTH: return Permissions.bluetooth(c);
            default: return Permissions.mic(c);
        }
    }

    /** Zapíše, která povolení ostrůvek má. Když se některé vrátí, příští ztrátu zase řekne. */
    private void note() {
        SharedPreferences s = store();
        Set<String> had = new HashSet<>(s.getStringSet(HAD, Set.of()));
        SharedPreferences.Editor e = null;
        for (String k : KINDS) {
            if (!granted(k) || (had.contains(k) && !s.contains(TOLD + k))) continue;
            had.add(k);
            if (e == null) e = s.edit();
            e.remove(TOLD + k);
        }
        if (e != null) e.putStringSet(HAD, had).apply();
    }

    private SharedPreferences store() {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    @Override
    String debugState() {
        Prefs p = host.prefs();
        return "povolení: chybí=" + (p != null ? missing(p) : null) + " měl=" + store().getStringSet(HAD, Set.of())
                + " " + super.debugState();
    }
}
