package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;

/** Řádky nastavení sdílené hlavní obrazovkou a podstránkami. */
final class Rows {
    private Rows() {}

    /**
     * Řádek s přepínačem; klepnutí kamkoli na řádek přepne.
     * @return obnovení stavu přepínače (po návratu na obrazovku se mohl změnit jinde)
     */
    static Runnable addSwitch(Context c, SharedPreferences sp, ViewGroup parent, String key, int title, int subtitle) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_switch, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        ((TextView) row.findViewById(R.id.subtitle)).setText(subtitle);
        Switch toggle = row.findViewById(R.id.toggle);
        Runnable refresh = () -> toggle.setChecked(sp.getBoolean(key, Prefs.defaultBool(key)));
        refresh.run();
        row.setOnClickListener(v -> {
            boolean on = !toggle.isChecked();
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
}
