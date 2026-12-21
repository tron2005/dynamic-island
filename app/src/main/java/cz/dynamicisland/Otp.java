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

    /** Slova, která kód provázejí (text bez diakritiky, malými písmeny). */
    private static final Pattern KEYWORD = Pattern.compile(
            "\\b(kod|kodu|kodem|code|codes|heslo|hesla|heslem|pin|otp|passcode|token|2fa|tan|sms kod)\\b"
                    + "|overovac|potvrzovac|autorizac|verifikac|verification|jednorazov|bestatigung|anmeldecode"
                    + "|codigo|security code|login code|sign-in code");
    /** Kandidát: 4 až 8 číslic, případně 3 + 3 s mezerou nebo pomlčkou, volitelně s předponou jako G-. */
    private static final Pattern CANDIDATE = Pattern.compile(
            "(?<![\\p{L}\\p{N}.,])(?:[A-Z]{1,4}-)?(\\d{3}[ -]\\d{3}|\\d{4,8})(?![\\p{L}\\p{N}]|[.,]\\d)");
    /** Telefonní číslo (+420 777 123 456) – jeho části nejsou kód. */
    private static final Pattern PHONE = Pattern.compile("\\+\\d{1,3}(?:[ ]?\\d){6,}");
    /** Částka nebo jednotka za číslem – to kód není. */
    private static final Pattern AFTER_AMOUNT = Pattern.compile(
            "^\\s?(kc|czk|eur|usd|€|\\$|,-|ks|km|min|%)", Pattern.CASE_INSENSITIVE);

    /** Najde ověřovací kód (jen číslice), nebo null. */
    static String find(CharSequence title, CharSequence text) {
        if (TextUtils.isEmpty(text)) return null;
        String raw = text.toString();
        String plain = plain((title != null ? title + " " : "") + raw);
        Matcher kw = KEYWORD.matcher(plain);
        if (!kw.find()) return null;
        // Pozice klíčových slov v samotném textu (stejná délka – diakritika se jen odstranila).
        String plainText = plain(raw);
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        Matcher k = KEYWORD.matcher(plainText);
        while (k.find()) keys.add(k.start());

        java.util.List<int[]> phones = new java.util.ArrayList<>();
        Matcher ph = PHONE.matcher(raw);
        while (ph.find()) phones.add(new int[]{ph.start(), ph.end()});

        Matcher m = CANDIDATE.matcher(raw);
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        while (m.find()) {
            String rest = plainText.substring(Math.min(m.end(), plainText.length()));
            if (AFTER_AMOUNT.matcher(rest).find()) continue;
            boolean inPhone = false;
            for (int[] span : phones) inPhone |= m.start() < span[1] && m.end() > span[0];
            if (inPhone) continue;
            int distance = keys.isEmpty() ? 1000 : Integer.MAX_VALUE;
            for (int pos : keys) {
                // Kód bývá za slovem „kód“; před ním je o něco horší shoda.
                int d = pos <= m.start() ? m.start() - pos : (pos - m.end()) * 2;
                distance = Math.min(distance, d);
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = m.group(1);
            }
        }
        return best == null ? null : best.replaceAll("[ -]", "");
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
