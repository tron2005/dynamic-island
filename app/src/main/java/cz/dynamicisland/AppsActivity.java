package cz.dynamicisland;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Podstránka Aplikace v ostrůvku: u každé aplikace jde vypnout oznámení, hudbu a živé aktivity
 * a zapnout, aby se v ní ostrůvek schoval. Nahoře upravené a nedávné aplikace, pak všechny.
 */
public class AppsActivity extends Activity {

    private static final class App {
        final String pkg, label, searchKey;
        final Drawable icon;

        App(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
            this.searchKey = norm(label);
        }
    }

    private SharedPreferences sp;
    private final List<App> apps = new ArrayList<>();
    private final Map<String, App> byPkg = new HashMap<>();
    /** Řádky seznamu: String = nadpis skupiny, App = aplikace. */
    private final List<Object> rows = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private ListView list;
    private TextView empty;
    private EditText search;
    private boolean loaded;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_apps);
        sp = Prefs.sp(this);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        list = findViewById(R.id.apps_list);
        empty = findViewById(R.id.apps_empty);
        search = findViewById(R.id.search);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Object o = rows.get(position);
            if (o instanceof App) showApp((App) o);
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                rebuild();
            }
        });
        load();
    }

    /** Načte aplikace na pozadí (popisky a ikony stovek aplikací by zdržely otevření). */
    private void load() {
        String own = getPackageName();
        Set<String> extra = new HashSet<>(RecentApps.list(this));
        extra.addAll(Prefs.customizedApps(sp));
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Map<String, App> found = new HashMap<>();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(main, PackageManager.ResolveInfoFlags.of(0))) {
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                if (own.equals(ai.packageName) || found.containsKey(ai.packageName)) continue;
                found.put(ai.packageName, new App(ai.packageName, ai.loadLabel(pm).toString(), ai.loadIcon(pm)));
            }
            // Nedávné a upravené aplikace, které nemají ikonu na ploše (třeba systémové služby).
            for (String pkg : extra) {
                if (own.equals(pkg) || found.containsKey(pkg)) continue;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0));
                    found.put(pkg, new App(pkg, ai.loadLabel(pm).toString(), ai.loadIcon(pm)));
                } catch (PackageManager.NameNotFoundException ignored) {
                    // mezitím odinstalovaná
                }
            }
            List<App> sorted = new ArrayList<>(found.values());
            Collator collator = Collator.getInstance(getResources().getConfiguration().getLocales().get(0));
            sorted.sort((a, b) -> collator.compare(a.label, b.label));
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                apps.clear();
                apps.addAll(sorted);
                byPkg.clear();
                for (App a : sorted) byPkg.put(a.pkg, a);
                loaded = true;
                rebuild();
            });
        }, "apps").start();
    }

    private void rebuild() {
        rows.clear();
        String q = norm(search.getText().toString().trim());
        if (!q.isEmpty()) {
            for (App a : apps) if (a.searchKey.contains(q) || a.pkg.contains(q)) rows.add(a);
        } else if (loaded) {
            Set<String> custom = Prefs.customizedApps(sp);
            List<App> customApps = new ArrayList<>();
            for (App a : apps) if (custom.contains(a.pkg)) customApps.add(a);
            List<App> recent = new ArrayList<>();
            for (String pkg : RecentApps.list(this)) {
                App a = byPkg.get(pkg);
                if (a != null && !custom.contains(pkg)) recent.add(a);
            }
            if (!customApps.isEmpty()) {
                rows.add(getString(R.string.apps_section_custom));
                rows.addAll(customApps);
            }
            if (!recent.isEmpty()) {
                rows.add(getString(R.string.apps_section_recent));
                rows.addAll(recent);
            }
            rows.add(getString(R.string.apps_section_all));
            rows.addAll(apps);
        }
        adapter.notifyDataSetChanged();
        boolean none = rows.isEmpty();
        empty.setText(loaded ? R.string.apps_none : R.string.apps_loading);
        empty.setVisibility(!loaded || none ? View.VISIBLE : View.GONE);
        list.setVisibility(loaded && !none ? View.VISIBLE : View.GONE);
    }

    /** Volby jedné aplikace; projeví se hned, Hotovo jen zavře okno. */
    private void showApp(App a) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 3, pad, 0);
        Rows.addToggle(this, box, R.string.app_opt_notif, R.string.app_opt_notif_sub,
                !Prefs.appRule(sp, Prefs.APPS_NO_NOTIF, a.pkg),
                on -> Prefs.setAppRule(sp, Prefs.APPS_NO_NOTIF, a.pkg, !on));
        Rows.addToggle(this, box, R.string.app_opt_activity, R.string.app_opt_activity_sub,
                !Prefs.appRule(sp, Prefs.APPS_NO_ACTIVITY, a.pkg),
                on -> Prefs.setAppRule(sp, Prefs.APPS_NO_ACTIVITY, a.pkg, !on));
        Rows.addToggle(this, box, R.string.app_opt_hide, R.string.app_opt_hide_sub,
                Prefs.appRule(sp, Prefs.APPS_HIDE_IN, a.pkg),
                on -> Prefs.setAppRule(sp, Prefs.APPS_HIDE_IN, a.pkg, on));
        Rows.addToggle(this, box, R.string.app_opt_expand, R.string.app_opt_expand_sub,
                Prefs.appRule(sp, Prefs.APPS_EXPAND, a.pkg),
                on -> Prefs.setAppRule(sp, Prefs.APPS_EXPAND, a.pkg, on));
        addStandbyChoice(box, a);

        // Vlastní barva: prázdné kolečko = výchozí barvy; výběr se hned ukáže na ukázkové minutce.
        TextView colorTitle = new TextView(this, null, 0, R.style.RowTitle);
        colorTitle.setText(R.string.app_opt_color);
        colorTitle.setPadding(0, Ui.dp(this, 12), 0, 0);
        box.addView(colorTitle);
        TextView colorSub = new TextView(this, null, 0, R.style.RowSubtitle);
        colorSub.setText(R.string.app_opt_color_sub);
        box.addView(colorSub);
        LinearLayout swatches = new LinearLayout(this);
        box.addView(swatches);
        Runnable[] refresh = new Runnable[1];
        refresh[0] = Rows.addSwatches(this, swatches, IslandGlow.SWATCHES.length, true,
                () -> Prefs.appColor(sp, a.pkg), i -> {
                    Prefs.setAppColor(sp, a.pkg, i);
                    refresh[0].run();
                    preview(a);
                });
        Button tryIt = new Button(this, null, 0, R.style.TonalButton);
        tryIt.setText(R.string.edge_test);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 8);
        box.addView(tryIt, tlp);
        tryIt.setOnClickListener(v -> preview(a));
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(a.label)
                .setView(box)
                .setPositiveButton(R.string.app_done, null)
                .setOnDismissListener(d -> rebuild());
        if (Prefs.customizedApps(sp).contains(a.pkg)) {
            b.setNeutralButton(R.string.slider_default, (d, w) -> Prefs.resetApp(sp, a.pkg));
        }
        b.show();
    }

    private static final int[] STANDBY_MODES = {R.string.app_opt_standby_auto, R.string.app_opt_standby_full,
            R.string.app_opt_standby_brief, R.string.app_opt_standby_none};

    /** Řádek „Na spořiči při nabíjení“: klepnutím výběr ze čtyř možností, pod názvem ta zvolená. */
    private void addStandbyChoice(LinearLayout box, App a) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        TextView title = new TextView(this, null, 0, R.style.RowTitle);
        title.setText(R.string.app_opt_standby);
        row.addView(title);
        TextView sub = new TextView(this, null, 0, R.style.RowSubtitle);
        row.addView(sub);
        Runnable show = () -> {
            int mode = Prefs.standbyMode(sp, a.pkg);
            sub.setText(mode == StandbyNotifs.MODE_AUTO
                    ? getString(R.string.app_opt_standby_auto) + " – " + getString(R.string.app_opt_standby_auto_sub)
                    : getString(STANDBY_MODES[mode]));
        };
        show.run();
        row.setOnClickListener(v -> {
            CharSequence[] names = new CharSequence[STANDBY_MODES.length];
            for (int i = 0; i < names.length; i++) names[i] = getText(STANDBY_MODES[i]);
            new AlertDialog.Builder(this)
                    .setTitle(R.string.app_opt_standby)
                    .setSingleChoiceItems(names, Prefs.standbyMode(sp, a.pkg), (d, which) -> {
                        Prefs.setStandbyMode(sp, a.pkg, which);
                        show.run();
                        d.dismiss();
                    })
                    .show();
        });
        box.addView(row);
    }

    /** Ukázková minutka „od“ této aplikace: v její barvě, a když se má hned rozbalit, tak rozbalená. */
    private void preview(App a) {
        IslandService s = IslandService.get();
        if (s == null) {
            Toast.makeText(this, R.string.need_service, Toast.LENGTH_SHORT).show();
            return;
        }
        // Služba čte volby z nastavení; zápis výše je asynchronní, proto chvilku počkat.
        list.postDelayed(() -> s.previewAppLive(a.pkg, a.label, a.icon), 150);
    }

    /** Krátký popis voleb aplikace, null = nic nezměněno. */
    private String summary(String pkg) {
        boolean noNotif = Prefs.appRule(sp, Prefs.APPS_NO_NOTIF, pkg);
        boolean noActivity = Prefs.appRule(sp, Prefs.APPS_NO_ACTIVITY, pkg);
        boolean hide = Prefs.appRule(sp, Prefs.APPS_HIDE_IN, pkg);
        List<String> parts = new ArrayList<>();
        if (noNotif && noActivity) parts.add(getString(R.string.app_nothing));
        else if (noNotif) parts.add(getString(R.string.app_no_notif));
        else if (noActivity) parts.add(getString(R.string.app_no_activity));
        if (hide) parts.add(getString(R.string.app_hides));
        if (Prefs.appRule(sp, Prefs.APPS_EXPAND, pkg)) parts.add(getString(R.string.app_expands));
        int sb = Prefs.standbyMode(sp, pkg);
        if (sb != StandbyNotifs.MODE_AUTO) {
            parts.add(getString(sb == StandbyNotifs.MODE_FULL ? R.string.app_sb_full
                    : sb == StandbyNotifs.MODE_BRIEF ? R.string.app_sb_brief : R.string.app_sb_none));
        }
        if (Prefs.appColor(sp, pkg) >= 0) parts.add(getString(R.string.app_colored));
        if (parts.isEmpty()) return null;
        String s = String.join(" · ", parts);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Pro hledání bez ohledu na velikost písmen a diakritiku („spotif“ najde Spotify, „pocasi“ Počasí). */
    private static String norm(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position) instanceof App ? 1 : 0;
        }

        @Override
        public boolean isEnabled(int position) {
            return rows.get(position) instanceof App;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public View getView(int position, View view, ViewGroup parent) {
            Object o = rows.get(position);
            LayoutInflater inf = LayoutInflater.from(AppsActivity.this);
            if (!(o instanceof App)) {
                if (view == null) view = inf.inflate(R.layout.row_header, parent, false);
                TextView t = view.findViewById(R.id.title);
                t.setText((String) o);
                return view;
            }
            App a = (App) o;
            if (view == null) view = inf.inflate(R.layout.row_app, parent, false);
            ((ImageView) view.findViewById(R.id.icon)).setImageDrawable(a.icon);
            ((TextView) view.findViewById(R.id.title)).setText(a.label);
            TextView sub = view.findViewById(R.id.subtitle);
            String s = summary(a.pkg);
            sub.setText(s != null ? s : getString(R.string.app_all));
            sub.setTextColor(getColor(s != null ? R.color.accent : R.color.text_secondary));
            return view;
        }
    }
}
