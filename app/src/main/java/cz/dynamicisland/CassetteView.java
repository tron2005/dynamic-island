package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

/**
 * Skin Kazeta: kreslená audiokazeta. Na štítku je skladba „psaná rukou“, v okénku se při hraní
 * točí cívky a pásek se podle průběhu skladby převíjí z levé cívky na pravou.
 */
public class CassetteView extends View {
    private static final long FRAME_MS = 33;
    /** Jedna otáčka cívky za 2,4 s. */
    private static final float DEG_PER_MS = 360f / 2400f;
    private static final float[][] SCREWS = {{4, 4}, {96, 4}, {4, 59}, {96, 59}};
    private static final float[] HEAD_HOLES = {33, 44, 56, 67};
    private LinearGradient body;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint artistPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private CharSequence title = "", artist = "";
    private float progress, angle;
    private boolean playing;
    private long lastFrame;

    public CassetteView(Context context, AttributeSet attrs) {
        super(context, attrs);
        Typeface hand = Typeface.create("casual", Typeface.BOLD);
        titlePaint.setTypeface(hand);
        titlePaint.setColor(0xFF23245E);
        artistPaint.setTypeface(Typeface.create("casual", Typeface.NORMAL));
        artistPaint.setColor(0xFF4A4B80);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        body = new LinearGradient(0, 0, 0, h, 0xFF3A3A42, 0xFF1C1C21, Shader.TileMode.CLAMP);
    }

    public void setSong(CharSequence title, CharSequence artist) {
        this.title = title != null ? title : "";
        this.artist = artist != null ? artist : "";
        invalidate();
    }

    public void setProgress(float p) {
        p = Math.max(0f, Math.min(1f, p));
        if (Math.abs(p - progress) > 0.001f) {
            progress = p;
            invalidate();
        }
    }

    public void setPlaying(boolean playing) {
        if (this.playing != playing) {
            this.playing = playing;
            lastFrame = 0;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (playing && lastFrame != 0) angle = (angle + (now - lastFrame) * DEG_PER_MS) % 360f;
        lastFrame = playing ? now : 0;

        float w = getWidth(), h = getHeight();
        float u = h / 63f;   // kazeta má 100 × 63 mm, kreslí se v „milimetrech“
        float bodyW = 100f * u, left = (w - bodyW) / 2f;

        // Tělo z tmavého plastu s jemným odleskem nahoře.
        r.set(left, 0, left + bodyW, h);
        paint.setShader(body);
        canvas.drawRoundRect(r, 4 * u, 4 * u, paint);
        paint.setShader(null);

        // Šroubky v rozích.
        paint.setColor(0xFF5E5E68);
        for (float[] s : SCREWS) {
            canvas.drawCircle(left + s[0] * u, s[1] * u, 1.6f * u, paint);
        }

        // Štítek: krémový papír s barevnými pruhy, nahoře skladba „psaná rukou“.
        r.set(left + 7 * u, 5 * u, left + 93 * u, 42 * u);
        paint.setColor(0xFFF3E9CF);
        canvas.drawRoundRect(r, 2 * u, 2 * u, paint);
        paint.setColor(0xFFF08A2C);
        canvas.drawRect(left + 7 * u, 37 * u, left + 93 * u, 39 * u, paint);
        paint.setColor(0xFFD8432C);
        canvas.drawRect(left + 7 * u, 39.4f * u, left + 93 * u, 41.4f * u, paint);

        titlePaint.setTextSize(6.6f * u);
        artistPaint.setTextSize(4.6f * u);
        float textW = 78 * u;
        CharSequence t = TextUtils.ellipsize(title, titlePaint, textW, TextUtils.TruncateAt.END);
        CharSequence a = TextUtils.ellipsize(artist, artistPaint, textW, TextUtils.TruncateAt.END);
        canvas.drawText(t, 0, t.length(), left + 11 * u, 11.8f * u, titlePaint);
        canvas.drawText(a, 0, a.length(), left + 11 * u, 17 * u, artistPaint);

        // Okénko: navinutý pásek se podle průběhu skladby přesouvá z levé cívky na pravou.
        r.set(left + 25 * u, 19 * u, left + 75 * u, 35.5f * u);
        paint.setColor(0xFF15151A);
        canvas.drawRoundRect(r, 3 * u, 3 * u, paint);
        float cy = 27.25f * u, lx = left + 37 * u, rx = left + 63 * u;
        float rMin = 4f * u, rMax = 9f * u;
        canvas.save();
        canvas.clipRect(r);
        paint.setColor(0xFF4B3022);
        canvas.drawCircle(lx, cy, rMin + (rMax - rMin) * (1f - progress), paint);
        canvas.drawCircle(rx, cy, rMin + (rMax - rMin) * progress, paint);
        canvas.restore();
        drawHub(canvas, lx, cy, 3.3f * u, angle);
        drawHub(canvas, rx, cy, 3.3f * u, angle);

        // Spodní lichoběžník s otvory pro hlavu magnetofonu.
        path.reset();
        path.moveTo(left + 20 * u, h);
        path.lineTo(left + 25 * u, 50 * u);
        path.lineTo(left + 75 * u, 50 * u);
        path.lineTo(left + 80 * u, h);
        path.close();
        paint.setColor(0xFF2C2C33);
        canvas.drawPath(path, paint);
        paint.setColor(0xFF0E0E12);
        for (float x : HEAD_HOLES) {
            canvas.drawCircle(left + x * u, 56.5f * u, 1.7f * u, paint);
        }

        if (playing) postInvalidateDelayed(FRAME_MS);
    }

    /** Bílý náboj cívky se šesti zuby; otáčí se při přehrávání. */
    private void drawHub(Canvas c, float x, float y, float radius, float deg) {
        paint.setColor(0xFFE8E8EC);
        c.drawCircle(x, y, radius, paint);
        paint.setColor(0xFF15151A);
        c.drawCircle(x, y, radius * 0.55f, paint);
        paint.setColor(0xFFE8E8EC);
        c.save();
        c.rotate(deg, x, y);
        for (int i = 0; i < 6; i++) {
            c.drawRect(x - radius * 0.12f, y - radius * 0.55f, x + radius * 0.12f, y - radius * 0.3f, paint);
            c.rotate(60f, x, y);
        }
        c.restore();
    }
}
