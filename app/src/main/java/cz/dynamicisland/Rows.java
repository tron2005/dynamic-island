package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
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

    /** Přidat řádek a označit ho, aby ho našlo hledání v nastavení (SettingsSearch). */
    static void addRow(ViewGroup parent, View row) {
        row.setTag(R.id.search_row, Boolean.TRUE);
        View above = parent.getChildAt(parent.getChildCount() - 1);
        parent.addView(row);
        // Přepínač hned pod tlačítky by na nich byl nalepený (řada tlačítek nemá dole vlastní mezeru).
        if (above != null && above.getTag(R.id.ends_with_buttons) != null
                && row.getTag(R.id.ends_with_buttons) == null) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            lp.topMargin = Ui.dp(parent.getContext(), 8);
            row.setLayoutParams(lp);
        }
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
        addRow(parent, row);
        return refresh;
    }

    static final int[] SWATCH_NAMES = {R.string.edge_c_red, R.string.edge_c_orange, R.string.edge_c_yellow,
            R.string.edge_c_green, R.string.edge_c_blue, R.string.edge_c_purple, R.string.edge_c_white};

    /**
     * Řada barevných koleček ({@link IslandGlow#SWATCHES}) do připraveného řádku. S {@code withDefault}
     * je první prázdné kolečko „výchozí barvy“ (hodnota -1).
     * @return obnovení kroužku u vybrané barvy
     */
    static Runnable addSwatches(Context c, LinearLayout row, int count, boolean withDefault,
                                java.util.function.IntSupplier selected, java.util.function.IntConsumer onPick) {
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(c, 4), 0, 0);
        int first = withDefault ? -1 : 0;
        View[] dots = new View[count - first];
        for (int i = first; i < count; i++) {
            int value = i;
            android.widget.FrameLayout cell = new android.widget.FrameLayout(c);
            row.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1f));
            View dot = new View(c);
            int size = Ui.dp(c, 34);
            cell.addView(dot, new android.widget.FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER));
            cell.setContentDescription(c.getString(i < 0 ? R.string.app_color_default : SWATCH_NAMES[i]));
            cell.setOnClickListener(v -> onPick.accept(value));
            dots[i - first] = dot;
        }
        Runnable refresh = () -> {
            int sel = selected.getAsInt();
            for (int i = first; i < count; i++) {
                android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
                d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                d.setColor(i < 0 ? 0 : 0xFF000000 | IslandGlow.SWATCHES[i]);
                // Vybraná barva má výrazný kroužek, ostatní jen jemný obrys (aby byla vidět i bílá na světlém).
                if (i == sel) d.setStroke(Ui.dp(c, 3), c.getColor(R.color.text_primary));
                else d.setStroke(Ui.dp(c, i < 0 ? 2 : 1), c.getColor(i < 0 ? R.color.text_secondary : R.color.divider));
                View dot = dots[i - first];
                dot.setBackground(d);
                ((View) dot.getParent()).setSelected(i == sel);
            }
        };
        refresh.run();
        return refresh;
    }

    /** Přepínač, který si stav ukládá sám volající (např. volby jedné aplikace). */
    static void addToggle(Context c, ViewGroup parent, int title, int subtitle, boolean checked,
                          java.util.function.Consumer<Boolean> onChange) {
        addToggle(c, parent, c.getText(title), c.getText(subtitle), checked, onChange);
    }

    static void addToggle(Context c, ViewGroup parent, CharSequence title, CharSequence subtitle, boolean checked,
                          java.util.function.Consumer<Boolean> onChange) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_switch, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        ((TextView) row.findViewById(R.id.subtitle)).setText(subtitle);
        Switch toggle = row.findViewById(R.id.toggle);
        toggle.setChecked(checked);
        row.setOnClickListener(v -> {
            toggle.setChecked(!toggle.isChecked());
            onChange.accept(toggle.isChecked());
        });
        addRow(parent, row);
    }

    /**
     * Řádek, který otevře podstránku (text vlevo, šipka vpravo).
     * @return podnadpis, aby šel aktualizovat
     */
    static TextView addNav(Context c, ViewGroup parent, int title, View.OnClickListener onClick) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_nav, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        row.setOnClickListener(onClick);
        addRow(parent, row);
        return row.findViewById(R.id.subtitle);
    }

    /**
     * Řádek „s podstránkou“ jako v nastavení Androidu: text vlevo otevře podrobnosti,
     * přepínač vpravo za čárou zapíná a vypíná celou skupinu.
     * @return obnovení přepínače
     */
    static Runnable addSwitchWithMore(Context c, SharedPreferences sp, ViewGroup parent, String key, int title,
                                      TextView[] subtitleOut, View.OnClickListener onMore) {
        return addSwitchWithMore(c, sp, parent, key, title, subtitleOut, onMore, null);
    }

    static Runnable addSwitchWithMore(Context c, SharedPreferences sp, ViewGroup parent, String key, int title,
                                      TextView[] subtitleOut, View.OnClickListener onMore, Guard guard) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_switch_more, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        subtitleOut[0] = row.findViewById(R.id.subtitle);
        row.findViewById(R.id.more).setOnClickListener(onMore);
        Switch toggle = row.findViewById(R.id.toggle);
        toggle.setContentDescription(c.getString(title));
        Runnable refresh = () -> toggle.setChecked(sp.getBoolean(key, Prefs.defaultBool(key)));
        refresh.run();
        toggle.setOnClickListener(v -> {
            boolean on = toggle.isChecked();
            if (guard != null && !guard.allow(on)) {
                toggle.setChecked(!on);
                return;
            }
            sp.edit().putBoolean(key, on).apply();
        });
        addRow(parent, row);
        return refresh;
    }

    /**
     * Řádek s jezdcem. Během tažení může ukázat zvýrazněný náhled ostrůvku ({@code preview}).
     * @return návrat jezdce na výchozí hodnotu
     */
    static Runnable addSlider(Context c, SharedPreferences sp, ViewGroup parent, String key, int def, int min,
                              int max, int title, IntFunction<String> fmt, int preview) {
        return addSlider(c, sp, parent, key, def, min, max, title, fmt, preview, null);
    }

    /** Šipky po jednom kroku vedle jezdce: ikony a popisy pro čtečku obrazovky. */
    static final class Steps {
        final int lessIcon, moreIcon, lessDesc, moreDesc;

        Steps(int lessIcon, int moreIcon, int lessDesc, int moreDesc) {
            this.lessIcon = lessIcon;
            this.moreIcon = moreIcon;
            this.lessDesc = lessDesc;
            this.moreDesc = moreDesc;
        }
    }

    static Runnable addSlider(Context c, SharedPreferences sp, ViewGroup parent, String key, int def, int min,
                              int max, int title, IntFunction<String> fmt, int preview, Steps steps) {
        View row = LayoutInflater.from(c).inflate(R.layout.row_slider, parent, false);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView value = row.findViewById(R.id.value);
        SeekBar seek = row.findViewById(R.id.seek);
        seek.setMin(min);
        seek.setMax(max);
        seek.setContentDescription(c.getString(title));
        View reset = row.findViewById(R.id.reset);
        int current = sp.getInt(key, def);
        seek.setProgress(current);
        value.setText(fmt.apply(current));
        reset.setVisibility(current != def ? View.VISIBLE : View.GONE);
        reset.setContentDescription(c.getString(R.string.slider_default_desc, c.getString(title)));
        reset.setOnClickListener(v -> {
            seek.setProgress(def);
            sp.edit().putInt(key, def).apply();
            flashPreview(preview);
        });
        if (steps != null) {
            bindStep(row.findViewById(R.id.less), steps.lessIcon, steps.lessDesc, -1, seek, sp, key, preview);
            bindStep(row.findViewById(R.id.more), steps.moreIcon, steps.moreDesc, 1, seek, sp, key, preview);
        }
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                value.setText(fmt.apply(progress));
                reset.setVisibility(progress != def ? View.VISIBLE : View.GONE);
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
        addRow(parent, row);
        return () -> seek.setProgress(def);
    }

    private static void bindStep(ImageButton b, int icon, int desc, int delta, SeekBar seek, SharedPreferences sp,
                                 String key, int preview) {
        b.setVisibility(View.VISIBLE);
        b.setImageResource(icon);
        b.setContentDescription(b.getContext().getString(desc));
        b.setOnClickListener(v -> {
            int next = Math.max(seek.getMin(), Math.min(seek.getMax(), seek.getProgress() + delta));
            if (next == seek.getProgress()) return;
            seek.setProgress(next);
            sp.edit().putInt(key, next).apply();
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            flashPreview(preview);
        });
    }

    /** Na chvíli zvýrazní ostrůvek (po klepnutí na šipku nebo Výchozí). */
    private static void flashPreview(int preview) {
        showPreview(preview, true);
        showPreview(preview, false);
    }

    /**
     * Jezdce kalibrace kolem kamery (posun, okraj, volitelně šířka kompaktního režimu).
     * @return návraty jezdců na výchozí hodnoty
     */
    static List<Runnable> addCalibrationSliders(Context c, SharedPreferences sp, ViewGroup parent, boolean withWidth) {
        // Hodnoty v pixelech platí pro aktuální rozlišení (Samsung ho umí přepnout).
        Prefs.normalizeCalibration(sp, Cutout.detect(c).shortSide());
        IntFunction<String> px = v -> (v > 0 ? "+" : "") + v + " px";
        int circle = IslandService.PREVIEW_CIRCLE;
        List<Runnable> resets = new ArrayList<>();
        resets.add(addSlider(c, sp, parent, Prefs.OFFSET_X, 0, -60, 60, R.string.cal_x, px, circle,
                new Steps(R.drawable.ic_chevron_left, R.drawable.ic_chevron_right, R.string.step_left,
                        R.string.step_right)));
        resets.add(addSlider(c, sp, parent, Prefs.OFFSET_Y, 0, -60, 60, R.string.cal_y, px, circle,
                new Steps(R.drawable.ic_chevron_up, R.drawable.ic_chevron_down, R.string.step_up,
                        R.string.step_down)));
        resets.add(addSlider(c, sp, parent, Prefs.SIZE, 0, -24, 48, R.string.cal_size, px, circle,
                new Steps(R.drawable.ic_remove, R.drawable.ic_add, R.string.step_smaller, R.string.step_bigger)));
        if (withWidth) {
            resets.add(addSlider(c, sp, parent, Prefs.COMPACT_WIDTH, Prefs.DEF_COMPACT_WIDTH, 36, 110,
                    R.string.cal_width, v -> v + " dp", IslandService.PREVIEW_COMPACT,
                    new Steps(R.drawable.ic_remove, R.drawable.ic_add, R.string.step_narrower,
                            R.string.step_wider)));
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
