package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * Časová osa skladby. Ve „vlnitém“ režimu je přehraná část vlnovka, která se při přehrávání
 * plynule pohybuje a při pauze se vyrovná do rovné čáry; nepřehraná část je tenká rovná linka.
 * Posunem prstu se přetáčí.
 */
public class ProgressView extends View {

    public interface OnSeekListener {
        void onSeek(float fraction);
    }

    private static final float WAVELENGTH_DP = 22f;
    private static final float AMPLITUDE_DP = 3f;
    private static final float CYCLES_PER_SECOND = 0.85f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rest = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path wave = new Path();
    private final float density;
    private float progress, dragValue;
    private boolean dragging, seekEnabled = true, wavy, playing;
    private float amp, phase;
    private long lastFrame;
    private OnSeekListener listener;

    public ProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        track.setColor(0x40FFFFFF);
        fill.setColor(Color.WHITE);
        for (Paint p : new Paint[]{line, rest}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        setColor(Color.WHITE);
    }

    public void setOnSeekListener(OnSeekListener l) {
        listener = l;
    }

    private boolean liveSeek;

    /** Hlásit polohu už během tahu (hlasitost), ne až po zvednutí prstu (přetáčení skladby). */
    public void setLiveSeek(boolean live) {
        liveSeek = live;
    }

    public void setSeekEnabled(boolean enabled) {
        seekEnabled = enabled;
    }

    /** Vlnovka jako v přehrávači Androidu (jinak rovný pruh). */
    public void setWavy(boolean on) {
        wavy = on;
        invalidate();
    }

    public void setPlaying(boolean on) {
        if (playing == on) return;
        playing = on;
        lastFrame = 0;
        invalidate();
    }

    /** Barva přehrané části; tmavé barvy obalu se zesvětlí, aby byly na černé vidět. */
    public void setColor(int color) {
        if (color == 0) color = Color.WHITE;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.min(hsv[1], 0.55f);
        hsv[2] = Math.max(hsv[2], 0.92f);
        int c = Color.HSVToColor(hsv);
        line.setColor(c);
        rest.setColor((c & 0x00FFFFFF) | 0x4D000000);
        invalidate();
    }

    public void setProgress(float p) {
        float v = Math.max(0f, Math.min(1f, p));
        if (v != progress) {
            progress = v;
            if (!dragging) invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float v = dragging ? dragValue : progress;
        if (!wavy) {
            drawFlat(c, v);
            return;
        }
        float d = density;
        float w = getWidth(), cy = getHeight() / 2f;
        float stroke = (dragging ? 4.5f : 3.5f) * d;
        line.setStrokeWidth(stroke);
        rest.setStrokeWidth(stroke * 0.8f);

        // Plynulý náběh/útlum vlny a její posun.
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float target = playing ? 1f : 0f;
        amp += (target - amp) * Math.min(1f, dt * 5f);
        if (Math.abs(target - amp) < 0.002f) amp = target;
        if (playing) phase = (phase + dt * CYCLES_PER_SECOND * (float) (2 * Math.PI)) % (float) (2 * Math.PI);

        float start = stroke / 2f, end = w - stroke / 2f;
        float px = Math.max(start, Math.min(end, start + (end - start) * v));
        float gap = 5f * d;

        // Nepřehraná část: tenká rovná linka.
        if (px + gap < end) c.drawLine(px + gap, cy, end, cy, rest);

        // Přehraná část: vlnovka, na začátku s náběhem amplitudy.
        float lambda = WAVELENGTH_DP * d;
        float a = AMPLITUDE_DP * d * amp;
        wave.reset();
        wave.moveTo(start, cy);
        float step = 1.5f * d;
        for (float x = start + step; x < px; x += step) {
            float ramp = Math.min(1f, (x - start) / (lambda * 0.5f));
            float y = cy + a * ramp * (float) Math.sin(2 * Math.PI * (x - start) / lambda - phase);
            wave.lineTo(x, y);
        }
        float rampEnd = Math.min(1f, (px - start) / (lambda * 0.5f));
        wave.lineTo(px, cy + a * rampEnd * (float) Math.sin(2 * Math.PI * (px - start) / lambda - phase));
        c.drawPath(wave, line);

        // Jezdec: svislá zaoblená čárka.
        float th = (dragging ? 18f : 14f) * d;
        float tw = stroke;
        r.set(px - tw / 2f, cy - th / 2f, px + tw / 2f, cy + th / 2f);
        fill.setColor(line.getColor());
        c.drawRoundRect(r, tw / 2f, tw / 2f, fill);

        if (playing || amp > 0f) FrameClock.invalidate(this);   // stačí 25 snímků za sekundu jako ostatní animace
        else lastFrame = 0;
    }

    private void drawFlat(Canvas c, float v) {
        float th = (dragging ? 8f : 5f) * density;
        float cy = getHeight() / 2f;
        r.set(0, cy - th / 2f, getWidth(), cy + th / 2f);
        c.drawRoundRect(r, th / 2f, th / 2f, track);
        if (v > 0f) {
            r.right = Math.max(th, getWidth() * v);
            fill.setColor(line.getColor());
            c.drawRoundRect(r, th / 2f, th / 2f, fill);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!seekEnabled || getWidth() == 0) return false;
        float v = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                dragValue = v;
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                dragValue = v;
                if (liveSeek && listener != null) listener.onSeek(v);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                progress = v;
                if (listener != null) listener.onSeek(v);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
