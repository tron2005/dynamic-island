package cz.dynamicisland;

import android.app.NotificationChannel;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Druhy oznámení (kanály), které už od aplikací přišly – v Aplikacích v ostrůvku jde každý zvlášť vypnout.
 * Seznam kanálů cizí aplikace Android dopředu neprozradí, proto se ostrůvek učí z toho, co chodí.
 * <p>
 * Ukládá se jen název druhu a den, kdy přišel naposledy, nikdy text oznámení. Označení kanálu se ukládá
 * zamíchané: některé aplikace do něj dávají e-mail uživatele a to nepatří do zálohy nastavení.
 */
final class NotifKinds {
    private static final String FILE = "notif_kinds";
    private static final int MAX_APPS = 80, MAX_KINDS = 30, MAX_NAME = 60;

    static final class Kind {
        /** Stálý klíč, pod kterým si volbu pamatuje nastavení. */
        final String key;
        /** Název, jak ho ukazuje Android; prázdný = zatím přišla jen oznámení z jednotlivých konverzací. */
        String name;
        /** Den posledního oznámení ({@link LocalDate#toEpochDay()}). */
        long day;
        /** Další kanály se stejným názvem: aplikace je občas založí znovu pod jiným označením. */
        final List<String> also = new ArrayList<>();

        Kind(String key, String name, long day) {
            this.key = key;
            this.name = name;
            this.day = day;
        }
    }

    private static final Map<String, List<Kind>> cache = new HashMap<>();

    private NotifKinds() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Zapamatuje si druh právě došlého oznámení. @return klíč druhu, null = aplikace kanál neuvedla */
    static synchronized String note(Context c, String pkg, NotificationChannel ch) {
        if (ch == null || TextUtils.isEmpty(pkg) || pkg.equals(c.getPackageName())) return null;
        // Konverzace s vlastním nastavením má svůj kanál pojmenovaný po člověku – patří k druhu, ze kterého vznikla.
        boolean talk = ch.getConversationId() != null && ch.getParentChannelId() != null;
        String id = talk ? ch.getParentChannelId() : ch.getId();
        if (id == null) return null;
        String name = talk || ch.getName() == null ? "" : ch.getName().toString().trim();
        if (name.length() > MAX_NAME) name = name.substring(0, MAX_NAME).trim() + "…";
        long today = LocalDate.now().toEpochDay();
        List<Kind> list = load(c, pkg);
        boolean known = !list.isEmpty();
        String hash = hash(id);
        Kind k = match(list, hash, name);
        boolean changed = false;
        if (k == null) {
            k = new Kind(hash, name, today);
            list.add(k);
            changed = true;
        } else if (!k.key.equals(hash) && !k.also.contains(hash)) {
            k.also.add(hash);
            if (k.also.size() > MAX_KINDS) k.also.remove(0);
            changed = true;
        }
        if (!name.isEmpty() && !name.equals(k.name)) {   // aplikace druh přejmenovala nebo se změnil jazyk
            k.name = name;
            changed = true;
        }
        if (k.day != today) {
            k.day = today;
            changed = true;
        }
        if (!changed) return k.key;
        if (list.size() > MAX_KINDS) forgetOldest(c, pkg, list, k);
        if (!known) forgetOldestApp(c);
        save(c, pkg, list);
        return k.key;
    }

    /** Najde druh podle označení kanálu, a když ho nezná, podle stejného názvu. */
    static Kind match(List<Kind> list, String hash, String name) {
        for (Kind k : list) if (k.key.equals(hash) || k.also.contains(hash)) return k;
        if (!name.isEmpty()) for (Kind k : list) if (k.name.equalsIgnoreCase(name)) return k;
        return null;
    }

    /** Druhy, které od aplikace už přišly, naposledy došlé první. */
    static synchronized List<Kind> list(Context c, String pkg) {
        List<Kind> out = new ArrayList<>(load(c, pkg));
        out.sort((a, b) -> a.day != b.day ? Long.compare(b.day, a.day) : a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** Aplikace je odinstalovaná. */
    static synchronized void forget(Context c, String pkg) {
        cache.remove(pkg);
        if (pkg != null && sp(c).contains(pkg)) sp(c).edit().remove(pkg).apply();
    }

    /** Pro výpis stavu služby: jen počty. */
    static synchronized String debugState(Context c) {
        int kinds = 0;
        java.util.Set<String> apps = sp(c).getAll().keySet();
        for (String pkg : apps) kinds += load(c, pkg).size();
        return "druhy oznámení: aplikací=" + apps.size() + " druhů=" + kinds;
    }

    static String hash(String id) {
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static List<Kind> load(Context c, String pkg) {
        List<Kind> list = cache.get(pkg);
        if (list != null) return list;
        list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(pkg, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Kind k = new Kind(o.getString("k"), o.optString("n"), o.optLong("d"));
                JSONArray also = o.optJSONArray("a");
                for (int j = 0; also != null && j < also.length(); j++) k.also.add(also.getString(j));
                list.add(k);
            }
        } catch (JSONException | ClassCastException e) {
            list.clear();   // poškozený zápis: naučí se znovu, vypnuté druhy jsou uložené v nastavení
        }
        cache.put(pkg, list);
        return list;
    }

    private static void save(Context c, String pkg, List<Kind> list) {
        JSONArray a = new JSONArray();
        try {
            for (Kind k : list) {
                JSONObject o = new JSONObject().put("k", k.key).put("n", k.name).put("d", k.day);
                if (!k.also.isEmpty()) o.put("a", new JSONArray(k.also));
                a.put(o);
            }
        } catch (JSONException e) {
            return;
        }
        sp(c).edit().putString(pkg, a.toString()).apply();
    }

    /** Aplikace, která zakládá druh pro každý chat, by seznam nafoukla: nejstarší zapomenout, vypnuté nechat. */
    private static void forgetOldest(Context c, String pkg, List<Kind> list, Kind keep) {
        java.util.Set<String> off = Prefs.kindsOff(Prefs.sp(c), pkg);
        Kind oldest = null;
        for (Kind k : list) {
            if (k != keep && !off.contains(k.key) && (oldest == null || k.day < oldest.day)) oldest = k;
        }
        if (oldest != null) list.remove(oldest);
    }

    private static void forgetOldestApp(Context c) {
        java.util.Set<String> apps = sp(c).getAll().keySet();
        if (apps.size() < MAX_APPS) return;
        SharedPreferences prefs = Prefs.sp(c);
        String oldest = null;
        long oldestDay = Long.MAX_VALUE;
        for (String pkg : apps) {
            if (!Prefs.kindsOff(prefs, pkg).isEmpty()) continue;
            long day = 0;
            for (Kind k : load(c, pkg)) day = Math.max(day, k.day);
            if (day < oldestDay) {
                oldestDay = day;
                oldest = pkg;
            }
        }
        if (oldest == null) return;
        cache.remove(oldest);
        sp(c).edit().remove(oldest).apply();
    }
}
