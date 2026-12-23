package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Sloupcový vizualizér ve stylu starých přehrávačů: sloupce z „diod“ zelená → žlutá → červená
 * a padající špičky. Se zapnutou volbou Podle skutečné hudby jdou podle zvuku (AudioViz), jinak
 * je to animace v rytmu přehrávání.
 */
public class SpectrumView extends View {
    private static final int BARS = 14, SEGMENTS = 9;
    private static final long FRAME_MS = 40;
    private static final int GREEN = 0xFF46FF6E, YELLOW = 0xFFFFD84A, RED = 0xFFFF5A4A, OFF = 0xFF15241A;

    private final float[] level = new float[BARS], target = new float[BARS], peak = new float[BARS];
    /** Skutečná hudba (AudioViz), když ji Android dává. */
    private final float[] real = new float[BARS];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private boolean playing;
    private long nextChange;

    public SpectrumView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setPlaying(boolean playing) {
        if (this.playing != playing) {
            this.playing = playing;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        boolean live = playing && AudioViz.read(real);
        if (live) {
            System.arraycopy(real, 0, target, 0, BARS);
        } else if (playing && now >= nextChange) {
            for (int i = 0; i < BARS; i++) {
                // Basy (vlevo) bývají silnější než výšky.
                float bias = 1f - i / (float) BARS * 0.45f;
                target[i] = Math.min(1f, (0.15f + random.nextFloat() * 0.85f) * bias);
            }
            nextChange = now + 90 + random.nextInt(90);
        }
        boolean moving = playing;
        for (int i = 0; i < BARS; i++) {
            float t = playing ? target[i] : 0f;
            level[i] += (t - level[i]) * (t > level[i] ? 0.55f : 0.22f);
            peak[i] = Math.max(level[i], peak[i] - 0.025f);
            if (level[i] > 0.01f || peak[i] > 0.01f) moving = true;
        }

        float w = getWidth(), h = getHeight();
        float gapX = Math.max(1f, w * 0.018f), gapY = Math.max(1f, h * 0.035f);
        float bw = (w - gapX * (BARS - 1)) / BARS;
        float sh = (h - gapY * (SEGMENTS - 1)) / SEGMENTS;
        for (int i = 0; i < BARS; i++) {
            float x = i * (bw + gapX);
            int lit = Math.round(level[i] * SEGMENTS);
            int pk = Math.min(SEGMENTS - 1, Math.round(peak[i] * SEGMENTS) - 1);
            for (int s = 0; s < SEGMENTS; s++) {
                float bottom = h - s * (sh + gapY);
                boolean on = s < lit || (s == pk && pk >= 0);
                paint.setColor(on ? colorFor(s) : OFF);
                canvas.drawRect(x, bottom - sh, x + bw, bottom, paint);
            }
        }
        if (moving) postInvalidateDelayed(FRAME_MS);
    }

    private static int colorFor(int segment) {
        if (segment >= SEGMENTS - 2) return RED;
        if (segment >= SEGMENTS - 4) return YELLOW;
        return GREEN;
    }
}
