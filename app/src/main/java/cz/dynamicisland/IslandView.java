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
import android.text.TextUtils;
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
        HIDDEN, IDLE, CALIBRATE, MEDIA_COMPACT, CALL_COMPACT, LIVE_COMPACT, CHARGING, STATUS,
        MEDIA_EXPANDED, LIVE_EXPANDED, NOTIFICATION, CALL_INCOMING;

        boolean isExpanded() {
            return this == MEDIA_EXPANDED || this == LIVE_EXPANDED || this == NOTIFICATION || this == CALL_INCOMING;
        }

        boolean isTouchable() {
            return this != HIDDEN && this != IDLE && this != CALIBRATE;
        }
    }

    public interface Host {
        /** Výška vykreslovacího okna (to je vždy přes celou šířku displeje a nikdy se vodorovně nehýbe). */
        void onRenderHeight(int height);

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

        void onMediaCommand(int command);

        void onMediaSeek(float fraction);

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
    private final android.widget.Chronometer lcChrono;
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
        notification = add(inf, R.layout.island_notification, Mode.NOTIFICATION);
        charging = add(inf, R.layout.island_charging, Mode.CHARGING);
        callCompact = add(inf, R.layout.island_call_compact, Mode.CALL_COMPACT);
        callIncoming = add(inf, R.layout.island_call_incoming, Mode.CALL_INCOMING);
        calibrate = add(inf, R.layout.island_media_compact, Mode.CALIBRATE);
        liveCompact = add(inf, R.layout.island_live_compact, Mode.LIVE_COMPACT);
        liveExpanded = add(inf, R.layout.island_live_expanded, Mode.LIVE_EXPANDED);
        status = add(inf, R.layout.island_status, Mode.STATUS);

        calArt = calibrate.findViewById(R.id.art);
        calEq = calibrate.findViewById(R.id.eq);
        calEq.setPlaying(true);

        lcIcon = liveCompact.findViewById(R.id.icon);
        lcChrono = liveCompact.findViewById(R.id.chrono);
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
        leProgress = liveExpanded.findViewById(R.id.progress);
        leProgress.setSeekEnabled(false);
        leActions = liveExpanded.findViewById(R.id.actions);

        stIcon = status.findViewById(R.id.icon);
        stLabel = status.findViewById(R.id.label);
        stValue = status.findViewById(R.id.value);

        mcArt = mediaCompact.findViewById(R.id.art);
        mcEq = mediaCompact.findViewById(R.id.eq);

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
                host.onIslandTap(mode);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!doubleTapArmed()) return false;
                performClick();
                host.onIslandTap(mode);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!doubleTapArmed()) return false;
                haptic(HapticFeedbackConstants.CONTEXT_CLICK);
                host.onIslandDoubleTap(mode);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                haptic(HapticFeedbackConstants.LONG_PRESS);
                host.onIslandLongPress(mode);
            }
        });
        final float minFling = dp(350);
        flingDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (Math.abs(vy) > Math.abs(vx) && Math.abs(vy) > minFling) {
                    host.onIslandSwipe(mode, vy < 0);
                    return true;
                }
                if (Math.abs(vx) > Math.abs(vy) * 1.5f && Math.abs(vx) > minFling) {
                    host.onIslandSwipeSide(mode, vx < 0);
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
        Ui.round(mcArt, art * 0.28f);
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

        // Horní pás rozbalených stavů je ve výšce kamery; texty se jí musí vyhnout.
        int side = expandedW / 2 - bh / 2 - dp(20) - dp(8);
        for (View header : new View[]{meHeader, nHeader, ciHeader, leHeader}) {
            Ui.size(header, ViewGroup.LayoutParams.MATCH_PARENT, bh);
        }
        int leftMax = Math.max(dp(40), side - dp(22));
        meHeaderLeft.setMaxWidth(leftMax);
        nHeaderLeft.setMaxWidth(leftMax);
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
                // Krátký text vpravo („Zapnuto“, „za 9 min“) se má vejít celý: ostrůvek kvůli němu kousek
                // povyroste. Dlouhé názvy se dál zkrátí, aby ostrůvek nezabral celou lištu.
                int side = compactSide;
                if (lcValue.getVisibility() == VISIBLE) {
                    int need = textWidth(lcValue) + liveCompact.getPaddingRight() + dp(4);
                    side = Math.max(compactSide, Math.min(need, compactSide + dp(40)));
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
            case MEDIA_EXPANDED:
            case LIVE_EXPANDED:
            case NOTIFICATION:
            case CALL_INCOMING: {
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
        float r = m.isExpanded() ? Math.min(cornerMax, s[1] / 2f) : s[1] / 2f;
        return new float[]{s[0], s[1], r};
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
        if (m == mode) return;
        Mode old = mode;
        mode = m;
        hideContent(content.get(old));
        View nv = content.get(m);
        if (nv != null) {
            measureFor(m);
            showContent(nv, m.isExpanded() ? 110 : 70);
        }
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
        applyRender(Math.max(fromH, toH) * 1.06f, true);
        applyTouch(toW, toH, mode.isTouchable());

        final long duration = grow ? 640 : 460;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(duration);
        va.setInterpolator(grow ? springBouncy : springSoft);
        va.addUpdateListener(x -> {
            float v = (float) x.getAnimatedValue();
            float lin = Math.min(1f, x.getCurrentPlayTime() / (float) duration);
            curW = Ui.lerp(fromW, toW, v);
            curH = Ui.lerp(fromH, toH, v);
            curR = Ui.lerp(fromR, toR, v);
            float at = toA >= fromA ? Math.min(1f, lin / 0.2f) : Math.max(0f, Math.min(1f, (lin - 0.4f) / 0.4f));
            curA = Ui.lerp(fromA, toA, at);
            setAlpha(curA);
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
                invalidateOutline();
                invalidate();
            }
        });
        anim = va;
        va.start();
    }

    private void showContent(View v, long delay) {
        cancelContentAnim(v);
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
            int[] s = sizeOf(e.getKey());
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
            int[] s = sizeOf(e.getKey());
            int left = Math.round(centerX - s[0] / 2f);
            v.layout(left, top, left + s[0], top + s[1]);
        }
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
            canvas.drawRoundRect(pill, r, r, paint);
        }
        super.dispatchDraw(canvas);
        // Ve Vzhledu je ostrůvek v kalibraci – lem se kreslí všude kromě průhledného náhledu kamery.
        if (glow.running() && !(calibrationTint && (mode == Mode.IDLE || mode == Mode.CALIBRATE))) {
            glow.draw(canvas, pill, r);
        }
    }

    /** Přehraje animovaný lem kolem ostrůvku (jen když je ostrůvek vidět). */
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
            seekGesture = mode == Mode.MEDIA_EXPANDED && hits(meProgress, ev, dp(10));
            downX = ev.getRawX();
            downY = ev.getRawY();
            dragging = false;
        }
        if (action == MotionEvent.ACTION_MOVE && !dragging && !seekGesture) {
            float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
            if (Math.abs(dy) > dp(12) && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                dragging = true;
                // Rozpracované klepnutí nebo dlouhý stisk zrušit – tohle je tah.
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                tapDetector.onTouchEvent(cancel);
                cancel.recycle();
            }
        }
        boolean flung = !seekGesture && flingDetector.onTouchEvent(ev);
        Mode before = mode;
        boolean handled = super.dispatchTouchEvent(ev);
        // Pomalý tah: švih to není, ale prst ujel jasně nahoru nebo dolů – platí stejně jako švih.
        if (action == MotionEvent.ACTION_UP && dragging && !flung && !seekGesture && mode == before) {
            float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
            if (Math.abs(dy) > dp(28) && Math.abs(dy) > Math.abs(dx) * 1.5f) host.onIslandSwipe(mode, dy < 0);
        }
        return handled;
    }

    private float downX, downY;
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
        setArt(mcArt, mi.art);
        setArt(meArt, mi.art);
        mcEq.setColor(mi.accent);
        mcEq.setPlaying(mi.playing);
        meEq.setColor(mi.accent);
        meEq.setPlaying(mi.playing);
        meProgress.setColor(mi.accent);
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

    public void bindNotification(NotifInfo n) {
        Drawable small = n.appIcon;
        nHeaderIcon.setImageDrawable(small);
        nHeaderLeft.setText(n.appName);
        nHeaderRight.setText(R.string.now);
        Drawable big = n.icon != null ? n.icon : n.appIcon;
        nIcon.setImageDrawable(big);
        if (n.iconIsPerson) Ui.circle(nIcon);
        else Ui.round(nIcon, dp(12));
        nTitle.setText(n.title);
        nTitle.setVisibility(TextUtils.isEmpty(n.title) ? GONE : VISIBLE);
        nText.setText(n.text);
        nText.setVisibility(TextUtils.isEmpty(n.text) ? GONE : VISIBLE);

        fillActions(nActions, n, host::onNotificationAction);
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
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) lp.setMarginStart(dp(8));
            container.addView(chip, lp);
        }
        container.setVisibility(n.actions.isEmpty() ? GONE : VISIBLE);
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
        ch.setBase(SystemClock.elapsedRealtime() + (n.when - System.currentTimeMillis()));
        ch.setCountDown(n.chronoCountDown);
        ch.start();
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

    public void bindLive(NotifInfo n) {
        int timerColor = getContext().getColor(R.color.island_orange);
        int progressColor = getContext().getColor(R.color.island_blue);

        // Kompaktní: ikona vlevo, čas / průběh / krátký text vpravo.
        lcIcon.setImageDrawable(liveIcon(n));
        if (n.accent != 0) lcIcon.setColorFilter(n.accent);
        else if (n.system) lcIcon.setColorFilter(getContext().getColor(R.color.island_yellow));
        else lcIcon.clearColorFilter();
        lcChrono.setVisibility(GONE);
        lcValue.setVisibility(GONE);
        lcRing.setVisibility(GONE);
        if (n.chrono) {
            setChrono(lcChrono, n);
            lcChrono.setTextColor(timerColor);
            lcChrono.setVisibility(VISIBLE);
        } else if (n.hasProgress()) {
            lcRing.setColor(progressColor);
            lcRing.setProgress(n.progressFraction());
            lcRing.setVisibility(VISIBLE);
        } else {
            CharSequence v = n.compactValue != null ? n.compactValue : !TextUtils.isEmpty(n.title) ? n.title : n.text;
            lcValue.setText(v);
            int c = n.system ? getContext().getColor(R.color.island_yellow)
                    : n.isNavigation() ? getContext().getColor(R.color.island_green) : Color.WHITE;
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
        leText.setVisibility(TextUtils.isEmpty(n.text) ? GONE : VISIBLE);
        if (n.hasProgress()) {
            leProgress.setColor(progressColor);
            leProgress.setProgress(n.progressFraction());
            leProgress.setVisibility(VISIBLE);
        } else {
            leProgress.setVisibility(GONE);
        }
        fillActions(leActions, n, host::onLiveAction);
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

    public void bindCharging(int level) {
        chLabel.setText(R.string.charging);
        chLevel.setText(getContext().getString(R.string.battery_level, level));
        chBattery.setLevel(level);
    }

    /** Odhad, kdy bude baterie plná (přijde se zpožděním, až ho systém spočítá). */
    public void setChargingLabel(CharSequence label) {
        chLabel.setText(label);
        if (mode == Mode.CHARGING) refreshSize();
    }
}
