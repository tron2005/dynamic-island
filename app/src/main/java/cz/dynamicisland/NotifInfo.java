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
}
