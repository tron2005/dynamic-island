package cz.dynamicisland;

import android.content.Context;
import android.content.Intent;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Který telefon to je: podporované řady (Pixel 8–11, Samsung Galaxy S22–S26) a zda jsme ho
 * už vyzkoušeli na skutečném kusu. Samsung hlásí jen kód modelu (SM-S921B), proto se řada
 * odvozuje z něj: třetí číslice = ročník (0 = S22 … 4 = S26).
 */
final class Device {
    /** Čitelný název, např. „Pixel 9 Pro“ nebo „Galaxy S24 Ultra“. */
    final String name;
    final boolean supported, tested, samsung;

    /** Vyzkoušeno na skutečném telefonu (Build.MODEL, u Samsungu začátek kódu bez oblasti). */
    private static final String[] TESTED = {"Pixel 11 Pro", "SM-S942"};

    private static final Pattern PIXEL = Pattern.compile("^Pixel (8|9|10|11)( Pro( XL)?| Pro| XL|a)?$");
    private static final Pattern GALAXY_S = Pattern.compile("^SM-S9([0-4])(\\d)");
    private static final Pattern GALAXY_FE = Pattern.compile("^SM-S7([1-3])1");

    private Device(String name, boolean supported, boolean tested, boolean samsung) {
        this.name = name;
        this.supported = supported;
        this.tested = tested;
        this.samsung = samsung;
    }

    static Device detect() {
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        boolean samsung = "samsung".equalsIgnoreCase(Build.MANUFACTURER);
        boolean tested = false;
        String upper = model.toUpperCase(Locale.ROOT);
        for (String t : TESTED) {
            if (t.equalsIgnoreCase(model) || (t.startsWith("SM-") && upper.startsWith(t))) tested = true;
        }

        if (PIXEL.matcher(model).matches()) return new Device(model, true, tested, false);
        if (samsung) {
            Matcher s = GALAXY_S.matcher(model);
            if (s.find()) {
                int gen = 22 + Integer.parseInt(s.group(1));
                return new Device("Galaxy S" + gen + variant(gen, s.group(2).charAt(0)), true, tested, true);
            }
            Matcher fe = GALAXY_FE.matcher(model);
            if (fe.find()) return new Device("Galaxy S" + (22 + Integer.parseInt(fe.group(1))) + " FE", true, tested, true);
        }
        String maker = Build.MANUFACTURER != null ? Build.MANUFACTURER : "";
        String name = model.toLowerCase(Locale.ROOT).startsWith(maker.toLowerCase(Locale.ROOT)) || maker.isEmpty()
                ? model : capitalize(maker) + " " + model;
        return new Device(name, false, tested, samsung);
    }

    /**
     * Poslední číslice kódu: 1 základní, 6 Plus, 8 Ultra, 7 Edge (S25).
     * U S26 se číslování posunulo: SM-S942 základní, S947 Plus, S948 Ultra.
     */
    private static String variant(int gen, char digit) {
        if (gen >= 26) return digit == '7' ? "+" : digit == '8' ? " Ultra" : "";
        switch (digit) {
            case '6': return "+";
            case '8': return " Ultra";
            case '7': return gen == 25 ? " Edge" : "";
            default: return "";
        }
    }

    /**
     * Oprava svislé polohy kamery pro modely, kde systém hlásí výřez jinde, než kamera skutečně je.
     * Galaxy S26 (SM-S942) hlásí střed o čtvrtinu průměru níž (ověřeno 21. 12. 2026: 64 px výřez,
     * kamera o 16 px výš). Poměr k průměru platí i po změně rozlišení.
     * @return posun středu v px (záporný = nahoru)
     */
    static float cameraShiftY(float radius) {
        String model = Build.MODEL != null ? Build.MODEL.toUpperCase(Locale.ROOT) : "";
        if ("samsung".equalsIgnoreCase(Build.MANUFACTURER) && model.startsWith("SM-S942")) return -radius / 2f;
        return 0f;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** Text na Přehled: rozpoznáno a vyzkoušeno / podporováno, ale nevyzkoušeno / neznámý telefon. */
    String summary(Context c) {
        if (tested) return c.getString(R.string.device_tested, name);
        if (supported) return c.getString(R.string.device_untested, name);
        return c.getString(R.string.device_unknown, name);
    }

    /**
     * Telefony jiných výrobců než Google (Samsung, Xiaomi…) umí aplikace na pozadí uspávat,
     * proto u nich doporučujeme běh na pozadí bez omezení.
     */
    static boolean strictBattery() {
        return !"Google".equalsIgnoreCase(Build.MANUFACTURER);
    }

    /** Údaje o telefonu pro doladění přednastavení – text ke zkopírování nebo poslání. */
    static String report(Context c) {
        return report(c, false);
    }

    /** @param forPublic veřejné hlášení na GitHubu: bez názvů aplikací a bez záznamu, kdy byly otevřené */
    private static String report(Context c, boolean forPublic) {
        Device d = detect();
        Cutout cut = Cutout.detect(c);
        Prefs p = Prefs.load(c);
        String version;
        try {
            version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            version = "?";
        }
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        StringBuilder b = new StringBuilder();
        b.append("Dynamic Island ").append(version).append('\n');
        b.append("Telefon: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(d.name).append(", ").append(Build.DEVICE).append(")\n");
        b.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append("), sestavení ").append(Build.DISPLAY).append('\n');
        b.append("Displej: ").append(cut.screenW).append(" × ").append(cut.screenH).append(" px, hustota ")
                .append(dm.density).append(" (").append(dm.densityDpi).append(" dpi)")
                .append(cut.portrait ? ", na výšku" : ", na šířku").append('\n');
        b.append("Výřez – tvar: ").append(rect(cut.rawPath)).append('\n');
        b.append("Výřez – obdélník: ").append(cut.rawRect != null ? rect(new RectF(cut.rawRect)) : "–").append('\n');
        b.append("Bezpečný okraj nahoře: ").append(cut.safeTop).append(" px, stavový řádek: ").append(cut.statusBar)
                .append(" px\n");
        b.append("Kamera (spočítáno): střed ").append(Math.round(cut.cx)).append(" × ").append(Math.round(cut.cy))
                .append(", průměr ").append(Math.round(cut.radius * 2)).append(" px, zdroj: ").append(cut.source)
                .append('\n');
        b.append("Kalibrace: posun ").append(p.offsetX).append(" / ").append(p.offsetY).append(" px, okraj ")
                .append(p.sizeAdjust).append(" px, šířka kompaktního ").append(p.compactWidthDp).append(" dp")
                .append(p.calRef > 0 ? " (nastaveno při kratší straně " + p.calRef + " px)" : "").append('\n');
        b.append("Běh na pozadí bez omezení: ").append(Permissions.background(c) ? "ano" : "ne").append('\n');
        b.append(ServiceLog.report(c)).append('\n');
        b.append("Budík: ").append(p.alarms ? "zapnuto" : "vypnuto").append(", kalendář: ")
                .append(p.calendar ? "zapnuto" : "vypnuto").append(" (povolení ")
                .append(Permissions.calendar(c) ? "ano" : "ne").append(", ").append(p.calendarLead).append(" min předem)\n");
        b.append(ShizukuSupport.report(c)).append('\n');
        b.append("Schovat v aplikacích: ").append(p.hideIn.isEmpty() ? "–"
                        : forPublic ? String.valueOf(p.hideIn.size()) : String.join(", ", p.hideIn))
                .append(", schovat v aplikaci obsahu: ").append(p.hideInApp ? "ano" : "ne").append('\n');
        IslandService s = IslandService.get();
        if (s != null && !forPublic) {
            b.append("Aplikace v popředí podle ostrůvku: ").append(s.foregroundPackage()).append('\n');
            String log = s.windowLog();
            if (!log.isEmpty()) b.append("Poslední přepnutí oken:\n").append(log).append('\n');
        }
        return b.toString();
    }

    private static String rect(RectF r) {
        if (r == null) return "–";
        return String.format(Locale.ROOT, "%.0f,%.0f – %.0f,%.0f (%.0f × %.0f)", r.left, r.top, r.right, r.bottom,
                r.width(), r.height());
    }

    static final String ISSUES_URL = "https://github.com/tron2005/dynamic-island/issues/new";

    /** Nové hlášení na GitHubu s předvyplněným názvem a údaji o telefonu (uživatel jen popíše problém). */
    static Intent reportIssue(Context c) {
        String title = c.getString(R.string.issue_title, detect().name);
        String body = c.getString(R.string.issue_body, report(c, true));
        Uri uri = Uri.parse(ISSUES_URL).buildUpon()
                .appendQueryParameter("title", title)
                .appendQueryParameter("body", body)
                .build();
        return new Intent(Intent.ACTION_VIEW, uri);
    }

    /** Sdílení údajů: nabídka „Sdílet“ (Gmail, WhatsApp, Kopírovat…). */
    static Intent shareReport(Context c) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, c.getString(R.string.report_subject, detect().name))
                .putExtra(Intent.EXTRA_TEXT, report(c));
        return Intent.createChooser(send, c.getString(R.string.report_share));
    }
}
