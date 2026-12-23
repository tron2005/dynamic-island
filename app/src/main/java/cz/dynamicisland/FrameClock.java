package cz.dynamicisland;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.util.LinkedHashSet;

/**
 * Společné tempo pro animace, které v ostrůvku běží stále (sloupce, točící se deska, kazeta…): asi 25
 * snímků za sekundu a všechny ve stejném snímku. Každá animace s vlastním časovačem by ostrůvek
 * překreslovala zvlášť a při dvou najednou až dvakrát častěji. Plán platí jen na jeden snímek: kdo chce
 * pokračovat, přihlásí se znovu při kreslení. Při zhasnutém displeji se nekreslí, takže se nic neopakuje.
 */
final class FrameClock {
    private FrameClock() {}

    static final long FRAME_MS = 40;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final LinkedHashSet<Object> NEXT = new LinkedHashSet<>();
    private static boolean pending;
    private static long lastTick;

    private static final Runnable TICK = () -> {
        pending = false;
        lastTick = SystemClock.uptimeMillis();
        Object[] due = NEXT.toArray();
        NEXT.clear();
        for (Object o : due) {
            if (o instanceof View) ((View) o).invalidate();
            else ((Runnable) o).run();
        }
    };

    /** Překreslit pohled v příštím společném snímku. */
    static void invalidate(View v) {
        add(v);
    }

    /** Spustit úkol (třeba pootočit deskou) v příštím společném snímku. */
    static void run(Runnable r) {
        add(r);
    }

    static void cancel(Object o) {
        NEXT.remove(o);
    }

    private static void add(Object o) {
        NEXT.add(o);
        if (!pending) {
            pending = true;
            // Pevné tempo: další snímek 40 ms po minulém, ne 40 ms po dokreslení (to by bylo jen asi 18 snímků).
            long now = SystemClock.uptimeMillis();
            H.postAtTime(TICK, Math.max(now + 4, lastTick + FRAME_MS));
        }
    }
}
