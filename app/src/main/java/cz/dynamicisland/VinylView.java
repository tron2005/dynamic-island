package cz.dynamicisland;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Skin Vinylová deska: gramofon. Deska s drážkami se při hraní otáčí, obal alba je štítek uprostřed,
 * odlesk zůstává na místě jako na skutečné desce a přenoska se podle průběhu skladby posouvá ke středu.
 */
public class VinylView extends View {
    private static final long FRAME_MS = 33;
    /** 33⅓ otáčky za minutu by byly moc rychlé na oko; jedna otáčka za 3,6 s. */
    private static final float DEG_PER_MS = 360f / 3600f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private Bitmap art;
    private int accent = 0xFFB98CFF;
    private float progress, angle, armLift = 1f;
    private boolean playing;
    private long lastFrame;

    public VinylView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float cx = Math.min(w, h) / 2f, cy = h / 2f;
        sheen.setShader(new SweepGradient(cx, cy,
                new int[]{0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0.05f, 0.12f, 0.2f, 0.55f, 0.62f, 0.7f, 1f}));
    }

    public void setArt(Bitmap art, int accent) {
        this.art = art;
        this.accent = accent;
        labelPaint.setShader(art != null ? new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) : null);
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
        long dt = lastFrame == 0 ? 0 : now - lastFrame;
        if (playing) angle = (angle + dt * DEG_PER_MS) % 360f;
        // Přenoska při pauze plynule odjede z desky, při hraní se vrátí.
        float liftTarget = playing ? 0f : 1f;
        armLift += (liftTarget - armLift) * Math.min(1f, dt / 180f);
        boolean animating = playing || Math.abs(liftTarget - armLift) > 0.01f;
        lastFrame = animating ? now : 0;

        float size = Math.min(getWidth(), getHeight());
        float R = size / 2f * 0.94f, cx = size / 2f, cy = getHeight() / 2f;

        // Deska a drážky.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0C0C0E);
        canvas.drawCircle(cx, cy, R, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, R * 0.012f));
        for (int i = 0; i < 9; i++) {
            float gr = R * (0.46f + i * 0.058f);
            paint.setColor(i % 2 == 0 ? 0xFF1E1E22 : 0xFF16161A);
            canvas.drawCircle(cx, cy, gr, paint);
        }
        paint.setStyle(Paint.Style.FILL);

        // Štítek = obal alba (otáčí se s deskou).
        float labelR = R * 0.38f;
        canvas.save();
        canvas.rotate(angle, cx, cy);
        if (art != null) {
            float scale = labelR * 2f / Math.min(art.getWidth(), art.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(cx - art.getWidth() * scale / 2f, cy - art.getHeight() * scale / 2f);
            labelPaint.getShader().setLocalMatrix(matrix);
            canvas.drawCircle(cx, cy, labelR, labelPaint);
        } else {
            paint.setColor(accent);
            canvas.drawCircle(cx, cy, labelR, paint);
            paint.setColor(0x55FFFFFF);
            canvas.drawRect(cx - labelR * 0.6f, cy - labelR * 0.08f, cx + labelR * 0.6f, cy + labelR * 0.08f, paint);
        }
        canvas.restore();
        paint.setColor(0xFFD0D3D8);
        canvas.drawCircle(cx, cy, R * 0.035f, paint);

        // Odlesk světla – stojí na místě, deska se pod ním točí.
        canvas.drawCircle(cx, cy, R, sheen);

        drawArm(canvas, cx, cy, R);
        if (animating) postInvalidateDelayed(FRAME_MS);
    }

    /** Přenoska: čep vpravo nahoře, hrot jede po desce od okraje ke štítku podle průběhu skladby. */
    private void drawArm(Canvas c, float cx, float cy, float R) {
        float px = cx + R * 0.92f, py = cy - R * 0.86f;
        float len = R * 1.2f;
        // Úhel ramene: na začátku skladby hrot u okraje, na konci u štítku; zvednutá jede mimo desku.
        float start = 93f, end = 113f, rest = 84f;
        float play = start + (end - start) * progress;
        float a = (float) Math.toRadians(play + (rest - play) * armLift);
        float hx = px + (float) Math.cos(a) * len, hy = py + (float) Math.sin(a) * len;

        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0x66000000);
        paint.setStrokeWidth(R * 0.07f);
        c.drawLine(px + R * 0.03f, py + R * 0.04f, hx + R * 0.03f, hy + R * 0.04f, paint);   // stín
        paint.setColor(0xFFC4C8CE);
        paint.setStrokeWidth(R * 0.05f);
        c.drawLine(px, py, hx, hy, paint);
        paint.setStyle(Paint.Style.FILL);
        // Hlavička s hrotem a čep.
        c.save();
        c.rotate((float) Math.toDegrees(a), hx, hy);
        paint.setColor(0xFF8E939A);
        c.drawRect(hx - R * 0.02f, hy - R * 0.07f, hx + R * 0.13f, hy + R * 0.07f, paint);
        c.restore();
        paint.setColor(0xFF6B7078);
        c.drawCircle(px, py, R * 0.11f, paint);
        paint.setColor(0xFFC4C8CE);
        c.drawCircle(px, py, R * 0.055f, paint);
    }
}
