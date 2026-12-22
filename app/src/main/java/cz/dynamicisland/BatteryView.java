package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Ikona baterie s výplní podle stavu nabití. */
public class BatteryView extends View {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int level = 50;

    public BatteryView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.2f * d);
        stroke.setColor(0x8CFFFFFF);
        cap.setColor(0x8CFFFFFF);
        fill.setColor(context.getColor(R.color.island_green));
    }

    public void setFillColor(int color) {
        fill.setColor(color);
        invalidate();
    }

    public void setLevel(int level) {
        this.level = Math.max(0, Math.min(100, level));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth(), h = getHeight();
        float capW = 2f * d;
        float sw = stroke.getStrokeWidth();
        r.set(sw / 2f, sw / 2f, w - capW - d * 0.6f, h - sw / 2f);
        float rr = h * 0.3f;
        c.drawRoundRect(r, rr, rr, stroke);

        float inset = sw + 1.2f * d;
        float left = r.left + inset, right = r.right - inset;
        float fillRight = left + (right - left) * level / 100f;
        if (fillRight > left) {
            r.set(left, r.top + inset, fillRight, r.bottom - inset);
            c.drawRoundRect(r, rr * 0.5f, rr * 0.5f, fill);
        }
        r.set(w - capW, h * 0.32f, w, h * 0.68f);
        c.drawRoundRect(r, d, d, cap);
    }
}
