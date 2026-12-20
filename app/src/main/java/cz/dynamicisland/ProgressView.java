package cz.dynamicisland;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/** Tenký ukazatel průběhu skladby, posunem prstu se přetáčí. */
public class ProgressView extends View {

    public interface OnSeekListener {
        void onSeek(float fraction);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float progress, dragValue;
    private boolean dragging, seekEnabled = true;
    private OnSeekListener listener;

    public ProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        track.setColor(0x40FFFFFF);
        fill.setColor(Color.WHITE);
    }

    public void setOnSeekListener(OnSeekListener l) {
        listener = l;
    }

    public void setSeekEnabled(boolean enabled) {
        seekEnabled = enabled;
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
        float d = getResources().getDisplayMetrics().density;
        float th = (dragging ? 8f : 5f) * d;
        float cy = getHeight() / 2f;
        r.set(0, cy - th / 2f, getWidth(), cy + th / 2f);
        c.drawRoundRect(r, th / 2f, th / 2f, track);
        float v = dragging ? dragValue : progress;
        if (v > 0f) {
            r.right = Math.max(th, getWidth() * v);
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
