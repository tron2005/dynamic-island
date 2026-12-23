package cz.dynamicisland;

import android.os.Handler;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Stažená lišta oznámení (Pokročilé → Schovat při stažené liště). Běžné aplikaci to Android neřekne
 * a službě přístupnosti jen tehdy, když smí číst obsah oken – to ostrůvek záměrně nedělá.
 *
 * Systém si ale do deníku událostí zapisuje, které okno právě dostalo vstup („input_focus“). Při
 * stažení lišty je to okno „NotificationShade“, při zavření zase aplikace nebo plocha. Deník smí číst
 * jen shell, proto přes Shizuku: běží v ní jen „logcat“ omezený na tenhle jeden druh záznamu a ostrůvek
 * z něj bere jen to, jestli je lišta stažená. Nic neukládá ani nikam neposílá.
 *
 * Proces běží jen při rozsvíceném displeji a jen dokud běží Shizuku. Když skončí sám, zkusí se
 * spustit znovu (nejvýš párkrát za sebou, ať se nic necyklí).
 */
final class ShadeWatcher {
    interface Listener {
        /** Volá se na hlavním vlákně, jen při změně. */
        void onShade(boolean open);
    }

    private static final String TAG = "DynamicIsland";
    private static final String SHADE = "NotificationShade";
    private static final long RETRY_MS = 4000;
    private static final int MAX_RETRIES = 3;

    private final Handler main;
    private final Listener listener;
    private boolean wanted;
    private boolean open;
    private int retries;
    private Thread thread;
    private volatile Process process;
    private volatile int session;
    private long lastEvent;

    ShadeWatcher(Handler main, Listener listener) {
        this.main = main;
        this.listener = listener;
    }

    /** Lišta je teď stažená (podle posledního záznamu). */
    boolean isOpen() {
        return open;
    }

    /** Sledování by mělo běžet, nebo ne. Bezpečné volat často, jen při změně něco udělá. */
    void setWanted(boolean want) {
        if (want == wanted) {
            if (want && thread == null) start();
            return;
        }
        wanted = want;
        retries = 0;
        if (want) start();
        else stop();
    }

    /** Shizuku se právě spustila: když sledování chceme a neběží, spustit. */
    void onShizukuReady() {
        main.post(() -> {
            retries = 0;
            if (wanted && thread == null) start();
        });
    }

    private void start() {
        if (thread != null || !ShizukuSupport.permitted()) return;
        int id = ++session;
        Thread t = new Thread(() -> run(id), "shade-watch");
        thread = t;
        t.start();
    }

    private void stop() {
        session++;
        thread = null;
        Process p = process;
        process = null;
        if (p != null) {
            new Thread(() -> {
                try {
                    p.destroy();
                } catch (Throwable ignored) {
                }
            }, "shade-stop").start();
        }
        setOpen(false);
    }

    private void run(int id) {
        Process p = ShizukuSupport.spawn("logcat", "-b", "events", "-v", "raw", "-T", "1", "-s", "input_focus");
        if (p == null) {
            main.post(() -> ended(id, false));
            return;
        }
        if (id != session) {
            p.destroy();
            return;
        }
        process = p;
        Log.i(TAG, "Lišta oznámení: sleduje se přes Shizuku");
        boolean gotAny = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (id == session && (line = r.readLine()) != null) {
                Boolean s = parse(line);
                if (s == null) continue;
                gotAny = true;
                boolean value = s;
                main.post(() -> {
                    if (id != session) return;
                    lastEvent = System.currentTimeMillis();
                    setOpen(value);
                });
            }
        } catch (IOException ignored) {
            // proces skončil (Shizuku se zastavila, nebo jsme ho ukončili sami)
        } finally {
            try {
                p.destroy();
            } catch (Throwable ignored) {
            }
        }
        boolean worked = gotAny;
        main.post(() -> ended(id, worked));
    }

    private void ended(int id, boolean worked) {
        if (id != session) return;
        thread = null;
        process = null;
        setOpen(false);
        if (!wanted) return;
        if (worked) retries = 0;
        if (retries >= MAX_RETRIES || !ShizukuSupport.permitted()) {
            Log.i(TAG, "Lišta oznámení: sledování skončilo, počká se na Shizuku");
            return;
        }
        retries++;
        main.postDelayed(() -> {
            if (id == session && wanted && thread == null) start();
        }, RETRY_MS);
    }

    private void setOpen(boolean value) {
        if (value == open) return;
        open = value;
        listener.onShade(value);
    }

    /**
     * Ze záznamu „[Focus entering 4ce5a10 NotificationShade,reason=…]“ nebo „[Focus leaving …]“ vrátí,
     * jestli je lišta stažená; null, když záznam o liště nic neříká.
     */
    static Boolean parse(String line) {
        boolean entering = true;
        int i = line.indexOf("Focus entering ");
        int skip = 15;
        if (i < 0) {
            entering = false;
            i = line.indexOf("Focus leaving ");
            skip = 14;
            if (i < 0) return null;
        }
        int start = line.indexOf(' ', i + skip);   // za otiskem okna
        if (start < 0) return null;
        int end = line.indexOf(",reason=", start);
        if (end < 0) end = line.indexOf(']', start);
        String name = end < 0 ? line.substring(start + 1) : line.substring(start + 1, end);
        boolean shade = SHADE.equals(name.trim());
        if (entering) return shade;
        return shade ? Boolean.FALSE : null;
    }

    /** Řádek do Diagnostiky. */
    String debugState() {
        String state = !wanted ? "vypnuto" : thread == null ? "čeká na Shizuku" : process == null ? "spouští se" : "sleduje";
        return "lišta: " + state + ", stažená=" + open + (lastEvent > 0
                ? ", poslední změna před " + (System.currentTimeMillis() - lastEvent) / 1000 + " s" : "");
    }
}
