package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import java.util.Arrays;
import java.util.Random;

/**
 * Malý animovaný ekvalizér v barvě obalu alba: sloupce, vlna, nebo tečky.
 * Animuje se ~30 fps, jen když je vidět a hraje.
 */
public class EqualizerView extends View {
    static final int STYLE_BARS = 0, STYLE_WAVE = 1, STYLE_DOTS = 2;
    private static final int BARS = 4;
    private static final long FRAME_MS = 33;

    private final float[] level = new float[BARS];
    private final float[] target = new float[BARS];
    /** Skutečná hudba (AudioViz), když ji Android dává. */
    private final float[] real = new float[BARS];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final Random random = new Random();
    private final Path wave = new Path();
    private boolean playing;
    private long nextChange;
    private int style = STYLE_BARS;
    private float phase;

    public EqualizerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(Color.WHITE);
        Arrays.fill(level, 0.25f);
    }

    public void setStyle(int style) {
        if (this.style != style) {
            this.style = style;
            invalidate();
        }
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
        boolean live = playing && AudioViz.read(real);
        if (live) {
            for (int i = 0; i < BARS; i++) target[i] = 0.15f + 0.85f * real[i];
        } else if (playing && now >= nextChange) {
            for (int i = 0; i < BARS; i++) target[i] = 0.22f + random.nextFloat() * 0.78f;
            nextChange = now + 120 + random.nextInt(110);
        }
        boolean moving = playing;
        for (int i = 0; i < BARS; i++) {
            float t = playing ? target[i] : 0.2f;
            level[i] += (t - level[i]) * (live ? 0.6f : 0.35f);
            if (Math.abs(t - level[i]) > 0.01f) moving = true;
        }

        float w = getWidth(), h = getHeight();
        if (style == STYLE_WAVE) {
            drawWave(canvas, w, h);
            if (playing) phase += 0.32f;
            if (moving) postInvalidateDelayed(FRAME_MS);
            return;
        }
        if (style == STYLE_DOTS) {
            float slot = w / 3f;
            float maxR = Math.min(slot * 0.42f, h / 2f);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) {
                float r = maxR * (0.45f + 0.55f * level[i]);
                canvas.drawCircle(slot * (i + 0.5f), h / 2f, r, paint);
            }
            if (moving) postInvalidateDelayed(FRAME_MS);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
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

    /** Vlnka: výška kopíruje úrovně „sloupců“, vlna se při hraní posouvá. */
    private void drawWave(Canvas canvas, float w, float h) {
        float stroke = Math.max(2f, h * 0.17f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float amp = 0f;
        for (float l : level) amp += l;
        amp = (amp / BARS) * (h - stroke) / 2f;
        float mid = h / 2f;
        wave.reset();
        int steps = 24;
        for (int i = 0; i <= steps; i++) {
            float x = stroke / 2f + (w - stroke) * i / steps;
            float y = mid + amp * (float) Math.sin(i * (2 * Math.PI * 1.5) / steps + phase);
            if (i == 0) wave.moveTo(x, y);
            else wave.lineTo(x, y);
        }
        canvas.drawPath(wave, paint);
    }
}
