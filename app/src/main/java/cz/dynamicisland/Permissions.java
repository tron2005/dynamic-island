package cz.dynamicisland;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;

/** Dvě povolení, bez kterých ostrůvek nefunguje, a cesty do systémového nastavení k nim. */
final class Permissions {
    private Permissions() {}

    /** Služba přístupnosti: jediný typ okna, který smí kreslit přes horní lištu. */
    static boolean accessibility(Context c) {
        if (IslandService.get() != null) return true;
        String enabled = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabled)) return false;
        ComponentName me = new ComponentName(c, IslandService.class);
        for (String s : enabled.split(":")) {
            if (me.equals(ComponentName.unflattenFromString(s))) return true;
        }
        return false;
    }

    /** Přístup k oznámením: hudba, hovory, oznámení a živé aktivity. */
    static boolean notifications(Context c) {
        return c.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(c, NotificationListener.class));
    }

    static boolean all(Context c) {
        return accessibility(c) && notifications(c);
    }

    static void openAccessibility(Activity a) {
        Intent detail = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, new ComponentName(a, IslandService.class).flattenToString());
        try {
            a.startActivity(detail);
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    static void openNotifications(Activity a) {
        Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        new ComponentName(a, NotificationListener.class).flattenToString());
        try {
            a.startActivity(detail);
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    /** Informace o aplikaci – tam se povolují „omezená nastavení“ u aplikací mimo Google Play. */
    static void openAppInfo(Activity a) {
        a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", a.getPackageName(), null)));
    }
}
