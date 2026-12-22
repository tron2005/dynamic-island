package cz.dynamicisland;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Surface;

/**
 * Přesná poloha průstřelu přední kamery, jak ji hlásí systém.
 * Pixel 11 Pro má kruhový průstřel uprostřed nahoře – Android zná jeho přesný tvar
 * (getCutoutPath), takže se ostrůvek usadí soustředně kolem něj, i při změně rozlišení displeje.
 */
final class Cutout {
    float cx, cy, radius;
    int screenW, screenH;
    boolean portrait;
    String source;
    /** Surová data ze systému – jen pro údaje o telefonu (doladění přednastavení pro modely). */
    RectF rawPath;
    Rect rawRect;
    int safeTop, statusBar;

    /** Kratší strana displeje v pixelech – podle ní se kalibrace přepočítá po změně rozlišení. */
    int shortSide() {
        return Math.min(screenW, screenH);
    }

    @SuppressWarnings("deprecation")
    static Cutout detect(Context ctx) {
        Display d = ctx.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Cutout c = new Cutout();
        Point size = new Point();
        d.getRealSize(size);
        c.screenW = size.x;
        c.screenH = size.y;
        c.portrait = d.getRotation() == Surface.ROTATION_0;

        RectF b = null;
        DisplayCutout dc = d.getCutout();
        c.statusBar = statusBarHeight(ctx.getResources());
        if (dc != null) {
            c.safeTop = dc.getSafeInsetTop();
            Rect top = dc.getBoundingRectTop();
            if (!top.isEmpty()) c.rawRect = top;
            Path path = dc.getCutoutPath();
            if (path != null) {
                RectF pb = new RectF();
                path.computeBounds(pb, true);
                if (!pb.isEmpty()) c.rawPath = pb;
                if (!pb.isEmpty() && pb.top < size.y / 4f && pb.width() < size.x * 0.5f) {
                    b = pb;
                    c.source = ctx.getString(R.string.cut_src_path);
                }
            }
            if (b == null) {
                Rect r = dc.getBoundingRectTop();
                if (!r.isEmpty()) {
                    b = new RectF(r);
                    c.source = ctx.getString(R.string.cut_src_rect);
                }
            }
        }

        float density = ctx.getResources().getDisplayMetrics().density;
        if (b != null) {
            float w = b.width(), h = b.height();
            c.radius = Math.min(w, h) / 2f;
            c.cx = b.centerX();
            // Obdélníková aproximace sahá od horního okraje – kamera je ve spodní části.
            c.cy = h > w * 1.25f ? b.bottom - w / 2f : b.centerY();
            float shift = c.portrait ? Device.cameraShiftY(c.radius) : 0f;
            if (shift != 0f) {
                c.cy += shift;
                c.source += ctx.getString(R.string.cut_src_fix);
            }
        } else {
            int sb = statusBarHeight(ctx.getResources());
            c.cx = size.x / 2f;
            c.cy = sb > 0 ? sb / 2f : 14 * density;
            c.radius = 9 * density;
            c.source = ctx.getString(R.string.cut_src_guess);
        }
        return c;
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    private static int statusBarHeight(Resources res) {
        int id = res.getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? res.getDimensionPixelSize(id) : 0;
    }

    String key() {
        return cx + "," + cy + "," + radius + "," + screenW + "x" + screenH + "," + portrait;
    }
}
