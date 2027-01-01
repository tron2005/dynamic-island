package cz.dynamicisland;

import android.app.PendingIntent;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;

/** Zjednodušené oznámení pro zobrazení v ostrůvku. */
final class NotifInfo {
    static final int CALL_NONE = 0, CALL_INCOMING = 1, CALL_ONGOING = 2;

    static final class Action {
        final CharSequence title;
        final PendingIntent intent;
        /** Akce samotného ostrůvku (např. Skrýt u schůzky); má přednost před intent. */
        final Runnable run;
        /** Odpověď textem (Odpovědět u zprávy): ostrůvek otevře okno na psaní. */
        android.app.RemoteInput remoteInput;

        Action(CharSequence title, PendingIntent intent) {
            this(title, intent, null);
        }

        Action(CharSequence title, PendingIntent intent, Runnable run) {
            this.title = title;
            this.intent = intent;
            this.run = run;
        }
    }

    String key, packageName;
    CharSequence appName, title, text;
    Drawable appIcon, icon;
    /** Fotka v oznámení (BigPicture nebo obrázek v poslední zprávě), zmenšená. */
    android.graphics.Bitmap picture;
    boolean iconIsPerson, autoCancel, test;
    /** Jde z lišty smazat (aplikace to nezakázala). */
    boolean clearable;
    PendingIntent contentIntent;
    final List<Action> actions = new ArrayList<>();

    int callType = CALL_NONE;
    PendingIntent answerIntent, declineIntent, hangUpIntent;
    long when;

    // Živé aktivity (minutka, stopky, navigace, stahování…).
    String category;
    Drawable smallIcon;
    int progress, progressMax;
    boolean indeterminate, chrono, chronoCountDown;
    /** Vytvořené ostrůvkem samotným (svítilna) – nejsou z žádné aplikace. */
    boolean system;
    /** Ustoupí hudbě i ostatním aktivitám (např. Nezhasínat displej). */
    boolean lowPriority;
    /** Ověřovací kód z textu, nebo null. */
    String otp;
    /** Android obsah skryl (citlivé oznámení, Android 15+). */
    boolean otpHidden;
    /** Zvonící budík nebo doběhlá minutka: ostrůvek se sám rozbalí s tlačítky. */
    boolean alarm;
    /** Blížící se událost z kalendáře (vytváří ji ostrůvek sám). */
    boolean calendar;
    /** Barva ikony (např. barva kalendáře); 0 = bílá. */
    int accent;
    /** Barva, kterou si oznámení samo určilo (Notification.color), 0 = žádná. */
    int color;
    /** Vlastní barva aplikace z výběru aplikací (ARGB), 0 = výchozí barvy; doplní služba. */
    int appColor;
    /** Krátký stav vpravo v kompaktním ostrůvku („9 min“) a v hlavičce rozbaleného („za 9 min“). */
    CharSequence compactValue, headerValue;
    /** compactValue je slovní údaj z oznámení (ne čas nebo číslo) – na zamčený telefon nepatří. */
    boolean compactIsText;
    /** Barva krátkého stavu; 0 = bílá. */
    int valueColor;
    /** Trénink (Sport): vzdálenost „2,35 km“ a tempo „5:12 /km“ nebo rychlost; null = není trénink. */
    String sportDistance, sportPace;
    /** V textu oznámení nic dalšího není – v rozbaleném ostrůvku stačí řádek s údaji. */
    boolean sportTextRedundant;

    /** Kdy oznámení přišlo do telefonu (ms), 0 = právě teď. */
    long posted;
    /** Druh oznámení (klíč z {@link NotifKinds}), null = neznámý. */
    String kind;

    // Soukromí na spořiči (doplní NotificationListener.privacy).
    /** Zpráva, SMS nebo e-mail: na zamčeném telefonu jen „Nová zpráva“. */
    boolean message, email;
    /** Aplikace ze zpravodajství: titulky smí být vidět i zamčené. */
    boolean news;
    /** Z pracovního profilu: zamčené jen že přišlo. */
    boolean work;
    /** Viditelnost na zamčené obrazovce (Notification.VISIBILITY_*) včetně omezení z kanálu. */
    int lockVisibility = android.app.Notification.VISIBILITY_PRIVATE;
    /** Veřejná verze oznámení: co aplikace sama dovolí ukázat zamčené. */
    CharSequence publicTitle, publicText;

    boolean hasProgress() {
        return progressMax > 0 && !indeterminate;
    }

    float progressFraction() {
        return progressMax > 0 ? Math.max(0f, Math.min(1f, progress / (float) progressMax)) : 0f;
    }

    boolean isNavigation() {
        return android.app.Notification.CATEGORY_NAVIGATION.equals(category);
    }

    /** Čím vyšší, tím důležitější pro kompaktní ostrůvek, když běží víc aktivit naráz. */
    int liveScore() {
        if (alarm) return 10;
        if (lowPriority) return -1;
        if (isNavigation()) return 4;
        if (chrono && chronoCountDown) return 3;
        if (chrono) return 2;
        if (hasProgress()) return 1;
        return 0;
    }
}
