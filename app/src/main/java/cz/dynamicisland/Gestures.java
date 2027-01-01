package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/**
 * Vlastní gesta na prázdném ostrůvku (kolem kamery, když zrovna nic neukazuje). U hudby, oznámení
 * a dalšího obsahu zůstávají gesta pevná, aby se ovládání nepletlo.
 */
final class Gestures {
    private Gestures() {}

    static final String TAP = "gesture_tap", DOUBLE = "gesture_double", LONG = "gesture_long",
            DOWN = "gesture_down", LEFT = "gesture_left", RIGHT = "gesture_right";
    static final String[] KEYS = {TAP, DOUBLE, LONG, DOWN, LEFT, RIGHT};
    static final int[] TITLES = {R.string.g_tap, R.string.g_double, R.string.g_long, R.string.g_down,
            R.string.g_left, R.string.g_right};

    static final String NONE = "none", NOTIFICATIONS = "notifications", QUICK = "quick_settings", TORCH = "torch",
            PLAY = "play_pause", NEXT = "next", PREV = "previous", SCREENSHOT = "screenshot", LOCK = "lock",
            AWAKE = "keep_awake", RECENTS = "recents", CAMERA = "camera", DAY = "day", APP = "app";
    /** Předpona uložené hodnoty „otevřít aplikaci“: app:balíček. */
    static final String APP_PREFIX = "app:";
    static final String[] ACTIONS = {NONE, DAY, NOTIFICATIONS, QUICK, TORCH, PLAY, NEXT, PREV, SCREENSHOT, LOCK, AWAKE,
            RECENTS, CAMERA, APP};
    static final int[] ACTION_NAMES = {R.string.ga_none, R.string.ga_day, R.string.ga_notifications, R.string.ga_quick,
            R.string.ga_torch, R.string.ga_play, R.string.ga_next, R.string.ga_prev, R.string.ga_screenshot,
            R.string.ga_lock, R.string.ga_awake, R.string.ga_recents, R.string.ga_camera, R.string.ga_app};

    /** Přejetí dolů ve výchozím stavu stáhne lištu – stejně jako bez ostrůvku. */
    static String def(String key) {
        return DOWN.equals(key) ? NOTIFICATIONS : NONE;
    }

    static String get(SharedPreferences sp, String key) {
        String v = sp.getString(key, null);
        return v != null ? v : def(key);
    }

    /** Neviditelná plocha kolem kamery se zapne, jen když si uživatel nějaké gesto nastavil. */
    static boolean active(SharedPreferences sp) {
        for (String k : KEYS) {
            if (!get(sp, k).equals(def(k))) return true;
        }
        return false;
    }

    /** Má některé gesto otevřít Přehled dne? */
    static boolean opensDay(SharedPreferences sp) {
        for (String k : KEYS) if (DAY.equals(get(sp, k))) return true;
        return false;
    }

    static CharSequence label(Context c, String action) {
        if (action.startsWith(APP_PREFIX)) {
            String pkg = action.substring(APP_PREFIX.length());
            CharSequence name = pkg;
            try {
                PackageManager pm = c.getPackageManager();
                name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            return c.getString(R.string.ga_app_named, name);
        }
        for (int i = 0; i < ACTIONS.length; i++) {
            if (ACTIONS[i].equals(action)) return c.getString(ACTION_NAMES[i]);
        }
        return c.getString(R.string.ga_none);
    }
}
