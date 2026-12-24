package cz.dynamicisland;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BulletSpan;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Novinky z CHANGELOG.md (přibalený při sestavení): „## verze — datum“ a odrážky „- …“.
 * Odrážka může končit „→ Funkce“ (název záložky); pak se pod ní ukáže odkaz, který záložku otevře.
 */
final class Changelog {
    private Changelog() {}

    static final class Item {
        final String text;
        /** Index záložky v SettingsActivity, nebo -1. */
        final int tab;

        Item(String text, int tab) {
            this.text = text;
            this.tab = tab;
        }
    }

    static final class Section {
        final String version, title;
        final List<Item> items = new ArrayList<>();

        Section(String title) {
            this.title = title;
            int space = title.indexOf(' ');
            this.version = space > 0 ? title.substring(0, space) : title;
        }
    }

    private static final Pattern TAB_MARK = Pattern.compile("\\s*→\\s*([^→]+?)\\s*$");

    /** Česky pro češtinu, jinak anglicky – stejně jako texty aplikace. */
    private static String file(Context c) {
        String lang = c.getResources().getConfiguration().getLocales().get(0).getLanguage();
        return "cs".equals(lang) ? "CHANGELOG.md" : "CHANGELOG.en.md";
    }

    /** @param tabNames názvy záložek v pořadí jejich indexů */
    static List<Section> load(Context c, String[] tabNames) {
        List<Section> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getAssets().open(file(c)), StandardCharsets.UTF_8))) {
            String line;
            Section cur = null;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("## ")) {
                    cur = new Section(line.substring(3).trim());
                    out.add(cur);
                } else if (line.startsWith("- ") && cur != null) {
                    String text = line.substring(2).trim();
                    int tab = -1;
                    Matcher m = TAB_MARK.matcher(text);
                    if (m.find()) {
                        for (int i = 0; i < tabNames.length; i++) {
                            if (tabNames[i].equalsIgnoreCase(m.group(1))) {
                                tab = i;
                                text = text.substring(0, m.start());
                                break;
                            }
                        }
                    }
                    cur.items.add(new Item(text, tab));
                }
            }
        } catch (IOException e) {
            return Collections.emptyList();
        }
        return out;
    }

    /**
     * Verze novější než {@code lastSeen}, od nejnovější, nejvýš {@code max}.
     * Když předchozí verzi neznáme, vrátí jen tu nejnovější.
     */
    static List<Section> newerThan(List<Section> all, String lastSeen, int max) {
        List<Section> out = new ArrayList<>();
        boolean found = false;
        for (Section s : all) {
            if (s.version.equals(lastSeen)) {
                found = true;
                break;
            }
            if (out.size() < max) out.add(s);
        }
        if (!found && out.size() > 1) return out.subList(0, 1);
        return out;
    }

    /**
     * Vykreslí sekce do {@code parent}.
     * @param installed verze, která se označí „nainstalováno“ (nebo null)
     * @param hereTab záložka, ve které se kreslí – odkaz na ni samu se nepřidá (-1 = žádná)
     */
    static void render(Context c, ViewGroup parent, List<Section> sections, String installed, String[] tabNames,
                       int hereTab, IntConsumer onShowTab) {
        float d = c.getResources().getDisplayMetrics().density;
        int bulletColor = c.getColor(R.color.accent);
        boolean first = parent.getChildCount() == 0;   // starší verze se dokreslují pod novější
        for (Section s : sections) {
            String title = s.title;
            if (s.version.equals(installed)) title += " · " + c.getString(R.string.about_installed);
            TextView h = new TextView(c, null, 0, R.style.RowTitle);
            h.setText(title);
            h.setTextSize(15);
            parent.addView(h, lp(Math.round((first ? 2 : 18) * d), 0));
            first = false;
            for (Item item : s.items) {
                SpannableString text = new SpannableString(item.text);
                text.setSpan(new BulletSpan(Math.round(10 * d), bulletColor, Math.round(2.5f * d)),
                        0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                TextView b = new TextView(c, null, 0, R.style.RowSubtitle);
                b.setText(text);
                parent.addView(b, lp(Math.round(6 * d), Math.round(4 * d)));
                if (item.tab >= 0 && item.tab != hereTab && onShowTab != null) {
                    TextView link = new TextView(c, null, 0, R.style.LinkButton);
                    link.setText(c.getString(R.string.changelog_show, tabNames[item.tab]));
                    int tab = item.tab;
                    link.setOnClickListener(v -> onShowTab.accept(tab));
                    ViewGroup.MarginLayoutParams l = lp(0, Math.round(16 * d));
                    l.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                    parent.addView(link, l);
                }
            }
        }
    }

    private static ViewGroup.MarginLayoutParams lp(int top, int start) {
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        lp.setMarginStart(start);
        return lp;
    }
}
