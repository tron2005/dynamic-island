package cz.dynamicisland;

import android.text.TextUtils;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sportovní aplikace (Strava, Mapy.com, Garmin…): při záznamu tréninku mají v oznámení vzdálenost
 * a často i tempo nebo rychlost. Ostrůvek je z textu vytáhne a ukáže čas, vzdálenost a tempo zvlášť.
 * Nic se nikam neposílá, čte se jen text oznámení, které ostrůvek dostává tak jako tak.
 */
final class Sport {
    private Sport() {}

    /** Aplikace, u kterých stačí najít vzdálenost. U ostatních musí být i tempo nebo rychlost. */
    private static final Set<String> APPS = Set.of(
            "com.strava", "cz.seznam.mapy", "com.garmin.android.apps.connectmobile",
            "com.google.android.apps.fitness", "com.fitbit.FitbitMobile", "com.runtastic.android",
            "com.runtastic.android.pro2", "com.nike.plusgps", "de.komoot.android", "com.sec.android.app.shealth",
            "com.huawei.health", "fi.polar.polarflow", "com.stt.android.suunto", "com.mapmyrun.android2",
            "com.mapmyride.android2", "com.mapmywalk.android2", "com.relive.relive", "com.wahoofitness.fitness",
            "com.zepp.health", "com.huami.watch.hmwatchmanager", "com.xiaomi.wearable", "com.coros.coros",
            "net.osmand", "net.osmand.plus", "com.adidas.running");

    /** Tempo „5:12 /km“, „5:12 min/km“, „8:20/mi“. */
    private static final Pattern PACE = Pattern.compile(
            "(?<![\\d:])(\\d{1,2}:\\d{2})\\s?(?:min\\.?\\s?)?/\\s?(km|mi)\\b", Pattern.CASE_INSENSITIVE);
    /** Rychlost „24,5 km/h“, „15 mph“. */
    private static final Pattern SPEED = Pattern.compile(
            "(?<![\\d.,:])(\\d{1,3}(?:[.,]\\d{1,2})?)\\s?(km/h|km/hod|mph)\\b", Pattern.CASE_INSENSITIVE);
    /** Vzdálenost „2,35 km“, „1.4 mi“, „850 m“ – ne „/km“ ani „km/h“. */
    private static final Pattern DIST = Pattern.compile(
            "(?<![\\d.,:/])(\\d{1,4}(?:[.,]\\d{1,3})?)\\s?(km|mi|m)\\b(?!\\s?/)", Pattern.CASE_INSENSITIVE);
    /** Čas „12:34“ nebo „1:02:05“ (jen kvůli rozhodnutí, jestli v textu zbylo ještě něco). */
    private static final Pattern TIME = Pattern.compile("\\d{1,2}:\\d{2}(?::\\d{2})?");
    /** Popisky hodnot, které po vytažení údajů nic dalšího neříkají. */
    private static final Pattern LABELS = Pattern.compile(
            "(?iu)\\b(distance|pace|time|speed|elapsed|avg|average|moving|vzdálenost|tempo|čas|rychlost|"
                    + "průměr|průměrné|trvání|km|mi)\\b");

    /**
     * Doplní do oznámení vzdálenost a tempo (nebo rychlost), když jde o trénink. {@code known} přebije
     * seznam aplikací (ukázka v nastavení).
     */
    static void apply(NotifInfo i, boolean known, CharSequence... texts) {
        if (i.isNavigation()) return;
        StringBuilder sb = new StringBuilder();
        for (CharSequence t : texts) {
            if (!TextUtils.isEmpty(t)) sb.append(t).append(" \n ");
        }
        if (sb.length() == 0) return;
        String all = sb.toString();
        String pace = null;
        Matcher m = PACE.matcher(all);
        if (m.find()) pace = m.group(1) + " /" + m.group(2).toLowerCase(Locale.ROOT);
        if (pace == null) {
            m = SPEED.matcher(all);
            if (m.find()) pace = m.group(1) + " " + m.group(2).toLowerCase(Locale.ROOT);
        }
        String dist = null, metres = null;
        m = DIST.matcher(all);
        while (m.find()) {
            String unit = m.group(2).toLowerCase(Locale.ROOT);
            if (unit.equals("m")) {
                // Metry jen jako záloha (převýšení bývá taky v metrech) a ne „5 m“, což může být čas.
                if (metres == null && m.group(1).length() >= 2) metres = m.group(1) + " m";
                continue;
            }
            dist = m.group(1) + " " + unit;
            break;
        }
        if (dist == null) dist = metres;
        if (dist == null) return;
        if (!known && !APPS.contains(i.packageName) && pace == null) return;
        i.sportDistance = dist;
        i.sportPace = pace;
        i.sportTextRedundant = onlyNumbers(i.text);
    }

    /** V textu není nic kromě údajů, které už ostrůvek ukazuje zvlášť (čas, vzdálenost, tempo, popisky). */
    private static boolean onlyNumbers(CharSequence text) {
        if (TextUtils.isEmpty(text)) return true;
        String s = text.toString();
        s = PACE.matcher(s).replaceAll(" ");
        s = SPEED.matcher(s).replaceAll(" ");
        s = DIST.matcher(s).replaceAll(" ");
        s = TIME.matcher(s).replaceAll(" ");
        s = LABELS.matcher(s).replaceAll(" ");
        int letters = 0;
        for (int k = 0; k < s.length(); k++) if (Character.isLetter(s.charAt(k))) letters++;
        return letters < 3;
    }

    /** Řádek pod názvem v rozbaleném ostrůvku: „2,35 km · 5:12 /km“. */
    static String line(NotifInfo i) {
        if (i.sportDistance == null) return null;
        return i.sportPace == null ? i.sportDistance.toString() : i.sportDistance + "  ·  " + i.sportPace;
    }
}
