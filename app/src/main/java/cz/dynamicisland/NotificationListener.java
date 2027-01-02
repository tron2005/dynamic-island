package cz.dynamicisland;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Přijímá oznámení a předává je ostrůvku. Zároveň slouží jako „klíč“
 * k MediaSessionManageru (bez přístupu k oznámením Android nedovolí číst přehrávání).
 */
public class NotificationListener extends NotificationListenerService {

    private static volatile NotificationListener instance;

    static NotificationListener get() {
        return instance;
    }

    /** Klíč oznámení → otisk naposledy zobrazeného obsahu (aby se aktualizace neopakovaly). */
    private final Map<String, Integer> shown = new HashMap<>();

    @Override
    public void onListenerConnected() {
        instance = this;
        rememberWaiting();
        IslandService s = IslandService.get();
        if (s != null) s.onNotificationAccessReady();
        checkIslandService();
        if (accessibilityObserver == null) {
            accessibilityObserver = new android.database.ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    handler.removeCallbacks(checkService);
                    handler.postDelayed(checkService, 3000);
                }
            };
            getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor(
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, accessibilityObserver);
        }
    }

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private android.database.ContentObserver accessibilityObserver;
    private final Runnable checkService = this::checkIslandService;

    /**
     * Pokročilé (Shizuku): když systém službu ostrůvku vypnul, zapne ji znovu. A když ostrůvek neběží,
     * vrátí systémová vyskakovací oznámení, aby žádné nezapadlo. Tahle služba běží nezávisle na ostrůvku.
     */
    private void checkIslandService() {
        if (!ShizukuSupport.canWriteSettings(this)) return;
        if (ShizukuSupport.ensureAccessibility(this)) return;
        if (IslandService.get() == null && !Permissions.accessibility(this)) {
            ShizukuSupport.apply(this, Prefs.load(this), false);
        }
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
        tellDisconnected();
    }

    /** Ostrůvek si ověří, jestli přišel i o povolení, nebo se systém jen přepojuje. */
    private static void tellDisconnected() {
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            IslandService s = IslandService.get();
            if (s != null && instance == null) s.onNotificationAccessLost();
        }, 1000);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        tellDisconnected();
        handler.removeCallbacksAndMessages(null);
        if (accessibilityObserver != null) {
            getContentResolver().unregisterContentObserver(accessibilityObserver);
            accessibilityObserver = null;
        }
        super.onDestroy();
    }

    /** Najde už probíhající hovory a živé aktivity (např. po restartu služby). */
    void rescanOngoing() {
        IslandService s = IslandService.get();
        if (s == null) return;
        StatusBarNotification[] all;
        try {
            all = getActiveNotifications();
        } catch (RuntimeException e) {
            return;
        }
        if (all == null) return;
        RankingMap ranking = getCurrentRanking();
        for (StatusBarNotification sbn : all) {
            if (getPackageName().equals(sbn.getPackageName())) continue;
            NotifInfo info = parse(this, sbn);
            if (info.callType != NotifInfo.CALL_NONE) s.onCallNotification(info);
            else if (markAlarm(this, sbn, info)) s.onLiveNotification(info);
            else if (isLive(sbn, info, ranking)) s.onLiveNotification(info);
            else if (isPopup(sbn, info)) noteKind(sbn, info, rankingOf(ranking, sbn));   // ať je z čeho vybírat hned
        }
    }

    /**
     * Zvonící budík nebo doběhlá minutka: aplikace Hodiny k oznámení přidá celoobrazovkové okno.
     * Běžící minutka nebo budík „za 2 hodiny“ ho nemají, ty zůstanou obyčejnou živou aktivitou.
     */
    static boolean markAlarm(Context ctx, StatusBarNotification sbn, NotifInfo info) {
        Notification n = sbn.getNotification();
        if (n.fullScreenIntent == null) return false;
        boolean clockApp = sbn.getPackageName().toLowerCase(java.util.Locale.ROOT).contains("clock");
        if (!Notification.CATEGORY_ALARM.equals(n.category) && !clockApp) return false;
        info.alarm = true;
        info.accent = Palette.get(ctx, R.color.island_orange);
        info.chrono = false;   // minutka po doběhnutí počítá čas navíc – v ostrůvku stačí tlačítka
        if (TextUtils.isEmpty(info.title) && TextUtils.isEmpty(info.text)) {
            info.title = info.appName;
            info.text = ctx.getString(R.string.alarm_ringing);
        }
        return true;
    }

    /**
     * Probíhající činnost vhodná pro ostrůvek: odpočet/stopky (chronometr), navigace,
     * stahování s průběhem, nebo oznámení, které si o zvýraznění řeklo samo (Android 16 Live Updates).
     */
    private static boolean isLive(StatusBarNotification sbn, NotifInfo info, RankingMap rankingMap) {
        Notification n = sbn.getNotification();
        if ("android".equals(sbn.getPackageName())) return false;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false;
        String template = n.extras.getString(Notification.EXTRA_TEMPLATE);
        boolean promoted = n.extras.getBoolean("android.requestPromotedOngoing")
                || (template != null && template.endsWith("ProgressStyle"));
        boolean ongoing = sbn.isOngoing() || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        if (!ongoing && !promoted) return false;
        if (rankingMap != null) {
            Ranking r = new Ranking();
            if (rankingMap.getRanking(sbn.getKey(), r)) {
                if (r.getImportance() <= NotificationManager.IMPORTANCE_MIN || r.isSuspended()) return false;
            }
        }
        if (TextUtils.isEmpty(info.title) && TextUtils.isEmpty(info.text) && !info.chrono) return false;
        if (promoted) return true;
        // Služby na pozadí (VPN, synchronizace…) často ukazují běžící čas, ale živá aktivita to není.
        String cat = n.category;
        if (Notification.CATEGORY_SERVICE.equals(cat) || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat) || Notification.CATEGORY_TRANSPORT.equals(cat)) {
            return false;
        }
        return promoted || info.chrono || info.hasProgress() || info.isNavigation()
                || Notification.CATEGORY_STOPWATCH.equals(n.category);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankingMap) {
        IslandService s = IslandService.get();
        if (s == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        NotifInfo info = parse(this, sbn);

        if (isAmbientMusic(sbn)) {             // Pixel: Co právě hraje (tichá oznámení, proto před filtry)
            s.onAmbientMusic(info);
            return;
        }
        if (info.callType != NotifInfo.CALL_NONE) {
            s.onCallNotification(info);
            return;
        }
        if (markAlarm(this, sbn, info)) {
            s.onLiveNotification(info);
            return;
        }
        if (isLive(sbn, info, rankingMap)) {
            s.onLiveNotification(info);
            return;
        }
        s.onLiveEnded(sbn.getKey());   // např. dokončené stahování už není „živé“
        if (!isPopup(sbn, info) || isReplay(sbn)) return;
        Ranking r = rankingOf(rankingMap, sbn);
        // Tichá oznámení, režim Nerušit a pozastavené aplikace ostrůvek nevyruší.
        if (!noteKind(sbn, info, r)) return;
        if (r != null && (!r.matchesInterruptionFilter() || r.isSuspended())) return;

        int hash = Objects.hash(String.valueOf(info.title), String.valueOf(info.text));
        Integer prev = shown.put(sbn.getKey(), hash);
        boolean alertOnce = (n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0;
        if (prev != null && (alertOnce || prev == hash)) return;

        privacy(this, sbn, info, rankingMap);
        s.onNotificationPosted(info);
    }

    /** Klíč → čas oznámení, která ležela v liště už při startu (třeba před aktualizací aplikace). */
    private final Map<String, Long> waiting = new HashMap<>();

    private void rememberWaiting() {
        waiting.clear();
        long fresh = System.currentTimeMillis() - 2000;   // co přišlo právě teď, smí vyskočit
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (sbn.getPostTime() < fresh) waiting.put(sbn.getKey(), sbn.getPostTime());
            }
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Když aplikaci přijde další oznámení, systém je seskupí a to starší pošle znovu, jako by právě přišlo.
     * {@link #shown} ho pozná, jen pokud ho ostrůvek už ukázal; po startu by vyskočilo i hodiny staré.
     */
    private boolean isReplay(StatusBarNotification sbn) {
        Long time = waiting.get(sbn.getKey());
        return time != null && time == sbn.getPostTime();
    }

    /** Jednorázové oznámení s textem, ne souhrn skupiny, trvalá služba, přehrávač nebo stav systému. */
    private static boolean isPopup(StatusBarNotification sbn, NotifInfo info) {
        Notification n = sbn.getNotification();
        if ((n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_FOREGROUND_SERVICE)) != 0) return false;
        if (sbn.isOngoing() || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false;
        String cat = n.category;
        if (Notification.CATEGORY_TRANSPORT.equals(cat) || Notification.CATEGORY_PROGRESS.equals(cat)
                || Notification.CATEGORY_SERVICE.equals(cat) || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat) || Notification.CATEGORY_NAVIGATION.equals(cat)) {
            return false;
        }
        return !TextUtils.isEmpty(info.title) || !TextUtils.isEmpty(info.text);
    }

    private static Ranking rankingOf(RankingMap map, StatusBarNotification sbn) {
        Ranking r = new Ranking();
        return map != null && map.getRanking(sbn.getKey(), r) ? r : null;
    }

    /**
     * Zapamatuje si druh oznámení, aby ho šlo ve výběru aplikací vypnout.
     * @return false = tiché oznámení; do ostrůvku nepřijde nikdy, takže ve výběru nemá co dělat
     */
    private boolean noteKind(StatusBarNotification sbn, NotifInfo info, Ranking r) {
        if (r == null) return true;
        if (r.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) return false;
        info.kind = NotifKinds.note(this, sbn.getPackageName(), r.getChannel());
        return true;
    }

    /** E-mailové aplikace, které kategorii e-mail nenastavují. */
    private static final java.util.Set<String> EMAIL_APPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider",
            "ch.protonmail.android", "com.yahoo.mobile.client.android.mail", "cz.seznam.email"));
    /** Komunikátory, které kategorii zpráva nenastavují vždy. */
    private static final java.util.Set<String> MESSAGE_APPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
            "com.facebook.orca", "com.instagram.android", "com.viber.voip", "com.discord", "com.Slack",
            "com.microsoft.teams", "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.snapchat.android", "com.google.android.apps.dynamite"));
    private static final Map<String, Boolean> newsApps = new HashMap<>();

    /**
     * Pro spořič při nabíjení: co je to za oznámení a co z něj smí být vidět na zamčeném telefonu
     * (viditelnost z oznámení i z nastavení jeho kanálu, veřejná verze textu).
     */
    static void privacy(Context ctx, StatusBarNotification sbn, NotifInfo info, RankingMap rankingMap) {
        Notification n = sbn.getNotification();
        String pkg = sbn.getPackageName(), cat = n.category;
        String tpl = n.extras.getString(Notification.EXTRA_TEMPLATE);
        info.email = Notification.CATEGORY_EMAIL.equals(cat) || EMAIL_APPS.contains(pkg);
        info.message = info.email || Notification.CATEGORY_MESSAGE.equals(cat)
                || (tpl != null && tpl.contains("MessagingStyle")) || n.extras.containsKey(Notification.EXTRA_MESSAGES)
                || MESSAGE_APPS.contains(pkg) || pkg.equals(android.provider.Telephony.Sms.getDefaultSmsPackage(ctx));
        info.news = isNews(ctx, pkg);
        info.work = !android.os.Process.myUserHandle().equals(sbn.getUser());
        int vis = n.visibility;
        if (rankingMap != null) {
            Ranking r = new Ranking();
            if (rankingMap.getRanking(sbn.getKey(), r)) {
                // Nastavení uživatele a kanálu může viditelnost jen zpřísnit.
                int o = r.getLockscreenVisibilityOverride();
                if (o != Ranking.VISIBILITY_NO_OVERRIDE) vis = Math.min(vis, o);
                android.app.NotificationChannel ch = r.getChannel();
                int cv = ch != null ? ch.getLockscreenVisibility() : Ranking.VISIBILITY_NO_OVERRIDE;
                if (cv != Ranking.VISIBILITY_NO_OVERRIDE) vis = Math.min(vis, cv);
            }
        }
        info.lockVisibility = vis;
        if (n.publicVersion != null) {
            Bundle e = n.publicVersion.extras;
            info.publicTitle = e.getCharSequence(Notification.EXTRA_TITLE);
            info.publicText = e.getCharSequence(Notification.EXTRA_TEXT);
        }
    }

    private static boolean isNews(Context ctx, String pkg) {
        synchronized (newsApps) {
            Boolean known = newsApps.get(pkg);
            if (known != null) return known;
            boolean news = false;
            try {
                news = ctx.getPackageManager().getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_NEWS;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            newsApps.put(pkg, news);
            return news;
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap) {
        shown.remove(sbn.getKey());
        waiting.remove(sbn.getKey());
        IslandService s = IslandService.get();
        if (s != null) s.onNotificationRemoved(sbn.getKey());
    }

    static void cancel(String key) {
        NotificationListener l = instance;
        if (l == null || key == null) return;
        try {
            l.cancelNotification(key);
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Kolik oznámení čeká v liště (bez trvalých, tichých na pozadí a souhrnů skupin) a ikony jejich aplikací
     * od nejnovější, nejvýš pět.
     */
    static int waiting(Context c, java.util.List<android.graphics.drawable.Drawable> icons) {
        NotificationListener l = instance;
        if (l == null) return 0;
        int count = 0;
        try {
            StatusBarNotification[] active = l.getActiveNotifications();
            if (active == null) return 0;
            java.util.Arrays.sort(active, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
            RankingMap ranking = l.getCurrentRanking();
            Ranking r = new Ranking();
            java.util.Set<String> apps = new java.util.HashSet<>();
            for (StatusBarNotification sbn : active) {
                if (!sbn.isClearable() || c.getPackageName().equals(sbn.getPackageName())) continue;
                if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (ranking != null && ranking.getRanking(sbn.getKey(), r)
                        && (r.getImportance() <= android.app.NotificationManager.IMPORTANCE_MIN || r.isSuspended())) continue;
                count++;
                if (apps.size() >= 5 || !apps.add(sbn.getPackageName())) continue;
                try {
                    icons.add(c.getPackageManager().getApplicationIcon(sbn.getPackageName()));
                } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                }
            }
        } catch (RuntimeException e) {
            android.util.Log.w("DynamicIsland", "Oznámení nejde spočítat", e);
        }
        return count;
    }

    /**
     * Smaže oznámení z lišty. Nechá ta, ve kterých mezitím přibylo něco nového (další zpráva v chatu).
     * S posledním oznámením skupiny zmizí i její souhrn, jinak by po chatu v liště zbyl prázdný řádek.
     */
    static void delete(java.util.List<NotifInfo> list) {
        NotificationListener l = instance;
        if (l == null) return;
        try {
            StatusBarNotification[] active = l.getActiveNotifications();
            if (active == null) return;
            java.util.Set<String> gone = new java.util.HashSet<>(), groups = new java.util.HashSet<>();
            for (NotifInfo n : list) {
                if (n.test) continue;
                for (StatusBarNotification sbn : active) {
                    if (!sbn.getKey().equals(n.key) || !sbn.isClearable()) continue;
                    NotifInfo now = parse(l, sbn);
                    if (!String.valueOf(now.title).equals(String.valueOf(n.title))
                            || !String.valueOf(now.text).equals(String.valueOf(n.text))) continue;
                    l.cancelNotification(n.key);
                    gone.add(n.key);
                    if (sbn.isGroup()) groups.add(sbn.getGroupKey());
                }
            }
            for (String g : groups) {
                StatusBarNotification summary = null;
                boolean others = false;
                for (StatusBarNotification sbn : active) {
                    if (!g.equals(sbn.getGroupKey()) || gone.contains(sbn.getKey())) continue;
                    if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) summary = sbn;
                    else others = true;
                }
                if (!others && summary != null && summary.isClearable()) l.cancelNotification(summary.getKey());
            }
        } catch (RuntimeException e) {
            android.util.Log.w("DynamicIsland", "Oznámení nejde smazat", e);
        }
    }

    // ------------------------------------------------------------------ parsování

    /**
     * Android 17 MetricStyle (třeba minutka a stopky v Hodinách od Googlu): oznámení nemá titulek ani text,
     * údaje jsou v seznamu „metrik“ – popisek („Časovač na 5 min“) a hodnota. Běžící čas má okamžik nuly
     * v elapsedRealtime, ze kterého uděláme obyčejný odpočet nebo stopky.
     */
    private static void parseMetric(Bundle e, NotifInfo i) {
        ArrayList<Bundle> metrics;
        try {
            metrics = e.getParcelableArrayList("android.metrics", Bundle.class);
        } catch (RuntimeException ex) {
            return;
        }
        if (metrics == null || metrics.isEmpty()) return;
        int index = e.getInt("android.metrics.criticalIndex", 0);
        Bundle m = metrics.get(index >= 0 && index < metrics.size() ? index : 0);
        if (m == null) return;
        CharSequence label = m.getCharSequence("label");
        if (TextUtils.isEmpty(i.title)) i.title = label;
        Bundle v = m.getBundle("value");
        if (v == null) return;
        if (v.containsKey("zeroElapsedRealtime")) {
            long zero = v.getLong("zeroElapsedRealtime");
            i.chrono = true;
            i.chronoCountDown = v.getBoolean("countDown");
            i.when = System.currentTimeMillis() + (zero - SystemClock.elapsedRealtime());
            return;
        }
        // Zastavený čas nebo pevná hodnota: ukázat jako krátký text vpravo.
        CharSequence shown = null;
        for (String key : v.keySet()) {
            Object o = v.get(key);
            String k = key.toLowerCase(java.util.Locale.ROOT);
            if (o instanceof CharSequence && !TextUtils.isEmpty((CharSequence) o)) {
                shown = (CharSequence) o;
                i.compactIsText = true;
                break;
            }
            if (o instanceof Long && (k.contains("duration") || k.contains("paused") || k.contains("elapsed"))) {
                shown = duration(Math.abs((Long) o));
            }
        }
        if (shown == null && v.containsKey("value")) {
            Object o = v.get("value");
            if (o instanceof Number) {
                String unit = v.getString("unit");
                shown = o + (TextUtils.isEmpty(unit) ? "" : " " + unit);
            }
        }
        if (!TextUtils.isEmpty(shown)) {
            i.compactValue = shown;
            i.headerValue = shown;
            if (TextUtils.isEmpty(i.text)) i.text = shown;
        }
    }

    /** Všechny hodnoty z MetricStyle za sebou („2,35 km 5:12 /km“) – kvůli tréninku. */
    private static String metricsText(Bundle e) {
        ArrayList<Bundle> metrics;
        try {
            metrics = e.getParcelableArrayList("android.metrics", Bundle.class);
        } catch (RuntimeException ex) {
            return null;
        }
        if (metrics == null) return null;
        StringBuilder sb = new StringBuilder();
        for (Bundle m : metrics) {
            Bundle v = m != null ? m.getBundle("value") : null;
            if (v == null) continue;
            String unit = v.getString("unit");
            for (String key : v.keySet()) {
                Object o = v.get(key);
                if (o instanceof CharSequence && !"unit".equals(key)) sb.append(o).append("  ");
                else if (o instanceof Number && "value".equals(key)) {
                    sb.append(o).append(TextUtils.isEmpty(unit) ? "" : " " + unit).append("  ");
                }
            }
        }
        return sb.toString();
    }

    /** Stejně jako běžící odpočet (Chronometer): 65 000 ms → „01:05“, 3 725 000 ms → „1:02:05“. */
    private static String duration(long ms) {
        long sec = ms / 1000;
        long h = sec / 3600, min = sec / 60 % 60, s = sec % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, min, s)
                : String.format(java.util.Locale.ROOT, "%02d:%02d", min, s);
    }

    @SuppressWarnings("deprecation")

    static NotifInfo parse(Context ctx, StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle e = n.extras;
        NotifInfo i = new NotifInfo();
        i.key = sbn.getKey();
        i.packageName = sbn.getPackageName();
        i.clearable = sbn.isClearable();
        i.when = n.when != 0 ? n.when : sbn.getPostTime();
        i.posted = sbn.getPostTime();
        i.contentIntent = n.contentIntent;
        i.category = n.category;
        i.color = n.color;
        i.progressMax = e.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
        i.progress = e.getInt(Notification.EXTRA_PROGRESS, 0);
        i.indeterminate = e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE);
        i.chrono = e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.when != 0;
        i.chronoCountDown = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN);
        if (n.getSmallIcon() != null) i.smallIcon = load(ctx, n.getSmallIcon());
        i.autoCancel = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;

        PackageManager pm = ctx.getPackageManager();
        ApplicationInfo ai = null;
        try {
            ai = e.getParcelable("android.appInfo", ApplicationInfo.class);
        } catch (RuntimeException ignored) {
        }
        if (ai == null) {
            try {
                ai = pm.getApplicationInfo(i.packageName, 0);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        i.appName = ai != null ? pm.getApplicationLabel(ai) : i.packageName;
        if (ai != null) {
            try {
                i.appIcon = pm.getApplicationIcon(ai);
            } catch (RuntimeException ignored) {
            }
        }

        CharSequence convTitle = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        CharSequence title = convTitle;
        if (TextUtils.isEmpty(title)) title = e.getCharSequence(Notification.EXTRA_TITLE_BIG);
        if (TextUtils.isEmpty(title)) title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (TextUtils.isEmpty(text)) text = e.getCharSequence(Notification.EXTRA_TEXT);

        Icon personIcon = null;
        // MessagingStyle: ukaž poslední zprávu a jejího odesílatele.
        Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence mt = last.getCharSequence("text");
            CharSequence sender = last.getCharSequence("sender");
            Person sp = null;
            try {
                sp = last.getParcelable("sender_person", Person.class);
            } catch (RuntimeException ignored) {
            }
            if (sender == null && sp != null) sender = sp.getName();
            if (!TextUtils.isEmpty(mt)) {
                boolean group = e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || !TextUtils.isEmpty(convTitle);
                if (group && !TextUtils.isEmpty(sender)) {
                    text = sender + ": " + mt;
                } else {
                    text = mt;
                    if (!TextUtils.isEmpty(sender)) title = sender;
                }
                if (sp != null && sp.getIcon() != null) personIcon = sp.getIcon();
            }
        }

        // CallStyle (Telefon od Googlu, WhatsApp, Signal…): typ hovoru a tlačítka.
        int callType = e.getInt("android.callType", 0);
        i.answerIntent = parcelable(e, "android.answerIntent");
        i.declineIntent = parcelable(e, "android.declineIntent");
        i.hangUpIntent = parcelable(e, "android.hangUpIntent");
        if (callType == 1 || (callType == 0 && i.answerIntent != null)) {
            i.callType = NotifInfo.CALL_INCOMING;
        } else if (callType == 2 || callType == 3 || (callType == 0 && i.hangUpIntent != null
                && Notification.CATEGORY_CALL.equals(n.category))) {
            i.callType = NotifInfo.CALL_ONGOING;
        }
        Person caller = null;
        try {
            caller = e.getParcelable("android.callPerson", Person.class);
        } catch (RuntimeException ignored) {
        }
        if (caller != null) {
            if (!TextUtils.isEmpty(caller.getName())) title = caller.getName();
            if (caller.getIcon() != null) personIcon = caller.getIcon();
        }

        Drawable big = personIcon != null ? load(ctx, personIcon) : null;
        boolean isPerson = big != null;
        if (big == null && n.getLargeIcon() != null) {
            big = load(ctx, n.getLargeIcon());
            isPerson = big != null && (caller != null || msgs != null || Notification.CATEGORY_MESSAGE.equals(n.category));
        }
        i.icon = big;
        i.iconIsPerson = isPerson;
        i.title = title;
        i.text = text;
        parseMetric(e, i);
        if (sbn.isOngoing() || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) {
            Sport.apply(i, false, i.title, i.text, e.getCharSequence(Notification.EXTRA_SUB_TEXT), metricsText(e));
        }

        if (i.callType == NotifInfo.CALL_NONE) i.picture = picture(ctx, e, msgs);

        if (n.actions != null && i.callType == NotifInfo.CALL_NONE) {
            for (Notification.Action a : n.actions) {
                if (a.actionIntent == null || TextUtils.isEmpty(a.title)) continue;
                android.app.RemoteInput reply = null;
                if (a.getRemoteInputs() != null) {
                    for (android.app.RemoteInput ri : a.getRemoteInputs()) {
                        if (ri.getAllowFreeFormInput()) reply = ri;
                    }
                    if (reply == null) continue;            // jen předvolené odpovědi – to neumíme
                }
                NotifInfo.Action act = new NotifInfo.Action(a.title, a.actionIntent);
                act.remoteInput = reply;
                i.actions.add(act);
                if (i.actions.size() == 3) break;
            }
        }

        // Ověřovací kód: tlačítko Kopírovat jako první. Skrytý kód (Android 15+): srozumitelná věta místo
        // systémového „citlivý obsah skryt“ a cesta, kde kód najít.
        String code = Otp.find(i.title, i.text);
        if (code != null) {
            i.otp = code;
            i.actions.add(0, new NotifInfo.Action(ctx.getString(R.string.otp_copy, code), null, () -> {
                IslandService s = IslandService.get();
                if (s != null) s.copyOtp(code);
            }));
            while (i.actions.size() > 3) i.actions.remove(i.actions.size() - 1);
        } else if (Otp.isRedacted(i.text)) {
            i.otpHidden = true;
            i.title = ctx.getString(R.string.otp_hidden_title);
            i.text = ctx.getString(R.string.otp_hidden_text);
            i.actions.clear();
            i.actions.add(new NotifInfo.Action(ctx.getString(R.string.otp_show_shade), null, () -> {
                IslandService s = IslandService.get();
                if (s != null) s.openShade();
            }));
        }
        return i;
    }

    private static PendingIntent parcelable(Bundle e, String key) {
        try {
            return e.getParcelable(key, PendingIntent.class);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Oznámení funkce Co právě hraje (Pixel rozpoznal hudbu z okolí). */
    private static boolean isAmbientMusic(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (!"com.google.android.as".equals(pkg) && !"com.google.intelligence.sense".equals(pkg)) return false;
        String ch = sbn.getNotification().getChannelId();
        if (ch == null) return false;
        ch = ch.toLowerCase(java.util.Locale.ROOT);
        return ch.contains("ambientmusic") || ch.contains("ambient_music") || ch.contains("nowplaying")
                || ch.contains("now_playing") || ch.contains("music");
    }

    /** Fotka z oznámení: velký obrázek (BigPicture), nebo obrázek v poslední zprávě chatu. */
    private static android.graphics.Bitmap picture(Context ctx, Bundle e, Parcelable[] msgs) {
        android.graphics.Bitmap bmp = null;
        try {
            bmp = e.getParcelable(Notification.EXTRA_PICTURE, android.graphics.Bitmap.class);
            if (bmp == null) {
                Icon ic = e.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon.class);
                Drawable d = ic != null ? ic.loadDrawable(ctx) : null;
                if (d != null) bmp = toBitmap(d, 720);
            }
            if (bmp == null && msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
                Bundle last = (Bundle) msgs[msgs.length - 1];
                String type = last.getString("type");
                android.net.Uri uri = last.getParcelable("uri", android.net.Uri.class);
                if (uri != null && type != null && type.startsWith("image/")) {
                    android.graphics.ImageDecoder.Source src =
                            android.graphics.ImageDecoder.createSource(ctx.getContentResolver(), uri);
                    bmp = android.graphics.ImageDecoder.decodeBitmap(src, (dec, info, s) -> {
                        int max = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        if (max > 720) dec.setTargetSampleSize(Math.max(1, max / 720));
                        dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
                }
            }
        } catch (Exception | OutOfMemoryError ignored) {   // obrázek bez přístupu nebo poškozený – bez fotky
            return null;
        }
        if (bmp == null) return null;
        int max = Math.max(bmp.getWidth(), bmp.getHeight());
        if (max > 720) {
            float k = 720f / max;
            bmp = android.graphics.Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * k),
                    Math.round(bmp.getHeight() * k), true);
        }
        return bmp;
    }

    private static android.graphics.Bitmap toBitmap(Drawable d, int max) {
        int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
        float k = Math.min(1f, max / (float) Math.max(w, h));
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, Math.round(w * k)),
                Math.max(1, Math.round(h * k)), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        d.setBounds(0, 0, b.getWidth(), b.getHeight());
        d.draw(c);
        return b;
    }

    private static Drawable load(Context ctx, Icon icon) {
        try {
            return icon.loadDrawable(ctx);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
