package cz.dynamicisland;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import java.util.Locale;

/**
 * Velký přehrávač spořiče ve stejném vzhledu (skinu) jako rozbalený přehrávač ostrůvku: Výchozí (obal ve
 * zvoleném tvaru, pozadí a barvě), Retro (zelený displej se spektrem), Kazeta a Deska. Na šířku je obrázek
 * vlevo a ovládání vpravo, na výšku pod sebou. Nahoře malé hodiny.
 */
final class StandbyPlayer extends FrameLayout {
    private static final int RETRO_GREEN = 0xFF46FF6E, CASSETTE_ORANGE = 0xFFF08A2C, VINYL_GOLD = 0xFFE0B07A;
    private static final Typeface MEDIUM = Typeface.create("google-sans-medium", Typeface.NORMAL);
    private static final Typeface TEXT = Typeface.create("google-sans-text", Typeface.NORMAL);

    final int skin;
    private final int shape, bg, colorMode, customColor;
    private final boolean straight, land;
    private final float u;
    private ImageView art, headerIcon;
    private VinylView vinyl;
    private CassetteView cassette;
    private SpectrumView spectrum;
    private TextView headerLeft, headerRight, title, artist, elapsed, remaining, clock, clockDate, lcdTime, lcdTitle;
    private ProgressView progress;
    private ImageButton play, custom1, custom2;
    private GradientDrawable playFill;
    private Bitmap blurArt, blurSource;
    private int accentNow = Color.WHITE;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix bgMatrix = new Matrix();

    StandbyPlayer(Context c, Prefs p, boolean land, int shortSide) {
        super(c);
        skin = p.playerSkin >= 0 && p.playerSkin < IslandView.SKIN_COUNT ? p.playerSkin : IslandView.SKIN_DEFAULT;
        shape = p.artShape;
        bg = p.playerBg;
        colorMode = p.playerColor;
        customColor = p.playerCustomColor;
        straight = p.playerTimeline == 1;
        this.land = land;
        u = shortSide;
        setWillNotDraw(false);
        build();
    }

    static int skinOf(Prefs p) {
        return p.playerSkin >= 0 && p.playerSkin < IslandView.SKIN_COUNT ? p.playerSkin : IslandView.SKIN_DEFAULT;
    }

    private int px(float f) {
        return Math.round(u * f);
    }

    // ------------------------------------------------------------------ rozložení

    private void build() {
        Context c = getContext();
        int m = px(0.07f);
        LinearLayout main = new LinearLayout(c);
        main.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        main.setGravity(Gravity.CENTER);
        main.setPadding(m, m, m, m);
        addView(main, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View top = buildTopRow();
        View visual = buildVisual();
        LinearLayout side = new LinearLayout(c);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(land ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);

        if (land) {
            main.addView(visual);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            slp.setMarginStart(px(0.08f));
            main.addView(side, slp);
            side.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            side.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 1f));
        } else {
            main.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            main.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 1f));
            // Velikost obrázku si nastavil buildVisual(); tady jen doprostřed.
            ((LinearLayout.LayoutParams) visual.getLayoutParams()).gravity = Gravity.CENTER_HORIZONTAL;
            main.addView(visual);
            main.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 0.6f));
            main.addView(side, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        buildSongAndControls(side);
        if (land) side.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 0.5f));
    }

    /** Nahoře: aplikace (vlevo) a malé hodiny s datem (vpravo). */
    private View buildTopRow() {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean retro = skin == IslandView.SKIN_RETRO;
        if (!retro) {
            headerIcon = new ImageView(c);
            int s = px(0.05f);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(s, s);
            ilp.setMarginEnd(px(0.02f));
            row.addView(headerIcon, ilp);
        }
        headerLeft = retro ? styled(R.style.RetroSmall, 0.04f) : text(0.042f, TEXT, 0x99FFFFFF);
        headerLeft.setSingleLine(true);
        headerLeft.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(headerLeft);
        if (skin != IslandView.SKIN_DEFAULT) {
            headerRight = retro ? styled(R.style.RetroSmall, 0.036f) : text(0.036f, TEXT,
                    skin == IslandView.SKIN_CASSETTE ? CASSETTE_ORANGE : VINYL_GOLD);
            headerRight.setTextColor(retro ? 0xFFFFC84A : headerRight.getCurrentTextColor());
            if (skin == IslandView.SKIN_CASSETTE) headerRight.setText(R.string.cassette_side);
            if (skin == IslandView.SKIN_VINYL) headerRight.setText(R.string.vinyl_speed);
            left.addView(headerRight);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout time = new LinearLayout(c);
        time.setOrientation(LinearLayout.VERTICAL);
        time.setGravity(Gravity.END);
        clock = retro ? styled(R.style.RetroLcd, 0.1f) : text(0.1f, MEDIUM, 0xFFFFFFFF);
        clockDate = retro ? styled(R.style.RetroSmall, 0.036f) : text(0.038f, TEXT, 0x99FFFFFF);
        clock.setIncludeFontPadding(false);
        time.addView(clock);
        time.addView(clockDate);
        row.addView(time);
        return row;
    }

    /** Obrázek vlevo (na výšku uprostřed): obal, deska, kazeta, nebo zelený displej. */
    private View buildVisual() {
        Context c = getContext();
        switch (skin) {
            case IslandView.SKIN_VINYL: {
                vinyl = new VinylView(c, null);
                int s = px(land ? 0.84f : 0.8f);
                vinyl.setLayoutParams(new LinearLayout.LayoutParams(s, s));
                return vinyl;
            }
            case IslandView.SKIN_CASSETTE: {
                cassette = new CassetteView(c, null);
                int w = px(land ? 0.98f : 0.86f);
                cassette.setLayoutParams(new LinearLayout.LayoutParams(w, Math.round(w * 0.63f)));
                return cassette;
            }
            case IslandView.SKIN_RETRO: {
                LinearLayout lcd = new LinearLayout(c);
                lcd.setOrientation(LinearLayout.VERTICAL);
                lcd.setBackgroundResource(R.drawable.bg_retro_lcd);
                int pad = px(0.04f);
                lcd.setPadding(pad, pad, pad, pad);
                lcdTime = styled(R.style.RetroLcd, 0.17f);
                lcd.addView(lcdTime);
                spectrum = new SpectrumView(c, null);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        px(land ? 0.34f : 0.3f));
                slp.topMargin = px(0.03f);
                lcd.addView(spectrum, slp);
                lcdTitle = styled(R.style.RetroLcd, 0.06f);
                lcdTitle.setSingleLine(true);
                lcdTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
                lcdTitle.setMarqueeRepeatLimit(-1);
                lcdTitle.setSelected(true);   // běžící text jede jen u „vybraného“ pole
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = px(0.03f);
                lcd.addView(lcdTitle, tlp);
                lcd.setLayoutParams(new LinearLayout.LayoutParams(px(land ? 0.98f : 0.86f),
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                return lcd;
            }
            default: {
                art = new ImageView(c);
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                int s = px(land ? 0.78f : 0.76f);
                art.setLayoutParams(new LinearLayout.LayoutParams(s, s));
                if (shape == IslandView.SHAPE_CIRCLE) Ui.circle(art);
                else if (shape == IslandView.SHAPE_COOKIE) Ui.shape(art, Ui.SHAPE_COOKIE);
                else if (shape == IslandView.SHAPE_FLOWER) Ui.shape(art, Ui.SHAPE_FLOWER);
                else Ui.round(art, s * 0.08f);
                art.setElevation(px(0.02f));
                return art;
            }
        }
    }

    /** Název, interpret, časová osa a tlačítka. */
    private void buildSongAndControls(LinearLayout side) {
        Context c = getContext();
        int gravity = land ? Gravity.START : Gravity.CENTER_HORIZONTAL;
        if (skin != IslandView.SKIN_RETRO) {
            title = text(land ? 0.085f : 0.075f, MEDIUM, 0xFFFFFFFF);
            artist = text(land ? 0.055f : 0.05f, TEXT, 0xB3FFFFFF);
            for (TextView t : new TextView[]{title, artist}) {
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setGravity(gravity);
                side.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }

        LinearLayout prow = new LinearLayout(c);
        prow.setOrientation(LinearLayout.HORIZONTAL);
        prow.setGravity(Gravity.CENTER_VERTICAL);
        int timeColor = skin == IslandView.SKIN_RETRO ? RETRO_GREEN : 0x99FFFFFF;
        elapsed = text(0.04f, TEXT, timeColor);
        remaining = text(0.04f, TEXT, timeColor);
        for (TextView t : new TextView[]{elapsed, remaining}) {
            t.setFontFeatureSettings("tnum");
            t.setMinWidth(px(0.1f));
        }
        remaining.setGravity(Gravity.END);
        progress = new ProgressView(c, null);
        progress.setWavy(!straight && (skin == IslandView.SKIN_DEFAULT || skin == IslandView.SKIN_VINYL));
        progress.setOnSeekListener(f -> {
            IslandService s = IslandService.get();
            if (s != null) s.onMediaSeek(f);
        });
        prow.addView(elapsed);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, px(0.07f), 1f);
        plp.setMarginStart(px(0.02f));
        plp.setMarginEnd(px(0.02f));
        prow.addView(progress, plp);
        prow.addView(remaining);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        prlp.topMargin = px(0.04f);
        side.addView(prow, prlp);

        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        // Na výšku je místa na šířku méně: tlačítka menší, ať se vejdou i hranatá (Retro, Kazeta).
        int small = px(land ? 0.11f : 0.1f), big = px(land ? 0.17f : 0.15f), mid = px(land ? 0.14f : 0.12f);
        int gapPlay = px(land ? 0.05f : 0.03f), gapCustom = px(land ? 0.04f : 0.025f);
        custom1 = button(0, 0, small, null);
        custom2 = button(0, 0, small, null);
        controls.addView(custom1);
        controls.addView(button(R.drawable.ic_skip_previous, R.string.standby_prev, mid, IslandView.CMD_PREV));
        play = button(R.drawable.ic_play, R.string.standby_play, big, IslandView.CMD_TOGGLE);
        LinearLayout.LayoutParams plp2 = (LinearLayout.LayoutParams) play.getLayoutParams();
        plp2.setMarginStart(gapPlay);
        plp2.setMarginEnd(gapPlay);
        controls.addView(play);
        controls.addView(button(R.drawable.ic_skip_next, R.string.standby_next, mid, IslandView.CMD_NEXT));
        controls.addView(custom2);
        custom1.setVisibility(GONE);
        custom2.setVisibility(GONE);
        ((LinearLayout.LayoutParams) custom1.getLayoutParams()).setMarginEnd(gapCustom);
        ((LinearLayout.LayoutParams) custom2.getLayoutParams()).setMarginStart(gapCustom);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = px(0.04f);
        side.addView(controls, clp);
    }

    /** Tlačítko ve stylu skinu; velké Přehrát u Výchozího a Desky je plné kolečko v barvě přehrávače. */
    private ImageButton button(int icon, int desc, int size, Integer command) {
        Context c = getContext();
        int style = skin == IslandView.SKIN_RETRO ? R.style.RetroButton
                : skin == IslandView.SKIN_CASSETTE ? R.style.DeckButton : R.style.IslandRoundButton;
        ImageButton b = new ImageButton(c, null, 0, style);
        if (icon != 0) b.setImageResource(icon);
        if (desc != 0) b.setContentDescription(c.getString(desc));
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        boolean boxy = skin == IslandView.SKIN_RETRO || skin == IslandView.SKIN_CASSETTE;
        float wide = command != null && command == IslandView.CMD_TOGGLE ? (land ? 1.5f : 1.35f) : (land ? 1.25f : 1.15f);
        int w = boxy ? Math.round(size * wide) : size;
        int pad = Math.round(size * (boxy ? 0.24f : 0.22f));
        b.setPadding(pad, pad, pad, pad);
        b.setLayoutParams(new LinearLayout.LayoutParams(w, size));
        if (command != null && command == IslandView.CMD_TOGGLE && !boxy) {
            playFill = new GradientDrawable();
            playFill.setShape(GradientDrawable.OVAL);
            playFill.setColor(0xFFFFFFFF);
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), playFill, null));
            b.setImageTintList(ColorStateList.valueOf(0xFF111114));
        }
        if (command != null) {
            int cmd = command;
            b.setOnClickListener(v -> {
                IslandService s = IslandService.get();
                if (s != null) s.onMediaCommand(cmd);
                v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            });
        }
        return b;
    }

    private TextView text(float size, Typeface tf, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * size);
        t.setTypeface(tf);
        t.setTextColor(color);
        return t;
    }

    private TextView styled(int style, float size) {
        TextView t = new TextView(getContext(), null, 0, style);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u * size);
        return t;
    }

    // ------------------------------------------------------------------ obsah

    void setClock(CharSequence time, CharSequence date) {
        clock.setText(time);
        clockDate.setText(skin == IslandView.SKIN_RETRO ? date.toString().toUpperCase(Locale.getDefault()) : date);
    }

    void bind(MediaInfo mi) {
        CharSequence song = !TextUtils.isEmpty(mi.title) ? mi.title : mi.appName;
        int acc = accent(mi.accent);
        accentNow = acc;
        if (skin == IslandView.SKIN_RETRO) {
            headerLeft.setText(String.valueOf(mi.appName).toUpperCase(Locale.ROOT));
            headerRight.setText(mi.playing ? "\u25B6 PLAY" : getContext().getString(R.string.lcd_pause));
            String line = (TextUtils.isEmpty(mi.artist) ? "" : mi.artist + " \u2014 ") + song;
            if (!line.contentEquals(lcdTitle.getText())) lcdTitle.setText(line);
        } else {
            headerLeft.setText(mi.appName);
            if (headerIcon != null) headerIcon.setImageDrawable(mi.appIcon);
        }
        if (title != null) {
            title.setText(song);
            artist.setText(mi.artist);
            artist.setVisibility(TextUtils.isEmpty(mi.artist) ? GONE : VISIBLE);
        }
        if (art != null) {
            if (mi.art != null) art.setImageBitmap(mi.art);
            else art.setImageDrawable(mi.appIcon);
        }
        if (vinyl != null) {
            vinyl.setArt(mi.art, mi.accent);
            vinyl.setPlaying(mi.playing);
        }
        if (cassette != null) {
            cassette.setSong(song, mi.artist);
            cassette.setPlaying(mi.playing);
        }
        if (spectrum != null) spectrum.setPlaying(mi.playing);
        if (skin == IslandView.SKIN_DEFAULT && bg == IslandView.BG_BLUR && mi.art != blurSource) {
            blurSource = mi.art;
            blurArt = null;
            if (mi.art != null) {
                try {
                    Bitmap m = Bitmap.createScaledBitmap(mi.art, 48, 48, true);
                    blurArt = Bitmap.createScaledBitmap(m, 12, 12, true);
                } catch (RuntimeException ignored) {
                }
            }
        }
        play.setImageResource(mi.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getContext().getString(mi.playing ? R.string.standby_pause : R.string.standby_play));
        if (playFill != null) playFill.setColor(light(acc));
        progress.setColor(skin == IslandView.SKIN_RETRO ? RETRO_GREEN
                : skin == IslandView.SKIN_CASSETTE ? CASSETTE_ORANGE : acc);
        progress.setPlaying(mi.playing);
        progress.setSeekEnabled(mi.canSeek && mi.duration > 0);
        MediaInfo.Custom c1 = mi.custom.size() > 0 ? mi.custom.get(0) : null;
        MediaInfo.Custom c2 = mi.custom.size() > 1 ? mi.custom.get(1) : null;
        bindCustom(custom1, c1, c1 != null);
        bindCustom(custom2, c2, c1 != null);
        position(mi);
        updateShader();
        invalidate();
    }

    private void bindCustom(ImageButton b, MediaInfo.Custom c, boolean holdPlace) {
        if (c == null) {
            b.setOnClickListener(null);
            b.setVisibility(holdPlace ? INVISIBLE : GONE);
            return;
        }
        Drawable.ConstantState cs = c.icon != null ? c.icon.getConstantState() : null;
        b.setImageDrawable(cs != null ? cs.newDrawable().mutate() : c.icon);
        b.setAlpha(c.dim ? 0.45f : 1f);
        b.setContentDescription(c.name);
        b.setOnClickListener(v -> {
            IslandService s = IslandService.get();
            if (s != null) s.onMediaCustom(c);
        });
        b.setVisibility(VISIBLE);
    }

    void position(MediaInfo mi) {
        long pos = mi.currentPosition();
        float f = mi.duration > 0 ? pos / (float) mi.duration : 0f;
        progress.setProgress(f);
        elapsed.setText(Ui.time(pos));
        remaining.setText(mi.duration > 0 ? "\u2212" + Ui.time(mi.duration - pos) : "");
        if (lcdTime != null) lcdTime.setText(Ui.time(pos));
        if (cassette != null) cassette.setProgress(f);
        if (vinyl != null) vinyl.setProgress(f);
    }

    /** Barva přehrávače podle volby v Přehrávači: obal alba, tapeta, bílá, nebo vlastní. */
    private int accent(int art) {
        if (colorMode == IslandView.COLOR_WHITE) return Color.WHITE;
        if (colorMode == IslandView.COLOR_CUSTOM) {
            return 0xFF000000 | IslandGlow.SWATCHES[Math.max(0, Math.min(IslandGlow.SWATCHES.length - 1, customColor))];
        }
        if (colorMode == IslandView.COLOR_WALLPAPER) return getContext().getColor(android.R.color.system_accent1_200);
        return art;
    }

    /** Tmavou barvu obalu zesvětlit, ať je tlačítko na černé vidět (stejně jako časová osa). */
    private static int light(int color) {
        if (color == 0) color = Color.WHITE;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.min(hsv[1], 0.55f);
        hsv[2] = Math.max(hsv[2], 0.92f);
        return Color.HSVToColor(hsv);
    }

    // ------------------------------------------------------------------ pozadí

    private Shader bgShader;
    private int shaderColor;

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        bgShader = null;
        updateShader();
    }

    /** Přechod pozadí: podle skinu, nebo u „Barvy“ podle barvy přehrávače (mění se s písničkou). */
    private void updateShader() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (skin != IslandView.SKIN_DEFAULT) {
            if (bgShader != null) return;
            // Retro = šedý kov, Kazeta = tmavý plast magnetofonu, Deska = ořechové dřevo gramofonu.
            int top = skin == IslandView.SKIN_RETRO ? 0xFF3A3E44 : skin == IslandView.SKIN_CASSETTE ? 0xFF2B2B31 : 0xFF3B2A1E;
            int bottom = skin == IslandView.SKIN_RETRO ? 0xFF141619 : skin == IslandView.SKIN_CASSETTE ? 0xFF101013 : 0xFF150E09;
            bgShader = new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP);
        } else if (bg == IslandView.BG_COLOR && (bgShader == null || shaderColor != accentNow)) {
            int c = accentNow;
            shaderColor = c;
            int top = Color.rgb(Math.round(Color.red(c) * 0.5f), Math.round(Color.green(c) * 0.5f),
                    Math.round(Color.blue(c) * 0.5f));
            bgShader = new LinearGradient(0, 0, w, h, top, 0xFF000000, Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        bgPaint.setShader(null);
        bgPaint.setAlpha(255);
        if (skin == IslandView.SKIN_DEFAULT && bg == IslandView.BG_BLUR && blurArt != null) {
            float scale = Math.max(w / (float) blurArt.getWidth(), h / (float) blurArt.getHeight());
            bgMatrix.setScale(scale, scale);
            bgMatrix.postTranslate(w / 2f - blurArt.getWidth() * scale / 2f, h / 2f - blurArt.getHeight() * scale / 2f);
            canvas.drawBitmap(blurArt, bgMatrix, bgPaint);
            bgPaint.setColor(0x99000000);   // ztmavit, ať je text čitelný
            canvas.drawRect(0, 0, w, h, bgPaint);
        } else if (bgShader != null && (skin != IslandView.SKIN_DEFAULT || bg == IslandView.BG_COLOR)) {
            bgPaint.setShader(bgShader);
            canvas.drawRect(0, 0, w, h, bgPaint);
        }
    }
}
