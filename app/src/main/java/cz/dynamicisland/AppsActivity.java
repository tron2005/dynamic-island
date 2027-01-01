package cz.dynamicisland;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Podstránka Aplikace v ostrůvku: u každé aplikace jde vypnout oznámení (všechna nebo jen některé druhy), hudbu a živé aktivity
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

    /** Hned otevřít volby téhle aplikace. */
    static final String EXTRA_PKG = "pkg";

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
        if (getIntent().getStringExtra(EXTRA_PKG) != null) extra.add(getIntent().getStringExtra(EXTRA_PKG));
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
                App open = byPkg.get(String.valueOf(getIntent().getStringExtra(EXTRA_PKG)));
                getIntent().removeExtra(EXTRA_PKG);   // po otočení displeje už znovu ne
                if (open != null) showApp(open);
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
        View[] kinds = new View[1];
        Rows.addToggle(this, box, R.string.app_opt_notif, R.string.app_opt_notif_sub,
                !Prefs.appRule(sp, Prefs.APPS_NO_NOTIF, a.pkg), on -> {
                    Prefs.setAppRule(sp, Prefs.APPS_NO_NOTIF, a.pkg, !on);
                    kinds[0].setVisibility(on ? View.VISIBLE : View.GONE);
                });
        kinds[0] = addKindsChoice(box, a);
        kinds[0].setVisibility(Prefs.appRule(sp, Prefs.APPS_NO_NOTIF, a.pkg) ? View.GONE : View.VISIBLE);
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
                .setView(scroll(box))
                .setPositiveButton(R.string.app_done, null)
                .setOnDismissListener(d -> rebuild());
        if (Prefs.customizedApps(sp).contains(a.pkg)) {
            b.setNeutralButton(R.string.slider_default, (d, w) -> Prefs.resetApp(sp, a.pkg));
        }
        b.show();
    }

    private static final int[] STANDBY_MODES = {R.string.app_opt_standby_auto, R.string.app_opt_standby_full,
            R.string.app_opt_standby_brief, R.string.app_opt_standby_none};

    /** Na nižší obrazovce se volby aplikace do okna nevejdou celé. */
    private ScrollView scroll(View content) {
        ScrollView s = new ScrollView(this);
        s.addView(content);
        return s;
    }

    /** Řádek, který otevře výběr; pod názvem je ta zvolená možnost. @return podnadpis */
    private TextView addChoice(LinearLayout box, int titleRes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        TextView title = new TextView(this, null, 0, R.style.RowTitle);
        title.setText(titleRes);
        row.addView(title);
        TextView sub = new TextView(this, null, 0, R.style.RowSubtitle);
        row.addView(sub);
        box.addView(row);
        return sub;
    }

    /** Řádek „Druhy oznámení“: co z aplikace do ostrůvku nesmí. @return celý řádek */
    private View addKindsChoice(LinearLayout box, App a) {
        TextView sub = addChoice(box, R.string.app_opt_kinds);
        Runnable show = () -> sub.setText(kindsSummary(a.pkg));
        show.run();
        View row = (View) sub.getParent();
        row.setOnClickListener(v -> showKinds(a, show));
        return row;
    }

    private String kindsSummary(String pkg) {
        List<NotifKinds.Kind> known = NotifKinds.list(this, pkg);
        Set<String> off = Prefs.kindsOff(sp, pkg);
        List<String> names = new ArrayList<>();
        for (NotifKinds.Kind k : known) if (off.remove(k.key)) names.add(kindName(k));
        for (int i = 0; i < off.size(); i++) names.add(getString(R.string.kind_unknown));
        if (!names.isEmpty()) return getString(R.string.app_kinds_without, String.join(", ", names));
        if (known.isEmpty()) return getString(R.string.app_kinds_none);
        return getResources().getQuantityString(R.plurals.app_kinds_all, known.size(), known.size());
    }

    private String kindName(NotifKinds.Kind k) {
        return k.name.isEmpty() ? getString(R.string.kind_talks) : k.name;
    }

    /** Výběr druhů oznámení jedné aplikace; projeví se hned. */
    private void showKinds(App a, Runnable onClose) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 24);
        box.setPadding(pad, pad / 3, pad, 0);
        List<NotifKinds.Kind> known = NotifKinds.list(this, a.pkg);
        Set<String> off = Prefs.kindsOff(sp, a.pkg);
        TextView intro = new TextView(this, null, 0, R.style.RowSubtitle);
        intro.setText(known.isEmpty() && off.isEmpty() ? R.string.kinds_empty : R.string.kinds_intro);
        intro.setPadding(0, 0, 0, Ui.dp(this, 8));
        box.addView(intro);
        for (NotifKinds.Kind k : known) addKind(box, a, k.key, kindName(k), lastSeen(k.day), !off.remove(k.key));
        // Vypnuté druhy ze zálohy z jiného telefonu: tady ještě nepřišly, ale musí jít zase zapnout.
        for (String key : off) {
            addKind(box, a, key, getString(R.string.kind_unknown), getString(R.string.kind_unknown_sub), false);
        }
        new AlertDialog.Builder(this)
                .setTitle(a.label)
                .setView(scroll(box))
                .setPositiveButton(R.string.app_done, null)
                .setNeutralButton(R.string.kinds_system, (d, w) -> openSystemKinds(a))
                .setOnDismissListener(d -> onClose.run())
                .show();
    }

    private void addKind(LinearLayout box, App a, String key, CharSequence name, CharSequence sub, boolean on) {
        Rows.addToggle(this, box, name, sub, on, now -> Prefs.setKindOff(sp, a.pkg, key, !now));
    }

    private String lastSeen(long day) {
        LocalDate date = LocalDate.ofEpochDay(day);
        long ago = LocalDate.now().toEpochDay() - day;
        if (ago <= 0) return getString(R.string.kind_today);
        if (ago == 1) return getString(R.string.kind_yesterday);
        Locale l = getResources().getConfiguration().getLocales().get(0);
        return getString(R.string.kind_last, date.format(
                DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(l, "dMMMM"), l)));
    }

    /** Nastavení oznámení aplikace v Androidu: tam jde druh vypnout úplně, i z lišty. */
    private void openSystemKinds(App a) {
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, a.pkg));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.kinds_system_fail, Toast.LENGTH_SHORT).show();
        }
    }

    /** Řádek „Na spořiči při nabíjení“: klepnutím výběr ze čtyř možností. */
    private void addStandbyChoice(LinearLayout box, App a) {
        TextView sub = addChoice(box, R.string.app_opt_standby);
        Runnable show = () -> {
            int mode = Prefs.standbyMode(sp, a.pkg);
            sub.setText(mode == StandbyNotifs.MODE_AUTO
                    ? getString(R.string.app_opt_standby_auto) + " – " + getString(R.string.app_opt_standby_auto_sub)
                    : getString(STANDBY_MODES[mode]));
        };
        show.run();
        ((View) sub.getParent()).setOnClickListener(v -> {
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
        int kindsOff = noNotif ? 0 : Prefs.kindsOff(sp, pkg).size();
        if (kindsOff > 0) parts.add(getResources().getQuantityString(R.plurals.app_kinds_off, kindsOff, kindsOff));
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
