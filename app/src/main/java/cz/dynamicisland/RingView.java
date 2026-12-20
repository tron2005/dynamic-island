package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Malý kruhový ukazatel průběhu do kompaktního ostrůvku (stahování, doručení…). */
public class RingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float progress;

    public RingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;
        for (Paint p : new Paint[]{track, arc}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        track.setColor(0x40FFFFFF);
        arc.setColor(context.getColor(R.color.island_blue));
    }

    public void setColor(int color) {
        arc.setColor(color);
        invalidate();
    }

    public void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float inset = arc.getStrokeWidth() / 2f;
        r.set(inset, inset, getWidth() - inset, getHeight() - inset);
        c.drawOval(r, track);
        if (progress > 0f) c.drawArc(r, -90f, 360f * progress, false, arc);
    }
}
