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

        Action(CharSequence title, PendingIntent intent) {
            this.title = title;
            this.intent = intent;
        }
    }

    String key, packageName;
    CharSequence appName, title, text;
    Drawable appIcon, icon;
    boolean iconIsPerson, autoCancel, test;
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
        if (lowPriority) return -1;
        if (isNavigation()) return 4;
        if (chrono && chronoCountDown) return 3;
        if (chrono) return 2;
        if (hasProgress()) return 1;
        return 0;
    }
}
