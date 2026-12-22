package cz.dynamicisland;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Paint;
import android.util.TypedValue;
import android.widget.Button;
import android.widget.TextView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import java.util.Locale;

final class Ui {
    private Ui() {}

    /**
     * Tlačítka, do kterých se nevejde jedno slovo (Samsung má širší písmo, větší písmo v nastavení):
     * radši trochu menší písmo než slovo rozdělené na dva řádky („Sloupc-e“).
     */
    static void fitWords(View v) {
        if (v.getVisibility() == View.GONE) return;
        if (v instanceof Button) {
            fitWord((TextView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fitWords(g.getChildAt(i));
        }
    }

    private static final Paint MEASURE = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static void fitWord(TextView t) {
        int avail = t.getWidth() - t.getTotalPaddingLeft() - t.getTotalPaddingRight();
        CharSequence text = t.getText();
        if (avail <= 0 || text == null || text.length() == 0) return;
        Object o = t.getTag(R.id.orig_text_size);
        float orig = o instanceof Float ? (Float) o : t.getTextSize();
        if (!(o instanceof Float)) t.setTag(R.id.orig_text_size, orig);
        MEASURE.set(t.getPaint());
        MEASURE.setTextSize(orig);
        float longest = 0f;
        for (String w : text.toString().split("\\s+")) longest = Math.max(longest, MEASURE.measureText(w));
        float min = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, t.getResources().getDisplayMetrics());
        float size = longest > avail ? Math.max(min, orig * avail / longest * 0.97f) : orig;
        if (Math.abs(size - t.getTextSize()) > 0.5f) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    /**
     * Vzhled nastavení: 0 podle telefonu, 1 vždy světlý, 2 vždy tmavý. Systém si volbu pamatuje
     * i po restartu a otevřené obrazovky sám překreslí. Ostrůvek je tmavý vždy.
     */
    static void applyTheme(Context c, int theme) {
        android.app.UiModeManager um = c.getSystemService(android.app.UiModeManager.class);
        if (um == null) return;
        um.setApplicationNightMode(theme == 1 ? android.app.UiModeManager.MODE_NIGHT_NO
                : theme == 2 ? android.app.UiModeManager.MODE_NIGHT_YES
                : android.app.UiModeManager.MODE_NIGHT_AUTO);
    }

    /** Jazyk aplikace: 0 podle telefonu, 1 čeština, 2 angličtina. Systém si ho pamatuje sám (Nastavení → Aplikace → Jazyk). */
    static void applyLanguage(Context c, int lang) {
        android.app.LocaleManager lm = c.getSystemService(android.app.LocaleManager.class);
        if (lm == null) return;
        lm.setApplicationLocales(lang == 1 ? android.os.LocaleList.forLanguageTags("cs")
                : lang == 2 ? android.os.LocaleList.forLanguageTags("en")
                : android.os.LocaleList.getEmptyLocaleList());
    }

    /** Co je teď nastavené u aplikace (mohl to změnit i systém v nastavení aplikace). */
    static int language(Context c) {
        android.app.LocaleManager lm = c.getSystemService(android.app.LocaleManager.class);
        android.os.LocaleList l = lm != null ? lm.getApplicationLocales() : android.os.LocaleList.getEmptyLocaleList();
        if (l.isEmpty()) return 0;
        return "cs".equals(l.get(0).getLanguage()) ? 1 : 2;
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static void round(View v, float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
    }

    static void circle(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        v.setClipToOutline(true);
    }

    static final int SHAPE_COOKIE = 0, SHAPE_FLOWER = 1;

    /**
     * Ořez do tvaru „sušenka“ (kruh s dvanácti mělkými vlnkami) nebo „květ“ (osm oblých lístků).
     * Ořez podle libovolné cesty umí Android od verze 13.
     */
    static void shape(View v, int kind) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setPath(shapePath(kind, view.getWidth(), view.getHeight()));
            }
        });
        v.setClipToOutline(true);
        v.invalidateOutline();
    }

    static android.graphics.Path shapePath(int kind, float w, float h) {
        android.graphics.Path p = new android.graphics.Path();
        float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f;
        int lobes = kind == SHAPE_COOKIE ? 12 : 8;
        double depth = kind == SHAPE_COOKIE ? 0.045 : 0.11;   // o kolik se okraj v prohlubni zanoří (× poloměr × 2)
        int steps = 240;
        for (int i = 0; i < steps; i++) {
            double t = 2 * Math.PI * i / steps;
            double k = 1 - depth * (1 - Math.cos(lobes * t));
            float x = (float) (cx + r * k * Math.cos(t)), y = (float) (cy + r * k * Math.sin(t));
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
        return p;
    }

    static void size(View v, int w, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.width == w && lp.height == h) return;
        lp.width = w;
        lp.height = h;
        v.setLayoutParams(lp);
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Barva na cestě z {@code a} do {@code b} (t od 0 do 1), bez průhlednosti. */
    static int blend(int a, int b, float t) {
        return 0xFF000000
                | Math.round(lerp((a >> 16) & 0xFF, (b >> 16) & 0xFF, t)) << 16
                | Math.round(lerp((a >> 8) & 0xFF, (b >> 8) & 0xFF, t)) << 8
                | Math.round(lerp(a & 0xFF, b & 0xFF, t));
    }
}
