package cz.dynamicisland;

import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Texty písní (Přehrávač → Texty písní, volitelné). Text se stáhne ze svobodné databáze LRCLIB
 * (lrclib.net), až když uživatel rozbalí přehrávač. Pošle se jen název písničky, interpret, album
 * a délka – nic dalšího. Staženo zůstává jen v paměti (posledních pár písniček), na disk se nic neukládá.
 */
final class Lyrics {
    private Lyrics() {}

    private static final String TAG = "DynamicIsland";
    private static final String API = "https://lrclib.net/api/";
    private static final int TIMEOUT_MS = 8000;
    private static final long RETRY_MS = 60_000;
    private static final int CACHE = 30;

    static final int SEARCHING = 0, FOUND = 1, NOT_FOUND = 2, NO_SYNC = 3, INSTRUMENTAL = 4, FAILED = 5;

    /** Text jedné písničky: časy řádků (ms) a řádky; state říká, jak hledání dopadlo. */
    static final class Track {
        final int state;
        final long[] times;
        final String[] lines;

        Track(int state, long[] times, String[] lines) {
            this.state = state;
            this.times = times;
            this.lines = lines;
        }

        /** Index řádku, který se zrovna zpívá (-1 = ještě před prvním). */
        int lineAt(long positionMs) {
            if (times == null) return -1;
            int lo = 0, hi = times.length - 1, found = -1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                if (times[mid] <= positionMs) {
                    found = mid;
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            return found;
        }
    }

    interface Callback {
        void onLyrics(String key, Track track);
    }

    private static final Map<String, Track> cache = new LinkedHashMap<String, Track>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Track> e) {
            return size() > CACHE;
        }
    };
    private static final Set<String> running = new HashSet<>();
    private static final Map<String, Long> failedAt = new HashMap<>();
    private static String userAgent = "DynamicIsland";

    static void setVersion(String version) {
        userAgent = "DynamicIsland/" + version + " (Android)";
    }

    /** Klíč písničky: interpret, název a délka (v sekundách). */
    static String key(MediaInfo mi) {
        if (mi == null || TextUtils.isEmpty(mi.title)) return null;
        return String.valueOf(mi.artist).trim().toLowerCase(Locale.ROOT) + "\n"
                + mi.title.toString().trim().toLowerCase(Locale.ROOT) + "\n" + Math.round(mi.duration / 1000.0);
    }

    /** Co o písničce víme (null = ještě se nehledalo). Volat na hlavním vlákně. */
    static Track get(String key) {
        if (key == null) return null;
        if (running.contains(key)) return new Track(SEARCHING, null, null);
        return cache.get(key);
    }

    /**
     * Stáhne text, pokud ho ještě nemáme a nestahuje se. Výsledek přijde na hlavním vlákně.
     * Volat na hlavním vlákně.
     */
    static void fetch(MediaInfo mi, Handler main, Callback cb) {
        String key = key(mi);
        if (key == null || cache.containsKey(key) || running.contains(key)) return;
        Long failed = failedAt.get(key);
        if (failed != null && SystemClock.elapsedRealtime() - failed < RETRY_MS) return;
        String artist = mi.artist == null ? "" : mi.artist.toString().trim();
        String title = mi.title.toString().trim();
        long durationS = Math.round(mi.duration / 1000.0);
        running.add(key);
        new Thread(() -> {
            Track t;
            try {
                t = download(artist, title, durationS);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w(TAG, "Texty: nepodařilo se stáhnout (" + e.getClass().getSimpleName() + ")");
                t = new Track(FAILED, null, null);
            }
            Track result = t;
            main.post(() -> {
                running.remove(key);
                if (result.state == FAILED) failedAt.put(key, SystemClock.elapsedRealtime());
                else cache.put(key, result);
                cb.onLyrics(key, result);
            });
        }, "lyrics").start();
    }

    private static Track download(String artist, String title, long durationS) throws IOException, JSONException {
        // Nejdřív přesná shoda (s délkou písničky), potom hledání podle názvu a interpreta.
        if (durationS > 0 && !artist.isEmpty()) {
            String body = request("get?artist_name=" + enc(artist) + "&track_name=" + enc(title) + "&duration=" + durationS);
            if (body != null) return parse(new JSONObject(body));
        }
        String q = "search?track_name=" + enc(title) + (artist.isEmpty() ? "" : "&artist_name=" + enc(artist));
        String body = request(q);
        if (body == null) return new Track(NOT_FOUND, null, null);
        JSONArray arr = new JSONArray(body);
        JSONObject best = null;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < arr.length() && i < 20; i++) {
            JSONObject o = arr.getJSONObject(i);
            double score = durationS > 0 ? Math.abs(o.optDouble("duration", 0) - durationS) : i;
            if (o.isNull("syncedLyrics")) score += 1000;   // časovaný text má přednost
            if (score < bestScore) {
                bestScore = score;
                best = o;
            }
        }
        if (best == null || (durationS > 0 && bestScore % 1000 > 8)) return new Track(NOT_FOUND, null, null);
        return parse(best);
    }

    private static Track parse(JSONObject o) {
        if (o.optBoolean("instrumental")) return new Track(INSTRUMENTAL, null, null);
        String synced = o.isNull("syncedLyrics") ? null : o.optString("syncedLyrics", null);
        if (TextUtils.isEmpty(synced)) {
            String plain = o.isNull("plainLyrics") ? null : o.optString("plainLyrics", null);
            return new Track(TextUtils.isEmpty(plain) ? NOT_FOUND : NO_SYNC, null, null);
        }
        return parseLrc(synced);
    }

    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2}(?:[.:]\\d{1,3})?)]");

    /** „[01:02.34] text“ (i víc časů u jednoho řádku) → seřazené časy a řádky. */
    static Track parseLrc(String lrc) {
        List<long[]> stamps = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (String raw : lrc.split("\n")) {
            Matcher m = STAMP.matcher(raw);
            int end = 0;
            List<Long> at = new ArrayList<>();
            while (m.find() && m.start() == end) {
                long min = Long.parseLong(m.group(1));
                double sec = Double.parseDouble(m.group(2).replace(':', '.'));
                at.add(min * 60_000 + Math.round(sec * 1000));
                end = m.end();
            }
            if (at.isEmpty()) continue;
            String text = raw.substring(end).trim();
            for (long t : at) {
                stamps.add(new long[]{t, texts.size()});
                texts.add(text.isEmpty() ? "♪" : text);
            }
        }
        if (stamps.isEmpty()) return new Track(NO_SYNC, null, null);
        stamps.sort((a, b) -> Long.compare(a[0], b[0]));
        long[] times = new long[stamps.size()];
        String[] lines = new String[stamps.size()];
        for (int i = 0; i < times.length; i++) {
            times[i] = stamps.get(i)[0];
            lines[i] = texts.get((int) stamps.get(i)[1]);
        }
        return new Track(FOUND, times, lines);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Tělo odpovědi, nebo null, když písnička v databázi není (404). */
    private static String request(String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
        try {
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            c.setRequestProperty("User-Agent", userAgent);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 2_000_000) throw new IOException("příliš velká odpověď");
                }
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            c.disconnect();
        }
    }
}
