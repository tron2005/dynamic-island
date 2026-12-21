package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/** Řádky nastavení sdílené hlavní obrazovkou, podstránkami a průvodcem. */
final class Rows {
    private Rows() {}

    /** Rozhodne, jestli se přepínač smí přepnout hned (false = třeba nejdřív požádat o povolení). */
    interface Guard {
        boolean allow(boolean on);
    }

    static Runnable addSwitch(Context c, SharedPreferences sp, ViewGroup parent, String key, int title, int subtitle) {
        return addSwitch(c, sp, parent, key, title, subtitle, null);
    }

    /**
     * Řádek s přepínačem; klepnutí kamkoli na řádek přepne.
     * @return obnovení stavu přepínače (po návratu na obrazovku se mohl změnit jinde)
     */
    static Runnable addSwitch(Context c, SharedPreferences sp, ViewGroup parent, String key, int title, int subtitle,
                              Guard guard) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_switch, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        ((TextView) row.findViewById(R.id.subtitle)).setText(subtitle);
        Switch toggle = row.findViewById(R.id.toggle);
        Runnable refresh = () -> toggle.setChecked(sp.getBoolean(key, Prefs.defaultBool(key)));
        refresh.run();
        row.setOnClickListener(v -> {
            boolean on = !toggle.isChecked();
            if (guard != null && !guard.allow(on)) return;
            toggle.setChecked(on);
            sp.edit().putBoolean(key, on).apply();
        });
        parent.addView(row);
        return refresh;
    }

    /**
     * Řádek „s podstránkou“ jako v nastavení Androidu: text vlevo otevře podrobnosti,
     * přepínač vpravo za čárou zapíná a vypíná celou skupinu.
     * @return obnovení přepínače
     */
    static Runnable addSwitchWithMore(Context c, SharedPreferences sp, ViewGroup parent, String key, int title,
                                      TextView[] subtitleOut, View.OnClickListener onMore) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_switch_more, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        subtitleOut[0] = row.findViewById(R.id.subtitle);
        row.findViewById(R.id.more).setOnClickListener(onMore);
        Switch toggle = row.findViewById(R.id.toggle);
        toggle.setContentDescription(c.getString(title));
        Runnable refresh = () -> toggle.setChecked(sp.getBoolean(key, Prefs.defaultBool(key)));
        refresh.run();
        toggle.setOnClickListener(v -> sp.edit().putBoolean(key, toggle.isChecked()).apply());
        parent.addView(row);
        return refresh;
    }

    /**
     * Řádek s jezdcem. Během tažení může ukázat zvýrazněný náhled ostrůvku ({@code preview}).
     * @return návrat jezdce na výchozí hodnotu
     */
    static Runnable addSlider(Context c, SharedPreferences sp, ViewGroup parent, String key, int def, int min,
                              int max, int title, IntFunction<String> fmt, int preview) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_slider, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView value = row.findViewById(R.id.value);
        SeekBar seek = row.findViewById(R.id.seek);
        seek.setMin(min);
        seek.setMax(max);
        seek.setContentDescription(c.getString(title));
        int current = sp.getInt(key, def);
        seek.setProgress(current);
        value.setText(fmt.apply(current));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                value.setText(fmt.apply(progress));
                if (fromUser) sp.edit().putInt(key, progress).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                showPreview(preview, true);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                showPreview(preview, false);
            }
        });
        parent.addView(row);
        return () -> seek.setProgress(def);
    }

    /**
     * Jezdce kalibrace kolem kamery (posun, okraj, volitelně šířka kompaktního režimu).
     * @return návraty jezdců na výchozí hodnoty
     */
    static List<Runnable> addCalibrationSliders(Context c, SharedPreferences sp, ViewGroup parent, boolean withWidth) {
        IntFunction<String> px = v -> (v > 0 ? "+" : "") + v + " px";
        int circle = IslandService.PREVIEW_CIRCLE;
        List<Runnable> resets = new ArrayList<>();
        resets.add(addSlider(c, sp, parent, Prefs.OFFSET_X, 0, -60, 60, R.string.cal_x, px, circle));
        resets.add(addSlider(c, sp, parent, Prefs.OFFSET_Y, 0, -60, 60, R.string.cal_y, px, circle));
        resets.add(addSlider(c, sp, parent, Prefs.SIZE, 0, -24, 48, R.string.cal_size, px, circle));
        if (withWidth) {
            resets.add(addSlider(c, sp, parent, Prefs.COMPACT_WIDTH, Prefs.DEF_COMPACT_WIDTH, 36, 110,
                    R.string.cal_width, v -> v + " dp", IslandService.PREVIEW_COMPACT));
        }
        return resets;
    }

    /** Vrátí kalibraci na výchozí hodnoty (v nastavení i na jezdcích). */
    static void resetCalibration(SharedPreferences sp, List<Runnable> resets) {
        SharedPreferences.Editor e = sp.edit();
        for (String k : Prefs.CALIBRATION_KEYS) e.remove(k);
        e.apply();
        for (Runnable r : resets) r.run();
    }

    /** Během tažení jezdce ukáže zvýrazněný ostrůvek (kroužek kolem kamery nebo kompaktní šířku). */
    private static void showPreview(int preview, boolean dragging) {
        IslandService s = IslandService.get();
        if (s != null && preview != IslandService.PREVIEW_NONE) s.setCalibrationPreview(preview, dragging);
    }
}
