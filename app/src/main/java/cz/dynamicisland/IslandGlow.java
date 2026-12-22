package cz.dynamicisland;

import android.animation.ValueAnimator;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Random;

/**
 * Animovaný lem kolem ostrůvku. Kreslí se po okraji pilulky (uvnitř tvaru, ten obsah ořezává),
 * takže sleduje i ostrůvek, který se zrovna rozbaluje.
 * <ul>
 *   <li>Thor – blesk udeří dole a dvě jiskřivé větve obkreslí ostrůvek, pak okraj dozní.</li>
 *   <li>Neon – celý okraj pulzuje růžovou neonovou září.</li>
 *   <li>Duha – barvy duhy oběhnou ostrůvek dokola.</li>
 * </ul>
 */
final class IslandGlow {

    static final int OFF = 0, THOR = 1, NEON = 2, RAINBOW = 3, FIRE = 4, AURORA = 5;
    static final int COUNT = 6;

    private static final int[] AURORA_COLORS = {
            0xFF00E5A0, 0xFF00B8D4, 0xFF7C4DFF, 0xFF00C853, 0xFF18FFFF, 0xFF00E5A0};

    /** Vlastní barvy lemu (Thor, Neon, Oheň): červená, oranžová, žlutá, zelená, modrá, fialová, bílá. */
    static final int[] SWATCHES = {0xFF5252, 0xFF9100, 0xFFD740, 0x69F0AE, 0x40C4FF, 0xB388FF, 0xFFFFFF};
    /** Které styly jde přebarvit (Duha a Polární záře mají barvy dané). */
    static boolean tintable(int style) {
        return style == THOR || style == NEON || style == FIRE;
    }

    private static final int[] RAINBOW_COLORS = {
            0xFFFF5252, 0xFFFFB300, 0xFFFFEB3B, 0xFF69F0AE, 0xFF40C4FF, 0xFF7C4DFF, 0xFFFF4081, 0xFFFF5252};

    private final View host;
    private final float dp;
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final Path bolt = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final RectF r = new RectF();
    private final Matrix matrix = new Matrix();
    private final float[] pos = new float[2], tan = new float[2];
    private final Random random = new Random();
    private final Paint flame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private SweepGradient rainbow, aurora;
    private float auroraCx = Float.NaN, auroraCy = Float.NaN;
    private float rainbowCx = Float.NaN, rainbowCy = Float.NaN;

    private int style = OFF;
    private int tint = -1;          // vlastní barva lemu (RGB), -1 = barvy stylu
    private float t = -1f;          // 0..1 během animace, jinak záporné
    private ValueAnimator anim;

    IslandGlow(View host, float density) {
        this.host = host;
        this.dp = density;
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeJoin(Paint.Join.ROUND);
        glow.setMaskFilter(new BlurMaskFilter(5 * dp, BlurMaskFilter.Blur.NORMAL));
        core.setStyle(Paint.Style.STROKE);
        core.setStrokeCap(Paint.Cap.ROUND);
        core.setStrokeJoin(Paint.Join.ROUND);
        dot.setMaskFilter(new BlurMaskFilter(3 * dp, BlurMaskFilter.Blur.NORMAL));
        flame.setStyle(Paint.Style.STROKE);
        flame.setStrokeCap(Paint.Cap.ROUND);
        flame.setMaskFilter(new BlurMaskFilter(2 * dp, BlurMaskFilter.Blur.NORMAL));
    }

    static long duration(int style) {
        switch (style) {
            case THOR:
                return 1400;
            case NEON:
                return 1700;
            case RAINBOW:
                return 1900;
            case FIRE:
                return 1900;
            case AURORA:
                return 2600;
            default:
                return 0;
        }
    }

    void play(int style) {
        if (style <= OFF || style >= COUNT) return;
        if (anim != null) anim.cancel();
        this.style = style;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(duration(style));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            t = (float) x.getAnimatedValue();
            host.invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                t = -1f;
                host.invalidate();
            }
        });
        anim = a;
        a.start();
    }

    /** @param rgb barva bez průhlednosti, nebo -1 pro původní barvy stylu */
    void setTint(int rgb) {
        tint = rgb;
    }

    /** Záře: vlastní barva, nebo původní barva stylu. */
    private int main(int def) {
        return tint < 0 ? def : tint;
    }

    /** Jádro a jiskry: vlastní barva zesvětlená do bílé, nebo původní. */
    private int light(int def, float white) {
        if (tint < 0) return def;
        int r = (tint >> 16) & 0xFF, g = (tint >> 8) & 0xFF, b = tint & 0xFF;
        r += Math.round((255 - r) * white);
        g += Math.round((255 - g) * white);
        b += Math.round((255 - b) * white);
        return (r << 16) | (g << 8) | b;
    }

    void cancel() {
        if (anim != null) anim.cancel();
        t = -1f;
    }

    boolean running() {
        return t >= 0f;
    }

    /** Volá IslandView po nakreslení obsahu; {@code pill} je aktuální tvar ostrůvku. */
    void draw(Canvas c, RectF pill, float radius) {
        if (t < 0f || pill.width() < 4 * dp) return;
        float inset = 1.5f * dp;
        r.set(pill);
        r.inset(inset, inset);
        float rad = Math.max(0f, Math.min(radius - inset, Math.min(r.width(), r.height()) / 2f));
        buildOutline(r, rad);
        switch (style) {
            case THOR:
                drawThor(c);
                break;
            case NEON:
                drawNeon(c);
                break;
            case RAINBOW:
                drawRainbow(c, pill);
                break;
            case FIRE:
                drawFire(c);
                break;
            case AURORA:
                drawAurora(c, pill);
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ Oheň

    /** Plápolající okraj: oranžová záře, žluté jádro a krátké plamínky vyšlehující ven. */
    private void drawFire(Canvas c) {
        float env = envelope(t, 0.1f, 0.3f);
        float flick = 0.7f + 0.3f * (float) (Math.sin(t * 83) * Math.sin(t * 31 + 1.3));
        glow.setShader(null);
        glow.setStrokeWidth(9 * dp);
        glow.setColor(main(0xFF4A12) | (Math.round(255 * env * flick) << 24));
        core.setShader(null);
        core.setStrokeWidth(2.2f * dp);
        core.setColor(light(0xFFD54F, 0.35f) | (Math.round(255 * env) << 24));
        c.drawPath(outline, glow);
        c.drawPath(outline, core);
        measure.setPath(outline, false);
        float len = measure.getLength();
        if (len <= 0) return;
        int n = 30;
        flame.setStrokeWidth(2.6f * dp);
        for (int i = 0; i < n; i++) {
            float d = ((i + 0.5f) / n + t * 0.12f) % 1f * len;
            if (!measure.getPosTan(d, pos, tan)) continue;
            float noise = 0.5f + 0.5f * (float) Math.sin(i * 12.9898 + t * 46 + (i % 3) * 2.1);
            float h = (2f + 6f * noise) * dp * env;
            float nx = -tan[1], ny = tan[0];          // kolmo ven z obrysu
            int col = noise > 0.6f ? light(0xFFE082, 0.3f) : main(0xFF7043);
            flame.setColor(col | (Math.round(220 * env * (0.4f + 0.6f * noise)) << 24));
            c.drawLine(pos[0], pos[1], pos[0] + nx * h, pos[1] + ny * h, flame);
        }
        host.postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------------ Polární záře

    /** Jemné vlnění zelené, tyrkysové a fialové, které pomalu obtéká ostrůvek. */
    private void drawAurora(Canvas c, RectF pill) {
        float cx = pill.centerX(), cy = pill.centerY();
        if (aurora == null || cx != auroraCx || cy != auroraCy) {
            aurora = new SweepGradient(cx, cy, AURORA_COLORS, null);
            auroraCx = cx;
            auroraCy = cy;
        }
        matrix.setRotate(t * 200f, cx, cy);
        aurora.setLocalMatrix(matrix);
        float env = envelope(t, 0.25f, 0.35f);
        float wave = 0.7f + 0.3f * (float) Math.sin(t * Math.PI * 2 * 2);
        int a = Math.round(255 * env);
        glow.setShader(aurora);
        glow.setStrokeWidth(11 * dp * wave);
        glow.setAlpha(Math.round(a * 0.85f));
        core.setShader(aurora);
        core.setStrokeWidth(1.8f * dp);
        core.setAlpha(a);
        c.drawPath(outline, glow);
        c.drawPath(outline, core);
    }

    /** Obrys začíná dole uprostřed a jde doprava, nahoru, doleva a zpátky dolů. */
    private void buildOutline(RectF b, float rad) {
        outline.rewind();
        float cx = b.centerX();
        outline.moveTo(cx, b.bottom);
        outline.lineTo(b.right - rad, b.bottom);
        outline.arcTo(b.right - 2 * rad, b.bottom - 2 * rad, b.right, b.bottom, 90, -90, false);
        outline.lineTo(b.right, b.top + rad);
        outline.arcTo(b.right - 2 * rad, b.top, b.right, b.top + 2 * rad, 0, -90, false);
        outline.lineTo(b.left + rad, b.top);
        outline.arcTo(b.left, b.top, b.left + 2 * rad, b.top + 2 * rad, 270, -90, false);
        outline.lineTo(b.left, b.bottom - rad);
        outline.arcTo(b.left, b.bottom - 2 * rad, b.left + 2 * rad, b.bottom, 180, -90, false);
        outline.close();
        measure.setPath(outline, false);
    }

    private static float envelope(float t, float in, float out) {
        if (t < in) return t / in;
        if (t > 1f - out) return Math.max(0f, (1f - t) / out);
        return 1f;
    }

    // ------------------------------------------------------------------ Thor

    private void drawThor(Canvas c) {
        float len = measure.getLength();
        float half = len / 2f;
        final float travel = 0.62f;   // část animace, kdy větve běží; zbytek je dozvuk
        if (t < travel) {
            float u = t / travel;
            float head = half * (1f - (1f - u) * (1f - u) * (1f - u));   // rychlý start, zpomalení nahoře
            float trail = Math.min(head, len * 0.22f);
            // Úder: krátký záblesk v místě, kde blesk „dopadl“.
            if (u < 0.18f) flash(c, 0f, 1f - u / 0.18f);
            drawBolt(c, head - trail, head, 1f);
            drawBolt(c, len - head, len - head + trail, 1f);
            sparkAt(c, head);
            sparkAt(c, len - head);
        } else {
            // Dozvuk: celý okraj ještě chvíli jiskří a pohasíná.
            float u = (t - travel) / (1f - travel);
            float a = (1f - u) * (random.nextFloat() < 0.2f ? 0.35f : 1f);
            if (u < 0.12f) flash(c, half, 1f - u / 0.12f);
            setThorPaints(a);
            c.drawPath(outline, glow);
            core.setStrokeWidth(1.2f * dp);
            c.drawPath(outline, core);
        }
    }

    private void setThorPaints(float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        glow.setShader(null);
        glow.setStrokeWidth(6 * dp);
        glow.setColor(main(0x4DA3FF) | (Math.round(a * 0.85f) << 24));
        core.setShader(null);
        core.setStrokeWidth(1.6f * dp);
        core.setColor(light(0xE6F4FF, 0.55f) | (a << 24));
    }

    /** Klikatá jiskřivá čára po obrysu mezi vzdálenostmi {@code from} a {@code to}. */
    private void drawBolt(Canvas c, float from, float to, float alpha) {
        if (to - from < 1f) return;
        bolt.rewind();
        float step = 5 * dp, jitter = 2.2f * dp;
        boolean first = true;
        for (float d = from; d <= to; d += step) {
            measure.getPosTan(d, pos, tan);
            // Hlava blesku je ostrá, ocas se rozpadá – větší výkyvy dál od hlavy.
            float k = 0.4f + 0.6f * (to - d) / (to - from);
            float off = (random.nextFloat() * 2f - 1f) * jitter * k;
            float x = pos[0] - tan[1] * off, y = pos[1] + tan[0] * off;
            if (first) bolt.moveTo(x, y);
            else bolt.lineTo(x, y);
            first = false;
        }
        measure.getPosTan(to, pos, tan);
        bolt.lineTo(pos[0], pos[1]);
        setThorPaints(alpha);
        c.drawPath(bolt, glow);
        c.drawPath(bolt, core);
    }

    private void sparkAt(Canvas c, float d) {
        measure.getPosTan(d, pos, tan);
        dot.setShader(null);
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(pos[0], pos[1], 3.2f * dp, dot);
    }

    private void flash(Canvas c, float d, float strength) {
        measure.getPosTan(d, pos, tan);
        dot.setShader(null);
        dot.setColor(light(0xBFE6FF, 0.4f) | (Math.round(200 * strength) << 24));
        c.drawCircle(pos[0], pos[1], (6 + 10 * strength) * dp, dot);
    }

    // ------------------------------------------------------------------ Neon

    private void drawNeon(Canvas c) {
        float env = envelope(t, 0.12f, 0.3f);
        float pulse = 0.6f + 0.4f * (float) Math.sin(t * Math.PI * 2 * 3);   // tři vlny
        float a = env * pulse;
        glow.setShader(null);
        glow.setStrokeWidth(8 * dp);
        glow.setColor(main(0xFF2BD6) | (Math.round(255 * a) << 24));
        core.setShader(null);
        core.setStrokeWidth(2 * dp);
        core.setColor(light(0xFFD1F5, 0.4f) | (Math.round(255 * env) << 24));
        c.drawPath(outline, glow);
        c.drawPath(outline, core);
    }

    // ------------------------------------------------------------------ Duha

    private void drawRainbow(Canvas c, RectF pill) {
        float cx = pill.centerX(), cy = pill.centerY();
        if (rainbow == null || cx != rainbowCx || cy != rainbowCy) {
            rainbow = new SweepGradient(cx, cy, RAINBOW_COLORS, null);
            rainbowCx = cx;
            rainbowCy = cy;
        }
        matrix.setRotate(t * 720f, cx, cy);   // dvě otáčky
        rainbow.setLocalMatrix(matrix);
        int a = Math.round(255 * envelope(t, 0.12f, 0.25f));
        glow.setShader(rainbow);
        glow.setStrokeWidth(7 * dp);
        glow.setColor(0xFFFFFF | (a << 24));
        glow.setAlpha(a);
        core.setShader(rainbow);
        core.setStrokeWidth(2.4f * dp);
        core.setAlpha(a);
        c.drawPath(outline, glow);
        c.drawPath(outline, core);
    }
}
