package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Aplikace, které nedávno něco poslaly do ostrůvku (oznámení, hudba, živá aktivita) –
 * ve Výběru aplikací jsou nahoře, ať je uživatel nemusí hledat.
 * Ukládá se do vlastního souboru, aby zápis nebudil službu jako změna nastavení.
 */
final class RecentApps {
    private static final String FILE = "recent_apps";
    private static final String KEY = "list";
    private static final int MAX = 12;
    private static List<String> cache;

    private RecentApps() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static synchronized List<String> list(Context c) {
        if (cache == null) {
            String s = sp(c).getString(KEY, "");
            cache = new ArrayList<>(TextUtils.isEmpty(s) ? List.of() : Arrays.asList(s.split(",")));
        }
        return new ArrayList<>(cache);
    }

    static synchronized void note(Context c, String pkg) {
        if (TextUtils.isEmpty(pkg) || pkg.equals(c.getPackageName())) return;
        list(c);
        if (!cache.isEmpty() && cache.get(0).equals(pkg)) return;   // nic nového – nezapisovat
        cache.remove(pkg);
        cache.add(0, pkg);
        while (cache.size() > MAX) cache.remove(cache.size() - 1);
        sp(c).edit().putString(KEY, TextUtils.join(",", cache)).apply();
    }
}
