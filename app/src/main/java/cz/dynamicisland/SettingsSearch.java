package cz.dynamicisland;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * Hledání v nastavení: najde skupiny a řádky (přepínače, volby, posuvníky) na všech záložkách podle
 * názvu, popisu i nabízených možností. Háčky a čárky nevadí („pismo“ najde „Písmo“). Klepnutí na výsledek
 * otevře záložku, rozbalí skupinu, dojede k volbě a krátce ji zvýrazní.
 */
final class SettingsSearch {
    private static final int MAX_RESULTS = 40;

    private final Activity a;
    private final View[] pages;
    private final String[] tabNames;
    private final List<Groups.Group> groups;
    private final IntConsumer showTab;

    private static final class Item {
        CharSequence title, sub;
        String titleNorm, allNorm;
        View target;
        Groups.Group group;
        int tab, order;
    }

    SettingsSearch(Activity a, View[] pages, String[] tabNames, List<Groups.Group> groups, IntConsumer showTab) {
        this.a = a;
        this.pages = pages;
        this.tabNames = tabNames;
        this.groups = groups;
        this.showTab = showTab;
    }

    // ------------------------------------------------------------------ rejstřík

    private List<Item> index() {
        List<Item> items = new ArrayList<>();
        for (Groups.Group g : groups) {
            Item it = new Item();
            it.title = g.title();
            it.sub = tabNames[g.tab] + " · " + g.summary.getText();
            it.target = g.header;
            it.group = g;
            it.tab = g.tab;
            add(items, it, it.title + " " + g.summary.getText());
        }
        for (int t = 0; t < pages.length; t++) {
            ViewGroup content = (ViewGroup) ((ViewGroup) pages[t]).getChildAt(0);
            collect(items, content, content, t);
        }
        return items;
    }

    private void add(List<Item> items, Item it, String text) {
        it.titleNorm = norm(it.title.toString());
        it.allNorm = norm(text + " " + it.sub);
        it.order = items.size();
        items.add(it);
    }

    private void collect(List<Item> items, ViewGroup content, ViewGroup v, int tab) {
        for (int i = 0; i < v.getChildCount(); i++) {
            View child = v.getChildAt(i);
            if (child.getTag(R.id.search_row) != null) {
                if (shown(child, content)) addRow(items, content, child, tab);
            } else if (child instanceof ViewGroup) {
                collect(items, content, (ViewGroup) child, tab);
            }
        }
    }

    /** Řádek, který je schovaný (třeba volby, které jsou vidět až po zapnutí), hledání nenabídne. Sbalená skupina nevadí. */
    private boolean shown(View row, View content) {
        for (View v = row; v != content && v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v.getVisibility() != View.GONE) continue;
            boolean body = false;
            for (Groups.Group g : groups) if (g.body == v) body = true;
            if (!body) return false;
        }
        return true;
    }

    private void addRow(List<Item> items, ViewGroup content, View row, int tab) {
        List<TextView> texts = new ArrayList<>();
        texts(row, texts);
        TextView title = null;
        for (TextView t : texts) {
            if (t.getId() == R.id.title) {
                title = t;
                break;
            }
        }
        if (title == null) {
            for (TextView t : texts) {
                if (!(t instanceof Button)) {
                    title = t;
                    break;
                }
            }
        }
        if (title == null || title.getText().length() == 0) return;
        StringBuilder all = new StringBuilder();
        for (TextView t : texts) all.append(t.getText()).append(' ');
        Item it = new Item();
        it.title = title.getText();
        it.target = row;
        it.tab = tab;
        it.group = Groups.of(row, groups);
        CharSequence place = it.group != null ? it.group.title() : sectionOf(content, row);
        it.sub = place != null ? tabNames[tab] + " › " + place : tabNames[tab];
        add(items, it, all.toString());
    }

    private static void texts(View v, List<TextView> out) {
        if (v.getVisibility() == View.GONE) return;
        if (v instanceof TextView) {
            if (((TextView) v).getText().length() > 0) out.add((TextView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) texts(g.getChildAt(i), out);
        }
    }

    /** Nadpis sekce nad kartou, ve které řádek je (pro karty, které nejsou skupinou). */
    private static CharSequence sectionOf(ViewGroup content, View row) {
        View top = row;
        while (top.getParent() != content && top.getParent() instanceof View) top = (View) top.getParent();
        for (int i = content.indexOfChild(top) - 1; i >= 0; i--) {
            View v = content.getChildAt(i);
            if ("section".equals(v.getTag()) && v instanceof TextView) return ((TextView) v).getText();
        }
        return null;
    }

    static String norm(String s) {
        String d = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return d.replaceAll("\\p{M}+", "");
    }

    /** Výsledky: nejdřív názvy, které hledaným slovem začínají, pak ty, které ho obsahují, pak ostatní. */
    private static List<Item> find(List<Item> items, String query) {
        String[] words = norm(query).trim().split("\\s+");
        List<Item> out = new ArrayList<>();
        for (Item it : items) {
            boolean all = true;
            for (String w : words) {
                if (!it.allNorm.contains(w)) {
                    all = false;
                    break;
                }
            }
            if (all) out.add(it);
        }
        out.sort((x, y) -> {
            int c = Integer.compare(rank(x, words), rank(y, words));
            return c != 0 ? c : Integer.compare(x.order, y.order);
        });
        return out.size() > MAX_RESULTS ? out.subList(0, MAX_RESULTS) : out;
    }

    private static int rank(Item it, String[] words) {
        if (it.titleNorm.startsWith(words[0]) || it.titleNorm.contains(" " + words[0])) return 0;
        for (String w : words) if (!it.titleNorm.contains(w)) return 2;
        return 1;
    }

    // ------------------------------------------------------------------ obrazovka hledání

    void open() {
        List<Item> items = index();
        Dialog d = new Dialog(a, R.style.AppTheme);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), 0);

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(a);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text_primary)));
        back.setBackground(Groups.ripple(a));
        back.setContentDescription(a.getString(R.string.search_back));
        back.setOnClickListener(v -> d.dismiss());
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        EditText edit = new EditText(a);
        edit.setBackgroundResource(R.drawable.bg_search);
        edit.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        edit.setCompoundDrawablePadding(Ui.dp(a, 12));
        edit.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), 0);
        edit.setHint(R.string.search_hint);
        edit.setTextColor(a.getColor(R.color.text_primary));
        edit.setHintTextColor(a.getColor(R.color.text_secondary));
        edit.setTextSize(16);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, Ui.dp(a, 52), 1f);
        elp.setMarginStart(Ui.dp(a, 4));
        bar.addView(edit, elp);
        root.addView(bar);

        ScrollView scroll = new ScrollView(a);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, Ui.dp(a, 24));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Runnable refresh = () -> show(list, items, edit.getText().toString(), d);
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                refresh.run();
                scroll.scrollTo(0, 0);
            }
        });
        edit.setOnEditorActionListener((v, id, e) -> {
            hideKeyboard(edit);   // „Hledat“ na klávesnici: schovat ji, ať jsou vidět výsledky
            return true;
        });
        refresh.run();

        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
        edit.requestFocus();
    }

    private void show(LinearLayout list, List<Item> items, String query, Dialog d) {
        list.removeAllViews();
        boolean empty = query.trim().isEmpty();
        List<Item> found;
        if (empty) {
            found = new ArrayList<>();
            for (Item it : items) if (it.group != null && it.target == it.group.header) found.add(it);
        } else {
            found = find(items, query);
        }
        if (empty) {
            TextView label = new TextView(a, null, 0, R.style.Section);
            label.setText(R.string.search_all);
            list.addView(label, sectionParams());
        }
        if (found.isEmpty()) {
            TextView none = new TextView(a, null, 0, R.style.Body);
            none.setText(R.string.search_empty);
            none.setPadding(Ui.dp(a, 8), Ui.dp(a, 24), Ui.dp(a, 8), 0);
            list.addView(none);
            return;
        }
        LinearLayout card = new LinearLayout(a, null, 0, R.style.Card);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 20), Ui.dp(a, 4), Ui.dp(a, 20), Ui.dp(a, 4));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(a, empty ? 0 : 16);
        list.addView(card, clp);
        LayoutInflater inf = LayoutInflater.from(a);
        for (Item it : found) {
            View row = inf.inflate(R.layout.row_nav, card, false);
            ((TextView) row.findViewById(R.id.title)).setText(it.title);
            TextView sub = row.findViewById(R.id.subtitle);
            sub.setText(it.sub);
            sub.setVisibility(View.VISIBLE);
            row.setOnClickListener(v -> {
                d.dismiss();
                go(it);
            });
            card.addView(row);
        }
    }

    private LinearLayout.LayoutParams sectionParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 16);
        lp.bottomMargin = Ui.dp(a, 10);
        lp.setMarginStart(Ui.dp(a, 8));
        return lp;
    }

    private static void hideKeyboard(View v) {
        InputMethodManager im = v.getContext().getSystemService(InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ cesta k volbě

    private void go(Item it) {
        showTab.accept(it.tab);
        if (it.group != null) Groups.open(it.group);
        reveal((ScrollView) pages[it.tab], it.target, it.group == null || it.target != it.group.header);
    }

    /** Dojet k pohledu (po rozložení stránky) a volitelně ho krátce zvýraznit. */
    static void reveal(ScrollView page, View target, boolean flash) {
        page.post(() -> {
            Rect r = new Rect();
            target.getDrawingRect(r);
            page.offsetDescendantRectToMyCoords(target, r);
            page.smoothScrollTo(0, Math.max(0, r.top - Ui.dp(page.getContext(), 96)));
            if (flash) flash(target);
        });
    }

    /** Zvýraznění: barevný podklad se rozsvítí a zase pomalu zhasne. */
    private static void flash(View v) {
        Drawable before = v.getForeground();
        GradientDrawable glow = new GradientDrawable();
        glow.setCornerRadius(Ui.dp(v.getContext(), 12));
        glow.setColor(v.getContext().getColor(R.color.accent));
        glow.setAlpha(0);
        v.setForeground(glow);
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1800);
        anim.setStartDelay(250);
        anim.addUpdateListener(x -> {
            float f = (float) x.getAnimatedValue();
            float k = f < 0.2f ? f / 0.2f : 1f - (f - 0.2f) / 0.8f;
            glow.setAlpha((int) (70 * k));
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                v.setForeground(before);
            }
        });
        anim.start();
    }
}
