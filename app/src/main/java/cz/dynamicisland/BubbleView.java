package cz.dynamicisland;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Druhá aktivita: malá černá bublina vedle ostrůvku, když běží dvě věci naráz (třeba hudba a minutka).
 * Ukazuje obal alba, nebo ikonu aktivity s kroužkem průběhu. Klepnutí ji rozbalí, podržení otevře aplikaci.
 * Má vlastní malé okno, protože obsah ostrůvku se ořezává jeho tvarem.
 */
final class BubbleView extends View {

    interface Listener {
        void onBubbleTap();

        void onBubbleLongPress();
    }

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Matrix matrix = new Matrix();
    private final GestureDetector gestures;
    private final Listener listener;

    private Bitmap art;
    private BitmapShader artShader;
    private Drawable icon;
    private float progress = -1f;
    private boolean shown;
    private ValueAnimator anim;

    BubbleView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
        bg.setColor(Color.BLACK);
        float d = getResources().getDisplayMetrics().density;
        for (Paint p : new Paint[]{track, arc}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        track.setColor(0x40FFFFFF);
        setAlpha(0f);
        setScaleX(0.4f);
        setScaleY(0.4f);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                performClick();
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (shown) listener.onBubbleLongPress();
            }
        });
    }

    /** Hudba: obal alba, bez obalu ikona aplikace. */
    void bindMedia(MediaInfo mi) {
        setArt(mi.art);
        icon = mi.art == null ? mi.appIcon : null;
        progress = -1f;
        setContentDescription(getContext().getString(R.string.bubble_desc,
                mi.title != null ? mi.title : mi.appName));
        invalidate();
    }

    /**
     * Živá aktivita.
     * @param icon     už obarvená kopie ikony (bublina ji nesdílí s ostrůvkem)
     * @param progress 0–1 pro kroužek průběhu, záporné = bez kroužku
     */
    void bindLive(CharSequence label, Drawable icon, float progress, int progressColor) {
        setArt(null);
        this.icon = icon;
        this.progress = progress;
        arc.setColor(progressColor);
        setContentDescription(getContext().getString(R.string.bubble_desc, label));
        invalidate();
    }

    private void setArt(Bitmap b) {
        if (b == art) return;
        art = b;
        artShader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        artPaint.setShader(artShader);
    }

    boolean isUp() {
        return shown;
    }

    /** Vynoří se z ostrůvku (se zpožděním, ať ostrůvek nejdřív dorazí na místo), nebo zmizí. */
    void setShown(boolean show, long delay) {
        if (show == shown) return;
        shown = show;
        if (anim != null) anim.cancel();
        float from = getAlpha();
        float to = show ? 1f : 0f;
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setStartDelay(show ? delay : 0);
        a.setDuration(show ? 320 : 140);
        a.setInterpolator(new DecelerateInterpolator(show ? 2f : 1f));
        a.addUpdateListener(x -> {
            float v = (float) x.getAnimatedValue();
            setAlpha(v);
            float s = 0.4f + 0.6f * v;
            setScaleX(s);
            setScaleY(s);
        });
        anim = a;
        a.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h);
        float cx = w / 2f, cy = h / 2f;
        c.drawCircle(cx, cy, size / 2f, bg);
        float inset = Math.max(size * 0.15f, 3f);
        if (art != null) {
            float d = size - 2 * inset;
            float scale = d / Math.min(art.getWidth(), art.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(cx - art.getWidth() * scale / 2f, cy - art.getHeight() * scale / 2f);
            artShader.setLocalMatrix(matrix);
            c.drawCircle(cx, cy, d / 2f, artPaint);
        } else if (icon != null) {
            float d = size * (progress >= 0f ? 0.42f : 0.52f);
            icon.setBounds(Math.round(cx - d / 2f), Math.round(cy - d / 2f), Math.round(cx + d / 2f), Math.round(cy + d / 2f));
            icon.draw(c);
        }
        if (progress >= 0f) {
            float half = arc.getStrokeWidth() / 2f;
            float ri = size / 2f - inset + half;
            r.set(cx - ri, cy - ri, cx + ri, cy + ri);
            c.drawOval(r, track);
            if (progress > 0f) c.drawArc(r, -90f, 360f * progress, false, arc);
        }
    }

    @Override
    @android.annotation.SuppressLint("ClickableViewAccessibility")   // performClick volá rozpoznávání klepnutí
    public boolean onTouchEvent(MotionEvent event) {
        gestures.onTouchEvent(event);
        return true;
    }

    /** Klepnutí prstem i dvojité klepnutí ve čtečce obrazovky. */
    @Override
    public boolean performClick() {
        super.performClick();
        if (shown) listener.onBubbleTap();
        return true;
    }
}
