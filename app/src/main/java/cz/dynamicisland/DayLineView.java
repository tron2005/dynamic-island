package cz.dynamicisland;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.Calendar;

/**
 * Osa dne: čára od „teď“ (bílý puntík vlevo) dál a na ní puntíky. Událost je puntík protažený podle toho, jak
 * dlouho trvá, budík je kroužek. Pod čárou hodiny, místo půlnoci název dalšího dne. Při otevření puntíky
 * naskáčou jeden po druhém zleva.
 */
public class DayLineView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Vyřízne z čáry mezeru kolem puntíku, ať prosvítá pozadí ostrůvku v jakékoli barvě. */
    private final Paint gap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private DayInfo info;
    private float shown = 1f;
    private ValueAnimator anim;

    public DayLineView(Context context, AttributeSet attrs) {
        super(context, attrs);
        d = getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * d);
        text.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
        text.setTypeface(Typeface.create("google-sans-text", Typeface.NORMAL));
        text.setFontFeatureSettings("tnum");
        gap.setBlendMode(android.graphics.BlendMode.CLEAR);
    }

    void bind(DayInfo info) {
        this.info = info;
        invalidate();
    }

    /** Puntíky naskáčou zleva doprava. */
    void play() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setStartDelay(140);
        anim.setDuration(650);
        anim.setInterpolator(new DecelerateInterpolator(1.4f));
        anim.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        shown = 0f;
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        shown = 1f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (info == null) return;
        float pad = 7 * d, left = pad, right = getWidth() - pad, y = 11 * d;
        float perHour = (right - left) / info.spanHours;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (rtl) c.scale(-1, 1, getWidth() / 2f, 0);

        int layer = c.saveLayer(0, 0, getWidth(), getHeight(), null);
        line.setStrokeWidth(3 * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(0x33FFFFFF);
        c.drawLine(left, y, right, y, line);

        drawHours(c, left, right, y, perHour, rtl);

        // Od nejvzdálenějších, ať při překryvu zůstane nahoře to, co přijde dřív.
        for (int k = info.items.size() - 1; k >= 0; k--) {
            DayInfo.Item i = info.items.get(k);
            float x = left + Math.max(0, i.begin - info.now) / 3600_000f * perHour;
            if (x > right) continue;
            // Puntík naskočí, když k němu „dojde“ vlna zleva, a trochu přestřelí.
            float t = Math.max(0f, Math.min(1f, (shown * 1.35f - (x - left) / (right - left)) / 0.35f));
            float s = t <= 0 ? 0 : t >= 1 ? 1 : (float) (1 + 0.35 * Math.sin(t * Math.PI)) * Math.min(1f, t * 1.6f);
            if (s <= 0) continue;
            float half = 5.5f * d * s;
            if (i.alarm) {
                c.drawCircle(x, y, half + 2 * d, gap);
                ring.setColor(i.color);
                c.drawCircle(x, y, Math.max(0.5f, half - ring.getStrokeWidth() / 2f), ring);
                continue;
            }
            float end = Math.min(right + 5.5f * d, left + (i.end - info.now) / 3600_000f * perHour);
            float stretch = Math.max(0f, end - x - half) * t;
            r.set(x - half, y - half, x + half + stretch, y + half);
            r.inset(-2 * d, -2 * d);
            c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, gap);
            r.inset(2 * d, 2 * d);
            dot.setColor(i.color);
            c.drawRoundRect(r, half, half, dot);
        }

        // Teď: bílý puntík s jemným prstencem.
        dot.setColor(0x40FFFFFF);
        c.drawCircle(left, y, 7 * d, dot);
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(left, y, 4 * d, dot);
        c.restoreToCount(layer);
    }

    private void drawHours(Canvas c, float left, float right, float y, float perHour, boolean rtl) {
        int step = info.spanHours <= 6 ? 1 : info.spanHours <= 12 ? 2 : info.spanHours <= 18 ? 3 : 4;
        boolean h24 = DateFormat.is24HourFormat(getContext());
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(info.now);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        float baseline = y + 24 * d;
        for (int k = 0; k <= info.spanHours; k++) {
            cal.add(Calendar.HOUR_OF_DAY, 1);
            int hour = cal.get(Calendar.HOUR_OF_DAY);
            boolean midnight = hour == 0;
            if (hour % step != 0) continue;
            float x = left + (cal.getTimeInMillis() - info.now) / 3600_000f * perHour;
            if (x > right) break;
            line.setColor(midnight ? 0x99FFFFFF : 0x40FFFFFF);
            line.setStrokeWidth(1.5f * d);
            c.drawLine(x, y + 7 * d, x, y + 10 * d, line);
            String label = midnight ? DateFormat.format("EEE", cal).toString()
                    : DateFormat.format(h24 ? "H" : "ha", cal).toString();
            float w = text.measureText(label);
            float tx = Math.min(x - w / 2f, getWidth() - w);
            if (tx < 0) continue;
            text.setColor(midnight ? 0xE6FFFFFF : 0x80FFFFFF);
            if (rtl) {
                c.save();
                c.scale(-1, 1, tx + w / 2f, 0);
                c.drawText(label, tx, baseline, text);
                c.restore();
            } else {
                c.drawText(label, tx, baseline, text);
            }
        }
    }
}
