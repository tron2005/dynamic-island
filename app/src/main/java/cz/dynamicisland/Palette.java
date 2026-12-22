package cz.dynamicisland;

import android.content.Context;

/**
 * Barvy ostrůvku: pestré (každá událost svou barvou), nebo podle tapety (Material You).
 * Podle tapety se mění jen barvy, které nic neznamenají: ukazatele, kroužky, hodnoty a ikony.
 * Červená varování, zelená a červená tlačítka hovoru a barvy kamery a mikrofonu zůstávají,
 * proto je volající bere přímo přes {@link Context#getColor(int)}.
 */
final class Palette {
    static final int VIVID = 0, WALLPAPER = 1;

    private static volatile boolean wallpaper;

    private Palette() {
    }

    static void set(int mode) {
        wallpaper = mode == WALLPAPER;
    }

    /** Barva ostrůvku pro zdroj R.color.island_*: v režimu podle tapety světlý odstín z palety telefonu. */
    static int get(Context c, int res) {
        if (wallpaper) {
            if (res == R.color.island_blue || res == R.color.island_green) {
                res = android.R.color.system_accent1_200;
            } else if (res == R.color.island_orange) {
                res = android.R.color.system_accent3_200;
            } else if (res == R.color.island_yellow) {
                res = android.R.color.system_accent3_100;
            } else if (res == R.color.island_purple) {
                res = android.R.color.system_accent2_200;
            }
        }
        return c.getColor(res);
    }
}
