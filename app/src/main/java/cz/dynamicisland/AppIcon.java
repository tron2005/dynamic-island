package cz.dynamicisland;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Ikona aplikace na výběr. Každá ikona je samostatný vstup do seznamu aplikací (activity-alias
 * v manifestu); zapnutý je vždy právě jeden. Výchozí se jmenuje .MainActivity jako před verzí 1.30.0,
 * takže zástupci na ploše po aktualizaci zůstanou.
 */
final class AppIcon {
    private static final String[] ALIASES = {"MainActivity", "IconDark", "IconVivid", "IconSimple"};
    static final int[] NAMES = {R.string.app_icon_default, R.string.app_icon_dark, R.string.app_icon_vivid,
            R.string.app_icon_simple};
    static final int[] ICONS = {R.mipmap.ic_launcher, R.mipmap.ic_launcher_dark, R.mipmap.ic_launcher_vivid,
            R.mipmap.ic_launcher_simple};

    private AppIcon() {
    }

    static ComponentName component(Context c, int icon) {
        return new ComponentName(c.getPackageName(), "cz.dynamicisland." + ALIASES[icon]);
    }

    /** Která ikona je teď zapnutá (podle systému, ne podle uloženého nastavení). */
    static int current(Context c) {
        PackageManager pm = c.getPackageManager();
        for (int i = 1; i < ALIASES.length; i++) {
            if (pm.getComponentEnabledSetting(component(c, i)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Zapne vybranou ikonu a ostatní vypne, vše najednou. Ostatní se vrací na výchozí stav z manifestu,
     * takže výchozí ikona nepotřebuje žádný zvláštní zápis.
     */
    static void set(Context c, int icon) {
        List<PackageManager.ComponentEnabledSetting> list = new ArrayList<>();
        for (int i = 0; i < ALIASES.length; i++) {
            int state;
            if (i == icon) state = i == 0 ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    : PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
            else state = i == 0 ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            list.add(new PackageManager.ComponentEnabledSetting(component(c, i), state,
                    PackageManager.DONT_KILL_APP));
        }
        c.getPackageManager().setComponentEnabledSettings(list);
    }

    /** Spuštění nastavení přes zapnutou ikonu (otevřené přes vypnutou by systém zavřel). */
    static Intent launch(Context c, int icon) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component(c, icon))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }
}
