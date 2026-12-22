package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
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
            switch (item.optString("t")) {
                case "b":
                    e.putBoolean(key, item.getBoolean("v"));
                    break;
                case "i":
                    e.putInt(key, item.getInt("v"));
                    break;
                case "l":
                    e.putLong(key, item.getLong("v"));
                    break;
                case "f":
                    e.putFloat(key, (float) item.getDouble("v"));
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
