package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Záloha nastavení do souboru (JSON) a obnova z něj. Soubor si uživatel uloží kam chce
 * (telefon, Disk Google…) přes systémový výběr – aplikace sama nic nikam neposílá.
 */
final class Backup {
    static final int FORMAT = 1;
    /** Větší soubor nemůže být naše záloha (pár kB). */
    static final int MAX_BYTES = 512 * 1024;

    /** Vnitřní stav aplikace, ne nastavení – nezálohuje se ani nepřepisuje. */
    private static final Set<String> SKIP = Set.of(Prefs.ONBOARDING_DONE, Prefs.LAST_SEEN_VERSION,
            Prefs.NEW_TABS, Prefs.TIP_INDEX, Prefs.LAST_BACKUP, Prefs.MODEL_FIX);
    /** Kalibrace patří ke konkrétnímu telefonu – z jiného modelu se nepřebírá. */
    private static final Set<String> CALIBRATION = Set.of(Prefs.OFFSET_X, Prefs.OFFSET_Y, Prefs.SIZE,
            Prefs.COMPACT_WIDTH, Prefs.CAL_REF);

    /**
     * Volby uložené jako číslo a jejich povolený rozsah. Co je mimo (poškozený soubor nebo volba, kterou
     * zná až novější verze), se nepřevezme a zůstane výchozí.
     */
    private static final Map<String, int[]> INTS = new HashMap<>();

    private static void range(int min, int max, String... keys) {
        for (String k : keys) INTS.put(k, new int[]{min, max});
    }

    static {
        range(0, 1, Prefs.ISLAND_COLORS, Prefs.TWO_FIRST, Prefs.TWO_PLACE, Prefs.PLAYER_TIMELINE, Prefs.STANDBY_WHEN);
        range(0, 2, Prefs.LOOK_CORNERS, Prefs.LOOK_SPEED, Prefs.LOOK_OPACITY, Prefs.LOOK_TEXT, Prefs.LOOK_MOTION,
                Prefs.LOOK_BG, Prefs.LOOK_BG_NIGHT, Prefs.LOOK_OPACITY_NIGHT, Prefs.APP_THEME, Prefs.APP_LANGUAGE,
                Prefs.NOTIF_LINES, Prefs.HAPTIC_STRENGTH, Prefs.HILIGHT_FX, Prefs.HILIGHT_LEVEL,
                Prefs.EDGE_COLOR_MODE, Prefs.PLAYER_BG);
        range(0, 3, Prefs.ISLAND_FONT, Prefs.LOOK_EDGE, Prefs.LOOK_NIGHT_FROM, Prefs.LOOK_NIGHT_TO, Prefs.ART_SHAPE,
                Prefs.PLAYER_COLOR);
        range(0, IslandView.VIZ_NONE, Prefs.PLAYER_VIZ);
        range(0, IslandView.SKIN_COUNT - 1, Prefs.PLAYER_SKIN);
        range(0, IslandGlow.COUNT - 1, Prefs.EDGE_STYLE);
        range(0, IslandGlow.SWATCHES.length - 1, Prefs.EDGE_COLOR, Prefs.PLAYER_CUSTOM_COLOR);
        range(0, StandbyClock.COUNT - 1, Prefs.STANDBY_CLOCK);
        range(1, 120, Prefs.CALENDAR_LEAD, Prefs.NOTIF_SECONDS, Prefs.EXPANDED_SECONDS);
        range(-1000, 1000, Prefs.OFFSET_X, Prefs.OFFSET_Y, Prefs.SIZE);
        range(0, 1000, Prefs.COMPACT_WIDTH);
        range(0, 10_000, Prefs.CAL_REF);
    }

    /** Volby uložené jako seznam. */
    private static final Set<String> SETS = new HashSet<>(Arrays.asList(Prefs.APP_RULE_KEYS));

    static {
        SETS.add(Prefs.APP_COLORS);
        SETS.add(Prefs.APPS_NO_KIND);
        SETS.add(Prefs.HIDDEN_ICONS);
    }

    /**
     * Jaký typ musí volba mít, ať ji nastavení umí přečíst. Text místo čísla by aplikaci shodil při každém
     * spuštění, proto se taková záloha odmítne celá a nic se nezmění.
     */
    private static String typeOf(String key) {
        if (INTS.containsKey(key)) return "i";
        if (SETS.contains(key)) return "set";
        if (Arrays.asList(Gestures.KEYS).contains(key)) return "s";
        return "b";   // všechno ostatní jsou přepínače
    }

    private Backup() {
    }

    private static boolean exported(String key) {
        return key != null && !SKIP.contains(key) && !Pin.isPinKey(key);
    }

    static String device() {
        return Build.MANUFACTURER + " " + Build.MODEL;
    }

    static String toJson(Context c) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", c.getPackageName());
        root.put("format", FORMAT);
        root.put("version", versionName(c));
        root.put("created", System.currentTimeMillis());
        root.put("device", device());
        JSONObject prefs = new JSONObject();
        for (Map.Entry<String, ?> e : Prefs.sp(c).getAll().entrySet()) {
            if (!exported(e.getKey())) continue;
            Object v = e.getValue();
            JSONObject item = new JSONObject();
            if (v instanceof Boolean) {
                item.put("t", "b").put("v", v);
            } else if (v instanceof Integer) {
                item.put("t", "i").put("v", v);
            } else if (v instanceof Long) {
                item.put("t", "l").put("v", v);
            } else if (v instanceof Float) {
                item.put("t", "f").put("v", ((Float) v).doubleValue());
            } else if (v instanceof String) {
                item.put("t", "s").put("v", v);
            } else if (v instanceof Set) {
                JSONArray a = new JSONArray();
                for (Object o : (Set<?>) v) a.put(String.valueOf(o));
                item.put("t", "set").put("v", a);
            } else {
                continue;
            }
            prefs.put(e.getKey(), item);
        }
        root.put("prefs", prefs);
        return root.toString(2);
    }

    /** Načtená záloha, ještě nepoužitá. */
    static final class Parsed {
        long created;
        String device, version;
        JSONObject prefs;

        boolean sameDevice() {
            return device().equals(device);
        }
    }

    /** @throws JSONException když to není naše záloha nebo je poškozená */
    static Parsed parse(Context c, String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (!c.getPackageName().equals(root.optString("app")) || root.optInt("format", 0) < 1
                || root.optInt("format") > FORMAT) {
            throw new JSONException("not a backup");
        }
        Parsed p = new Parsed();
        p.created = root.optLong("created");
        p.device = root.optString("device");
        p.version = root.optString("version");
        p.prefs = root.getJSONObject("prefs");
        return p;
    }

    /** Výsledek obnovy pro zprávu uživateli. */
    static final class Result {
        boolean calibrationKept;
        /** Funkce, které ze zálohy zůstaly vypnuté, protože tu chybí povolení (názvy pro uživatele). */
        final List<String> needPermission = new ArrayList<>();
    }

    /** Nahradí současná nastavení těmi ze zálohy (kalibraci jen ze stejného telefonu). */
    static Result apply(Context c, Parsed p) throws JSONException {
        Result r = new Result();
        boolean same = p.sameDevice();
        SharedPreferences sp = Prefs.sp(c);
        SharedPreferences.Editor e = sp.edit();
        // Co v záloze chybí, bylo tehdy výchozí – proto napřed smazat, pak zapsat ze zálohy.
        for (String key : sp.getAll().keySet()) {
            if (exported(key) && (same || !CALIBRATION.contains(key))) e.remove(key);
        }
        for (Iterator<String> it = p.prefs.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!exported(key)) continue;
            if (!same && CALIBRATION.contains(key)) {
                r.calibrationKept = true;
                continue;
            }
            JSONObject item = p.prefs.getJSONObject(key);
            String type = item.optString("t"), expected = typeOf(key);
            if (!expected.equals(type)) {
                if ("b".equals(expected)) continue;   // nejspíš číselná volba z novější verze, tady neznámá
                throw new JSONException("wrong type: " + key);
            }
            int[] range = INTS.get(key);
            if (range != null && (item.getInt("v") < range[0] || item.getInt("v") > range[1])) continue;
            switch (type) {
                case "b":
                    e.putBoolean(key, item.getBoolean("v"));
                    break;
                case "i":
                    e.putInt(key, item.getInt("v"));
                    break;
                case "s":
                    e.putString(key, item.getString("v"));
                    break;
                case "set": {
                    JSONArray a = item.getJSONArray("v");
                    Set<String> set = new HashSet<>();
                    for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
                    e.putStringSet(key, set);
                    break;
                }
                default:
                    break;
            }
        }
        // Funkce s povolením: bez něj by nefungovaly – vypnout a říct, že je potřeba je zapnout znovu.
        if (backupBool(p, Prefs.CALENDAR) && !Permissions.calendar(c)) {
            e.putBoolean(Prefs.CALENDAR, false);
            r.needPermission.add(c.getString(R.string.opt_calendar));
        }
        if (backupBool(p, Prefs.BLUETOOTH) && !Permissions.bluetooth(c)) {
            e.putBoolean(Prefs.BLUETOOTH, false);
            r.needPermission.add(c.getString(R.string.opt_bluetooth));
        }
        if (backupBool(p, Prefs.PLAYER_VIZ_REAL) && !Permissions.mic(c)) {
            e.putBoolean(Prefs.PLAYER_VIZ_REAL, false);
            r.needPermission.add(c.getString(R.string.viz_real));
        }
        e.apply();
        // Světlý nebo tmavý vzhled si pamatuje systém: po obnovení ho nastavit znovu.
        Ui.applyTheme(c, Prefs.sp(c).getInt(Prefs.APP_THEME, 0));
        Ui.applyLanguage(c, Prefs.sp(c).getInt(Prefs.APP_LANGUAGE, 0));
        return r;
    }

    private static boolean backupBool(Parsed p, String key) {
        JSONObject item = p.prefs.optJSONObject(key);
        return item != null && "b".equals(item.optString("t")) && item.optBoolean("v");
    }

    private static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
