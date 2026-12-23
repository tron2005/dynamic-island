package cz.dynamicisland;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sbalitelné skupiny v nastavení. Skupina je nadpis sekce s podnadpisem v
 * {@code <tag android:id="@id/group_summary">} a karta hned pod ním. Sbalená karta ukáže jen podnadpis
 * (co v ní najdeš); klepnutí na nadpis nebo na kartu ji rozbalí. Řádky karty se přesunou do vnitřního
 * „těla“, takže jejich vlastní schovávání (třeba volby, které jsou vidět jen po zapnutí) zůstane, jak bylo.
 */
final class Groups {
    private Groups() {}

    /** Rozbalené skupiny: přežijí znovuotevření nastavení (změna ikony, jazyka), ne ukončení aplikace. */
    private static final Set<String> OPEN = new HashSet<>();

    static final class Group {
        final TextView header;
        final ViewGroup card;
        final LinearLayout body;
        final TextView summary;
        final String key;
        final int tab;
        private final ScrollView page;
        private final Drawable ripple;
        boolean open;

        Group(TextView header, ViewGroup card, LinearLayout body, TextView summary, String key, int tab,
              ScrollView page, Drawable ripple) {
            this.header = header;
            this.card = card;
            this.body = body;
            this.summary = summary;
            this.key = key;
            this.tab = tab;
            this.page = page;
            this.ripple = ripple;
        }

        CharSequence title() {
            return header.getText();
        }
    }

    /** Ze všech nadpisů s podnadpisem na stránce udělá skupiny. */
    static List<Group> setup(Context c, ScrollView page, int tab) {
        List<Group> out = new ArrayList<>();
        ViewGroup content = (ViewGroup) page.getChildAt(0);
        for (int i = 0; i < content.getChildCount() - 1; i++) {
            View v = content.getChildAt(i);
            Object sum = v.getTag(R.id.group_summary);
            View next = content.getChildAt(i + 1);
            if (sum == null || !(v instanceof TextView) || !(next instanceof LinearLayout)) continue;
            out.add(make(c, page, (TextView) v, (LinearLayout) next, sum, tab + "/" + out.size(), tab));
        }
        return out;
    }

    private static Group make(Context c, ScrollView page, TextView header, LinearLayout card, Object sum,
                              String key, int tab) {
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        while (card.getChildCount() > 0) {
            View child = card.getChildAt(0);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            card.removeViewAt(0);
            body.addView(child, lp);
        }
        TextView summary = new TextView(c, null, 0, R.style.RowSubtitle);
        summary.setText(sum.toString());
        summary.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 2));
        card.addView(summary, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setClipToOutline(true);   // vlnka po klepnutí na sbalenou kartu nepřeteče přes zaoblené rohy

        // Nadpis: šipka vpravo a větší plocha na klepnutí (o stejně menší okraje, ať se nic neposune).
        int pad = Ui.dp(c, 10);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
        lp.topMargin = Math.max(0, lp.topMargin - pad);
        lp.bottomMargin = Math.max(0, lp.bottomMargin - pad);
        header.setLayoutParams(lp);
        header.setPadding(header.getPaddingLeft(), pad, Ui.dp(c, 4), pad);
        header.setCompoundDrawableTintList(ColorStateList.valueOf(header.getCurrentTextColor()));
        header.setAccessibilityHeading(true);
        header.setBackground(ripple(c));

        Group g = new Group(header, card, body, summary, key, tab, page, ripple(c));
        header.setOnClickListener(v -> toggle(g));
        card.setOnClickListener(v -> toggle(g));
        apply(g, OPEN.contains(key), false);
        return g;
    }

    /** Vlnka po klepnutí; každý pohled potřebuje vlastní kus. */
    static Drawable ripple(Context c) {
        TypedArray ta = c.obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackground});
        Drawable d = ta.getDrawable(0);
        ta.recycle();
        return d;
    }

    static void toggle(Group g) {
        apply(g, !g.open, true);
        if (g.open) bringIntoView(g);
    }

    /** Rozbalit bez animace (hledání, odkaz na konkrétní volbu). */
    static void open(Group g) {
        if (!g.open) apply(g, true, false);
    }

    /** Skupina, ve které je daný pohled, nebo null. */
    static Group of(View v, List<Group> groups) {
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            for (Group g : groups) if (p == g.card) return g;
        }
        return null;
    }

    private static void apply(Group g, boolean open, boolean animate) {
        if (animate) {
            TransitionSet t = new TransitionSet()
                    .addTransition(new Fade())
                    .addTransition(new ChangeBounds())
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .setDuration(220);
            TransitionManager.beginDelayedTransition((ViewGroup) g.page.getChildAt(0), t);
        }
        g.open = open;
        if (open) OPEN.add(g.key);
        else OPEN.remove(g.key);
        g.body.setVisibility(open ? View.VISIBLE : View.GONE);
        g.summary.setVisibility(open ? View.GONE : View.VISIBLE);
        // Sbalená karta je celá jedno velké tlačítko, rozbalená jen nosí řádky.
        g.card.setClickable(!open);
        g.card.setFocusable(!open);
        g.card.setForeground(open ? null : g.ripple);
        g.header.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                open ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down, 0);
        g.header.setStateDescription(g.header.getContext().getString(
                open ? R.string.group_expanded : R.string.group_collapsed));
    }

    /** Rozbalená skupina dole na obrazovce: posunout ji nahoru, ať je vidět, co se otevřelo. */
    private static void bringIntoView(Group g) {
        g.page.postDelayed(() -> {
            int top = g.header.getTop() - g.page.getScrollY();
            int bottom = g.card.getBottom() - g.page.getScrollY();
            if (top > g.page.getHeight() * 0.45f && bottom > g.page.getHeight()) {
                g.page.smoothScrollTo(0, Math.max(0, g.header.getTop() - Ui.dp(g.page.getContext(), 12)));
            }
        }, 240);
    }
}
