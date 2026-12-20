package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.Arrays;
import java.util.Random;

/** Malý animovaný ekvalizér v barvě obalu alba. Animuje se ~30 fps, jen když je vidět a hraje. */
public class EqualizerView extends View {
    private static final int BARS = 4;
    private static final long FRAME_MS = 33;

    private final float[] level = new float[BARS];
    private final float[] target = new float[BARS];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final Random random = new Random();
    private boolean playing;
    private long nextChange;

    public EqualizerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(Color.WHITE);
        Arrays.fill(level, 0.25f);
    }

    public void setColor(int color) {
        if (paint.getColor() != color) {
            paint.setColor(color);
            invalidate();
        }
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
        if (playing && now >= nextChange) {
            for (int i = 0; i < BARS; i++) target[i] = 0.22f + random.nextFloat() * 0.78f;
            nextChange = now + 120 + random.nextInt(110);
        }
        boolean moving = playing;
        for (int i = 0; i < BARS; i++) {
            float t = playing ? target[i] : 0.2f;
            level[i] += (t - level[i]) * 0.35f;
            if (Math.abs(t - level[i]) > 0.01f) moving = true;
        }

        float w = getWidth(), h = getHeight();
        float gap = w * 0.13f;
        float bw = (w - gap * (BARS - 1)) / BARS;
        for (int i = 0; i < BARS; i++) {
            float bh = Math.max(bw, level[i] * h);
            float x = i * (bw + gap);
            float top = (h - bh) / 2f;
            bar.set(x, top, x + bw, top + bh);
            canvas.drawRoundRect(bar, bw / 2f, bw / 2f, paint);
        }
        if (moving) postInvalidateDelayed(FRAME_MS);
    }
}
