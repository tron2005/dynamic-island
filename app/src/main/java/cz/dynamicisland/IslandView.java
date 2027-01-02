package cz.dynamicisland;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.view.ContextThemeWrapper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.Chronometer;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Date;
import java.util.EnumMap;
import java.util.Map;

/**
 * Samotný ostrůvek: černá „pilulka“ soustředná s kamerou, která se pružinou přetváří
 * mezi stavy (kruh kolem kamery → kompaktní → rozbalený) a odhaluje obsah.
 *
 * Vykreslovací okno začíná v levém horním rohu displeje, takže souřadnice view jsou
 * souřadnice displeje a pilulka je vždy na (centerX, topY).
 */
public class IslandView extends ViewGroup {

    public enum Mode {
        HIDDEN, IDLE, CALIBRATE, MEDIA_COMPACT, CALL_COMPACT, LIVE_COMPACT, CHARGING, STATUS, VOLUME,
        MEDIA_EXPANDED, LIVE_EXPANDED, NOTIFICATION, CALL_INCOMING, DAY;

        boolean isExpanded() {
            return this == MEDIA_EXPANDED || this == LIVE_EXPANDED || this == NOTIFICATION || this == CALL_INCOMING
                    || this == DAY;
        }

        boolean isTouchable() {
            return this != HIDDEN && this != IDLE && this != CALIBRATE;
        }
    }

    public interface Host {
        /** Výška vykreslovacího okna (to je vždy přes celou šířku displeje a nikdy se vodorovně nehýbe). */
        void onRenderHeight(int height);

        /** Vibrace při dotyku: služba ví, jestli je zapnutá a jak silná. */
        void onIslandHaptic(int constant);

        /** Oblast neviditelného dotykového okna v souřadnicích displeje. */
        void onTouchBounds(int left, int top, int width, int height, boolean touchable);

        void onIslandTap(Mode mode);

        void onIslandLongPress(Mode mode);

        void onIslandSwipe(Mode mode, boolean up);

        /** Dvojité klepnutí – hlásí se jen na prázdném ostrůvku s nastaveným gestem. */
        void onIslandDoubleTap(Mode mode);

        /** Švih do strany (doleva = další skladba). */
        void onIslandSwipeSide(Mode mode, boolean toLeft);

        void onOutsideTouch(Mode mode);

        void onUserInteraction(Mode mode);

        /** Přehled dne: klepnutí na událost nebo budík (null = „a další“, otevřít kalendář) a na čekající oznámení. */
        void onDayItem(DayInfo.Item item);

        void onDayNotifications();

        void onMediaCommand(int command);

        void onMediaSeek(float fraction);

        /** Tah po proužku hlasitosti (0–1). */
        void onVolumeSeek(float fraction);

        /** Vlastní tlačítko hudební aplikace (oblíbit, náhodně…). */
        void onMediaCustom(MediaInfo.Custom action);

        void onNotificationAction(int index);

        void onLiveAction(int index);

        void onCallAction(boolean answer);
    }

    public static final int CMD_PREV = 0, CMD_TOGGLE = 1, CMD_NEXT = 2;

    private final Host host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean calibrationTint, seekGesture;
    private final RectF pill = new RectF();
    private final DecelerateInterpolator decel = new DecelerateInterpolator(1.6f);
    private final SpringInterpolator springBouncy = new SpringInterpolator(0.7f);
    private final SpringInterpolator springSoft = new SpringInterpolator(0.92f);
    /** Styl rozbalení „S odskokem“: pružina s výraznějším překmitem. */
    private final SpringInterpolator springExtra = new SpringInterpolator(0.55f);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF edgeRect = new RectF();
    private final GestureDetector tapDetector, flingDetector;

    // Geometrie (px, souřadnice okna = souřadnice displeje ve svislém směru).
    private float centerX = 0f, topY = 0f, baseH = 1f, cornerMax = 1f;
    private int expandedW = 1, compactSide = 1, chargingSide = 1;
    private final int margin;

    // Animovaný stav pilulky.
    private float curW, curH, curR, curA;
    private float fromW, fromH, fromR, fromA, toW, toH, toR, toA;
    private ValueAnimator anim;
    /** Animovaný lem kolem ostrůvku (Thor, Neon, Duha). */
    private final IslandGlow glow;
    private Mode mode = Mode.HIDDEN;
    /** Zobrazené oznámení: kdy přišlo a kolikáté je ve frontě. */
    private long nPosted;
    private int nPosition = 1, nTotal = 1;
    private final Runnable nTimeTick = () -> {
        if (getMode() == Mode.NOTIFICATION) showNotificationTime();
    };
    private int lastRenderH = -1;
    private final int[] lastTouch = {Integer.MIN_VALUE, 0, 0, 0, -1};

    private final Map<Mode, View> content = new EnumMap<>(Mode.class);
    private final Map<Mode, int[]> sizes = new EnumMap<>(Mode.class);

    // Obsah jednotlivých stavů.
    private final View mediaCompact, mediaExpanded, notification, charging, callCompact, callIncoming;
    private final View calibrate, liveCompact, liveExpanded, status;
    private final ImageView calArt;
    private final EqualizerView calEq;
    private final ImageView lcIcon;
    private final android.widget.Chronometer lcChrono, lcChronoLeft;
    /** Trénink s běžícím časem: čas vlevo u ikony (při rozdělení na dvě aktivity se nevejde). */
    private boolean liveSportTime;
    private TextView leStats;
    private final TextView lcValue;
    private final RingView lcRing;
    private final View leHeader;
    private final ImageView leHeaderIcon, leIcon;
    private final android.widget.Chronometer leHeaderChrono;
    private final TextView leHeaderLeft, leHeaderRight, leTitle, leText;
    private final ProgressView leProgress;
    private final LinearLayout leActions;
    private final ImageView stIcon;
    private final TextView stLabel, stValue;
    private final ImageView mcArt;
    private final EqualizerView mcEq;
    private final View meHeader;
    private final ImageView meArt, meHeaderIcon;
    private final TextView meHeaderLeft, meTitle, meArtist, meElapsed, meRemaining;
    private final EqualizerView meEq;
    private final ProgressView meProgress;
    private final ImageButton mePlay;
    private final ImageView meArtLogo;
    private final ImageButton meCustom1, meCustom2;
    private final View volume;
    private final ImageView volIcon;
    private final ProgressView volBar;
    /** Ukazovat vlastní tlačítka hudební aplikace. */
    private boolean appActions = true;

    // Skiny rozbaleného přehrávače a úpravy výchozího vzhledu.
    public static final int SKIN_DEFAULT = 0, SKIN_RETRO = 1, SKIN_CASSETTE = 2, SKIN_VINYL = 3, SKIN_COUNT = 4;
    public static final int SHAPE_ROUNDED = 0, SHAPE_CIRCLE = 1, SHAPE_COOKIE = 2, SHAPE_FLOWER = 3;
    public static final int BG_BLACK = 0, BG_BLUR = 1, BG_COLOR = 2;
    private static final int RETRO_GREEN = 0xFF46FF6E, CASSETTE_ORANGE = 0xFFF08A2C;
    /** Rozbalený přehrávač pro každý skin kromě výchozího (index = číslo skinu). */
    private final SkinPanel[] skinPanels = new SkinPanel[SKIN_COUNT];
    /** Točící se malá deska (skin Deska): pootočí se v každém společném snímku (FrameClock, 25× za sekundu), ne při každém obnovení displeje. */
    private boolean spinning;
    private float spinBase;
    private long spinStart;
    private final Runnable spinTick = new Runnable() {
        @Override
        public void run() {
            if (spinning) mcArt.setRotation((spinBase + (SystemClock.uptimeMillis() - spinStart) * 0.1f) % 360f);
        }
    };
    /** Po každém vykreslení naplánovat další pootočení; při zhasnutém displeji se nekreslí, a tak se točení zastaví. */
    private final android.view.ViewTreeObserver.OnDrawListener spinOnDraw = () -> {
        if (spinning) FrameClock.run(spinTick);
    };
    private int skin = SKIN_DEFAULT, artShape = SHAPE_ROUNDED, playerBg = BG_BLACK;
    private boolean artLogo;
    /** Vpravo v malém ostrůvku: sloupce, vlna, tečky (EqualizerView.STYLE_*), název skladby, nebo nic. */
    static final int VIZ_BARS = 0, VIZ_WAVE = 1, VIZ_DOTS = 2, VIZ_TITLE = 3, VIZ_NONE = 4;
    /** Barva přehrávače: podle obalu alba, podle tapety, bílá. */
    static final int COLOR_ART = 0, COLOR_WALLPAPER = 1, COLOR_WHITE = 2, COLOR_CUSTOM = 3;
    private int viz = VIZ_BARS, playerColor = COLOR_ART, playerCustom;
    private boolean straightTimeline;
    private TextView mcTitle;
    private MediaInfo boundMedia;
    /** Zmenšený obal alba – roztažený přes ostrůvek dává měkké rozmazané pozadí. */
    private android.graphics.Bitmap blurArt;
    private android.graphics.Bitmap blurSource;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Matrix bgMatrix = new android.graphics.Matrix();
    private final View day, dHeader;
    private final TextView dDate, dLevel, dTime, dNote, dNotifText;
    private final BatteryView dBattery;
    private final DayLineView dLine;
    private final LinearLayout dAllDay, dRows, dNotifs, dNotifIcons;
    private final View nHeader;
    private final ImageView nHeaderIcon, nIcon;
    private final TextView nHeaderLeft, nHeaderRight, nTitle, nText;
    private final LinearLayout nActions;
    private final ImageView ccIcon;
    private final Chronometer ccChrono;
    private final View ciHeader;
    private final ImageView ciAvatar;
    private final TextView ciHeaderLeft, ciHeaderRight, ciName, ciSub;
    private final ImageView chBolt;
    private final TextView chLabel, chLevel;
    private final BatteryView chBattery;

    public IslandView(Context context, Host host) {
        super(context);
        this.host = host;
        margin = dp(12);
        paint.setColor(Color.BLACK);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(1.25f * getResources().getDisplayMetrics().density);
        edgePaint.setColor(Color.WHITE);
        setOutlineAmbientShadowColor(Color.BLACK);
        setOutlineSpotShadowColor(Color.BLACK);
        int accent = context.getColor(android.R.color.system_accent1_300);
        calFill.setColor((accent & 0x00FFFFFF) | 0x4D000000);
        calStroke.setColor(accent);
        calStroke.setStyle(Paint.Style.STROKE);
        calStroke.setStrokeWidth(dp(2));
        setWillNotDraw(false);
        glow = new IslandGlow(this, getResources().getDisplayMetrics().density);
        setClipChildren(true);

        LayoutInflater inf = LayoutInflater.from(
                new ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault));
        mediaCompact = add(inf, R.layout.island_media_compact, Mode.MEDIA_COMPACT);
        mediaExpanded = add(inf, R.layout.island_media_expanded, Mode.MEDIA_EXPANDED);
        skinPanels[SKIN_RETRO] = new SkinPanel(inf, R.layout.island_media_retro, SKIN_RETRO);
        skinPanels[SKIN_CASSETTE] = new SkinPanel(inf, R.layout.island_media_cassette, SKIN_CASSETTE);
        skinPanels[SKIN_VINYL] = new SkinPanel(inf, R.layout.island_media_vinyl, SKIN_VINYL);
        addLyrics((ViewGroup) mediaExpanded);
        for (SkinPanel p : skinPanels) if (p != null) addLyrics((ViewGroup) p.root);
        notification = add(inf, R.layout.island_notification, Mode.NOTIFICATION);
        charging = add(inf, R.layout.island_charging, Mode.CHARGING);
        callCompact = add(inf, R.layout.island_call_compact, Mode.CALL_COMPACT);
        callIncoming = add(inf, R.layout.island_call_incoming, Mode.CALL_INCOMING);
        calibrate = add(inf, R.layout.island_media_compact, Mode.CALIBRATE);
        liveCompact = add(inf, R.layout.island_live_compact, Mode.LIVE_COMPACT);
        liveExpanded = add(inf, R.layout.island_live_expanded, Mode.LIVE_EXPANDED);
        status = add(inf, R.layout.island_status, Mode.STATUS);
        volume = add(inf, R.layout.island_volume, Mode.VOLUME);
        day = add(inf, R.layout.island_day, Mode.DAY);
        dHeader = day.findViewById(R.id.header);
        dDate = day.findViewById(R.id.date);
        dLevel = day.findViewById(R.id.level);
        dBattery = day.findViewById(R.id.battery);
        dTime = day.findViewById(R.id.time);
        dNote = day.findViewById(R.id.note);
        dLine = day.findViewById(R.id.line);
        dAllDay = day.findViewById(R.id.all_day);
        dRows = day.findViewById(R.id.rows);
        dNotifs = day.findViewById(R.id.notifs);
        dNotifIcons = day.findViewById(R.id.notif_icons);
        dNotifText = day.findViewById(R.id.notif_text);
        dNotifs.setOnClickListener(v -> host.onDayNotifications());

        calArt = calibrate.findViewById(R.id.art);
        calEq = calibrate.findViewById(R.id.eq);
        calEq.setPlaying(true);

        lcIcon = liveCompact.findViewById(R.id.icon);
        lcChrono = liveCompact.findViewById(R.id.chrono);
        lcChronoLeft = liveCompact.findViewById(R.id.chrono_left);
        lcValue = liveCompact.findViewById(R.id.value);
        lcRing = liveCompact.findViewById(R.id.ring);

        leHeader = liveExpanded.findViewById(R.id.header);
        leHeaderIcon = liveExpanded.findViewById(R.id.header_icon);
        leHeaderLeft = liveExpanded.findViewById(R.id.header_left);
        leHeaderRight = liveExpanded.findViewById(R.id.header_right);
        leHeaderChrono = liveExpanded.findViewById(R.id.header_chrono);
        leIcon = liveExpanded.findViewById(R.id.icon);
        leTitle = liveExpanded.findViewById(R.id.title);
        leText = liveExpanded.findViewById(R.id.text);
        leStats = liveExpanded.findViewById(R.id.stats);
        leProgress = liveExpanded.findViewById(R.id.progress);
        leProgress.setSeekEnabled(false);
        leActions = liveExpanded.findViewById(R.id.actions);

        stIcon = status.findViewById(R.id.icon);
        stLabel = status.findViewById(R.id.label);
        stValue = status.findViewById(R.id.value);

        mcArt = mediaCompact.findViewById(R.id.art);
        mcEq = mediaCompact.findViewById(R.id.eq);
        mcTitle = mediaCompact.findViewById(R.id.title);

        meHeader = mediaExpanded.findViewById(R.id.header);
        meHeaderIcon = mediaExpanded.findViewById(R.id.header_icon);
        meHeaderLeft = mediaExpanded.findViewById(R.id.header_left);
        meEq = mediaExpanded.findViewById(R.id.eq);
        meArt = mediaExpanded.findViewById(R.id.art);
        meTitle = mediaExpanded.findViewById(R.id.title);
        meArtist = mediaExpanded.findViewById(R.id.artist);
        meElapsed = mediaExpanded.findViewById(R.id.elapsed);
        meRemaining = mediaExpanded.findViewById(R.id.remaining);
        meProgress = mediaExpanded.findViewById(R.id.progress);
        mePlay = mediaExpanded.findViewById(R.id.play);
        meArtLogo = mediaExpanded.findViewById(R.id.art_logo);
        volIcon = volume.findViewById(R.id.icon);
        volBar = volume.findViewById(R.id.bar);
        volBar.setColor(0xFFFFFFFF);
        volBar.setLiveSeek(true);
        volBar.setOnSeekListener(host::onVolumeSeek);
        meCustom1 = mediaExpanded.findViewById(R.id.custom1);
        meCustom2 = mediaExpanded.findViewById(R.id.custom2);
        Ui.circle(meArtLogo);

        Ui.round(meArt, dp(12));
        mediaExpanded.findViewById(R.id.prev).setOnClickListener(v -> host.onMediaCommand(CMD_PREV));
        mediaExpanded.findViewById(R.id.next).setOnClickListener(v -> host.onMediaCommand(CMD_NEXT));
        mePlay.setOnClickListener(v -> host.onMediaCommand(CMD_TOGGLE));
        meProgress.setOnSeekListener(host::onMediaSeek);
        meProgress.setWavy(true);

        nHeader = notification.findViewById(R.id.header);
        nHeaderIcon = notification.findViewById(R.id.header_icon);
        nHeaderLeft = notification.findViewById(R.id.header_left);
        nHeaderRight = notification.findViewById(R.id.header_right);
        nIcon = notification.findViewById(R.id.icon);
        nTitle = notification.findViewById(R.id.title);
        nText = notification.findViewById(R.id.text);
        nPicture = notification.findViewById(R.id.picture);
        Ui.round(nPicture, dp(14));
        nActions = notification.findViewById(R.id.actions);

        ccIcon = callCompact.findViewById(R.id.icon);
        ccChrono = callCompact.findViewById(R.id.chrono);

        ciHeader = callIncoming.findViewById(R.id.header);
        ciHeaderLeft = callIncoming.findViewById(R.id.header_left);
        ciHeaderRight = callIncoming.findViewById(R.id.header_right);
        ciAvatar = callIncoming.findViewById(R.id.avatar);
        ciName = callIncoming.findViewById(R.id.name);
        ciSub = callIncoming.findViewById(R.id.subtitle);
        Ui.circle(ciAvatar);
        callIncoming.findViewById(R.id.answer).setOnClickListener(v -> host.onCallAction(true));
        callIncoming.findViewById(R.id.decline).setOnClickListener(v -> host.onCallAction(false));

        chBolt = charging.findViewById(R.id.bolt);
        chLabel = charging.findViewById(R.id.label);
        chLevel = charging.findViewById(R.id.level);
        chBattery = charging.findViewById(R.id.battery);

        // Obsah se ořezává tvarem pilulky (vyhlazené hrany díky outline clippingu).
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                float cx = centerX;
                o.setRoundRect(Math.round(cx - curW / 2f), Math.round(topY),
                        Math.round(cx + curW / 2f), Math.round(topY + curH), currentRadius());
            }
        });
        setClipToOutline(true);
        setAlpha(0f);

        tapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (doubleTapArmed()) return true;   // počkat, jestli nepřijde druhé klepnutí
                performClick();
                host.onIslandTap(touchMode(e.getX()));
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!doubleTapArmed()) return false;
                performClick();
                host.onIslandTap(touchMode(e.getX()));
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!doubleTapArmed()) return false;
                host.onIslandHaptic(HapticFeedbackConstants.CONTEXT_CLICK);
                host.onIslandDoubleTap(mode);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                host.onIslandHaptic(HapticFeedbackConstants.LONG_PRESS);
                host.onIslandLongPress(touchMode(e.getX()));
            }
        });
        final float minFling = dp(350);
        flingDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (mode == Mode.NOTIFICATION) {
                    float dx = e2.getRawX() - downX, dy = e2.getRawY() - downY;
                    if (pulled == null || Math.hypot(vx, vy) < minFling) return false;
                    if (vx * dx + vy * dy <= 0) return true;    // švih zpátky = uživatel si to rozmyslel
                    return throwAway(dx, dy, dp(12), dp(16));
                }
                if (Math.abs(vy) > Math.abs(vx) && Math.abs(vy) > minFling) {
                    host.onIslandSwipe(touchMode(downLocalX), vy < 0);
                    return true;
                }
                if (Math.abs(vx) > Math.abs(vy) * 1.5f && Math.abs(vx) > minFling) {
                    host.onIslandSwipeSide(sideSwipeMode(), vx < 0);
                    return true;
                }
                return false;
            }
        });
        flingDetector.setIsLongpressEnabled(false);
    }

    private View add(LayoutInflater inf, int layout, Mode m) {
        View v = inf.inflate(layout, this, false);
        v.setVisibility(GONE);
        addView(v);
        content.put(m, v);
        return v;
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    public Mode getMode() {
        return mode;
    }

    /** Pro diagnostiku (adb dumpsys): rozměry, průhlednost a dotyková plocha. */
    String debugState() {
        View v = content.get(mode);
        return "ostrůvek " + curW + "x" + curH + " a=" + curA + " to=" + toW + "x" + toH + " a=" + toA
                + " alfa=" + getAlpha() + " měřítko=" + getScaleX() + " obsah=" + (v == null ? "-" : v.getVisibility() + "/" + v.getAlpha())
                + " dotyk=" + java.util.Arrays.toString(lastTouch) + " okno=" + getWidth() + "x" + getHeight()
                + " text aktivity=" + (lcValue.getVisibility() == VISIBLE)
                + (mode == Mode.NOTIFICATION ? " čas=" + nHeaderRight.getText() : "");
    }

    /** Při kalibraci je klidový/náhledový ostrůvek průhledný a obtažený, aby byla vidět kamera. */
    public void setCalibrationTint(boolean on) {
        if (calibrationTint == on) return;
        calibrationTint = on;
        invalidate();
    }

    public void haptic(int constant) {
        performHapticFeedback(constant);
    }

    // ------------------------------------------------------------------ geometrie

    /**
     * @param centerX    střed kamery (px od levého okraje displeje)
     * @param topY       horní hrana pilulky (px od horního okraje displeje)
     * @param baseH      výška pilulky = průměr kamery + okraj
     * @param expandedW  šířka rozbaleného ostrůvku
     * @param compactSide šířka jedné strany kompaktního režimu
     * @param chargingSide šířka jedné strany režimu nabíjení
     * @param cornerMax  maximální poloměr rohů rozbaleného ostrůvku
     */
    public void setGeometry(float centerX, float topY, float baseH, int expandedW, int compactSide, int chargingSide,
                            float cornerMax) {
        this.centerX = centerX;
        this.topY = topY;
        this.baseH = baseH;
        this.expandedW = expandedW;
        this.compactSide = compactSide;
        this.chargingSide = chargingSide;
        this.cornerMax = cornerMax;
        applyMetrics();
        sizes.clear();
        if (anim != null) anim.cancel();
        float[] t = target(mode);
        toW = curW = t[0];
        toH = curH = t[1];
        toR = curR = t[2];
        toA = curA = mode == Mode.HIDDEN ? 0f : 1f;
        setAlpha(curA);
        lastRenderH = -1;
        lastTouch[0] = Integer.MIN_VALUE;
        applyRender(curH, false);
        applyTouch(curW, curH, mode.isTouchable());
        requestLayout();
        invalidateOutline();
        invalidate();
    }

    /** Rozměry obsahu podle velikosti kamery na konkrétním displeji. */
    private void applyMetrics() {
        int bh = Math.round(baseH);
        int inset = Math.max(dp(3), Math.round(bh * 0.15f));
        int art = Math.max(dp(12), bh - 2 * inset);

        Ui.size(mcArt, art, art);
        applyCompactArtShape();
        int eqH = Math.max(dp(8), Math.round(art * 0.6f));
        Ui.size(mcEq, Math.round(eqH * 1.3f), eqH);
        mediaCompact.setPadding(inset, 0, inset + dp(3), 0);
        Ui.size(calArt, art, art);
        Ui.round(calArt, art * 0.28f);
        setArt(calArt, null);
        Ui.size(calEq, Math.round(eqH * 1.3f), eqH);
        calibrate.setPadding(inset, 0, inset + dp(3), 0);

        int icon = Math.max(dp(12), Math.round(art * 0.78f));
        Ui.size(ccIcon, icon, icon);
        callCompact.setPadding(inset + dp(4), 0, inset + dp(6), 0);
        Ui.size(chBolt, icon, icon);
        charging.setPadding(inset + dp(3), 0, inset + dp(6), 0);
        Ui.size(lcIcon, icon, icon);
        Ui.size(lcRing, icon, icon);
        liveCompact.setPadding(inset + dp(4), 0, inset + dp(6), 0);
        lcValue.setMaxWidth(Math.max(dp(24), compactSide - inset - dp(8)));
        Ui.size(stIcon, icon, icon);
        status.setPadding(inset + dp(3), 0, inset + dp(6), 0);
        Ui.size(volIcon, icon, icon);
        volume.setPadding(inset + dp(3), 0, inset + dp(8), 0);

        // Horní pás rozbalených stavů je ve výšce kamery; texty se jí musí vyhnout.
        int side = expandedW / 2 - bh / 2 - dp(20) - dp(8);
        for (View header : new View[]{meHeader, nHeader, ciHeader, leHeader, dHeader}) {
            Ui.size(header, ViewGroup.LayoutParams.MATCH_PARENT, bh);
        }
        int leftMax = Math.max(dp(40), side - dp(22));
        meHeaderLeft.setMaxWidth(leftMax);
        for (SkinPanel sp : skinPanels) {
            if (sp == null) continue;
            Ui.size(sp.header, ViewGroup.LayoutParams.MATCH_PARENT, bh);
            sp.headerLeft.setMaxWidth(leftMax);
            sp.headerRight.setMaxWidth(Math.max(dp(40), side));
        }
        nHeaderLeft.setMaxWidth(leftMax);
        dDate.setMaxWidth(Math.max(dp(40), side));
        leHeaderLeft.setMaxWidth(leftMax);
        leHeaderRight.setMaxWidth(Math.max(dp(40), side));
        ciHeaderLeft.setMaxWidth(leftMax);
        nHeaderRight.setMaxWidth(Math.max(dp(40), side));
        ciHeaderRight.setMaxWidth(Math.max(dp(40), side));
    }

    private void measureFor(Mode m) {
        int w, h;
        switch (m) {
            case MEDIA_COMPACT:
            case CALL_COMPACT:
            case LIVE_COMPACT: {
                if (split != null && m == mode) {
                    int side = splitSide();
                    w = even(baseH + 2 * side);
                    h = Math.round(baseH);
                    break;
                }
                // Krátký text vpravo („Zapnuto“, „za 9 min“) se má vejít celý: ostrůvek kvůli němu kousek
                // povyroste. Dlouhé názvy se dál zkrátí, aby ostrůvek nezabral celou lištu.
                int side = compactSide;
                if (mode == Mode.MEDIA_COMPACT && viz == VIZ_TITLE) {
                    int need = textWidth(mcTitle) + mediaCompact.getPaddingRight() + dp(4);
                    side = Math.max(compactSide, Math.min(need, compactSide + dp(48)));
                    mcTitle.setMaxWidth(Math.max(dp(24), side - mediaCompact.getPaddingRight() - dp(4)));
                } else if (lcValue.getVisibility() == VISIBLE) {
                    int need = textWidth(lcValue) + liveCompact.getPaddingRight() + dp(4);
                    side = Math.max(compactSide, Math.min(need, compactSide + dp(40)));
                }
                if (mode == Mode.LIVE_COMPACT && lcChronoLeft.getVisibility() == VISIBLE) {
                    // Trénink: vlevo ikona a čas – ostrůvek se roztáhne tak, aby se vešly obě strany.
                    int left = liveCompact.getPaddingLeft() + lcIcon.getLayoutParams().width + dp(6)
                            + chronoWidth(lcChronoLeft) + dp(4);
                    side = Math.max(side, Math.min(left, compactSide + dp(40)));
                }
                lcValue.setMaxWidth(Math.max(dp(24), side - liveCompact.getPaddingRight() - dp(4)));
                w = even(baseH + 2 * side);
                h = Math.round(baseH);
                break;
            }
            case CALIBRATE:
                w = even(baseH + 2 * compactSide);
                h = Math.round(baseH);
                break;
            case CHARGING: {
                int left = charging.getPaddingLeft() + chBolt.getLayoutParams().width + dp(4);
                int right = textWidth(chLevel) + dp(6) + chBattery.getLayoutParams().width + charging.getPaddingRight();
                int side = sideFor(left + textWidth(chLabel), right);
                chLabel.setMaxWidth(Math.max(dp(24), side - left - dp(6)));
                w = even(baseH + 2 * side);
                h = Math.round(baseH);
                break;
            }
            case STATUS: {
                int left = status.getPaddingLeft() + stIcon.getLayoutParams().width + dp(6);
                int label = stLabel.getVisibility() == GONE ? 0 : textWidth(stLabel);
                int side = sideFor(left + label, textWidth(stValue) + status.getPaddingRight());
                stLabel.setMaxWidth(Math.max(dp(24), side - left - dp(6)));
                stValue.setMaxWidth(Math.max(dp(24), side - status.getPaddingRight() - dp(6)));
                w = even(baseH + 2 * side);
                h = Math.round(baseH);
                break;
            }
            case VOLUME: {
                // Proužek potřebuje místo: strana je o kus širší než malý ostrůvek.
                int side = Math.min(Math.max(compactSide + dp(28), dp(96)), (expandedW - Math.round(baseH)) / 2);
                Ui.size(volBar, Math.max(dp(40), side - volume.getPaddingRight() - dp(10)),
                        ViewGroup.LayoutParams.MATCH_PARENT);
                w = even(baseH + 2 * side);
                h = Math.round(baseH);
                break;
            }
            case MEDIA_EXPANDED:
            case LIVE_EXPANDED:
            case NOTIFICATION:
            case CALL_INCOMING:
            case DAY: {
                View v = content.get(m);
                v.measure(MeasureSpec.makeMeasureSpec(expandedW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                w = expandedW;
                h = Math.max(Math.round(baseH * 2), v.getMeasuredHeight());
                break;
            }
            default:
                w = h = Math.round(baseH);
        }
        sizes.put(m, new int[]{w, h});
    }

    private float[] target(Mode m) {
        int[] s = sizes.get(m);
        if (s == null) {
            measureFor(m);
            s = sizes.get(m);
        }
        float r = m.isExpanded() ? Math.min(cornerMax * cornerScale, s[1] / 2f) : s[1] / 2f;
        return new float[]{s[0], s[1], r};
    }

    // ------------------------------------------------------------------ texty písní

    /** Ve všech vzhledech přehrávače stejně: řádek, který se zpívá, a pod ním další (tlumeně). */
    private final java.util.List<TextView[]> lyricRows = new java.util.ArrayList<>();
    private boolean lyricsShown;

    private void addLyrics(ViewGroup root) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(10), 0, dp(2));
        box.setVisibility(GONE);
        TextView now = new TextView(getContext());
        now.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        now.setTypeface(android.graphics.Typeface.create("google-sans-medium", android.graphics.Typeface.NORMAL));
        now.setTextColor(Color.WHITE);
        now.setGravity(Gravity.CENTER);
        now.setLines(2);   // pevná výška: ostrůvek při střídání řádků necuká
        now.setEllipsize(TextUtils.TruncateAt.END);
        TextView next = new TextView(getContext());
        next.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        next.setTypeface(android.graphics.Typeface.create("google-sans-text", android.graphics.Typeface.NORMAL));
        next.setTextColor(0x80FFFFFF);
        next.setGravity(Gravity.CENTER);
        next.setSingleLine(true);
        next.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(now, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        lyricRows.add(new TextView[]{now, next});
    }

    /**
     * Texty písní pod rozbaleným přehrávačem. {@code now} null = schovat. {@code status} = jen tlumená
     * informace („Hledám text…“), bez dalšího řádku.
     */
    public void setLyrics(CharSequence now, CharSequence next, boolean status) {
        boolean show = now != null;
        for (TextView[] row : lyricRows) {
            if (show) {
                if (!TextUtils.equals(row[0].getText(), now)) row[0].setText(now);
                CharSequence n = status ? "" : next;
                if (!TextUtils.equals(row[1].getText(), n)) row[1].setText(n);
                row[0].setTextColor(status ? 0x80FFFFFF : Color.WHITE);
            }
            View box = (View) row[0].getParent();
            int vis = show ? VISIBLE : GONE;
            if (box.getVisibility() != vis) box.setVisibility(vis);
        }
        if (show != lyricsShown) {
            lyricsShown = show;
            sizes.remove(Mode.MEDIA_EXPANDED);
            if (mode == Mode.MEDIA_EXPANDED) refreshSize();
        }
    }

    /** Šířka běžícího času: aspoň „00:00“, ať ostrůvek necuká, když se změní počet číslic. */
    private static int chronoWidth(TextView t) {
        int now = textWidth(t);
        CharSequence keep = t.getText();
        t.setText(keep != null && keep.length() > 5 ? "0:00:00" : "00:00");
        int min = textWidth(t);
        t.setText(keep);
        return Math.max(now, min);
    }

    private static int textWidth(TextView t) {
        int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        t.setMaxWidth(Integer.MAX_VALUE);
        t.measure(unspecified, unspecified);
        return t.getMeasuredWidth();
    }

    /**
     * Šířka jedné strany pilulky tak, aby se text vešel vedle kamery a nezajel pod ni.
     * Nejméně výchozí šířka, nejvíc šířka rozbaleného ostrůvku.
     */
    private int sideFor(int leftNeed, int rightNeed) {
        int side = Math.max(chargingSide, Math.max(leftNeed, rightNeed) + dp(6));
        int max = Math.max(chargingSide, (expandedW - Math.round(baseH)) / 2);
        return Math.min(side, max);
    }

    private static int even(float v) {
        int i = (int) Math.ceil(v);
        return (i % 2 == 0) ? i : i + 1;
    }

    private float currentRadius() {
        return Math.max(0f, Math.min(curR, Math.min(curW, curH) / 2f));
    }

    /**
     * Vykreslovací okno je přes celou šířku displeje a ukotvené nahoře, mění se jen jeho výška
     * (dolů). Obsah se proto při změně okna nikdy neposune do strany. Během animace je o rezervu
     * vyšší kvůli překmitu pružiny.
     */
    private void applyRender(float h, boolean animating) {
        int pad = animating ? margin : dp(2);
        if (hasShadow()) pad = Math.max(pad, dp(SHADOW_DP + 10));
        int wh = Math.max(1, (int) Math.ceil(topY + h + pad));
        if (wh == lastRenderH) return;
        lastRenderH = wh;
        host.onRenderHeight(wh);
    }

    /**
     * Dotyky chytá samostatné průhledné okno přesně velikosti cílového ostrůvku, takže zbytek
     * stavového řádku (stažení lišty) zůstává normálně ovladatelný.
     */
    private void applyTouch(float w, float h, boolean touchable) {
        if (emptyTouchNow()) {
            // Prázdný ostrůvek s vlastními gesty: neviditelná plocha kolem kamery, o kousek větší než kruh.
            float[] t = target(Mode.IDLE);
            w = Math.max(t[0] + dp(28), dp(76));
            h = t[1] + dp(8);
            touchable = true;
        }
        int left = Math.round(centerX - w / 2f);
        int width = Math.max(1, Math.round(w));
        int height = Math.max(1, (int) Math.ceil(topY + h));
        int t = touchable ? 1 : 0;
        if (lastTouch[0] == left && lastTouch[1] == width && lastTouch[2] == height && lastTouch[4] == t) return;
        lastTouch[0] = left;
        lastTouch[1] = width;
        lastTouch[2] = height;
        lastTouch[4] = t;
        host.onTouchBounds(left, 0, width, height, touchable);
    }

    // ------------------------------------------------------------------ přechody

    public void setMode(Mode m) {
        setMode(m, null);
    }

    /**
     * Stav ostrůvku; {@code second} je druhá aktivita, která se ukáže na druhé straně kamery
     * (jen když jsou obě malé: hudba, hovor, živá aktivita).
     */
    public void setMode(Mode m, Mode second) {
        if (second != null && (second == m || !compactMode(m) || !compactMode(second))) second = null;
        if (m == mode && second == split) return;
        Mode old = mode;
        Mode oldSplit = split;
        mode = m;
        split = second;
        applySplitLayout();
        if (old == Mode.MEDIA_COMPACT || m == Mode.MEDIA_COMPACT
                || oldSplit == Mode.MEDIA_COMPACT || second == Mode.MEDIA_COMPACT) {
            updateCompactSpin(boundMedia != null && boundMedia.playing);
        }
        View oldMain = content.get(old), oldSecond = oldSplit != null ? content.get(oldSplit) : null;
        View nv = content.get(m), newSecond = second != null ? content.get(second) : null;
        // Co zůstává vidět (třeba hudba, která byla druhá a teď je hlavní), se znovu nevynořuje.
        if (oldMain != null && oldMain != nv && oldMain != newSecond) hideContent(oldMain);
        if (oldSecond != null && oldSecond != nv && oldSecond != newSecond) hideContent(oldSecond);
        if (nv != null) {
            measureFor(m);
            if (nv != oldMain && nv != oldSecond) showContent(nv, m.isExpanded() ? 110 : 70);
        }
        if (newSecond != null && newSecond != oldMain && newSecond != oldSecond) showContent(newSecond, 70);
        if (old == Mode.HIDDEN && curA < 0.05f) {
            // Vynoř se z kamery.
            curW = curH = baseH;
            curR = baseH / 2f;
        }
        float[] t = target(m);
        boolean grow = t[0] * t[1] > curW * curH + 1f;
        animateTo(t[0], t[1], t[2], m == Mode.HIDDEN ? 0f : 1f, grow);
        requestLayout();
    }

    /** Kam ostrůvek míří (konec animace): left, top, right, bottom v souřadnicích displeje. */
    public float[] targetBounds() {
        return new float[]{centerX - toW / 2f, topY, centerX + toW / 2f, topY + toH};
    }

    /** Obsah aktuálního stavu se změnil – přeměř a případně dorovnej velikost. */
    public void refreshSize() {
        if (mode == Mode.HIDDEN || mode == Mode.IDLE) return;
        measureFor(mode);
        float[] t = target(mode);
        if (Math.abs(t[0] - toW) > 0.5f || Math.abs(t[1] - toH) > 0.5f) {
            animateTo(t[0], t[1], t[2], 1f, t[1] > toH);
        }
        requestLayout();
    }

    /** Znovu přehraje odhalení obsahu (např. nové oznámení nahrazuje předchozí). */
    public void replayContent() {
        View v = content.get(mode);
        if (v != null) showContent(v, 0);
    }

    private void animateTo(float w, float h, float r, float a, boolean grow) {
        if (anim != null) anim.cancel();
        fromW = curW;
        fromH = curH;
        fromR = curR;
        fromA = curA;
        toW = w;
        toH = h;
        toR = r;
        toA = a;
        // Během animace je okno vysoké jako větší z obou stavů (+ rezerva na překmit pružiny).
        applyRender(Math.max(fromH, toH) * (motion == MOTION_BOUNCY ? 1.14f : 1.06f), true);
        applyTouch(toW, toH, mode.isTouchable());
        pickFill();

        final long duration = Math.round((grow ? (motion == MOTION_BOUNCY ? 760 : 640) : 460) * speedScale);
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(duration);
        va.setInterpolator(!grow || motion == MOTION_SMOOTH ? springSoft
                : motion == MOTION_BOUNCY ? springExtra : springBouncy);
        va.addUpdateListener(x -> {
            float v = (float) x.getAnimatedValue();
            float lin = Math.min(1f, x.getCurrentPlayTime() / (float) duration);
            curW = Ui.lerp(fromW, toW, v);
            curH = Ui.lerp(fromH, toH, v);
            curR = Ui.lerp(fromR, toR, v);
            float at = toA >= fromA ? Math.min(1f, lin / 0.2f) : Math.max(0f, Math.min(1f, (lin - 0.4f) / 0.4f));
            curA = Ui.lerp(fromA, toA, at);
            setAlpha(curA);
            applyShadow();
            invalidateOutline();
            invalidate();
        });
        va.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                curW = toW;
                curH = toH;
                curR = toR;
                curA = toA;
                setAlpha(curA);
                applyRender(curH, false);
                applyShadow();
                invalidateOutline();
                invalidate();
            }
        });
        anim = va;
        va.start();
    }

    private void showContent(View v, long delay) {
        cancelContentAnim(v);
        if (v == pulled) pulled = null;      // tah skončil, obsah má vlastní animaci
        v.setTranslationX(0);
        v.setTranslationY(0);
        v.setVisibility(VISIBLE);
        v.setAlpha(0f);
        v.setScaleX(0.92f);
        v.setScaleY(0.92f);
        final float blurMax = dp(10);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setStartDelay(delay);
        a.setDuration(300);
        a.setInterpolator(decel);
        a.addUpdateListener(x -> {
            float f = (float) x.getAnimatedValue();
            v.setAlpha(f);
            float s = 0.92f + 0.08f * f;
            v.setScaleX(s);
            v.setScaleY(s);
            float blur = (1f - f) * blurMax;
            v.setRenderEffect(blur > 0.5f ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) : null);
        });
        v.setTag(R.id.tag_anim, a);
        a.start();
    }

    private void hideContent(View v) {
        if (v == null || v.getVisibility() == GONE) return;
        cancelContentAnim(v);
        if (v == pulled) pulled = null;      // tah skončil, obsah má vlastní animaci
        final float startA = v.getAlpha();
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0f);
        a.setDuration(130);
        a.addUpdateListener(x -> {
            float f = (float) x.getAnimatedValue();
            v.setAlpha(startA * f);
            float s = 0.94f + 0.06f * f;
            v.setScaleX(s);
            v.setScaleY(s);
        });
        a.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                v.setVisibility(GONE);
                v.setRenderEffect(null);
            }
        });
        v.setTag(R.id.tag_anim, a);
        a.start();
    }

    private static void cancelContentAnim(View v) {
        Object o = v.getTag(R.id.tag_anim);
        if (o instanceof ValueAnimator) ((ValueAnimator) o).cancel();
        v.setTag(R.id.tag_anim, null);
        v.animate().cancel();                // návrat po nedotaženém tahu
    }

    // ------------------------------------------------------------------ layout & kreslení

    private int[] sizeOf(Mode m) {
        int[] s = sizes.get(m);
        if (s == null) {
            measureFor(m);
            s = sizes.get(m);
        }
        return s;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        for (Map.Entry<Mode, View> e : content.entrySet()) {
            View v = e.getValue();
            if (v.getVisibility() == GONE) continue;
            int[] s = sizeOf(e.getKey() == split ? mode : e.getKey());
            v.measure(MeasureSpec.makeMeasureSpec(s[0], MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(s[1], MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int top = Math.round(topY);
        for (Map.Entry<Mode, View> e : content.entrySet()) {
            View v = e.getValue();
            if (v.getVisibility() == GONE) continue;
            int[] s = sizeOf(e.getKey() == split ? mode : e.getKey());
            int left = Math.round(centerX - s[0] / 2f);
            v.layout(left, top, left + s[0], top + s[1]);
        }
        clipSplit();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnDrawListener(spinOnDraw);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnDrawListener(spinOnDraw);
        FrameClock.cancel(spinTick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (curA <= 0.003f) return;
        float cx = centerX;
        pill.set(cx - curW / 2f, topY, cx + curW / 2f, topY + curH);
        float r = currentRadius();
        if (calibrationTint && (mode == Mode.IDLE || mode == Mode.CALIBRATE)) {
            // Kalibrace: průhledná barevná pilulka, kterou prosvítá skutečná kamera.
            canvas.drawRoundRect(pill, r, r, calFill);
            float in = calStroke.getStrokeWidth() / 2f;
            pill.inset(in, in);
            canvas.drawRoundRect(pill, r - in, r - in, calStroke);
        } else {
            // Průhlednost jen u rozbaleného ostrůvku; malá pilulka kolem kamery zůstává plná.
            // Barva také: malá pilulka zůstává černá jako kamera, barvu dostane až rozbalený ostrůvek.
            float open = Math.max(0f, Math.min(1f, (curH - baseH * 1.2f) / (baseH * 0.8f)));
            paint.setColor(open > 0f ? Ui.blend(Color.BLACK, fillColor, open) : Color.BLACK);
            paint.setAlpha(Math.round(255 * (1f - (1f - fillOpacity) * open)));
            canvas.drawRoundRect(pill, r, r, paint);
            paint.setAlpha(255);
            drawPlayerBackground(canvas, r);
            drawArtGlow(canvas, r);
        }
        super.dispatchDraw(canvas);
        if (hasOutline() && !(calibrationTint && (mode == Mode.IDLE || mode == Mode.CALIBRATE))) {
            float f = edgeFactor();
            if (f > 0.01f) {
                float in = edgePaint.getStrokeWidth() / 2f;
                edgeRect.set(pill);
                edgeRect.inset(in, in);
                edgePaint.setAlpha(Math.round(0x52 * f));
                canvas.drawRoundRect(edgeRect, r - in, r - in, edgePaint);
            }
        }
        // Ve Vzhledu je ostrůvek v kalibraci – lem se kreslí všude kromě průhledného náhledu kamery.
        if (glow.running() && !(calibrationTint && (mode == Mode.IDLE || mode == Mode.CALIBRATE))) {
            glow.draw(canvas, pill, r);
        }
    }

    // ------------------------------------------------------------------ vzhled ostrůvku

    private float cornerScale = 1f, speedScale = 1f, opacity = 1f, textScale = 1f;
    private boolean artGlow;
    private final Paint artGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF artGlowRect = new RectF();
    private android.graphics.BlurMaskFilter artGlowBlur;

    /**
     * Vzhled ostrůvku: zaoblení rozbaleného ostrůvku, rychlost animací, průhlednost pozadí,
     * velikost písma a záře v barvě obalu kolem rozbaleného přehrávače.
     */
    public void setLook(float corners, float speed, float opacity, float text, boolean glowArt) {
        boolean geometry = corners != cornerScale || text != textScale;
        cornerScale = corners;
        speedScale = speed;
        this.opacity = opacity;
        artGlow = glowArt;
        pickFill();
        if (text != textScale) {
            textScale = text;
            scaleText(this);
        }
        if (geometry) {
            sizes.clear();
            refreshSize();
        }
        invalidate();
    }

    public static final int EDGE_NONE = 0, EDGE_OUTLINE = 1, EDGE_SHADOW = 2, EDGE_BOTH = 3;
    public static final int MOTION_SMOOTH = 0, MOTION_DEFAULT = 1, MOTION_BOUNCY = 2;
    public static final int ISLAND_BLACK = 0, ISLAND_GREY = 1, ISLAND_WALLPAPER = 2;
    private static final int SHADOW_DP = 8;
    private int edge = EDGE_NONE, motion = MOTION_DEFAULT, bgDay = ISLAND_BLACK, bgNight = ISLAND_BLACK;
    private boolean nightLook;
    private float opacityNight = 1f;
    /** Noc pro „Jinak v noci“ (hodiny, výchozí od 22 do 7). */
    private int nightFrom = 22, nightTo = 7;
    /** Náhled denního (0) nebo nočního (1) vzhledu do {@link #forcedUntil}; -1 = podle hodin. */
    private int forcedNight = -1;
    private long forcedUntil;
    /** Barva a průhlednost rozbaleného ostrůvku teď (ve dne, nebo v noci). */
    private int fillColor = Color.BLACK;
    private float fillOpacity = 1f;

    /**
     * Obrys a stín, styl rozbalení a barva rozbaleného ostrůvku, v noci (od {@code from} do {@code to}
     * hodin) případně jiná barva a průhlednost.
     */
    public void setLookExtras(int edge, int motion, int bg, boolean night, int bgNight, float opacityNight,
                              int from, int to) {
        nightFrom = from;
        nightTo = to;
        boolean shadowWas = hasShadow();
        this.edge = edge;
        this.motion = motion;
        this.bgDay = bg;
        this.nightLook = night;
        this.bgNight = bgNight;
        this.opacityNight = opacityNight;
        pickFill();
        if (shadowWas != hasShadow()) {
            lastRenderH = -1;
            applyRender(curH, anim != null && anim.isRunning());
        }
        applyShadow();
        invalidate();
    }

    /** Ukázka denního, nebo nočního vzhledu na pár vteřin, ať je zrovna jakákoli denní doba. */
    public void previewDayNight(boolean night) {
        forcedNight = night ? 1 : 0;
        forcedUntil = android.os.SystemClock.uptimeMillis() + 15_000;
        pickFill();
        invalidate();
    }

    private boolean nightNow() {
        if (!nightLook) return false;
        if (forcedNight >= 0 && android.os.SystemClock.uptimeMillis() < forcedUntil) return forcedNight == 1;
        int h = java.time.LocalTime.now().getHour();
        return nightFrom > nightTo ? h >= nightFrom || h < nightTo : h >= nightFrom && h < nightTo;
    }

    /** Vybere barvu a průhlednost pro tuhle chvíli; volá se při každé změně velikosti ostrůvku. */
    private void pickFill() {
        boolean night = nightNow();
        int kind = night ? bgNight : bgDay;
        fillColor = kind == ISLAND_GREY ? 0xFF2C2D31
                : kind == ISLAND_WALLPAPER ? getContext().getColor(android.R.color.system_accent1_900)
                : Color.BLACK;
        fillOpacity = night ? opacityNight : opacity;
    }

    private boolean hasOutline() {
        return edge == EDGE_OUTLINE || edge == EDGE_BOTH;
    }

    private boolean hasShadow() {
        return edge == EDGE_SHADOW || edge == EDGE_BOTH;
    }

    /** Obrys a stín jen kolem ostrůvku s obsahem, ne kolem prázdné pilulky u kamery. */
    private float edgeFactor() {
        int[] idle = sizes.get(Mode.IDLE);
        if (idle == null) return 1f;
        return Math.max(0f, Math.min(1f, (curW - idle[0]) / dp(14)));
    }

    private void applyShadow() {
        float e = hasShadow() ? dp(SHADOW_DP) * edgeFactor() : 0f;
        if (getElevation() != e) setElevation(e);
    }

    public static final int FONT_DEFAULT = 0, FONT_CONDENSED = 1, FONT_SERIF = 2, FONT_MONO = 3;
    /** Písma, která má každý Android (na jiném telefonu se nic neztratí). */
    private static final String[] FONT_FAMILIES = {null, "sans-serif-condensed", "serif", "monospace"};
    private int font = FONT_DEFAULT;

    /** Druh písma všech textů v ostrůvku. */
    public void setFont(int font) {
        if (font < 0 || font >= FONT_FAMILIES.length) font = FONT_DEFAULT;
        if (font == this.font) return;
        this.font = font;
        applyFont(this);
        for (SkinPanel p : skinPanels) {
            if (p != null && p.root.getParent() == null) applyFont(p.root);
        }
        sizes.clear();
        refreshSize();
        invalidate();
    }

    /** Původní písmo si každý text pamatuje (tučnost, kurzíva), ať jde vrátit a nové písmo má stejnou váhu. */
    private void applyFont(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Object o = t.getTag(R.id.orig_typeface);
            android.graphics.Typeface orig = o instanceof android.graphics.Typeface ? (android.graphics.Typeface) o
                    : t.getTypeface() != null ? t.getTypeface() : android.graphics.Typeface.DEFAULT;
            t.setTag(R.id.orig_typeface, orig);
            t.setTypeface(font == FONT_DEFAULT ? orig : android.graphics.Typeface.create(
                    android.graphics.Typeface.create(FONT_FAMILIES[font], android.graphics.Typeface.NORMAL),
                    orig.getWeight() > 0 ? Math.min(1000, orig.getWeight()) : 400, orig.isItalic()));
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) applyFont(g.getChildAt(i));
        }
    }

    /** Velikost písma: původní velikost si každý text pamatuje, ať se zvětšení nesčítá. */
    private void scaleText(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Object o = t.getTag(R.id.orig_text_size);
            float orig = o instanceof Float ? (Float) o : t.getTextSize();
            t.setTag(R.id.orig_text_size, orig);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, orig * textScale);
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scaleText(g.getChildAt(i));
        }
    }

    /**
     * Měkká záře v barvě obalu podél okraje rozbaleného přehrávače. Kreslí se dovnitř:
     * okno ostrůvku je jen o málo větší než ostrůvek, záře vně by se ořízla.
     */
    private void drawArtGlow(Canvas canvas, float r) {
        if (!artGlow || mode != Mode.MEDIA_EXPANDED || boundMedia == null) return;
        View v = content.get(Mode.MEDIA_EXPANDED);
        float a = v == null || v.getVisibility() != VISIBLE ? 0f : v.getAlpha();
        if (a <= 0.01f) return;
        if (artGlowBlur == null) {
            artGlowBlur = new android.graphics.BlurMaskFilter(dp(7), android.graphics.BlurMaskFilter.Blur.NORMAL);
            artGlowPaint.setStyle(Paint.Style.STROKE);
        }
        float w = dp(5);
        artGlowRect.set(pill);
        artGlowRect.inset(w / 2f, w / 2f);
        float rr = Math.max(0f, r - w / 2f);
        artGlowPaint.setStrokeWidth(w);
        artGlowPaint.setMaskFilter(artGlowBlur);
        artGlowPaint.setColor(playerAccent(boundMedia.accent));
        artGlowPaint.setAlpha(Math.round(a * 230));
        canvas.drawRoundRect(artGlowRect, rr, rr, artGlowPaint);
        artGlowPaint.setMaskFilter(null);
        artGlowPaint.setStrokeWidth(dp(1.5f));
        artGlowPaint.setAlpha(Math.round(a * 150));
        canvas.drawRoundRect(artGlowRect, rr, rr, artGlowPaint);
    }

    /** Pozadí rozbaleného přehrávače podle skinu a volby; prolíná se spolu s obsahem. */
    private void drawPlayerBackground(Canvas canvas, float r) {
        if (mode != Mode.MEDIA_EXPANDED) return;
        View v = content.get(Mode.MEDIA_EXPANDED);
        float a = v == null || v.getVisibility() != VISIBLE ? 0f : v.getAlpha();
        if (a <= 0.01f) return;
        bgPaint.setShader(null);
        bgPaint.setAlpha(255);
        int alpha = Math.round(a * 255);
        if (skin != SKIN_DEFAULT) {
            // Retro = šedý kov, Kazeta = tmavý plast magnetofonu, Deska = ořechové dřevo gramofonu.
            int top = skin == SKIN_RETRO ? 0xFF3A3E44 : skin == SKIN_CASSETTE ? 0xFF2B2B31 : 0xFF3B2A1E;
            int bottom = skin == SKIN_RETRO ? 0xFF141619 : skin == SKIN_CASSETTE ? 0xFF101013 : 0xFF150E09;
            bgPaint.setShader(new android.graphics.LinearGradient(0, pill.top, 0, pill.bottom,
                    top, bottom, Shader.TileMode.CLAMP));
            bgPaint.setAlpha(alpha);
            canvas.drawRoundRect(pill, r, r, bgPaint);
        } else if (playerBg == BG_BLUR && blurArt != null) {
            float scale = Math.max(pill.width() / blurArt.getWidth(), pill.height() / blurArt.getHeight());
            bgMatrix.setScale(scale, scale);
            bgMatrix.postTranslate(pill.centerX() - blurArt.getWidth() * scale / 2f,
                    pill.centerY() - blurArt.getHeight() * scale / 2f);
            bgPaint.setAlpha(alpha);
            canvas.drawBitmap(blurArt, bgMatrix, bgPaint);
            bgPaint.setColor(0xFF000000);
            bgPaint.setAlpha(Math.round(a * 0x8C));   // ztmavit, ať je text čitelný
            canvas.drawRoundRect(pill, r, r, bgPaint);
        } else if (playerBg == BG_COLOR && boundMedia != null) {
            int c = playerAccent(boundMedia.accent);
            int top = Color.rgb(Math.round(Color.red(c) * 0.55f), Math.round(Color.green(c) * 0.55f),
                    Math.round(Color.blue(c) * 0.55f));
            bgPaint.setShader(new android.graphics.LinearGradient(pill.left, pill.top, pill.right, pill.bottom,
                    top, 0xFF000000, Shader.TileMode.CLAMP));
            bgPaint.setAlpha(alpha);
            canvas.drawRoundRect(pill, r, r, bgPaint);
        }
    }

    /**
     * Vzhled rozbaleného přehrávače: skin a úpravy výchozího vzhledu (tvar obalu, pozadí, logo).
     * Změna se projeví hned, i u právě otevřeného přehrávače.
     */
    public void setPlayerStyle(int skin, int shape, int bg, boolean logo) {
        if (skin == this.skin && shape == artShape && bg == playerBg && logo == artLogo) return;
        boolean skinChanged = skin != this.skin;
        this.skin = skin;
        artShape = shape;
        playerBg = bg;
        artLogo = logo;
        applyArtShape(meArt, shape, dp(12));
        applyCompactArtShape();
        if (skinChanged) {
            View old = content.get(Mode.MEDIA_EXPANDED);
            View now = skinPanels[skin] != null ? skinPanels[skin].root : mediaExpanded;
            content.put(Mode.MEDIA_EXPANDED, now);
            if (textScale != 1f) scaleText(now);
            if (font != FONT_DEFAULT) applyFont(now);
            sizes.remove(Mode.MEDIA_EXPANDED);
            if (mode == Mode.MEDIA_EXPANDED && old != now) {
                cancelContentAnim(old);
                old.setVisibility(GONE);
                refreshSize();
                showContent(now, 0);
            }
        }
        if (boundMedia != null) bindMedia(boundMedia);
        invalidate();
    }

    private android.animation.ValueAnimator wobbleAnim;

    /**
     * Krátké zavlnění ostrůvku: přišlo něco nového, zatímco už něco ukazuje (jemné „hej, tady“).
     * Pár tlumených kmitů do šířky kolem kamery.
     */
    public void wobble() {
        if (mode == Mode.HIDDEN || curA < 0.5f) return;
        if (wobbleAnim != null) wobbleAnim.cancel();
        setPivotX(centerX);
        setPivotY(topY);
        wobbleAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        wobbleAnim.setDuration(460);
        wobbleAnim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float k = (float) Math.sin(t * Math.PI * 3) * (1f - t);
            wobbleX = 1f + 0.045f * k;
            wobbleY = 1f + 0.025f * k;
            applyScale();
        });
        wobbleAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                wobbleX = wobbleY = 1f;
                applyScale();
            }
        });
        wobbleAnim.start();
    }

    // ------------------------------------------------------------------ dvě aktivity z obou stran kamery

    /** Druhá aktivita na druhé straně kamery (jen u malého ostrůvku), jinak null. */
    private Mode split;
    private final android.graphics.Rect splitClip = new android.graphics.Rect();

    private static boolean compactMode(Mode m) {
        return m == Mode.MEDIA_COMPACT || m == Mode.LIVE_COMPACT || m == Mode.CALL_COMPACT;
    }

    /** Vlevo je hudba (obal alba), bez hudby hovor. */
    private Mode splitLeft() {
        return mode == Mode.MEDIA_COMPACT || split == Mode.MEDIA_COMPACT ? Mode.MEDIA_COMPACT : Mode.CALL_COMPACT;
    }

    /** Vpravo je živá aktivita (ikona a čas), bez ní hovor. */
    private Mode splitRight() {
        return mode == Mode.LIVE_COMPACT || split == Mode.LIVE_COMPACT ? Mode.LIVE_COMPACT : Mode.CALL_COMPACT;
    }

    /** Na kterou aktivitu dotyk míří: při rozdělení podle strany kamery. */
    private Mode touchMode(float x) {
        if (split == null) return mode;
        return x < centerX ? splitLeft() : splitRight();
    }

    /** Švih do strany přepíná skladby, takže při rozdělení patří hudbě. */
    private Mode sideSwipeMode() {
        return split != null && splitLeft() == Mode.MEDIA_COMPACT ? Mode.MEDIA_COMPACT : mode;
    }

    /** Šířka jedné strany rozděleného ostrůvku: vejde se obal nebo ikona s časem. */
    private int splitSide() {
        int icon = lcIcon.getLayoutParams().width, gap = dp(6);
        int callNeed = ccIcon.getLayoutParams().width + gap + textWidth(ccChrono) + dp(4);
        int left = splitLeft() == Mode.MEDIA_COMPACT ? compactSide : callCompact.getPaddingLeft() + callNeed;
        int right;
        if (splitRight() == Mode.LIVE_COMPACT) {
            int info = lcValue.getVisibility() == VISIBLE ? textWidth(lcValue)
                    : lcChrono.getVisibility() == VISIBLE ? textWidth(lcChrono)
                    : lcRing.getVisibility() == VISIBLE ? lcRing.getLayoutParams().width : 0;
            right = liveCompact.getPaddingRight() + (lcIcon.getVisibility() == GONE ? 0 : icon + gap) + info + dp(4);
        } else {
            right = callCompact.getPaddingRight() + callNeed;
        }
        int side = sideFor(left, right);
        lcValue.setMaxWidth(Math.max(dp(24), side - liveCompact.getPaddingRight() - icon - gap - dp(4)));
        return side;
    }

    /**
     * Malé stavy při rozdělení: hovor a živá aktivita mají ikonu a čas u sebe na své straně, hudbě
     * stačí obal (pravá půlka se ořízne v {@link #clipSplit()}).
     */
    private void applySplitLayout() {
        Mode left = split != null ? splitLeft() : null, right = split != null ? splitRight() : null;
        splitRole((ViewGroup) liveCompact, lcIcon, right == Mode.LIVE_COMPACT ? Gravity.END : 0);
        lcChronoLeft.setVisibility(liveSportTime && right != Mode.LIVE_COMPACT ? VISIBLE : GONE);
        splitRole((ViewGroup) callCompact, ccIcon,
                left == Mode.CALL_COMPACT ? Gravity.START : right == Mode.CALL_COMPACT ? Gravity.END : 0);
    }

    private void splitRole(ViewGroup v, View icon, int side) {
        boolean on = side != 0;
        ((android.widget.LinearLayout) v).setGravity(Gravity.CENTER_VERTICAL | (side == Gravity.END ? Gravity.END : Gravity.START));
        for (int i = 0; i < v.getChildCount(); i++) {
            View c = v.getChildAt(i);
            if (c instanceof android.widget.Space) c.setVisibility(on ? GONE : VISIBLE);
        }
        MarginLayoutParams lp = (MarginLayoutParams) icon.getLayoutParams();
        int margin = on ? dp(6) : 0;
        if (lp.getMarginEnd() != margin) {
            lp.setMarginEnd(margin);
            icon.setLayoutParams(lp);
        }
    }

    /** Každá strana ukáže jen svou půlku, ať se obsah obou aktivit nepřekrývá. */
    private void clipSplit() {
        for (Mode m : new Mode[]{Mode.MEDIA_COMPACT, Mode.LIVE_COMPACT, Mode.CALL_COMPACT}) {
            View v = content.get(m);
            if (v == null) continue;
            boolean shown = split != null && (m == mode || m == split);
            if (!shown) {
                if (v.getClipBounds() != null) v.setClipBounds(null);
                continue;
            }
            int half = v.getWidth() / 2;
            if (m == splitLeft()) splitClip.set(0, 0, half, v.getHeight());
            else splitClip.set(half, 0, v.getWidth(), v.getHeight());
            v.setClipBounds(splitClip);
        }
    }

    private float press = 1f, wobbleX = 1f, wobbleY = 1f;
    private boolean pressEffect = true;
    private android.animation.ValueAnimator pressAnim;

    /** Odezva na dotyk: malý ostrůvek se pod prstem jemně zmáčkne a pružně vrátí. */
    public void setPressEffect(boolean on) {
        if (on == pressEffect) return;
        pressEffect = on;
        if (!on) {
            if (pressAnim != null) pressAnim.cancel();
            press = 1f;
            applyScale();
        }
    }

    private void applyScale() {
        setScaleX(press * wobbleX);
        setScaleY(press * wobbleY);
    }

    private static boolean pressable(Mode m) {
        return m == Mode.MEDIA_COMPACT || m == Mode.LIVE_COMPACT || m == Mode.CALL_COMPACT
                || m == Mode.CHARGING || m == Mode.STATUS;
    }

    private void animatePress(boolean down) {
        float target = down ? 0.95f : 1f;
        if (Math.abs(press - target) < 0.001f) return;
        if (pressAnim != null) pressAnim.cancel();
        if (down) {
            setPivotX(centerX);
            setPivotY(topY + curH / 2f);
        }
        pressAnim = android.animation.ValueAnimator.ofFloat(press, target);
        pressAnim.setDuration(down ? 110 : 340);
        pressAnim.setInterpolator(down ? decel : springBouncy);
        pressAnim.addUpdateListener(a -> {
            press = (float) a.getAnimatedValue();
            applyScale();
        });
        pressAnim.start();
    }

    private ImageView nPicture;
    private int notifLines = 3;
    private boolean notifPictures = true;

    /** Oznámení: kolik řádků textu a jestli ukazovat fotky. */
    public void setNotificationStyle(int lines, boolean pictures) {
        notifLines = lines;
        notifPictures = pictures;
    }

    /** Další úpravy přehrávače: co je vpravo v malém ostrůvku, tvar časové osy a barva. */
    public void setPlayerExtras(int viz, boolean straightTimeline, int color, int custom) {
        if (viz == this.viz && straightTimeline == this.straightTimeline && color == playerColor
                && custom == playerCustom) return;
        boolean vizChanged = viz != this.viz;
        this.viz = viz;
        this.straightTimeline = straightTimeline;
        playerColor = color;
        playerCustom = custom;
        meProgress.setWavy(!straightTimeline);
        for (SkinPanel p : skinPanels) {
            if (p != null && p.id == SKIN_VINYL) p.progress.setWavy(!straightTimeline);
        }
        if (boundMedia != null) bindMedia(boundMedia);
        if (vizChanged && mode == Mode.MEDIA_COMPACT) refreshSize();
        invalidate();
    }

    /** Barva přehrávače podle volby: obal alba, tapeta (Material You), bílá, nebo vlastní. */
    private int playerAccent(int art) {
        if (playerColor == COLOR_WHITE) return Color.WHITE;
        if (playerColor == COLOR_CUSTOM) {
            return 0xFF000000 | IslandGlow.SWATCHES[Math.max(0, Math.min(IslandGlow.SWATCHES.length - 1, playerCustom))];
        }
        if (playerColor == COLOR_WALLPAPER) return getContext().getColor(android.R.color.system_accent1_200);
        return art;
    }

    /** Ukazovat vlastní tlačítka hudební aplikace (oblíbit, náhodně…) v rozbaleném přehrávači. */
    public void setAppActions(boolean on) {
        if (on == appActions) return;
        appActions = on;
        if (boundMedia != null) bindMedia(boundMedia);
    }

    /**
     * Naplní dvě místa pro vlastní tlačítka aplikace (první dvě, která aplikace nabízí).
     * @param keepSymmetry jen jedno tlačítko → druhé místo zůstane prázdné, ať je Přehrát uprostřed
     * @return jestli je vidět aspoň jedno
     */
    private boolean bindCustoms(MediaInfo mi, ImageButton b1, ImageButton b2, boolean keepSymmetry) {
        MediaInfo.Custom c1 = appActions && mi.custom.size() > 0 ? mi.custom.get(0) : null;
        MediaInfo.Custom c2 = appActions && mi.custom.size() > 1 ? mi.custom.get(1) : null;
        boolean any = c1 != null;
        bindCustom(b1, c1, any && keepSymmetry);
        bindCustom(b2, c2, any && keepSymmetry);
        return any;
    }

    private void bindCustom(ImageButton b, MediaInfo.Custom c, boolean holdPlace) {
        if (c == null) {
            b.setOnClickListener(null);
            b.setVisibility(holdPlace ? INVISIBLE : GONE);
            return;
        }
        android.graphics.drawable.Drawable.ConstantState cs = c.icon.getConstantState();
        b.setImageDrawable(cs != null ? cs.newDrawable().mutate() : c.icon);
        b.setAlpha(c.dim ? 0.45f : 1f);
        b.setContentDescription(c.name);
        b.setOnClickListener(v -> host.onMediaCustom(c));
        b.setVisibility(VISIBLE);
    }

    private static void setPlayMargin(View play, int margin) {
        MarginLayoutParams lp = (MarginLayoutParams) play.getLayoutParams();
        if (lp.getMarginStart() == margin && lp.getMarginEnd() == margin) return;
        lp.setMarginStart(margin);
        lp.setMarginEnd(margin);
        play.setLayoutParams(lp);
    }

    /** Malý obal v kompaktním přehrávači: Deska = vždy kruh, ostatní skiny zaoblený čtverec, výchozí podle volby. */
    private void applyCompactArtShape() {
        int shape = skin == SKIN_VINYL ? SHAPE_CIRCLE : skin == SKIN_DEFAULT ? artShape : SHAPE_ROUNDED;
        applyArtShape(mcArt, shape, mcArt.getLayoutParams().width * 0.28f);
    }

    private static void applyArtShape(View art, int shape, float corner) {
        if (shape == SHAPE_CIRCLE) Ui.circle(art);
        else if (shape == SHAPE_COOKIE) Ui.shape(art, Ui.SHAPE_COOKIE);
        else if (shape == SHAPE_FLOWER) Ui.shape(art, Ui.SHAPE_FLOWER);
        else Ui.round(art, corner);
    }

    /** U skinu Deska se malý obal při hraní točí; jinak stojí. Mimo malý přehrávač se netočí (šetří baterii). */
    private void updateCompactSpin(boolean playing) {
        boolean spin = skin == SKIN_VINYL && playing && (mode == Mode.MEDIA_COMPACT || split == Mode.MEDIA_COMPACT);
        if (spin) {
            if (!spinning) {
                spinning = true;
                spinBase = mcArt.getRotation();
                spinStart = SystemClock.uptimeMillis();
                FrameClock.run(spinTick);
            }
        } else {
            if (spinning) {
                spinning = false;
                FrameClock.cancel(spinTick);
            }
            if (skin != SKIN_VINYL) mcArt.setRotation(0f);   // u Desky při pauze zůstane natočená, jak byla
        }
    }

    /**
     * Rozbalený přehrávač jednoho skinu (Retro, Kazeta, Deska). Rozvržení mají společná id
     * (header, header_left, header_right, progress, prev, play, next), ostatní prvky jsou volitelné.
     */
    private final class SkinPanel {
        final int id;
        final View root, header;
        final TextView headerLeft, headerRight, title, artist, elapsed, remaining, time;
        final SpectrumView spectrum;
        final CassetteView cassette;
        final VinylView vinyl;
        final ProgressView progress;
        final ImageButton play, custom1, custom2;
        final int playMargin;

        SkinPanel(LayoutInflater inf, int layout, int id) {
            this.id = id;
            root = inf.inflate(layout, IslandView.this, false);
            root.setVisibility(GONE);
            addView(root);
            header = root.findViewById(R.id.header);
            headerLeft = root.findViewById(R.id.header_left);
            headerRight = root.findViewById(R.id.header_right);
            title = root.findViewById(R.id.title);
            artist = root.findViewById(R.id.artist);
            elapsed = root.findViewById(R.id.elapsed);
            remaining = root.findViewById(R.id.remaining);
            time = root.findViewById(R.id.time);
            spectrum = root.findViewById(R.id.spectrum);
            cassette = root.findViewById(R.id.cassette);
            vinyl = root.findViewById(R.id.vinyl);
            progress = root.findViewById(R.id.progress);
            play = root.findViewById(R.id.play);
            custom1 = root.findViewById(R.id.custom1);
            custom2 = root.findViewById(R.id.custom2);
            playMargin = ((MarginLayoutParams) play.getLayoutParams()).getMarginStart();
            if (id == SKIN_RETRO) {
                title.setSelected(true);   // běžící text (marquee) jede jen u „vybraného“ pole
                progress.setColor(RETRO_GREEN);
            } else if (id == SKIN_CASSETTE) {
                progress.setColor(CASSETTE_ORANGE);
            } else {
                progress.setWavy(true);
            }
            progress.setOnSeekListener(host::onMediaSeek);
            root.findViewById(R.id.prev).setOnClickListener(v -> host.onMediaCommand(CMD_PREV));
            root.findViewById(R.id.next).setOnClickListener(v -> host.onMediaCommand(CMD_NEXT));
            play.setOnClickListener(v -> host.onMediaCommand(CMD_TOGGLE));
        }

        void bind(MediaInfo mi) {
            CharSequence song = !TextUtils.isEmpty(mi.title) ? mi.title : mi.appName;
            if (id == SKIN_RETRO) {
                headerLeft.setText(String.valueOf(mi.appName).toUpperCase(java.util.Locale.ROOT));
                headerRight.setText(mi.playing ? "\u25B6 PLAY" : getContext().getString(R.string.lcd_pause));
                String line = (TextUtils.isEmpty(mi.artist) ? "" : mi.artist + " \u2014 ") + song;
                if (!line.contentEquals(title.getText())) title.setText(line);
            } else {
                headerLeft.setText(mi.appName);
                if (title != null) title.setText(song);
            }
            if (artist != null) {
                artist.setText(mi.artist);
                artist.setVisibility(TextUtils.isEmpty(mi.artist) ? GONE : VISIBLE);
            }
            if (spectrum != null) spectrum.setPlaying(mi.playing);
            if (cassette != null) {
                cassette.setSong(song, mi.artist);
                cassette.setPlaying(mi.playing);
            }
            if (vinyl != null) {
                vinyl.setArt(mi.art, mi.accent);
                vinyl.setPlaying(mi.playing);
                progress.setColor(playerAccent(mi.accent));
            }
            play.setImageResource(mi.playing ? R.drawable.ic_pause : R.drawable.ic_play);
            progress.setPlaying(mi.playing);
            progress.setSeekEnabled(mi.canSeek && mi.duration > 0);
            boolean inHeader = custom1.getParent() == header;
            boolean any = bindCustoms(mi, custom1, custom2, !inHeader);
            if (inHeader) {
                headerRight.setVisibility(any ? GONE : VISIBLE);   // Deska: místo „33⅓ ot./min“
            } else {
                setPlayMargin(play, any ? Math.min(playMargin, dp(8)) : playMargin);
            }
        }

        void position(MediaInfo mi) {
            long pos = mi.currentPosition();
            float f = mi.duration > 0 ? pos / (float) mi.duration : 0f;
            progress.setProgress(f);
            if (time != null) time.setText(Ui.time(pos));
            if (elapsed != null) elapsed.setText(Ui.time(pos));
            if (remaining != null) remaining.setText(mi.duration > 0 ? "\u2212" + Ui.time(mi.duration - pos) : "");
            if (cassette != null) cassette.setProgress(f);
            if (vinyl != null) vinyl.setProgress(f);
        }
    }

    private boolean emptyTouch, emptyDoubleTap;

    /**
     * Vlastní gesta na prázdném ostrůvku: {@code touch} = ostrůvek teď nic neukazuje a nějaké gesto je
     * nastavené; {@code doubleTap} = čekat na dvojité klepnutí (jinak se klepnutí hlásí hned).
     */
    public void setEmptyGestures(boolean touch, boolean doubleTap) {
        if (touch == emptyTouch && doubleTap == emptyDoubleTap) return;
        emptyTouch = touch;
        emptyDoubleTap = doubleTap;
        applyTouch(toW, toH, mode.isTouchable());
    }

    private boolean emptyTouchNow() {
        return emptyTouch && (mode == Mode.HIDDEN || mode == Mode.IDLE);
    }

    private boolean doubleTapArmed() {
        return emptyDoubleTap && emptyTouchNow();
    }

    /** Vlastní barva lemu (RGB), -1 = barvy stylu. */
    public void setGlowTint(int rgb) {
        glow.setTint(rgb);
    }

    public void playGlow(int style) {
        if (mode == Mode.HIDDEN) return;
        glow.play(style);
    }

    // ------------------------------------------------------------------ dotyk

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_OUTSIDE) {
            host.onOutsideTouch(mode);
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            host.onUserInteraction(mode);
            // Tah po časové ose je přetáčení, ne švih (jinak by rychlý posun přeskočil skladbu).
            seekGesture = (mode == Mode.MEDIA_EXPANDED
                    && hits(skinPanels[skin] != null ? skinPanels[skin].progress : meProgress, ev, dp(10)))
                    || (mode == Mode.VOLUME && hits(volBar, ev, dp(14)));
            downX = ev.getRawX();
            downY = ev.getRawY();
            downLocalX = ev.getX();
            dragging = false;
            pulled = null;
            if (pressEffect && pressable(mode)) animatePress(true);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) animatePress(false);
        if (action == MotionEvent.ACTION_MOVE && !dragging && !seekGesture) {
            float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
            float slant = mode == Mode.NOTIFICATION ? 1f : 1.5f;   // u oznámení platí i šikmý tah palcem
            boolean vertical = Math.abs(dy) > dp(12) && Math.abs(dy) >= Math.abs(dx) * slant;
            boolean sideways = Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy) * slant;
            if (vertical || sideways) {
                dragging = true;
                // Rozpracované klepnutí nebo dlouhý stisk zrušit – tohle je tah.
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                tapDetector.onTouchEvent(cancel);
                cancel.recycle();
                if (mode == Mode.NOTIFICATION) {
                    pulled = content.get(mode);
                    pullSide = sideways;
                    cancelContentAnim(pulled);
                    pulled.setScaleX(1f);               // tah mohl začít ještě během odhalení
                    pulled.setScaleY(1f);
                    pulled.setRenderEffect(null);
                }
            }
        }
        if (action == MotionEvent.ACTION_MOVE && pulled != null && mode == Mode.NOTIFICATION) {
            pull(ev.getRawX() - downX, ev.getRawY() - downY);
        }
        boolean flung = !seekGesture && flingDetector.onTouchEvent(ev);
        Mode before = mode;
        boolean handled = super.dispatchTouchEvent(ev);
        // Pomalý tah: švih to není, ale prst ujel jasně nahoru nebo dolů – platí stejně jako švih.
        if (action == MotionEvent.ACTION_UP && dragging && !flung && !seekGesture && mode == before
                && (mode != Mode.NOTIFICATION || pulled != null)) {
            float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
            // Oznámení je nahoře u kraje displeje, tah nahoru tam nemá moc místa – stačí kratší.
            if (mode == Mode.NOTIFICATION) throwAway(dx, dy, dp(18), dp(40));
            else if (Math.abs(dy) > dp(28) && Math.abs(dy) > Math.abs(dx) * 1.5f) host.onIslandSwipe(touchMode(downLocalX), dy < 0);
            else if (Math.abs(dx) > dp(40) && Math.abs(dx) > Math.abs(dy) * 1.5f) host.onIslandSwipeSide(sideSwipeMode(), dx < 0);
        }
        if (action == MotionEvent.ACTION_CANCEL && pulled != null && mode == Mode.NOTIFICATION) {
            // Tah od horního okraje šikmo dolů si Android v půlce vezme pro stažení lišty. Když už prst
            // mířil hlavně do strany, chtěl uživatel oznámení odhodit.
            float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
            if (Math.abs(dx) > Math.abs(dy)) throwAway(dx, dy, Integer.MAX_VALUE, dp(16));
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && pulled != null) {
            // Nezavřelo se (málo tažené, dolů, gesto převzal systém): obsah se vrátí na místo.
            pulled.animate().translationX(0).translationY(0).alpha(1f).setDuration(220).setInterpolator(decel);
            pulled = null;
        }
        return handled;
    }

    /** Obsah oznámení, který se právě táhne za prstem (jinak null), a směr tahu. */
    private View pulled;
    private boolean pullSide;

    /**
     * Tah po oznámení, rozhoduje, kde prst skončil: převážně nahoru = zavřít všechna, jinak do strany
     * (i šikmo dolů) = odhodit jen tohle. Mezi směry není hluché místo. @return true = zavřelo se
     */
    private boolean throwAway(float dx, float dy, int upMin, int sideMin) {
        if (-dy > upMin && -dy >= Math.abs(dx)) {
            host.onIslandSwipe(Mode.NOTIFICATION, true);
            return true;
        }
        if (Math.abs(dx) > sideMin && Math.abs(dx) > Math.abs(dy) * 0.6f) {
            host.onIslandSwipeSide(Mode.NOTIFICATION, dx < 0);
            return true;
        }
        return false;
    }

    /** Oznámení jde za prstem a mizí, ať je vidět, že ho tah zavře; dolů se jen trochu brání. */
    private void pull(float dx, float dy) {
        float x = pullSide ? dx : 0, y = pullSide ? 0 : dy > 0 ? dy * 0.12f : dy * 0.6f;
        pulled.setTranslationX(x);
        pulled.setTranslationY(y);
        pulled.setAlpha(1f - Math.min(0.85f, pullSide ? Math.abs(x) / (toW * 0.6f) : Math.max(0, -y) / dp(60)));
    }

    private float downX, downY, downLocalX;
    /** Prst se táhne svisle – tlačítka uvnitř dostanou zrušení, ať se tah nebere jako klepnutí. */
    private boolean dragging;

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return dragging && !seekGesture;
    }

    /** Leží dotyk na view (souřadnice ostrůvku), s rezervou {@code slop}? */
    private boolean hits(View v, MotionEvent ev, int slop) {
        if (v.getVisibility() != VISIBLE) return false;
        float x = v.getLeft(), y = v.getTop();
        for (android.view.ViewParent par = v.getParent(); par instanceof View && par != this; par = par.getParent()) {
            View pv = (View) par;
            x += pv.getLeft() - pv.getScrollX();
            y += pv.getTop() - pv.getScrollY();
        }
        return ev.getX() >= x - slop && ev.getX() <= x + v.getWidth() + slop
                && ev.getY() >= y - slop && ev.getY() <= y + v.getHeight() + slop;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!dragging) tapDetector.onTouchEvent(event);
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    // ------------------------------------------------------------------ obsah

    public void bindMedia(MediaInfo mi) {
        if (mi == null) return;
        boundMedia = mi;
        setArt(mcArt, mi.art);
        setArt(meArt, mi.art);
        meArtLogo.setImageDrawable(mi.appIcon);
        meArtLogo.setVisibility(artLogo && mi.appIcon != null ? VISIBLE : GONE);
        if (mi.art != blurSource) {
            blurSource = mi.art;
            blurArt = null;
            if (mi.art != null) {
                try {
                    // Dvakrát zmenšit = hladší rozmazání bez schodů.
                    android.graphics.Bitmap mid = android.graphics.Bitmap.createScaledBitmap(mi.art, 48, 48, true);
                    blurArt = android.graphics.Bitmap.createScaledBitmap(mid, 12, 12, true);
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (skinPanels[skin] != null) skinPanels[skin].bind(mi);
        setPlayMargin(mePlay, bindCustoms(mi, meCustom1, meCustom2, true) ? dp(18) : dp(28));
        updateCompactSpin(mi.playing);
        int accent = playerAccent(mi.accent);
        mcEq.setColor(skin == SKIN_RETRO ? RETRO_GREEN : skin == SKIN_CASSETTE ? CASSETTE_ORANGE : accent);
        mcEq.setPlaying(mi.playing);
        mcEq.setStyle(viz == VIZ_WAVE ? EqualizerView.STYLE_WAVE : viz == VIZ_DOTS ? EqualizerView.STYLE_DOTS
                : EqualizerView.STYLE_BARS);
        mcEq.setVisibility(viz == VIZ_TITLE || viz == VIZ_NONE ? GONE : VISIBLE);
        CharSequence song = !TextUtils.isEmpty(mi.title) ? mi.title : mi.appName;
        if (viz == VIZ_TITLE) {
            if (song != null && !song.toString().contentEquals(mcTitle.getText())) mcTitle.setText(song);
            mcTitle.setTextColor(skin == SKIN_RETRO ? RETRO_GREEN : Color.WHITE);
            mcTitle.setVisibility(VISIBLE);
            mcTitle.setSelected(true);      // běžící text jede jen u „vybraného“ pole
        } else {
            mcTitle.setVisibility(GONE);
            mcTitle.setSelected(false);
        }
        meEq.setColor(accent);
        meEq.setPlaying(mi.playing);
        meProgress.setColor(accent);
        meProgress.setPlaying(mi.playing);
        meHeaderIcon.setImageDrawable(mi.appIcon);
        meHeaderLeft.setText(mi.appName);
        meTitle.setText(!TextUtils.isEmpty(mi.title) ? mi.title : mi.appName);
        meArtist.setText(mi.artist);
        meArtist.setVisibility(TextUtils.isEmpty(mi.artist) ? GONE : VISIBLE);
        mePlay.setImageResource(mi.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        meProgress.setSeekEnabled(mi.canSeek && mi.duration > 0);
        updateMediaProgress(mi);
    }

    public void updateMediaProgress(MediaInfo mi) {
        if (mi == null) return;
        long pos = mi.currentPosition();
        meElapsed.setText(Ui.time(pos));
        if (skinPanels[skin] != null) skinPanels[skin].position(mi);
        if (mi.duration > 0) {
            meProgress.setProgress(pos / (float) mi.duration);
            meRemaining.setText("\u2212" + Ui.time(mi.duration - pos));
        } else {
            meProgress.setProgress(0f);
            meRemaining.setText("");
        }
    }

    private void setArt(ImageView v, android.graphics.Bitmap art) {
        if (art != null) {
            v.setImageDrawable(new BitmapDrawable(getResources(), art));
            v.setBackground(null);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setPadding(0, 0, 0, 0);
        } else {
            v.setImageResource(R.drawable.ic_music);
            v.setBackgroundResource(R.drawable.bg_art_placeholder);
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Math.round(v.getLayoutParams().width * 0.22f);
            v.setPadding(p, p, p, p);
        }
    }

    /**
     * @param position pořadí od nejnovějšího (1 = nejnovější)
     * @param total    kolik oznámení přišlo za sebou; víc než jedno = v hlavičce „1 z 3“
     */
    public void bindNotification(NotifInfo n, int position, int total) {
        Drawable small = n.appIcon;
        nHeaderIcon.setImageDrawable(small);
        nHeaderLeft.setText(n.appName);
        nPosted = n.posted;
        setNotificationCount(position, total);
        Drawable big = n.icon != null ? n.icon : n.appIcon;
        nIcon.setImageDrawable(big);
        if (n.iconIsPerson) Ui.circle(nIcon);
        else Ui.round(nIcon, dp(12));
        nTitle.setText(n.title);
        nTitle.setVisibility(TextUtils.isEmpty(n.title) ? GONE : VISIBLE);
        nText.setText(n.text);
        nText.setVisibility(TextUtils.isEmpty(n.text) ? GONE : VISIBLE);
        nText.setMaxLines(notifLines);
        boolean pic = notifPictures && n.picture != null;
        nPicture.setImageBitmap(pic ? n.picture : null);
        nPicture.setVisibility(pic ? VISIBLE : GONE);

        fillActions(nActions, n, host::onNotificationAction);
    }

    /** Hlavička oznámení: kdy přišlo, a u víc oznámení za sebou ještě „1 z 3“. */
    public void setNotificationCount(int position, int total) {
        nPosition = position;
        nTotal = total;
        showNotificationTime();
    }

    /** „teď“ → „před 5 min“ → po hodině čas „14:32“. Dokud oznámení svítí, po minutě se samo přepíše. */
    private void showNotificationTime() {
        removeCallbacks(nTimeTick);
        Context c = getContext();
        long age = nPosted > 0 ? Math.max(0, System.currentTimeMillis() - nPosted) : 0;
        int min = (int) Math.min(60, age / 60_000);
        String at = min == 0 ? c.getString(R.string.now) : min < 60 ? c.getString(R.string.notif_ago, min)
                : DateFormat.getTimeFormat(c).format(new Date(nPosted));
        int grey = nHeaderLeft.getCurrentTextColor();
        nHeaderRight.setTextColor(grey);
        if (nTotal > 1) {
            String count = c.getString(R.string.notif_count, nPosition, nTotal);
            String full = min == 0 ? count : count + " · " + at;
            // Úzký telefon nebo velké písmo: místo „1 z 3 · před 12…“ jen „1 z 3 · 12 min“.
            if (min > 0 && min < 60 && nHeaderRight.getPaint().measureText(full) > nHeaderRight.getMaxWidth()) {
                full = count + " · " + c.getString(R.string.cal_in_short, min);
            }
            SpannableString s = new SpannableString(full);
            s.setSpan(new ForegroundColorSpan(Color.WHITE), 0, count.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            nHeaderRight.setText(s);
        } else {
            nHeaderRight.setText(at);
        }
        if (min < 60) postDelayed(nTimeTick, 60_000 - age % 60_000 + 50);
    }

    private void fillActions(LinearLayout container, NotifInfo n, java.util.function.IntConsumer onClick) {
        container.removeAllViews();
        for (int i = 0; i < n.actions.size(); i++) {
            final int index = i;
            TextView chip = new TextView(container.getContext());
            chip.setText(n.actions.get(i).title);
            chip.setTextColor(Color.WHITE);
            chip.setTextSize(14);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setGravity(Gravity.CENTER);
            chip.setTypeface(android.graphics.Typeface.create("google-sans-medium", android.graphics.Typeface.NORMAL));
            chip.setBackgroundResource(R.drawable.bg_island_chip);
            chip.setPadding(dp(12), 0, dp(12), 0);
            chip.setOnClickListener(v -> onClick.accept(index));
            if (font != FONT_DEFAULT) applyFont(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) lp.setMarginStart(dp(8));
            container.addView(chip, lp);
        }
        container.setVisibility(n.actions.isEmpty() ? GONE : VISIBLE);
    }

    // ------------------------------------------------------------------ přehled dne

    /** @param opening puntíky na ose naskáčou (ne při obnovení po minutě) */
    void bindDay(DayInfo d, boolean opening) {
        dDate.setText(d.date);
        dLevel.setText(getContext().getString(R.string.battery_level, d.battery));
        dBattery.setFillColor(d.battery <= 15 && !d.charging ? getContext().getColor(R.color.island_red)
                : Palette.get(getContext(), R.color.island_green));
        dBattery.setLevel(d.battery);
        dTime.setText(d.time);
        dNote.setText(d.batteryNote);
        dLine.bind(d);
        if (opening) dLine.play();

        dAllDay.removeAllViews();
        for (DayInfo.Item i : d.allDay) dAllDay.addView(allDayRow(i));
        dAllDay.setVisibility(d.allDay.isEmpty() ? GONE : VISIBLE);

        dRows.removeAllViews();
        for (DayInfo.Item i : d.rows) dRows.addView(dayRow(i, d.now));
        if (d.rows.isEmpty() || d.more > 0) {
            TextView t = dayText(13, 0x99FFFFFF, "google-sans-text");
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setText(d.more > 0 ? getResources().getQuantityString(R.plurals.day_more, d.more, d.more)
                    : getContext().getString(!d.calendar ? R.string.day_empty_alarm
                            : d.allDay.isEmpty() ? R.string.day_empty : R.string.day_empty_else));
            if (d.more > 0) {
                t.setPadding(dp(18), 0, 0, 0);
                t.setOnClickListener(v -> host.onDayItem(null));
            }
            dRows.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        }

        dNotifs.setVisibility(d.notifCount > 0 ? VISIBLE : GONE);
        dNotifIcons.removeAllViews();
        for (Drawable icon : d.notifIcons) {
            ImageView v = new ImageView(getContext());
            v.setImageDrawable(icon);
            Ui.circle(v);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(22), dp(22));
            if (dNotifIcons.getChildCount() > 0) lp.setMarginStart(dp(4));
            dNotifIcons.addView(v, lp);
        }
        dNotifText.setText(getResources().getQuantityString(R.plurals.day_notifs, d.notifCount, d.notifCount));
        for (LinearLayout rows : new LinearLayout[]{dAllDay, dRows}) {
            if (font != FONT_DEFAULT) applyFont(rows);
            if (textScale != 1f) scaleText(rows);
        }
        sizes.remove(Mode.DAY);
        if (mode == Mode.DAY) refreshSize();
    }

    /** Puntík v barvě z osy, čas, název a za jak dlouho. */
    private View dayRow(DayInfo.Item i, long now) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        if (i.alarm) dot.setStroke(dp(2), i.color);
        else dot.setColor(i.color);
        View mark = new View(getContext());
        mark.setBackground(dot);
        row.addView(mark, new LinearLayout.LayoutParams(dp(9), dp(9)));

        TextView time = dayText(14, 0xB3FFFFFF, "google-sans-text");
        time.setFontFeatureSettings("tnum");
        time.setMinWidth(dp(44));
        time.setText(android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date(i.begin)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(9));
        row.addView(time, lp);

        TextView title = dayText(15, Color.WHITE, "google-sans-medium");
        title.setText(i.title);
        lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(8));
        row.addView(title, lp);

        TextView when = dayText(13, i.begin <= now ? Palette.get(getContext(), R.color.island_green) : 0x99FFFFFF,
                "google-sans-text");
        when.setFontFeatureSettings("tnum");
        when.setText(i.when(getContext(), now));
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(10));
        row.addView(when, lp);

        row.setOnClickListener(v -> host.onDayItem(i));
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        return row;
    }

    /** Celodenní událost: protažený puntík (trvá celý den), název a vpravo „celý den“ nebo „zítra“. */
    private View allDayRow(DayInfo.Item i) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setCornerRadius(dp(4));
        pill.setColor(i.color);
        View mark = new View(getContext());
        mark.setBackground(pill);
        row.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(8)));

        TextView title = dayText(15, Color.WHITE, "google-sans-medium");
        title.setText(i.title);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(9));
        row.addView(title, lp);

        TextView when = dayText(13, 0x99FFFFFF, "google-sans-text");
        when.setText(i.tomorrow ? R.string.day_tomorrow : R.string.day_all_day);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(10));
        row.addView(when, lp);

        row.setOnClickListener(v -> host.onDayItem(i));
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        return row;
    }

    private TextView dayText(int sp, int color, String family) {
        TextView t = new TextView(getContext());
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    public void bindIncomingCall(NotifInfo c) {
        ciHeaderLeft.setText(R.string.incoming_call);
        ciHeaderRight.setText(c.appName);
        ciAvatar.setImageDrawable(c.icon != null ? c.icon : c.appIcon);
        ciName.setText(c.title);
        ciSub.setText(c.text);
        ciSub.setVisibility(TextUtils.isEmpty(c.text) ? GONE : VISIBLE);
    }

    public void bindOngoingCall(NotifInfo c) {
        long started = c.when > 0 ? c.when : System.currentTimeMillis();
        ccChrono.setBase(SystemClock.elapsedRealtime() - (System.currentTimeMillis() - started));
        ccChrono.start();
    }

    // ------------------------------------------------------------------ živé aktivity a události

    /** Chronometr notifikace: base je v obou směrech (odpočet i stopky) „when“ přepočtené na elapsedRealtime. */
    private static void setChrono(android.widget.Chronometer ch, NotifInfo n) {
        // Doběhlý odpočet zůstane na 00:00. Jen zvonící minutka ukazuje dál (−00:05), jak dlouho už zvoní.
        boolean stopAtZero = n.chronoCountDown && !n.alarm;
        ch.setOnChronometerTickListener(stopAtZero ? IslandView::holdAtZero : null);
        ch.setBase(SystemClock.elapsedRealtime() + (n.when - System.currentTimeMillis()));
        ch.setCountDown(n.chronoCountDown);
        ch.start();
        if (stopAtZero) holdAtZero(ch);
    }

    private static void holdAtZero(android.widget.Chronometer ch) {
        if (ch.isCountDown() && ch.getBase() <= SystemClock.elapsedRealtime()) {
            ch.setText(android.text.format.DateUtils.formatElapsedTime(0));
        }
    }

    private Drawable liveIcon(NotifInfo n) {
        if (n.isNavigation() && n.icon != null) return n.icon;   // šipka odbočení z navigace
        if (n.smallIcon != null) {
            Drawable d = n.smallIcon.mutate();
            d.setTint(Color.WHITE);
            return d;
        }
        return n.appIcon;
    }

    /** @param brief zamčený telefon: v malém ostrůvku jen ikona, čas a průběh, bez názvu a textu */
    public void bindLive(NotifInfo n, boolean brief) {
        // Vlastní barva aplikace přebije výchozí barvy minutky, průběhu a ikony.
        int timerColor = n.appColor != 0 ? n.appColor : Palette.get(getContext(), R.color.island_orange);
        int progressColor = n.appColor != 0 ? n.appColor : Palette.get(getContext(), R.color.island_blue);

        // Kompaktní: ikona vlevo, čas / průběh / krátký text vpravo.
        lcIcon.setImageDrawable(liveIcon(n));
        if (n.appColor != 0 && n.smallIcon != null && !n.isNavigation()) lcIcon.setColorFilter(n.appColor);
        else if (n.accent != 0) lcIcon.setColorFilter(n.accent);
        else if (n.system) lcIcon.setColorFilter(Palette.get(getContext(), R.color.island_yellow));
        else lcIcon.clearColorFilter();
        lcChrono.setVisibility(GONE);
        lcChronoLeft.setVisibility(GONE);
        lcValue.setVisibility(GONE);
        lcRing.setVisibility(GONE);
        liveSportTime = n.sportDistance != null && n.chrono;
        if (n.sportDistance != null) {
            // Trénink: vzdálenost vpravo v barvě minutky, běžící čas vlevo u ikony.
            lcValue.setText(n.sportDistance);
            lcValue.setTextColor(timerColor);
            lcValue.setVisibility(VISIBLE);
            if (liveSportTime) {
                setChrono(lcChronoLeft, n);
                lcChronoLeft.setVisibility(split != null ? GONE : VISIBLE);
            }
        } else if (n.chrono) {
            setChrono(lcChrono, n);
            lcChrono.setTextColor(timerColor);
            lcChrono.setVisibility(VISIBLE);
        } else if (n.hasProgress()) {
            lcRing.setColor(progressColor);
            lcRing.setProgress(n.progressFraction());
            lcRing.setVisibility(VISIBLE);
        } else {
            CharSequence v = n.compactValue != null ? (brief && n.compactIsText ? null : n.compactValue) : brief ? null
                    : !TextUtils.isEmpty(n.title) ? n.title : n.text;
            lcValue.setText(v);
            int c = n.system ? Palette.get(getContext(), R.color.island_yellow)
                    : n.isNavigation() ? Palette.get(getContext(), R.color.island_green) : Color.WHITE;
            if (n.appColor != 0) c = n.appColor;
            if (n.valueColor != 0) c = n.valueColor;
            lcValue.setTextColor(c);
            lcValue.setVisibility(TextUtils.isEmpty(v) ? GONE : VISIBLE);
        }

        // Rozbalená: hlavička, ikona s textem, průběh a tlačítka.
        leHeaderIcon.setImageDrawable(n.appIcon);
        leHeaderLeft.setText(n.appName);
        leHeaderChrono.setVisibility(GONE);
        leHeaderRight.setText("");
        if (n.chrono) {
            setChrono(leHeaderChrono, n);
            leHeaderChrono.setTextColor(timerColor);
            leHeaderChrono.setVisibility(VISIBLE);
        } else if (n.hasProgress()) {
            leHeaderRight.setText(getContext().getString(R.string.battery_level, Math.round(n.progressFraction() * 100)));
        } else if (n.headerValue != null) {
            leHeaderRight.setText(n.headerValue);
        }
        Drawable big = n.icon != null ? n.icon : liveIcon(n);
        leIcon.setImageDrawable(big);
        Ui.round(leIcon, dp(12));
        leTitle.setText(n.title);
        leTitle.setVisibility(TextUtils.isEmpty(n.title) ? GONE : VISIBLE);
        leText.setText(n.text);
        String stats = Sport.line(n);
        leText.setVisibility(TextUtils.isEmpty(n.text) || (stats != null && n.sportTextRedundant) ? GONE : VISIBLE);
        leStats.setText(stats);
        leStats.setVisibility(stats == null ? GONE : VISIBLE);
        if (n.hasProgress()) {
            leProgress.setColor(progressColor);
            leProgress.setProgress(n.progressFraction());
            leProgress.setVisibility(VISIBLE);
        } else {
            leProgress.setVisibility(GONE);
        }
        fillActions(leActions, n, host::onLiveAction);
        // Text vpravo se mohl prodloužit (vzdálenost při tréninku roste): přeměřit, ať se nezkrátí.
        sizes.remove(Mode.LIVE_COMPACT);
        if (mode == Mode.LIVE_COMPACT || split == Mode.LIVE_COMPACT) refreshSize();
    }

    /** Krátká systémová událost: ikona, popisek a barevná hodnota (režim zvonění, slabá baterie…). */
    public void bindStatus(int iconRes, int iconTint, CharSequence label, CharSequence value, int valueColor) {
        stIcon.setImageResource(iconRes);
        stIcon.setColorFilter(iconTint);
        bindStatusText(label, value, valueColor);
    }

    /** Varianta s barevnou ikonou aplikace (bez přebarvení). */
    public void bindStatus(Drawable icon, CharSequence label, CharSequence value, int valueColor) {
        stIcon.setImageDrawable(icon);
        stIcon.clearColorFilter();
        bindStatusText(label, value, valueColor);
    }

    private void bindStatusText(CharSequence label, CharSequence value, int valueColor) {
        stLabel.setText(label);
        stLabel.setVisibility(TextUtils.isEmpty(label) ? GONE : VISIBLE);
        stValue.setText(value);
        stValue.setTextColor(valueColor);
    }

    /** Hlasitost: proužek 0–1 a přeškrtnutý reproduktor při nule. */
    public void bindVolume(float fraction, boolean muted) {
        volIcon.setImageResource(muted ? R.drawable.ic_volume_off : R.drawable.ic_volume_up);
        volBar.setProgress(fraction);
    }

    public void bindCharging(int level) {
        chLabel.setText(R.string.charging);
        chLevel.setText(getContext().getString(R.string.battery_level, level));
        int green = Palette.get(getContext(), R.color.island_green);
        chBolt.setColorFilter(green);
        chLevel.setTextColor(green);
        chBattery.setFillColor(green);
        chBattery.setLevel(level);
    }

    /** Odhad, kdy bude baterie plná (přijde se zpožděním, až ho systém spočítá). */
    public void setChargingLabel(CharSequence label) {
        chLabel.setText(label);
        if (mode == Mode.CHARGING) refreshSize();
    }
}
