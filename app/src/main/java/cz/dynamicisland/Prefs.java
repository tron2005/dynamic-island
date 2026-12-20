package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;

/** Uživatelské nastavení. Služba ostrůvku poslouchá změny a projeví je okamžitě. */
final class Prefs {
    static final String FILE = "island";

    /** Hlavní vypínač ostrůvku (aplikace i dlaždice v rychlém nastavení). */
    static final String ENABLED = "enabled";
    static final String MEDIA = "show_media";
    static final String NOTIFICATIONS = "show_notifications";
    static final String CALLS = "show_calls";
    static final String CHARGING = "show_charging";
    static final String LIVE = "show_live";
    static final String SYSTEM = "show_system";
    static final String HIDE_FULLSCREEN = "hide_fullscreen";
    static final String HIDE_IN_APP = "hide_in_app";
    static final String ALWAYS_SHOW = "always_show";
    static final String HAPTICS = "haptics";

    /** Posun středu ostrůvku vůči detekované kameře, v px. */
    static final String OFFSET_X = "offset_x";
    static final String OFFSET_Y = "offset_y";
    /** Okraj kolem kamery, v px (přičítá se k výchozímu). */
    static final String SIZE = "size_adjust";
    /** Šířka jedné strany kompaktního režimu, v dp. */
    static final String COMPACT_WIDTH = "compact_width";
    static final String NOTIF_SECONDS = "notif_seconds";

    static final String[] CALIBRATION_KEYS = {OFFSET_X, OFFSET_Y, SIZE, COMPACT_WIDTH, NOTIF_SECONDS};

    static final int DEF_COMPACT_WIDTH = 62;
    static final int DEF_NOTIF_SECONDS = 5;

    boolean enabled, media, notifications, calls, charging, live, system, hideFullscreen, hideInApp, alwaysShow, haptics;
    int offsetX, offsetY, sizeAdjust, compactWidthDp, notifSeconds;

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean defaultBool(String key) {
        return !ALWAYS_SHOW.equals(key);
    }

    static Prefs load(Context c) {
        SharedPreferences s = sp(c);
        Prefs p = new Prefs();
        p.enabled = s.getBoolean(ENABLED, defaultBool(ENABLED));
        p.media = s.getBoolean(MEDIA, defaultBool(MEDIA));
        p.notifications = s.getBoolean(NOTIFICATIONS, defaultBool(NOTIFICATIONS));
        p.calls = s.getBoolean(CALLS, defaultBool(CALLS));
        p.charging = s.getBoolean(CHARGING, defaultBool(CHARGING));
        p.live = s.getBoolean(LIVE, defaultBool(LIVE));
        p.system = s.getBoolean(SYSTEM, defaultBool(SYSTEM));
        p.hideFullscreen = s.getBoolean(HIDE_FULLSCREEN, defaultBool(HIDE_FULLSCREEN));
        p.hideInApp = s.getBoolean(HIDE_IN_APP, defaultBool(HIDE_IN_APP));
        p.alwaysShow = s.getBoolean(ALWAYS_SHOW, defaultBool(ALWAYS_SHOW));
        p.haptics = s.getBoolean(HAPTICS, defaultBool(HAPTICS));
        p.offsetX = s.getInt(OFFSET_X, 0);
        p.offsetY = s.getInt(OFFSET_Y, 0);
        p.sizeAdjust = s.getInt(SIZE, 0);
        p.compactWidthDp = s.getInt(COMPACT_WIDTH, DEF_COMPACT_WIDTH);
        p.notifSeconds = s.getInt(NOTIF_SECONDS, DEF_NOTIF_SECONDS);
        return p;
    }
}
