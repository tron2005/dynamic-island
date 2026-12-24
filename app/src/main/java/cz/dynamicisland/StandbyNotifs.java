package cz.dynamicisland;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Oznámení na spořiči při nabíjení. Nové se na pár vteřin ukáže nahoře, na hodinách pak zůstane dole
 * kulička s ikonami aplikací a počtem; klepnutím na ni se ukáže seznam, klepnutím na oznámení se po odemčení
 * otevře aplikace.
 * <p>
 * Co je vidět, řídí pravidla soukromí. Na zamčeném telefonu: u zpráv, SMS, e-mailů a z pracovního profilu jen
 * „Nová zpráva · WhatsApp (2)“, zpravodajství celé, ostatní podle Androidu (citlivý obsah na zamčené obrazovce,
 * viditelnost oznámení a jeho kanálu, veřejná verze textu). Ověřovací kódy nikdy. Po odemčení obličejem (spořič
 * zůstane) se ukáže celý text. U každé aplikace jde pravidlo změnit v Aplikacích v ostrůvku.
 */
final class StandbyNotifs {
    /** Volba u aplikace. */
    static final int MODE_AUTO = 0, MODE_FULL = 1, MODE_BRIEF = 2, MODE_NONE = 3;
    /** Co se z oznámení ukáže. */
    static final int SHOW_NOTHING = 0, SHOW_BRIEF = 1, SHOW_PUBLIC = 2, SHOW_FULL = 3;
    private static final int MAX_LIST = 6;
    private static final long BANNER_MS = 8000, PANEL_MS = 20000;

    /**
     * Pravidla soukromí pro jedno oznámení.
     * @param locked      telefon je zamčený (zámek s kódem a ještě neodemčený)
     * @param lockShows   Android ukazuje oznámení na zamčené obrazovce
     * @param lockPrivate Android na zamčené obrazovce ukazuje i citlivý obsah
     */
    static int level(NotifInfo n, int mode, boolean locked, boolean lockShows, boolean lockPrivate) {
        if (mode == MODE_NONE) return SHOW_NOTHING;
        if (n.otp != null || n.otpHidden) return SHOW_BRIEF;   // ověřovací kód nikdy, ani odemčené
        if (mode == MODE_BRIEF) return SHOW_BRIEF;
        if (mode == MODE_FULL || !locked) return SHOW_FULL;
        if (!lockShows || n.lockVisibility == Notification.VISIBILITY_SECRET) return SHOW_NOTHING;
        if (n.message || n.work) return SHOW_BRIEF;   // i zpravodajství z pracovního profilu
        if (n.news) return SHOW_FULL;
        if (n.lockVisibility == Notification.VISIBILITY_PUBLIC || lockPrivate) return SHOW_FULL;
        return !TextUtils.isEmpty(n.publicTitle) || !TextUtils.isEmpty(n.publicText) ? SHOW_PUBLIC : SHOW_BRIEF;
    }

    interface Opener {
        void open(NotifInfo n);
    }

    private final Context c;
    private final Opener opener;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** Od nejstaršího po nejnovější. */
    private final LinkedHashMap<String, NotifInfo> items = new LinkedHashMap<>();
    private Prefs prefs;
    private int size;
    private boolean land, onClockPage = true, resumed, lastLocked;

    private LinearLayout pill, pillIcons;
    private TextView pillCount;
    private FrameLayout bannerHost, panel;
    private LinearLayout panelList;
    private NotifInfo bannerOf;

    StandbyNotifs(Context c, Opener opener) {
        this.c = c;
        this.opener = opener;
        prefs = Prefs.load(c);
    }

    // ------------------------------------------------------------------ data

    void seed(List<NotifInfo> list) {
        for (NotifInfo n : list) items.put(n.key, n);
        trim();
    }

    /** Nové nebo změněné oznámení: na konec a ukázat nahoře. */
    void posted(NotifInfo n) {
        snap();
        items.remove(n.key);
        items.put(n.key, n);
        trim();
        refresh();
        if (resumed && level(n) != SHOW_NOTHING) showBanner(n);
    }

    void removed(String key) {
        if (items.remove(key) == null) return;
        if (bannerOf != null && key.equals(bannerOf.key)) hideBanner();
        refresh();
    }

    private void trim() {
        while (items.size() > 30) items.remove(items.keySet().iterator().next());
    }

    void setPrefs(Prefs p) {
        prefs = p;
        refresh();
    }

    /** Přehrávač na celé obrazovce: kulička s počtem jen na hodinách (dole jsou u přehrávače tlačítka). */
    void setClockPage(boolean clock) {
        onClockPage = clock;
        refresh();
    }

    void resume() {
        resumed = true;
        lastLocked = locked();
        refresh();
        h.removeCallbacks(lockPoll);
        h.postDelayed(lockPoll, 1000);
    }

    void pause() {
        resumed = false;
        h.removeCallbacks(lockPoll);
    }

    void destroy() {
        h.removeCallbacksAndMessages(null);
    }

    /** Odemčení obličejem nepošle žádnou zprávu: dokud je něco zkrácené, jednou za vteřinu se podívat. */
    private final Runnable lockPoll = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            boolean locked = locked();
            if (locked != lastLocked) {
                lastLocked = locked;
                refresh();
                if (bannerOf != null) bindBanner(bannerOf);
            }
            if (anyReduced()) h.postDelayed(this, 1000);
            else h.postDelayed(this, 5000);
        }
    };

    private boolean anyReduced() {
        for (NotifInfo n : items.values()) {
            int l = level(n);
            if (l == SHOW_BRIEF || l == SHOW_PUBLIC) return true;
        }
        return false;
    }

    private boolean locked() {
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        return km != null && km.isDeviceLocked();
    }

    /** Stav zámku a nastavení Androidu, přečtený jednou za překreslení (ne u každého oznámení zvlášť). */
    private boolean sLocked, sShows = true, sPrivate;

    /** Jen zkouška přes adb: chovat se jako na zamčeném telefonu. */
    private boolean forceLocked;

    void setForceLocked(boolean on) {
        forceLocked = on;
        refresh();
    }

    private void snap() {
        sLocked = forceLocked || locked();
        sShows = secure("lock_screen_show_notifications", 1) != 0;
        sPrivate = secure("lock_screen_allow_private_notifications", 0) != 0;
    }

    private int level(NotifInfo n) {
        if (prefs == null || !prefs.standbyNotifs) return SHOW_NOTHING;
        return level(n, n.test ? MODE_AUTO : prefs.standbyMode(n.packageName), sLocked, sShows, sPrivate);
    }

    private int secure(String key, int def) {
        try {
            return Settings.Secure.getInt(c.getContentResolver(), key, def);
        } catch (RuntimeException e) {
            return def;   // Android číst nedovolí: radši opatrně
        }
    }

    /** Viditelná oznámení od nejnovějšího. */
    private List<NotifInfo> visible() {
        List<NotifInfo> out = new ArrayList<>();
        for (NotifInfo n : items.values()) if (level(n) != SHOW_NOTHING) out.add(0, n);
        return out;
    }

    private int countOf(List<NotifInfo> list, String pkg) {
        int k = 0;
        for (NotifInfo n : list) if (TextUtils.equals(n.packageName, pkg)) k++;
        return k;
    }

    // ------------------------------------------------------------------ zobrazení

    /** Postaví pohledy znovu (otočení displeje); oznámení zůstanou. */
    void build(int size, boolean land) {
        this.size = size;
        this.land = land;
        h.removeCallbacks(hideBannerRun);
        h.removeCallbacks(hidePanelRun);
        bannerOf = null;

        pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(px(0.02f), px(0.018f), px(0.03f), px(0.018f));
        pill.setBackground(round(0xFF1C1C1F, size));
        pillIcons = new LinearLayout(c);
        pillIcons.setOrientation(LinearLayout.HORIZONTAL);
        pill.addView(pillIcons);
        pillCount = text(0.04f, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginStart(px(0.02f));
        pill.addView(pillCount, clp);
        pill.setOnClickListener(v -> showPanel());
        pill.setVisibility(View.GONE);

        bannerHost = new FrameLayout(c);
        bannerHost.setVisibility(View.GONE);

        panel = new FrameLayout(c);
        panel.setBackgroundColor(0xE6000000);
        panel.setOnClickListener(v -> hidePanel());
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        panelList = new LinearLayout(c);
        panelList.setOrientation(LinearLayout.VERTICAL);
        panelList.setPadding(0, px(0.04f), 0, px(0.04f));
        scroll.addView(panelList);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(cardWidth(),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        panel.addView(scroll, slp);
        panel.setVisibility(View.GONE);
        refresh();
    }

    View pill() {
        return pill;
    }

    /** Nahoře přes celé okno (nové oznámení). */
    View banner() {
        return bannerHost;
    }

    /** Seznam přes celé okno. */
    View panel() {
        return panel;
    }

    /** Odsazení odshora: na výšku pod fotoaparátem. */
    void setTopInset(int top) {
        if (bannerHost == null) return;
        ViewGroup.LayoutParams lp = bannerHost.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).topMargin = top + px(0.025f);
            bannerHost.setLayoutParams(lp);
        }
    }

    private void refresh() {
        if (pill == null) return;
        snap();
        List<NotifInfo> list = visible();
        // Ikony různých aplikací (nejvýš tři) a celkový počet.
        pillIcons.removeAllViews();
        List<String> pkgs = new ArrayList<>();
        for (NotifInfo n : list) {
            if (pkgs.contains(n.packageName)) continue;
            pkgs.add(n.packageName);
            if (pkgs.size() > 3) break;
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(n.appIcon);
            int s = px(0.06f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            if (pillIcons.getChildCount() > 0) lp.setMarginStart(-px(0.012f));
            pillIcons.addView(iv, lp);
        }
        pillCount.setText(String.valueOf(list.size()));
        pill.setContentDescription(c.getResources().getQuantityString(R.plurals.standby_notif_pill,
                list.size(), list.size()));
        pill.setVisibility(onClockPage && !list.isEmpty() ? View.VISIBLE : View.GONE);
        if (panel.getVisibility() == View.VISIBLE) bindPanel(list);
        if (bannerOf != null && level(bannerOf) == SHOW_NOTHING) hideBanner();
    }

    private void showBanner(NotifInfo n) {
        if (bannerHost == null || panel.getVisibility() == View.VISIBLE) return;
        bindBanner(n);
        bannerHost.setVisibility(View.VISIBLE);
        bannerHost.setAlpha(0f);
        bannerHost.setTranslationY(-px(0.08f));
        bannerHost.animate().alpha(1f).translationY(0).setDuration(320).start();
        h.removeCallbacks(hideBannerRun);
        h.postDelayed(hideBannerRun, BANNER_MS);
    }

    private void bindBanner(NotifInfo n) {
        bannerOf = n;
        bannerHost.removeAllViews();
        List<NotifInfo> list = visible();
        bannerHost.addView(card(n, level(n), countOf(list, n.packageName)), new FrameLayout.LayoutParams(
                cardWidth(), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
    }

    private final Runnable hideBannerRun = this::hideBanner;

    private void hideBanner() {
        h.removeCallbacks(hideBannerRun);
        bannerOf = null;
        if (bannerHost == null || bannerHost.getVisibility() != View.VISIBLE) return;
        bannerHost.animate().alpha(0f).translationY(-px(0.05f)).setDuration(260)
                .withEndAction(() -> bannerHost.setVisibility(View.GONE)).start();
    }

    private void showPanel() {
        hideBanner();
        snap();
        bindPanel(visible());
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f);
        panel.animate().alpha(1f).setDuration(220).start();
        h.removeCallbacks(hidePanelRun);
        h.postDelayed(hidePanelRun, PANEL_MS);
    }

    private final Runnable hidePanelRun = this::hidePanel;

    private void hidePanel() {
        h.removeCallbacks(hidePanelRun);
        if (panel == null || panel.getVisibility() != View.VISIBLE) return;
        panel.animate().alpha(0f).setDuration(200).withEndAction(() -> panel.setVisibility(View.GONE)).start();
    }

    private void bindPanel(List<NotifInfo> list) {
        panelList.removeAllViews();
        if (list.isEmpty()) {
            hidePanel();
            return;
        }
        TextView title = text(0.035f, 0x99FFFFFF, false);
        title.setText(R.string.standby_notif_list);
        title.setGravity(Gravity.CENTER);
        panelList.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < list.size() && i < MAX_LIST; i++) {
            NotifInfo n = list.get(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(0.02f);
            panelList.addView(card(n, level(n), countOf(list, n.packageName)), lp);
        }
    }

    private int cardWidth() {
        return land ? px(1.2f) : px(0.92f);
    }

    /** Karta jednoho oznámení: ikona, „Aplikace (2) · 21:14“, nadpis a text podle soukromí. */
    private View card(NotifInfo n, int level, int count) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int pad = px(0.032f);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(round(0xFC202024, px(0.05f)));

        ImageView icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        boolean person = level == SHOW_FULL && n.iconIsPerson && n.icon != null;
        icon.setImageDrawable(person ? n.icon : n.appIcon);
        if (person) Ui.circle(icon);
        int s = px(0.095f);
        card.addView(icon, new LinearLayout.LayoutParams(s, s));

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(px(0.032f));
        card.addView(texts, tlp);

        CharSequence app = !TextUtils.isEmpty(n.appName) ? n.appName : n.packageName;
        String header = count > 1 ? app + " (" + count + ")" : app.toString();
        long when = n.when > 0 && n.when <= System.currentTimeMillis() ? n.when : System.currentTimeMillis();
        header += " · " + DateFormat.getTimeFormat(c).format(new Date(when));
        TextView head = text(0.033f, 0x99FFFFFF, false);
        head.setText(header);
        head.setSingleLine(true);
        head.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(head);

        CharSequence title, body;
        if (level == SHOW_FULL) {
            title = n.title;
            body = n.text;
        } else if (level == SHOW_PUBLIC) {
            title = n.publicTitle;
            body = n.publicText;
        } else {
            title = c.getText(n.otp != null || n.otpHidden ? R.string.standby_notif_code
                    : n.email ? R.string.standby_notif_email
                    : n.message ? R.string.standby_notif_message : R.string.standby_notif_other);
            body = null;
        }
        if (TextUtils.isEmpty(title)) {
            title = body;
            body = null;
        }
        TextView t = text(0.046f, 0xFFFFFFFF, true);
        t.setText(title);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);
        if (!TextUtils.isEmpty(body)) {
            TextView b = text(0.04f, 0xCCFFFFFF, false);
            b.setText(body);
            b.setMaxLines(2);
            b.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(b);
        }
        card.setContentDescription(header + ", " + title + (TextUtils.isEmpty(body) ? "" : ", " + body));
        card.setOnClickListener(v -> {
            hideBanner();
            hidePanel();
            opener.open(n);
        });
        return card;
    }

    private TextView text(float sizeFraction, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * sizeFraction);
        t.setTypeface(Typeface.create(medium ? "google-sans-medium" : "google-sans-text", Typeface.NORMAL));
        t.setTextColor(color);
        return t;
    }

    private static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private int px(float fraction) {
        return Math.round(size * fraction);
    }
}
