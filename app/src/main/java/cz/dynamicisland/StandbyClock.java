package cz.dynamicisland;

import android.content.Context;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;

import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * Hodiny spořiče v sedmi vzhledech, kreslené přímo (bez obrázků): jednoduché, digitální déšť, sci-fi panel,
 * digitálky (sedmisegmentovky), překlápěcí, ručičkové kulaté a obdélníkové (přes celý displej). Kromě času kreslí datum, baterii
 * a další budík. Náhled v nastavení ({@link #setPreview}) se nehýbe.
 */
public class StandbyClock extends View {
    static final int SIMPLE = 0, RAIN = 1, PANEL = 2, SEGMENT = 3, FLIP = 4, ROUND = 5, OVAL = 6, COUNT = 7;
    static final int[] NAMES = {R.string.clock_simple, R.string.clock_rain, R.string.clock_panel,
            R.string.clock_segment, R.string.clock_flip, R.string.clock_round, R.string.clock_oval};

    private static final Typeface LIGHT = Typeface.create(Typeface.create("google-sans", Typeface.NORMAL), 300, false);
    private static final Typeface MEDIUM = Typeface.create("google-sans-medium", Typeface.NORMAL);
    private static final Typeface TEXT = Typeface.create("google-sans-text", Typeface.NORMAL);
    private static final Typeface MONO = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
    private static final Typeface COND = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Typeface COND_REG = Typeface.create("sans-serif-condensed", Typeface.NORMAL);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final Calendar cal = Calendar.getInstance();
    private final Drawable bolt, batteryIcon, alarmIcon;
    private int style;
    private boolean preview, h24 = true;
    private int accent = 0xFFB0C6FF;
    private CharSequence weekday = "", dayMonth = "", date = "", alarm = "", chargeNote = "";
    private int level = -1;
    private boolean charging;
    private int hour, minute, second;

    public StandbyClock(Context c) {
        super(c);
        bolt = icon(c, R.drawable.ic_bolt);
        batteryIcon = icon(c, R.drawable.ic_battery_full);
        alarmIcon = icon(c, R.drawable.ic_alarm);
        h24 = android.text.format.DateFormat.is24HourFormat(c);
    }

    private static Drawable icon(Context c, int res) {
        Drawable d = c.getDrawable(res);
        return d != null ? d.mutate() : null;
    }

    void setStyle(int s) {
        s = Math.max(0, Math.min(COUNT - 1, s));
        if (s == style) return;
        style = s;
        flipH = flipM = null;
        invalidate();
    }

    int style() {
        return style;
    }

    /** Náhled v nastavení: jeden snímek s aktuálním časem, bez animací. */
    void setPreview(boolean on) {
        preview = on;
        invalidate();
    }

    void setAccent(int c) {
        accent = c;
        invalidate();
    }

    /**
     * @param weekday    „středa“
     * @param dayMonth   „23. prosince“
     * @param date       celé datum „středa 23. prosince“
     * @param level      baterie v procentech (−1 = neznámá)
     * @param chargeNote „Nabito v 20:15“ nebo prázdné
     * @param alarm      čas dalšího budíku do 24 hodin, nebo prázdné
     */
    void setInfo(CharSequence weekday, CharSequence dayMonth, CharSequence date, int level, boolean charging,
                 CharSequence chargeNote, CharSequence alarm) {
        this.weekday = weekday;
        this.dayMonth = dayMonth;
        this.date = date;
        this.level = level;
        this.charging = charging;
        this.chargeNote = chargeNote != null ? chargeNote : "";
        this.alarm = alarm != null ? alarm : "";
        h24 = android.text.format.DateFormat.is24HourFormat(getContext());
        invalidate();
    }

    /**
     * Kde smí být dole lišta s oznámeními a písničkou: vzdálenost spodku lišty od spodního okraje (px).
     * U obdélníkových ručiček nad šestkou, jinak kousek nad okrajem.
     */
    int barBottom() {
        float w = getWidth(), h = getHeight(), u = u();
        if (style == OVAL && w > 0) {
            float m = u * 0.03f;
            float hw = (w - 2 * m - cutout.left - cutout.right) / 2f, hh = (h - 2 * m - cutout.top - cutout.bottom) / 2f;
            float d = 2f * Math.min(hw, hh);
            return Math.round(m + cutout.bottom + d * (0.12f + 0.115f + 0.035f));
        }
        if (style == PANEL) return Math.round(u * 0.135f);   // nad spodním pruhem panelu
        return Math.round(u * 0.05f);
    }

    /** Vodorovný střed lišty: u kulatých ručiček na šířku pod baterií vpravo vedle ciferníku. */
    float barCenterX() {
        float w = getWidth(), h = getHeight();
        if (style == ROUND && land()) {
            float side = (w - 2 * h * 0.42f) / 2f;
            return w - side / 2f - u() * 0.02f;
        }
        if (style == OVAL) return (cutout.left + w - cutout.right) / 2f;
        if (style == PANEL) {   // uprostřed obsahu vpravo od levého sloupce, jako čas
            float u = u(), cx0 = u * 0.05f + u * (land() ? 0.2f : 0.17f) + u * 0.06f;
            return (cx0 + w - u * 0.05f) / 2f;
        }
        return w / 2f;
    }

    // ------------------------------------------------------------------ kreslení

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        rainCols = 0;
        bandShader = null;
    }

    @Override
    protected void onDraw(Canvas c) {
        cal.setTimeInMillis(System.currentTimeMillis());
        hour = cal.get(Calendar.HOUR_OF_DAY);
        minute = cal.get(Calendar.MINUTE);
        second = cal.get(Calendar.SECOND);
        int ms = cal.get(Calendar.MILLISECOND);
        long next;   // za kolik ms nakreslit znovu
        switch (style) {
            case RAIN:
                drawRain(c);
                next = 66;
                break;
            case PANEL:
                drawPanel(c);
                next = 1000 - ms;
                break;
            case SEGMENT:
                drawSegment(c, ms);
                next = 500 - ms % 500;
                break;
            case FLIP:
                next = drawFlip(c) ? 16 : untilMinute(ms);
                break;
            case ROUND:
                drawRound(c);
                next = 1000 - ms;
                break;
            case OVAL:
                drawOval(c);
                next = 1000 - ms;
                break;
            default:
                drawSimple(c);
                next = untilMinute(ms);
        }
        if (!preview) postInvalidateDelayed(Math.max(16, next + 5));
    }

    private long untilMinute(int ms) {
        return (60 - second) * 1000L - ms;
    }

    private float u() {
        return Math.min(getWidth(), getHeight());
    }

    private boolean land() {
        return getWidth() > getHeight() * 1.2f;
    }

    private String hm() {
        return hours() + ":" + two(minute);
    }

    private String hours() {
        if (h24) return String.valueOf(hour);
        int h = hour % 12;
        return String.valueOf(h == 0 ? 12 : h);
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private String ampm() {
        return h24 ? "" : hour < 12 ? "AM" : "PM";
    }

    private CharSequence battery() {
        if (level < 0) return "";
        String b = level + " %";
        return chargeNote.length() > 0 ? b + " · " + chargeNote : b;
    }

    private Paint text(Typeface tf, float size, int color, Paint.Align align) {
        t.setTypeface(tf);
        t.setTextSize(size);
        t.setColor(color);
        t.setTextAlign(align);
        t.setLetterSpacing(0f);
        t.setTextScaleX(1f);
        t.clearShadowLayer();
        return t;
    }

    private void drawText(Canvas c, CharSequence s, float x, float y) {
        if (s != null && s.length() > 0) c.drawText(s, 0, s.length(), x, y, t);
    }

    /** Text zkrácený na šířku (tři tečky). */
    /** Text do šířky maxW: nejdřív o trochu menší písmo (nejvýš o čtvrtinu), teprve pak zkrátit „…“. */
    private void drawText(Canvas c, CharSequence s, float x, float y, float maxW) {
        if (TextUtils.isEmpty(s)) return;
        float size = t.getTextSize(), tw = t.measureText(s, 0, s.length());
        if (tw > maxW) t.setTextSize(size * Math.max(0.75f, maxW / tw));
        CharSequence e = TextUtils.ellipsize(s, new android.text.TextPaint(t), maxW, TextUtils.TruncateAt.END);
        c.drawText(e, 0, e.length(), x, y, t);
        t.setTextSize(size);
    }

    /** Řádek „⚡ 65 % · Nabito v 20:15    ⏰ 6:30“ se středem v cx (písmo a barvu nastaví volající). */
    private void drawInfo(Canvas c, float cx, float baseline) {
        CharSequence b = battery();
        float size = t.getTextSize(), icon = size, gap = size * 0.3f, space = size * 1.3f;
        Paint.Align align = t.getTextAlign();
        t.setTextAlign(Paint.Align.LEFT);
        float bw = b.length() > 0 ? icon + gap + t.measureText(b, 0, b.length()) : 0;
        float aw = alarm.length() > 0 ? icon + gap + t.measureText(alarm, 0, alarm.length()) : 0;
        float x = cx - (bw + aw + (bw > 0 && aw > 0 ? space : 0)) / 2f;
        if (bw > 0) {
            drawIcon(c, charging ? bolt : batteryIcon, x, baseline, icon, t.getColor());
            drawText(c, b, x + icon + gap, baseline);
            x += bw + space;
        }
        if (aw > 0) {
            drawIcon(c, alarmIcon, x, baseline, icon, t.getColor());
            drawText(c, alarm, x + icon + gap, baseline);
        }
        t.setTextAlign(align);
    }

    private void drawIcon(Canvas c, Drawable d, float x, float baseline, float s, int color) {
        if (d == null) return;
        int top = Math.round(baseline - s * 0.86f);
        d.setBounds(Math.round(x), top, Math.round(x + s), Math.round(top + s));
        d.setTint(color);
        d.draw(c);
    }

    // ------------------------------------------------------------------ Jednoduché

    private void drawSimple(Canvas c) {
        float u = u(), cx = getWidth() / 2f;
        float timeSize = Math.min(u * (land() ? 0.40f : 0.30f), getWidth() * 0.30f);
        text(LIGHT, timeSize, 0xFFFFFFFF, Paint.Align.CENTER).setLetterSpacing(-0.02f);
        float cap = timeSize * 0.72f, dateSize = u * 0.062f, infoSize = u * 0.05f;
        float total = cap + u * 0.07f + dateSize + u * 0.05f + infoSize;
        float y = getHeight() / 2f - total / 2f + cap;
        drawText(c, hm(), cx, y);
        if (!h24) {
            text(MEDIUM, u * 0.05f, 0xB3FFFFFF, Paint.Align.LEFT);
            float w = textWidth(LIGHT, timeSize, hm());
            drawText(c, ampm(), cx + w / 2f + u * 0.02f, y);
        }
        y += u * 0.07f + dateSize * 0.8f;
        text(MEDIUM, dateSize, accent, Paint.Align.CENTER);
        drawText(c, date, cx, y);
        y += u * 0.05f + infoSize * 0.8f;
        text(TEXT, infoSize, 0xB3FFFFFF, Paint.Align.CENTER);
        drawInfo(c, cx, y);
    }

    private float textWidth(Typeface tf, float size, String s) {
        Paint m = new Paint(t);
        m.setTypeface(tf);
        m.setTextSize(size);
        m.setLetterSpacing(-0.02f);
        return m.measureText(s);
    }

    // ------------------------------------------------------------------ Digitální déšť

    private static final char[] GLYPHS = ("ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ"
            + "0123456789=+*<>:").toCharArray();
    private final Random random = new Random();
    private int rainCols, rainRows;
    private float rainCell;
    private float[] rainHead, rainSpeed;
    private int[] rainLen;
    private char[][] rainGlyph;
    private Shader bandShader;

    private void initRain() {
        rainCell = u() * 0.045f;
        rainCols = (int) Math.ceil(getWidth() / rainCell);
        rainRows = (int) Math.ceil(getHeight() / rainCell) + 1;
        rainHead = new float[rainCols];
        rainSpeed = new float[rainCols];
        rainLen = new int[rainCols];
        rainGlyph = new char[rainCols][rainRows];
        for (int i = 0; i < rainCols; i++) {
            resetDrop(i, true);
            for (int j = 0; j < rainRows; j++) rainGlyph[i][j] = GLYPHS[random.nextInt(GLYPHS.length)];
        }
        if (preview) for (int k = 0; k < 30; k++) stepRain();
    }

    private void resetDrop(int i, boolean anywhere) {
        rainHead[i] = anywhere ? random.nextInt(rainRows * 2) - rainRows : -random.nextInt(rainRows / 2 + 1);
        rainSpeed[i] = 0.18f + random.nextFloat() * 0.5f;
        rainLen[i] = 5 + random.nextInt(Math.max(2, rainRows * 2 / 3));
    }

    private void stepRain() {
        for (int i = 0; i < rainCols; i++) {
            rainHead[i] += rainSpeed[i];
            if (rainHead[i] - rainLen[i] > rainRows) resetDrop(i, false);
            if (random.nextInt(4) == 0) rainGlyph[i][random.nextInt(rainRows)] = GLYPHS[random.nextInt(GLYPHS.length)];
        }
    }

    private void drawRain(Canvas c) {
        float w = getWidth(), h = getHeight(), u = u();
        if (rainCols == 0) initRain();
        if (!preview) stepRain();
        c.drawColor(0xFF000000);
        text(MONO, rainCell * 0.86f, 0, Paint.Align.CENTER);
        for (int i = 0; i < rainCols; i++) {
            float x = i * rainCell + rainCell / 2f;
            int head = (int) rainHead[i];
            for (int k = 0; k < rainLen[i]; k++) {
                int row = head - k;
                if (row < 0 || row >= rainRows) continue;
                float a = 1f - k / (float) rainLen[i];
                t.setColor(k == 0 ? 0xFFD6FFE0 : ((int) (a * a * 210) << 24) | 0x2BFF62);
                c.drawText(rainGlyph[i], row, 1, x, row * rainCell + rainCell * 0.85f, t);
            }
        }
        // Tmavý pruh za časem, ať je čitelný.
        if (bandShader == null) {
            bandShader = new LinearGradient(0, h * 0.2f, 0, h * 0.8f, new int[]{0x00000000, 0xE6000000, 0xE6000000,
                    0x00000000}, new float[]{0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP);
        }
        p.setShader(bandShader);
        c.drawRect(0, h * 0.2f, w, h * 0.8f, p);
        p.setShader(null);

        float size = Math.min(u * (land() ? 0.30f : 0.2f), w * 0.19f);
        text(MONO, size, 0xFFC8FFD4, Paint.Align.CENTER).setShadowLayer(u * 0.03f, 0, 0, 0xFF16FF5C);
        float y = h / 2f + size * 0.3f;
        drawText(c, h24 ? hm() : hm() + ampm().toLowerCase(Locale.ROOT).charAt(0), w / 2f, y);
        text(MONO, u * 0.048f, 0xFF5CFF8A, Paint.Align.CENTER).setShadowLayer(u * 0.012f, 0, 0, 0xFF16FF5C);
        drawText(c, date.toString().toUpperCase(Locale.getDefault()), w / 2f, y + u * 0.11f);
        t.setTextSize(u * 0.04f);
        drawInfo(c, w / 2f, y + u * 0.18f);
    }

    // ------------------------------------------------------------------ Sci-fi panel

    private static final int AMBER = 0xFFFFA24A, LILAC = 0xFFC9A0FF, SKY = 0xFF8DB6FF, PEACH = 0xFFFFCF95,
            CORAL = 0xFFE8735E;

    private void drawPanel(Canvas c) {
        float w = getWidth(), h = getHeight(), u = u();
        float m = u * 0.05f;
        float x0 = m, y0 = m, x1 = w - m, y1 = h - m;
        float cw = u * (land() ? 0.2f : 0.17f);   // šířka levého sloupce
        float bh = u * 0.055f;                       // výška vodorovných pruhů
        float outer = cw * 0.75f, ri = bh * 1.2f, gap = u * 0.012f;
        float elbowH = (y1 - y0) * 0.26f, elbowW = cw + u * 0.22f;

        // Horní a dolní „koleno“ a pruhy za nimi.
        elbow(c, x0, y0, cw, bh, outer, ri, elbowW, elbowH, false, AMBER);
        elbow(c, x0, y1, cw, bh, outer, ri, elbowW, elbowH, true, LILAC);
        float[] topW = {0.26f, 0.12f, 0.5f, 0.12f};
        int[] topC = {SKY, PEACH, AMBER, LILAC};
        bars(c, x0 + elbowW + gap, y0, x1, bh, gap, topW, topC);
        // Dolní pruh: vteřiny jako ubíhající ukazatel.
        float bx = x0 + elbowW + gap;
        r.set(bx, y1 - bh, x1, y1);
        p.setColor(0xFF2A2230);
        c.drawRoundRect(r, bh / 2f, bh / 2f, p);
        float run = (x1 - bx) * ((second + 1) / 60f);
        r.set(bx, y1 - bh, bx + run, y1);
        p.setColor(CORAL);
        c.drawRoundRect(r, bh / 2f, bh / 2f, p);

        // Bloky v levém sloupci mezi koleny: baterie, budík, vteřiny.
        float by = y0 + elbowH + gap, byEnd = y1 - elbowH - gap;
        int blocks = 3;
        float blockH = (byEnd - by - gap * (blocks - 1)) / blocks;
        String[] labels = {level >= 0 ? level + "%" : "--", alarm.length() > 0 ? alarm.toString() : "--:--",
                two(second)};
        int[] colors = {charging ? PEACH : SKY, LILAC, second % 2 == 0 ? AMBER : CORAL};
        text(COND, Math.min(blockH * 0.42f, cw * 0.3f), 0xFF000000, Paint.Align.RIGHT);
        for (int i = 0; i < blocks; i++) {
            float top = by + i * (blockH + gap);
            p.setColor(colors[i]);
            c.drawRect(x0, top, x0 + cw, top + blockH, p);
            drawText(c, labels[i], x0 + cw - cw * 0.1f, top + blockH - blockH * 0.15f);
        }

        // Popisky v kolenech.
        text(COND, bh * 0.72f, 0xFF000000, Paint.Align.RIGHT);
        drawText(c, getContext().getString(R.string.standby_panel_time), x0 + cw - cw * 0.1f, y0 + elbowH - bh * 0.4f);
        drawText(c, getContext().getString(charging ? R.string.standby_panel_charging : R.string.standby_panel_battery),
                x0 + cw - cw * 0.1f, y1 - elbowH + bh * 1.1f);

        // Velký čas a datum vpravo.
        float cx0 = x0 + cw + u * 0.06f, avail = x1 - cx0;
        float size = Math.min(u * (land() ? 0.42f : 0.26f), avail / 2.6f);
        text(COND, size, AMBER, Paint.Align.LEFT).setLetterSpacing(0.02f);
        float tw = t.measureText(hm());
        // Čas, datum a kód zarovnané vlevo jako jeden blok, blok uprostřed volného místa.
        text(COND, u * 0.07f, LILAC, Paint.Align.LEFT).setLetterSpacing(0.06f);
        String dateUp = date.toString().toUpperCase(Locale.getDefault());
        float block = Math.min(avail, Math.max(tw, t.measureText(dateUp)));
        float left = cx0 + (avail - block) / 2f;
        float cy = (y0 + y1) / 2f;
        text(COND, size, AMBER, Paint.Align.LEFT).setLetterSpacing(0.02f);
        drawText(c, hm(), left, cy + size * 0.32f);
        if (!h24) {
            text(COND, size * 0.22f, PEACH, Paint.Align.LEFT);
            drawText(c, ampm(), left + tw + u * 0.02f, cy + size * 0.32f);
        }
        text(COND, u * 0.07f, LILAC, Paint.Align.LEFT).setLetterSpacing(0.06f);
        drawText(c, dateUp, left, cy + size * 0.32f + u * 0.12f, avail);
        text(COND, u * 0.042f, SKY, Paint.Align.LEFT).setLetterSpacing(0.12f);
        String code = String.format(Locale.ROOT, "%02d%02d-%03d  %s", hour, minute,
                cal.get(Calendar.DAY_OF_YEAR), chargeNote.length() > 0 ? chargeNote.toString().toUpperCase(Locale.getDefault()) : "");
        drawText(c, code, left, cy - size * 0.52f, avail);
    }

    /** Koleno: svislá část široká cw a vodorovná vysoká bh, vnější roh zaoblený R, vnitřní ri. */
    private void elbow(Canvas c, float x, float y, float cw, float bh, float R, float ri, float ew, float eh,
                       boolean bottom, int color) {
        c.save();
        if (bottom) c.scale(1f, -1f, 0, y);   // dolní koleno = zrcadlo horního
        path.reset();
        path.moveTo(x, y + eh);
        path.lineTo(x, y + R);
        path.arcTo(x, y, x + 2 * R, y + 2 * R, 180f, 90f, false);
        path.lineTo(x + ew, y);
        path.lineTo(x + ew, y + bh);
        path.lineTo(x + cw + ri, y + bh);
        path.arcTo(x + cw, y + bh, x + cw + 2 * ri, y + bh + 2 * ri, 270f, -90f, false);
        path.lineTo(x + cw, y + eh);
        path.close();
        p.setColor(color);
        c.drawPath(path, p);
        c.restore();
    }

    /** Řada barevných pruhů výšky bh mezi x a xEnd; poslední má zakulacený konec. */
    private void bars(Canvas c, float x, float y, float xEnd, float bh, float gap, float[] widths, int[] colors) {
        float total = xEnd - x - gap * (widths.length - 1);
        for (int i = 0; i < widths.length; i++) {
            float bw = total * widths[i];
            r.set(x, y, x + bw, y + bh);
            p.setColor(colors[i]);
            if (i == widths.length - 1) {
                c.drawRoundRect(r, bh / 2f, bh / 2f, p);
                c.drawRect(x, y, x + bw / 2f, y + bh, p);
            } else {
                c.drawRect(r, p);
            }
            x += bw + gap;
        }
    }

    // ------------------------------------------------------------------ Digitálky (sedmisegmentovky)

    /** Které segmenty svítí u číslic 0–9 (bity a, b, c, d, e, f, g). */
    private static final int[] SEG = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    private static final int LED = 0xFFFF3D2E, LED_OFF = 0x1CFF3D2E;

    private void drawSegment(Canvas c, int ms) {
        float w = getWidth(), h = getHeight(), u = u();
        boolean land = land();
        // Rozměry v jednotkách šířky číslice: 4 číslice, 3 mezery, dvojtečka, vteřiny (jen na šířku).
        float units = 4f + 2 * 0.3f + 0.7f + (land ? 0.3f + 2 * 0.55f + 0.15f : 0f);
        float dw = Math.min(w * 0.86f / units, u * (land ? 0.5f : 0.36f) * 0.5f);
        float dh = dw * 2f, th = dw * 0.17f, sp = dw * 0.3f;
        float total = dw * units;
        float x = (w - total) / 2f, y = (h - dh) / 2f - u * 0.06f;
        c.save();
        c.skew(-0.08f, 0f);
        c.translate((y + dh / 2f) * 0.08f, 0f);   // šikmé písmo posunout zpět na střed
        p.setShadowLayer(th * 0.9f, 0, 0, 0x99FF3D2E);
        int hh = h24 ? hour : (hour % 12 == 0 ? 12 : hour % 12);
        digit(c, x, y, dw, dh, th, hh >= 10 ? hh / 10 : -1);
        x += dw + sp;
        digit(c, x, y, dw, dh, th, hh % 10);
        x += dw + sp * 0.5f;
        // Dvojtečka bliká každou půlvteřinu.
        p.setColor(preview || ms < 500 ? LED : LED_OFF);
        float cxc = x + dw * 0.35f;
        c.drawRect(cxc - th / 2f, y + dh * 0.3f - th / 2f, cxc + th / 2f, y + dh * 0.3f + th / 2f, p);
        c.drawRect(cxc - th / 2f, y + dh * 0.7f - th / 2f, cxc + th / 2f, y + dh * 0.7f + th / 2f, p);
        x += dw * 0.7f + sp * 0.5f;
        digit(c, x, y, dw, dh, th, minute / 10);
        x += dw + sp;
        digit(c, x, y, dw, dh, th, minute % 10);
        if (land) {
            // Vteřiny menší, zarovnané dole.
            float sw = dw * 0.55f, sh = sw * 2f, sth = sw * 0.17f;
            x += dw + sp;
            digit(c, x, y + dh - sh, sw, sh, sth, second / 10);
            digit(c, x + sw + dw * 0.15f, y + dh - sh, sw, sh, sth, second % 10);
            if (!h24) {
                text(COND, dw * 0.32f, LED, Paint.Align.LEFT);
                drawText(c, ampm(), x, y + dw * 0.32f);
            }
        }
        p.clearShadowLayer();
        c.restore();
        text(COND, u * 0.06f, 0xCCFF3D2E, Paint.Align.CENTER).setLetterSpacing(0.1f);
        float by = y + dh + u * 0.13f;
        drawText(c, date.toString().toUpperCase(Locale.getDefault()), w / 2f, by);
        text(COND, u * 0.048f, 0x99FF3D2E, Paint.Align.CENTER).setLetterSpacing(0.05f);
        drawInfo(c, w / 2f, by + u * 0.085f);
    }

    /** Jedna číslice ze sedmi segmentů; −1 = prázdná (jen nesvítící segmenty). */
    private void digit(Canvas c, float x, float y, float w, float h, float th, int d) {
        int mask = d < 0 ? 0 : SEG[d];
        float g = th * 0.14f, half = th / 2f;
        hseg(c, x + g, x + w - g, y + half, th, (mask & 1) != 0);                    // a
        vseg(c, x + w - half, y + g, y + h / 2f - g, th, (mask & 2) != 0);           // b
        vseg(c, x + w - half, y + h / 2f + g, y + h - g, th, (mask & 4) != 0);       // c
        hseg(c, x + g, x + w - g, y + h - half, th, (mask & 8) != 0);                // d
        vseg(c, x + half, y + h / 2f + g, y + h - g, th, (mask & 16) != 0);          // e
        vseg(c, x + half, y + g, y + h / 2f - g, th, (mask & 32) != 0);              // f
        hseg(c, x + g, x + w - g, y + h / 2f, th, (mask & 64) != 0);                 // g
    }

    private void hseg(Canvas c, float x1, float x2, float cy, float th, boolean on) {
        float hh = th / 2f;
        path.reset();
        path.moveTo(x1, cy);
        path.lineTo(x1 + hh, cy - hh);
        path.lineTo(x2 - hh, cy - hh);
        path.lineTo(x2, cy);
        path.lineTo(x2 - hh, cy + hh);
        path.lineTo(x1 + hh, cy + hh);
        path.close();
        segPaint(on);
        c.drawPath(path, p);
    }

    private void vseg(Canvas c, float cx, float y1, float y2, float th, boolean on) {
        float hh = th / 2f;
        path.reset();
        path.moveTo(cx, y1);
        path.lineTo(cx + hh, y1 + hh);
        path.lineTo(cx + hh, y2 - hh);
        path.lineTo(cx, y2);
        path.lineTo(cx - hh, y2 - hh);
        path.lineTo(cx - hh, y1 + hh);
        path.close();
        segPaint(on);
        c.drawPath(path, p);
    }

    private void segPaint(boolean on) {
        p.setColor(on ? LED : LED_OFF);
        if (on) p.setShadowLayer(u() * 0.012f, 0, 0, 0x99FF3D2E);
        else p.clearShadowLayer();
    }

    // ------------------------------------------------------------------ Překlápěcí

    private static final long FLIP_MS = 640;
    private String flipH, flipM, prevH, prevM;
    private long flipHStart, flipMStart;
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();

    /** @return běží animace překlopení */
    private boolean drawFlip(Canvas c) {
        float w = getWidth(), h = getHeight(), u = u();
        String hs = h24 ? two(hour) : hours(), ms = two(minute);
        long now = SystemClock.uptimeMillis();
        if (flipH == null || preview) {
            flipH = hs;
            flipM = ms;
            flipHStart = flipMStart = 0;
        }
        if (!hs.equals(flipH)) {
            prevH = flipH;
            flipH = hs;
            flipHStart = now;
        }
        if (!ms.equals(flipM)) {
            prevM = flipM;
            flipM = ms;
            flipMStart = now;
        }
        boolean land = land();
        float ch = Math.min(u * (land ? 0.62f : 0.4f), (w * 0.9f) / 2.1f / 0.9f);
        float cw = ch * 0.9f, gap = ch * 0.08f;
        float left = (w - 2 * cw - gap) / 2f, top = (h - ch) / 2f - u * 0.07f;
        float th = flipHStart == 0 ? 1f : Math.min(1f, (now - flipHStart) / (float) FLIP_MS);
        float tm = flipMStart == 0 ? 1f : Math.min(1f, (now - flipMStart) / (float) FLIP_MS);
        r.set(left, top, left + cw, top + ch);
        card(c, new RectF(r), flipH, prevH, th);
        r.set(left + cw + gap, top, left + 2 * cw + gap, top + ch);
        card(c, new RectF(r), flipM, prevM, tm);
        if (!h24) {
            text(MEDIUM, ch * 0.08f, 0x99FFFFFF, Paint.Align.LEFT);
            drawText(c, ampm(), left + cw * 0.07f, top + ch * 0.13f);
        }
        float by = top + ch + u * 0.12f;
        text(MEDIUM, u * 0.06f, accent, Paint.Align.CENTER);
        drawText(c, date, w / 2f, by);
        text(TEXT, u * 0.048f, 0xB3FFFFFF, Paint.Align.CENTER);
        drawInfo(c, w / 2f, by + u * 0.08f);
        return th < 1f || tm < 1f;
    }

    /** Karta se dvěma číslicemi; t < 1 = právě se překlápí z prev na cur. */
    private void card(Canvas c, RectF card, String cur, String prev, float t) {
        if (t >= 1f || prev == null) {
            half(c, card, cur, true, 0f);
            half(c, card, cur, false, 0f);
            return;
        }
        float e = t * t * (3 - 2 * t);   // plynulý rozjezd i dojezd
        half(c, card, cur, true, 0f);      // pod padající klapkou už je nová horní půlka
        half(c, card, prev, false, 0f);    // a stará spodní, dokud ji nová nezakryje
        float hinge = card.centerY();
        c.save();
        if (e < 0.5f) {
            rotateX(c, card.centerX(), hinge, card.height(), -e / 0.5f * 90f);
            half(c, card, prev, true, e / 0.5f * 0.6f);
        } else {
            rotateX(c, card.centerX(), hinge, card.height(), (1f - (e - 0.5f) / 0.5f) * 90f);
            half(c, card, cur, false, (1f - (e - 0.5f) / 0.5f) * 0.6f);
        }
        c.restore();
    }

    private void rotateX(Canvas c, float cx, float cy, float size, float deg) {
        camera.save();
        camera.setLocation(0, 0, -Math.max(8f, size / 72f * 3f));
        camera.rotateX(deg);
        camera.getMatrix(matrix);
        camera.restore();
        matrix.preTranslate(-cx, -cy);
        matrix.postTranslate(cx, cy);
        c.concat(matrix);
    }

    /** Horní nebo spodní půlka karty s číslicemi; shade = ztmavení klapky při překlápění (0–1). */
    private void half(Canvas c, RectF card, String s, boolean top, float shade) {
        float split = card.height() * 0.012f, mid = card.centerY(), rad = card.width() * 0.07f;
        c.save();
        if (top) c.clipRect(card.left, card.top, card.right, mid - split / 2f);
        else c.clipRect(card.left, mid + split / 2f, card.right, card.bottom);
        p.setColor(top ? 0xFF2A2A2F : 0xFF222226);
        c.drawRoundRect(card, rad, rad, p);
        float size = card.height() * 0.74f;
        text(MEDIUM, size, 0xFFEDEDEF, Paint.Align.CENTER);
        drawText(c, s, card.centerX(), mid + size * 0.36f);
        if (shade > 0f) {
            p.setColor(((int) (shade * 255) << 24));
            c.drawRoundRect(card, rad, rad, p);
        }
        c.restore();
        // Úchyty po stranách v ose překlopení.
        p.setColor(0xFF0B0B0D);
        float hw = card.width() * 0.018f;
        c.drawRect(card.left, mid - hw * 1.6f, card.left + hw, mid + hw * 1.6f, p);
        c.drawRect(card.right - hw, mid - hw * 1.6f, card.right, mid + hw * 1.6f, p);
    }

    // ------------------------------------------------------------------ Ručičky – kruh

    private void drawRound(Canvas c) {
        float w = getWidth(), h = getHeight(), u = u();
        boolean land = land();
        float R = land ? h * 0.42f : w * 0.42f;
        float cx = w / 2f, cy = land ? h / 2f : h * 0.42f;
        p.setColor(0xFF121316);
        c.drawCircle(cx, cy, R, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(R * 0.012f);
        p.setColor(0xFF2C2E33);
        c.drawCircle(cx, cy, R, p);
        // Minutové a hodinové značky.
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 60; i++) {
            boolean hr = i % 5 == 0;
            p.setStrokeWidth(R * (hr ? 0.024f : 0.009f));
            p.setColor(hr ? 0xFFFFFFFF : 0x73FFFFFF);
            double a = Math.toRadians(i * 6);
            float o = R * 0.92f, in = R * (hr ? 0.82f : 0.88f);
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            c.drawLine(cx + sx * in, cy + sy * in, cx + sx * o, cy + sy * o, p);
        }
        p.setStyle(Paint.Style.FILL);
        text(MEDIUM, R * 0.15f, 0xFFFFFFFF, Paint.Align.CENTER);
        String[] nums = {"12", "3", "6", "9"};
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90);
            float nr = R * 0.66f;
            drawText(c, nums[i], cx + (float) Math.sin(a) * nr, cy - (float) Math.cos(a) * nr + R * 0.055f);
        }
        hands(c, cx, cy, R, R);
        if (land) {
            // Vlevo den a datum, vpravo baterie a budík.
            float side = (w - 2 * R) / 2f, lx = side / 2f + u * 0.02f;
            text(LIGHT, u * 0.08f, 0xFFFFFFFF, Paint.Align.CENTER);
            drawText(c, weekday, lx, cy - u * 0.01f, side * 0.92f);
            text(MEDIUM, u * 0.055f, accent, Paint.Align.CENTER);
            drawText(c, dayMonth, lx, cy + u * 0.08f, side * 0.92f);
            sideInfo(c, w - side / 2f - u * 0.02f, cy, side * 0.92f);
        } else {
            text(MEDIUM, u * 0.065f, accent, Paint.Align.CENTER);
            drawText(c, date, cx, cy + R + u * 0.17f);
            text(TEXT, u * 0.05f, 0xB3FFFFFF, Paint.Align.CENTER);
            drawInfo(c, cx, cy + R + u * 0.27f);
        }
    }

    /** Baterie a budík pod sebou (vedle ciferníku na šířku). */
    private void sideInfo(Canvas c, float cx, float cy, float maxW) {
        float u = u();
        text(LIGHT, u * 0.08f, 0xFFFFFFFF, Paint.Align.CENTER);
        if (level >= 0) {
            String b = level + " %";
            float bw = t.measureText(b), s = u * 0.07f;
            drawIcon(c, charging ? bolt : batteryIcon, cx - bw / 2f - s * 1.15f, cy - u * 0.01f, s, accent);
            drawText(c, b, cx + s * 0.1f, cy - u * 0.01f);
        }
        text(TEXT, u * 0.045f, 0xB3FFFFFF, Paint.Align.CENTER);
        float y = cy + u * 0.075f;
        if (chargeNote.length() > 0) {
            drawText(c, chargeNote, cx, y, maxW);
            y += u * 0.065f;
        }
        if (alarm.length() > 0) {
            float aw = t.measureText(alarm, 0, alarm.length()), s = t.getTextSize();
            drawIcon(c, alarmIcon, cx - aw / 2f - s * 0.65f, y, s, 0xB3FFFFFF);
            drawText(c, alarm, cx + s * 0.35f, y);
        }
    }

    /**
     * Hodinová, minutová a vteřinová ručička. rx/ry = poloosy ciferníku: u kruhu stejné, u oválu se délka
     * ručičky přizpůsobí, jak daleko je v jejím směru okraj.
     */
    private void hands(Canvas c, float cx, float cy, float rx, float ry) {
        float hourDeg = (hour % 12 + minute / 60f) * 30f, minDeg = (minute + second / 60f) * 6f, secDeg = second * 6f;
        float base = Math.min(rx, ry);
        hand(c, cx, cy, hourDeg, edge(rx, ry, hourDeg) * 0.52f, base * 0.07f, base * 0.02f, 0xFFFFFFFF);
        hand(c, cx, cy, minDeg, edge(rx, ry, minDeg) * 0.8f, base * 0.05f, base * 0.02f, 0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, base * 0.055f, p);
        // Vteřinovka: tenká, v barvě systému, s protizávažím.
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(base * 0.014f);
        p.setColor(accent);
        c.save();
        c.rotate(secDeg, cx, cy);
        c.drawLine(cx, cy + base * 0.18f, cx, cy - edge(rx, ry, secDeg) * 0.88f, p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, base * 0.032f, p);
        p.setColor(0xFF121316);
        c.drawCircle(cx, cy, base * 0.012f, p);
    }

    /** Vzdálenost od středu k okraji elipsy ve směru ručičky (úhel od dvanáctky po směru hodin). */
    private static float edge(float rx, float ry, float deg) {
        double a = Math.toRadians(deg);
        double dx = Math.sin(a), dy = Math.cos(a);
        return (float) (rx * ry / Math.sqrt(ry * dx * ry * dx + rx * dy * rx * dy));
    }

    /** Ručička zužující se ke špičce, se stínem. */
    private void hand(Canvas c, float cx, float cy, float deg, float len, float width, float tail, int color) {
        c.save();
        c.rotate(deg, cx, cy);
        path.reset();
        path.moveTo(cx - width / 2f, cy + tail);
        path.lineTo(cx + width / 2f, cy + tail);
        path.lineTo(cx + width * 0.2f, cy - len);
        path.lineTo(cx - width * 0.2f, cy - len);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x80000000);
        c.save();
        c.translate(width * 0.08f, width * 0.14f);
        c.drawPath(path, p);
        c.restore();
        p.setColor(color);
        c.drawPath(path, p);
        c.restore();
    }

    // ------------------------------------------------------------------ Ručičky – obdélník

    private static final int RED = 0xFFF2231E, HAND = 0xFFF4F4F4;
    /** Úzké vysoké číslice jako na ručičkových hodinkách. */
    private static final float NARROW = 0.84f;
    private final Rect bounds = new Rect();
    /** Výřez kamery: ciferník přes celý displej se mu vyhne (jen ve spořiči, ne v náhledu). */
    private final Rect cutout = new Rect();
    private int dayKey = -1;
    private String dayShort = "", dayNum = "";

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        DisplayCutout dc = in.getDisplayCutout();
        if (dc != null) {
            cutout.set(dc.getSafeInsetLeft(), dc.getSafeInsetTop(), dc.getSafeInsetRight(), dc.getSafeInsetBottom());
        } else {
            cutout.setEmpty();
        }
        invalidate();
        return super.onApplyWindowInsets(in);
    }

    /**
     * Ciferník ve tvaru obrazovky: rysky jsou paprsky ze středu, které začínají na okraji obdélníku, takže jsou
     * u dlouhých stran řidší a v rozích delší hodinové. Čísla jen 12, 3, 6 a 9, vedle středu zkratka dne a den.
     */
    private void drawOval(Canvas c) {
        float w = getWidth(), h = getHeight(), m = u() * 0.03f;
        boolean real = !preview;
        float left = m + (real ? cutout.left : 0), top = m + (real ? cutout.top : 0);
        float right = w - m - (real ? cutout.right : 0), bottom = h - m - (real ? cutout.bottom : 0);
        float cx = (left + right) / 2f, cy = (top + bottom) / 2f;
        float hw = (right - left) / 2f, hh = (bottom - top) / 2f, d = 2f * Math.min(hw, hh);
        boolean land = hw > hh * 1.2f;

        // Rysky.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 60; i++) {
            boolean quarter = i % 15 == 0, hr = i % 5 == 0;
            float deg = i * 6f, sw = d * (quarter ? 0.016f : hr ? 0.011f : 0.006f);
            float len = d * (quarter ? 0.07f : hr ? 0.19f : 0.065f);
            double a = Math.toRadians(deg);
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            float k = rectEdge(hw, hh, deg) - sw / 2f;
            p.setStrokeWidth(sw);
            p.setColor(quarter ? 0xFFA0A0A0 : hr ? 0xFF8C8C8C : 0xFF5C5C5C);
            c.drawLine(cx + sx * k, cy + sy * k, cx + sx * (k - len), cy + sy * (k - len), p);
        }
        p.setStyle(Paint.Style.FILL);

        // Čísla 12, 3, 6, 9 kousek za ryskou.
        float gap = d * 0.12f;
        text(COND, d * 0.155f, 0xFFFFFFFF, Paint.Align.CENTER);
        t.setTextScaleX(NARROW);
        t.getTextBounds("12", 0, 2, bounds);
        c.drawText("12", cx, top + gap - bounds.top, t);
        t.getTextBounds("6", 0, 1, bounds);
        float sixTop = bottom - gap - bounds.height();
        c.drawText("6", cx, bottom - gap - bounds.bottom, t);
        t.getTextBounds("3", 0, 1, bounds);
        float mid = cy - (bounds.top + bounds.bottom) / 2f, threeLeft = right - gap - bounds.width();
        c.drawText("3", right - gap - bounds.width() / 2f, mid, t);
        t.getTextBounds("9", 0, 1, bounds);
        c.drawText("9", left + gap + bounds.width() / 2f, mid, t);

        // Den vpravo od středu: zkratka červeně, číslo bíle.
        updateDay();
        float ds = d * 0.1f, x = cx + d * 0.08f, space = ds * 0.22f;
        text(COND_REG, ds, RED, Paint.Align.LEFT);
        t.setTextScaleX(NARROW);
        float numW = t.measureText(dayNum);
        t.setTypeface(COND);
        float dateW = t.measureText(dayShort) + space + numW, room = threeLeft - d * 0.04f - x;
        if (dateW > room) {   // úzký displej nebo dlouhá zkratka dne: zmenšit, ať nenarazí do trojky
            ds *= room / dateW;
            space *= room / dateW;
            t.setTextSize(ds);
        }
        t.getTextBounds(dayShort, 0, dayShort.length(), bounds);
        float dayBase = cy - (bounds.top + bounds.bottom) / 2f;
        c.drawText(dayShort, x, dayBase, t);
        x += t.measureText(dayShort) + space;
        t.setTypeface(COND_REG);
        t.setColor(0xFFFFFFFF);
        c.drawText(dayNum, x, dayBase, t);

        // Baterie a budík nenápadně šedě: na šířku vlevo od středu, na výšku mezi středem a šestkou.
        text(TEXT, d * 0.042f, 0xFF8C8C8C, Paint.Align.CENTER);
        if (land) drawInfo(c, cx - hw * 0.45f, cy + t.getTextSize() * 0.35f);
        else drawInfo(c, cx, cy + (sixTop - cy) * 0.55f);

        // Ručičky: tenký krček u středu, pak silná zaoblená lišta.
        float hourDeg = (hour % 12 + minute / 60f) * 30f, minDeg = (minute + second / 60f) * 6f, secDeg = second * 6f;
        stick(c, cx, cy, hourDeg, d * 0.07f, d * 0.275f, d * 0.027f, d);
        stick(c, cx, cy, minDeg, d * 0.07f, d * 0.475f, d * 0.024f, d);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(d * 0.006f);
        p.setColor(RED);
        c.save();
        c.rotate(secDeg, cx, cy);
        c.drawLine(cx, cy + d * 0.1f, cx, cy - Math.min(d * 0.52f, rectEdge(hw, hh, secDeg) - d * 0.012f), p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        p.setColor(HAND);
        c.drawCircle(cx, cy, d * 0.026f, p);
        p.setColor(RED);
        c.drawCircle(cx, cy, d * 0.016f, p);
        p.setColor(HAND);
        c.drawCircle(cx, cy, d * 0.007f, p);
    }

    /** Vzdálenost od středu k okraji obdélníku (poloosy hw, hh) ve směru úhlu od dvanáctky. */
    private static float rectEdge(float hw, float hh, float deg) {
        double a = Math.toRadians(deg);
        double sx = Math.abs(Math.sin(a)), sy = Math.abs(Math.cos(a));
        double k = Double.MAX_VALUE;
        if (sx > 1e-6) k = hw / sx;
        if (sy > 1e-6) k = Math.min(k, hh / sy);
        return (float) k;
    }

    /** Ručička jako zaoblená lišta na tenkém krčku. */
    private void stick(Canvas c, float cx, float cy, float deg, float neck, float len, float width, float d) {
        c.save();
        c.rotate(deg, cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(HAND);
        p.setStrokeWidth(d * 0.006f);
        c.drawLine(cx, cy, cx, cy - neck, p);
        p.setStrokeWidth(width);
        c.drawLine(cx, cy - neck - width / 2f, cx, cy - len + width / 2f, p);
        c.restore();
    }

    /** Zkratka dne („ST“) a číslo dne, přepočítané jen při změně data. */
    private void updateDay() {
        int key = cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR);
        if (key == dayKey) return;
        dayKey = key;
        String s = android.text.format.DateFormat.format("EEE", cal).toString().replace(".", "");
        dayShort = s.toUpperCase(Locale.getDefault());
        dayNum = String.valueOf(cal.get(Calendar.DAY_OF_MONTH));
    }
}
