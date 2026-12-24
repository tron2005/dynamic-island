package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Patterns;

import java.io.File;
import java.util.regex.Matcher;

/**
 * Špendlík v ostrůvku: text, odkaz nebo fotka, kterou uživatel poslal přes Sdílet.
 * Drží se v nastavení (a fotka v souboru), takže přežije restart telefonu, dokud ji uživatel neodepne.
 */
final class Pin {
    private static final String FILE = "pin";
    static final String TEXT = "pin_text";
    static final String SUBJECT = "pin_subject";
    static final String SOURCE = "pin_source";
    static final String TIME = "pin_time";
    static final String IMAGE = "pin_image";
    /** Delší text se zkrátí – ostrůvek není na celé dokumenty. */
    static final int MAX_TEXT = 4000;

    final String text, subject, source;
    final long time;
    final boolean image;

    private Pin(String text, String subject, String source, long time, boolean image) {
        this.text = text;
        this.subject = subject;
        this.source = source;
        this.time = time;
        this.image = image;
    }

    static boolean isPinKey(String key) {
        return key != null && key.startsWith("pin_");
    }

    /**
     * Vlastní soubor, ať připnutý text neodchází do zálohy telefonu na Googlu (viz data_extraction_rules.xml).
     * Špendlík ze starší verze, která ho měla mezi nastavením, se sem jednou přestěhuje.
     */
    static SharedPreferences sp(Context c) {
        SharedPreferences sp = c.getSharedPreferences(FILE, Context.MODE_PRIVATE), old = Prefs.sp(c);
        if (old.contains(TIME)) {
            SharedPreferences.Editor to = sp.edit();
            if (!sp.contains(TIME)) {
                to.putString(TEXT, old.getString(TEXT, null)).putString(SUBJECT, old.getString(SUBJECT, null))
                        .putString(SOURCE, old.getString(SOURCE, null)).putBoolean(IMAGE, old.getBoolean(IMAGE, false))
                        .putLong(TIME, old.getLong(TIME, 0));
            }
            to.apply();
            old.edit().remove(TEXT).remove(SUBJECT).remove(SOURCE).remove(IMAGE).remove(TIME).apply();
        }
        return sp;
    }

    /** Připnutý obsah, nebo null. */
    static Pin load(Context c) {
        SharedPreferences sp = sp(c);
        long time = sp.getLong(TIME, 0);
        if (time == 0) return null;
        boolean image = sp.getBoolean(IMAGE, false) && imageFile(c).exists();
        String text = sp.getString(TEXT, null);
        if (TextUtils.isEmpty(text) && !image) return null;
        return new Pin(text, sp.getString(SUBJECT, null), sp.getString(SOURCE, null), time, image);
    }

    /** Uloží nový špendlík (nahradí předchozí). Fotku je potřeba uložit do {@link #imageFile} předem. */
    static void save(Context c, String text, String subject, String source, boolean image) {
        if (text != null && text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT) + "…";
        if (!image) imageFile(c).delete();
        sp(c).edit()
                .putString(TEXT, text)
                .putString(SUBJECT, subject)
                .putString(SOURCE, source)
                .putBoolean(IMAGE, image)
                .putLong(TIME, System.currentTimeMillis())
                .apply();
    }

    static void clear(Context c) {
        imageFile(c).delete();
        sp(c).edit().remove(TEXT).remove(SUBJECT).remove(SOURCE).remove(IMAGE).remove(TIME).apply();
    }

    static File imageFile(Context c) {
        return new File(c.getFilesDir(), "pin.jpg");
    }

    /** Fotka zmenšená přibližně na {@code maxPx} (delší strana), nebo null. */
    Bitmap loadImage(Context c, int maxPx) {
        if (!image) return null;
        File f = imageFile(c);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int longer = Math.max(o.outWidth, o.outHeight);
        if (longer <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (longer / (o.inSampleSize * 2) >= maxPx) o.inSampleSize *= 2;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /** Odkaz v textu (první), nebo null. */
    Uri link() {
        if (TextUtils.isEmpty(text)) return null;
        Matcher m = Patterns.WEB_URL.matcher(text);
        if (!m.find()) return null;
        String url = m.group();
        if (!url.contains("://")) url = "https://" + url;
        Uri u = Uri.parse(url);
        String scheme = u.getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme) ? u : null;
    }

    /** Je celý text jen odkaz (bez další zprávy)? */
    boolean onlyLink() {
        Uri u = link();
        return u != null && text.trim().split("\\s+").length == 1;
    }

    /** Nadpis do rozbaleného ostrůvku: předmět, u odkazu adresa webu, jinak první řádek. */
    String title(Context c) {
        if (!TextUtils.isEmpty(subject)) return subject;
        if (onlyLink()) {
            String host = link().getHost();
            if (host != null) return host.startsWith("www.") ? host.substring(4) : host;
        }
        if (!TextUtils.isEmpty(text)) return firstLine(text);
        return c.getString(R.string.pin_photo);
    }

    /** Zbytek textu pod nadpisem (může být prázdný). */
    String body() {
        if (TextUtils.isEmpty(text)) return null;
        if (!TextUtils.isEmpty(subject) || onlyLink()) return text.trim();
        String t = text.trim();
        int nl = t.indexOf('\n');
        return nl < 0 ? null : t.substring(nl + 1).trim();
    }

    /** Pár slov do malého ostrůvku. */
    String preview(Context c) {
        String s = title(c);
        return s.length() > 18 ? s.substring(0, 17).trim() + "…" : s;
    }

    private static String firstLine(String s) {
        s = s.trim();
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl).trim();
    }
}
