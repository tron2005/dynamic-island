package cz.dynamicisland;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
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

    /**
     * Před nastavením služby přístupnosti krátce vysvětlí, k čemu ji ostrůvek potřebuje a co nedělá.
     * Systém totiž u každé služby ukáže obecné varování, které zní hůř, než co ostrůvek opravdu dělá.
     */
    static void explainAccessibility(Activity a) {
        new android.app.AlertDialog.Builder(a)
                .setTitle(R.string.acc_explain_title)
                .setMessage(R.string.acc_explain_text)
                .setPositiveButton(R.string.acc_explain_open, (d, w) -> openAccessibility(a))
                .setNegativeButton(R.string.acc_explain_later, null)
                .show();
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

    /** Přístup k oznámením přímo pro ostrůvek; kde tahle stránka není, seznam všech aplikací s přístupem. */
    static Intent notificationSettings(Context c) {
        Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        new ComponentName(c, NotificationListener.class).flattenToString());
        return detail.resolveActivity(c.getPackageManager()) != null ? detail
                : new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
    }

    static void openNotifications(Activity a) {
        try {
            a.startActivity(notificationSettings(a));
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    /** Vizualizér podle skutečné hudby. */
    static boolean mic(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    static boolean calendar(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Bluetooth („Zařízení v okolí“): kvůli názvu a baterii připojených sluchátek. */
    static boolean bluetooth(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Běh na pozadí bez omezení (aplikace je vyjmutá z úspory baterie). */
    static boolean background(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** Systémový dotaz „Povolit aplikaci běh na pozadí?“; kdyby nešel, seznam aplikací v úspoře baterie. */
    @android.annotation.SuppressLint("BatteryLife")
    static void requestBackground(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.fromParts("package", a.getPackageName(), null)));
        } catch (RuntimeException e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (RuntimeException ignored) {
                openAppInfo(a);
            }
        }
    }

    /** Zkopíruje údaje o telefonu do schránky (Android sám ukáže, že se zkopírovalo). */
    static void copyReport(Context c) {
        android.content.ClipboardManager cm = c.getSystemService(android.content.ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(android.content.ClipData.newPlainText(c.getString(R.string.report_clip_label),
                    Device.report(c)));
        }
    }

    /** Informace o aplikaci – tam se povolují „omezená nastavení“ u aplikací mimo Google Play. */
    static void openAppInfo(Activity a) {
        a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", a.getPackageName(), null)));
    }
}
