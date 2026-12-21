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
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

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
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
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
        for (StatusBarNotification sbn : all) {
            if (getPackageName().equals(sbn.getPackageName())) continue;
            NotifInfo info = parse(this, sbn);
            if (info.callType != NotifInfo.CALL_NONE) s.onCallNotification(info);
            else if (markAlarm(this, sbn, info)) s.onLiveNotification(info);
            else if (isLive(sbn, info, null)) s.onLiveNotification(info);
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
        info.accent = ctx.getColor(R.color.island_orange);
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
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if (sbn.isOngoing() || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        String cat = n.category;
        if (Notification.CATEGORY_TRANSPORT.equals(cat) || Notification.CATEGORY_PROGRESS.equals(cat)
                || Notification.CATEGORY_SERVICE.equals(cat) || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat) || Notification.CATEGORY_NAVIGATION.equals(cat)) {
            return;
        }
        if (rankingMap != null) {
            Ranking r = new Ranking();
            if (rankingMap.getRanking(sbn.getKey(), r)) {
                // Tichá oznámení, režim Nerušit a pozastavené aplikace ostrůvek nevyruší.
                if (r.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) return;
                if (!r.matchesInterruptionFilter()) return;
                if (r.isSuspended()) return;
            }
        }
        if (TextUtils.isEmpty(info.title) && TextUtils.isEmpty(info.text)) return;

        int hash = Objects.hash(String.valueOf(info.title), String.valueOf(info.text));
        Integer prev = shown.put(sbn.getKey(), hash);
        boolean alertOnce = (n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0;
        if (prev != null && (alertOnce || prev == hash)) return;

        s.onNotificationPosted(info);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankingMap) {
        shown.remove(sbn.getKey());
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

    // ------------------------------------------------------------------ parsování

    @SuppressWarnings("deprecation")

    static NotifInfo parse(Context ctx, StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle e = n.extras;
        NotifInfo i = new NotifInfo();
        i.key = sbn.getKey();
        i.packageName = sbn.getPackageName();
        i.when = n.when != 0 ? n.when : sbn.getPostTime();
        i.contentIntent = n.contentIntent;
        i.category = n.category;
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

        if (n.actions != null && i.callType == NotifInfo.CALL_NONE) {
            for (Notification.Action a : n.actions) {
                if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) continue; // odpověď textem neumíme
                if (a.actionIntent == null || TextUtils.isEmpty(a.title)) continue;
                i.actions.add(new NotifInfo.Action(a.title, a.actionIntent));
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

    private static Drawable load(Context ctx, Icon icon) {
        try {
            return icon.loadDrawable(ctx);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
