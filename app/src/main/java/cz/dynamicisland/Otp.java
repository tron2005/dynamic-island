package cz.dynamicisland;

import android.content.res.Resources;
import android.text.TextUtils;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ověřovací kódy v oznámeních. Kód se jen najde v textu, který už oznámení obsahuje –
 * nic se neukládá ani neposílá.
 */
final class Otp {
    private Otp() {}

    /** Kód bývá na začátku; dlouhý text se dál neprohledává. */
    private static final int MAX_TEXT = 2000;
    /** Slova, která kód provázejí (text bez diakritiky, malými písmeny). */
    private static final Pattern KEYWORD = Pattern.compile(
            "\\b(kod|kodu|kodem|code|codes|heslo|hesla|heslem|pin|otp|passcode|token|2fa|tan|sms kod)\\b"
                    + "|overovac|potvrzovac|autorizac|verifikac|verification|jednorazov|bestatigung|anmeldecode"
                    + "|codigo|security code|login code|sign-in code");
    /** Kandidát: 4 až 8 číslic, případně 3 + 3 s mezerou nebo pomlčkou, volitelně s předponou jako G-. */
    private static final Pattern CANDIDATE = Pattern.compile(
            "(?<![\\p{L}\\p{N}.,])(?:[A-Z]{1,4}-)?(\\d{3}[ -]\\d{3}|\\d{4,8})(?![\\p{L}\\p{N}]|[.,]\\d)");
    /** Kód z velkých písmen a číslic (A1B2C3): 5 až 8 znaků, aspoň jedno písmeno a jedna číslice. */
    private static final Pattern CANDIDATE_MIXED = Pattern.compile(
            "(?<![\\p{L}\\p{N}.,/_-])((?=[A-Z]*\\d)(?=\\d*[A-Z])[A-Z\\d]{5,8})(?![\\p{L}\\p{N}/_-]|[.,]\\d)");
    /** Telefonní číslo (+420 777 123 456) – jeho části nejsou kód. */
    private static final Pattern PHONE = Pattern.compile("\\+\\d{1,3}(?:[ ]?\\d){6,}");
    /** Částka nebo jednotka za číslem – to kód není. */
    private static final Pattern AFTER_AMOUNT = Pattern.compile(
            "^\\s?(kc|czk|eur|usd|€|\\$|,-|ks|km|min|%)", Pattern.CASE_INSENSITIVE);
    /** Slovo těsně před číslem, které říká, že jde o zásilku, objednávku nebo účet, ne o kód. */
    private static final Pattern BEFORE_NUMBER = Pattern.compile(
            "\\b(zasilk\\p{L}*|balik\\p{L}*|balic\\p{L}*|objednavk\\p{L}*|faktur\\p{L}*|rezervac\\p{L}*|uct?u|ucet|kart\\p{L}*"
                    + "|smlouv\\p{L}*|order|parcel|shipment|package|tracking|invoice|booking|account|card)"
                    + "(\\s+(c|cislo|no|nr|number|id))?[\\s.:#]*$");
    /** Letopočet: za kód se bere, jen když na slovo „kód“ přímo navazuje. */
    private static final Pattern YEAR = Pattern.compile("(19|20)\\d\\d");
    /** Konec věty nebo její části mezi číslem a slovem „kód“. */
    private static final Pattern BREAK = Pattern.compile("[.!?;,\\n]");
    /** Mezi slovem „kód“ a samotným kódem: nic, nebo cokoli zakončené dvojtečkou, „je“, „is“… */
    private static final Pattern LINK = Pattern.compile("^(?:[^.!?;,\\n]*(?::|=|\\b(?:je|zni|is|lautet|es)))?[\\s\"'„“”(-]*$");
    /** Slevový kód není ověřovací; čísla projdou, ale z písmen a číslic by to byl omyl. */
    private static final Pattern DISCOUNT = Pattern.compile("slev|promo|kupon|voucher|darkov|discount|coupon|gift|referral");

    /** Najde ověřovací kód (číslice, případně velká písmena s číslicemi), nebo null. */
    static String find(CharSequence title, CharSequence text) {
        if (TextUtils.isEmpty(text)) return null;
        // Složené znaky (é jako jeden znak): odstranění diakritiky pak nezmění délku a pozice sedí.
        String raw = Normalizer.normalize(text, Normalizer.Form.NFC);
        if (raw.length() > MAX_TEXT) raw = raw.substring(0, MAX_TEXT);
        String all = plain((title != null ? title + " " : "") + raw);
        if (!KEYWORD.matcher(all).find()) return null;
        // Pozice klíčových slov v samotném textu.
        String plain = plain(raw);
        java.util.List<int[]> keys = spans(KEYWORD, plain);
        java.util.List<int[]> phones = spans(PHONE, raw);

        Matcher m = CANDIDATE.matcher(raw);
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        while (m.find()) {
            if (AFTER_AMOUNT.matcher(part(plain, m.end(), plain.length())).find()) continue;
            if (BEFORE_NUMBER.matcher(part(plain, m.start() - 40, m.start())).find()) continue;
            boolean inPhone = false;
            for (int[] span : phones) inPhone |= m.start() < span[1] && m.end() > span[0];
            if (inPhone) continue;
            if (YEAR.matcher(m.group(1)).matches() && !linked(plain, keys, m.start(), m.end())) continue;
            int distance = keys.isEmpty() ? 1000 : Integer.MAX_VALUE;
            for (int[] key : keys) {
                // Kód bývá za slovem „kód“; před ním je o něco horší shoda.
                int d = key[0] <= m.start() ? m.start() - key[0] : (key[0] - m.end()) * 2;
                distance = Math.min(distance, d);
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = m.group(1);
            }
        }
        if (best != null) return best.replaceAll("[ -]", "");

        // Písmena s číslicemi mívají i názvy výrobků nebo zásilek: jen když na slovo „kód“ přímo navazují.
        if (DISCOUNT.matcher(all).find()) return null;
        m = CANDIDATE_MIXED.matcher(raw);
        while (m.find()) {
            if (BEFORE_NUMBER.matcher(part(plain, m.start() - 40, m.start())).find()) continue;
            if (linked(plain, keys, m.start(), m.end())) return m.group(1);
        }
        return null;
    }

    /** Navazuje číslo přímo na slovo „kód“ („kód je 1234“, „PIN: 1234“), nebo jím text začíná („1234 je váš kód“)? */
    private static boolean linked(String plain, java.util.List<int[]> keys, int start, int end) {
        boolean first = part(plain, 0, start).isBlank();
        for (int[] key : keys) {
            if (key[1] <= start && LINK.matcher(part(plain, key[1], start)).matches()) return true;
            if (first && key[0] >= end && !BREAK.matcher(part(plain, end, key[0])).find()) return true;
        }
        return false;
    }

    private static java.util.List<int[]> spans(Pattern p, String s) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        Matcher m = p.matcher(s);
        while (m.find()) out.add(new int[]{m.start(), m.end()});
        return out;
    }

    /** Část textu; meze mimo text (exotické písmo změnilo délku) se jen oříznou. */
    private static String part(String s, int from, int to) {
        int a = Math.max(0, Math.min(from, s.length())), b = Math.max(a, Math.min(to, s.length()));
        return s.substring(a, b);
    }

    private static int redactedId = -1;

    /** Android 15+ místo citlivého obsahu pošle ostrůvku tenhle systémový text. */
    @android.annotation.SuppressLint("DiscouragedApi")   // systémový text jinak než jménem získat nejde
    static boolean isRedacted(CharSequence text) {
        if (TextUtils.isEmpty(text)) return false;
        if (redactedId < 0) {
            redactedId = Resources.getSystem().getIdentifier("redacted_notification_message", "string", "android");
        }
        if (redactedId == 0) return false;
        try {
            String r = Resources.getSystem().getString(redactedId);
            return !r.isEmpty() && text.toString().contains(r);
        } catch (Resources.NotFoundException e) {
            return false;
        }
    }

    private static String plain(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT);
    }
}
