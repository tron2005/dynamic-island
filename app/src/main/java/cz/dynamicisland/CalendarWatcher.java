package cz.dynamicisland;

import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hlídá nejbližší událost v kalendáři. Pár minut před začátkem ji pošle ostrůvku jako živou aktivitu
 * („za 9 min“), po začátku ještě chvíli ukazuje „Teď“, aby se šlo připojit i se zpožděním.
 * Čte jen kalendáře, které má uživatel v aplikaci Kalendář zapnuté; nic nikam neposílá.
 */
final class CalendarWatcher {

    interface Listener {
        /** Událost k zobrazení, nebo null, když teď žádná není. */
        void onUpcoming(NotifInfo event);
    }

    static final String KEY = "calendar-next";
    /** Jak dlouho po začátku událost ještě ukazovat. */
    private static final long AFTER_START_MS = 5 * 60_000L;
    private static final long LOOKAHEAD_MS = 24 * 3600_000L;
    /** Nejdéle mezi kontrolami, kdyby změnu v kalendáři systém neohlásil. */
    private static final long MAX_SLEEP_MS = 30 * 60_000L;

    /** Odkazy na online schůzky (Meet, Teams, Zoom, Webex a další). */
    private static final Pattern MEETING = Pattern.compile(
            "(?:https?://)?(?:[\\w-]+\\.)*(?:meet\\.google\\.com|teams\\.microsoft\\.com|teams\\.live\\.com"
                    + "|zoom\\.us|zoom\\.com|webex\\.com|whereby\\.com|meet\\.jit\\.si|gotomeeting\\.com"
                    + "|meet\\.goto\\.com|app\\.chime\\.aws|bluejeans\\.com)/[^\\s<>\"'\\]\\\\]+",
            Pattern.CASE_INSENSITIVE);
    /** Odkaz, který opravdu vede do schůzky (ne na stažení aplikace nebo nastavení). */
    private static final Pattern JOIN_PATH = Pattern.compile(
            "meet\\.google\\.com/[a-z]{3,4}-[a-z]{4}-[a-z]{3}|/l/meetup-join/|teams\\.[a-z.]+/meet/|zoom\\.[a-z]+/[jwsm]y?/"
                    + "|webex\\.com/(?:meet|join|[\\w.-]+/j\\.php)|meet\\.jit\\.si/\\w|whereby\\.com/\\w",
            Pattern.CASE_INSENSITIVE);

    private static final String[] PROJECTION = {
            Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.EVENT_LOCATION,
            Instances.DESCRIPTION, Instances.DISPLAY_COLOR,
    };

    private final Context ctx;
    private final Handler handler;
    private final Listener listener;
    private final Set<String> hidden = new HashSet<>();
    private boolean running;
    private int leadMin = Prefs.DEF_CALENDAR_LEAD;
    private ContentObserver observer;
    /** Stav pro ladění – bez názvu a místa události. */
    private String debug = "vypnuto";
    private String linkCacheId;
    private String linkCache;

    private final Runnable tick = this::refresh;

    CalendarWatcher(Context ctx, Handler handler, Listener listener) {
        this.ctx = ctx;
        this.handler = handler;
        this.listener = listener;
    }

    /** Zapne nebo vypne hlídání podle nastavení a povolení. */
    void update(boolean enabled, int leadMinutes) {
        boolean on = enabled && Permissions.calendar(ctx);
        boolean leadChanged = leadMinutes != leadMin;
        leadMin = Math.max(1, leadMinutes);
        if (on == running) {
            if (on && leadChanged) refresh();
            return;
        }
        running = on;
        if (on) {
            observer = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    // Synchronizace kalendáře hlásí změny po dávkách – chvíli počkat.
                    handler.removeCallbacks(tick);
                    handler.postDelayed(tick, 1500);
                }
            };
            try {
                ctx.getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, observer);
            } catch (RuntimeException e) {
                observer = null;
            }
            refresh();
        } else {
            stop();
            listener.onUpcoming(null);
        }
    }

    /** Přestane hlídat (ostrůvku už nic neposílá). */
    void stop() {
        running = false;
        handler.removeCallbacks(tick);
        if (observer != null) {
            try {
                ctx.getContentResolver().unregisterContentObserver(observer);
            } catch (RuntimeException ignored) {
            }
            observer = null;
        }
        debug = "vypnuto";
    }

    /** Uživatel událost v ostrůvku skryl – znovu se už neukáže. */
    void hide(String id) {
        hidden.add(id);
        refresh();
    }

    String debugState() {
        return debug;
    }

    /** Najde, co ukázat teď, a naplánuje další kontrolu na chvíli, kdy se má něco změnit. */
    void refresh() {
        handler.removeCallbacks(tick);
        if (!running) return;
        long now = System.currentTimeMillis();
        long lead = leadMin * 60_000L;
        long nextWake = now + MAX_SLEEP_MS;
        NotifInfo show = null;

        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, now - AFTER_START_MS);
        ContentUris.appendId(b, now + LOOKAHEAD_MS);
        String sel = Instances.ALL_DAY + "=0 AND " + Instances.VISIBLE + "=1 AND "
                + "(" + Instances.STATUS + " IS NULL OR " + Instances.STATUS + "!=" + Instances.STATUS_CANCELED + ") AND "
                + "(" + Instances.SELF_ATTENDEE_STATUS + " IS NULL OR "
                + Instances.SELF_ATTENDEE_STATUS + "!=" + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED + ")";
        try (Cursor c = ctx.getContentResolver().query(b.build(), PROJECTION, sel, null, Instances.BEGIN + " ASC")) {
            int found = 0;
            if (c != null) {
                while (c.moveToNext()) {
                    long eventId = c.getLong(0), begin = c.getLong(1), end = c.getLong(2);
                    String id = eventId + "@" + begin;
                    if (hidden.contains(id)) continue;
                    long until = Math.min(begin + AFTER_START_MS, Math.max(end, begin + 60_000));
                    if (now >= until) continue;
                    found++;
                    if (now < begin - lead) {          // ještě je čas – vzbudit se, až přijde řada
                        nextWake = Math.min(nextWake, begin - lead);
                        break;
                    }
                    show = build(id, eventId, begin, end, c.getString(3), c.getString(4), c.getString(5),
                            c.getInt(6), now);
                    nextWake = Math.min(nextWake, nextChange(begin, until, now));
                    break;
                }
            }
            debug = show != null ? "ukazuje událost (odkaz na schůzku: " + (show.actions.size() > 1 ? "ano" : "ne")
                    + ", začátek za " + Math.round((show.when - now) / 60_000.0) + " min)"
                    : found > 0 ? "další událost se ukáže za " + Math.round((nextWake - now) / 60_000.0) + " min"
                    : "žádná událost v příštích 24 h";
        } catch (SecurityException e) {
            debug = "chybí povolení kalendáře";
        } catch (RuntimeException e) {
            Log.w("DynamicIsland", "Kalendář nejde přečíst", e);
            debug = "chyba čtení: " + e.getClass().getSimpleName();
        }
        listener.onUpcoming(show);
        handler.postDelayed(tick, Math.max(1000, nextWake - now + 300));
    }

    /** Nejbližší událost (ještě nezačala) v příštích {@code withinMs} – pro přehled po odemknutí. */
    static final class Next {
        String title;
        long begin;
    }

    static Next next(Context ctx, long withinMs) {
        long now = System.currentTimeMillis();
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, now);
        ContentUris.appendId(b, now + withinMs);
        String sel = Instances.ALL_DAY + "=0 AND " + Instances.VISIBLE + "=1 AND " + Instances.BEGIN + ">" + now + " AND "
                + "(" + Instances.STATUS + " IS NULL OR " + Instances.STATUS + "!=" + Instances.STATUS_CANCELED + ") AND "
                + "(" + Instances.SELF_ATTENDEE_STATUS + " IS NULL OR "
                + Instances.SELF_ATTENDEE_STATUS + "!=" + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED + ")";
        try (Cursor c = ctx.getContentResolver().query(b.build(), PROJECTION, sel, null, Instances.BEGIN + " ASC")) {
            if (c == null || !c.moveToFirst()) return null;
            Next n = new Next();
            n.begin = c.getLong(1);
            n.title = c.getString(3);
            return n;
        } catch (RuntimeException e) {          // bez povolení nebo chyba poskytovatele – přehled bez schůzky
            return null;
        }
    }

    /** Kdy se změní text („9 min“ → „8 min“ → „Teď“) nebo kdy událost zmizí. */
    private static long nextChange(long begin, long until, long now) {
        if (now >= begin) return until;
        long left = begin - now;
        long minutes = (left + 59_999) / 60_000;   // zaokrouhleno nahoru, jako „za 1 min“ těsně před začátkem
        return begin - (minutes - 1) * 60_000;
    }

    private NotifInfo build(String id, long eventId, long begin, long end, String title, String location,
                            String description, int color, long now) {
        NotifInfo n = new NotifInfo();
        n.key = KEY;
        n.calendar = true;
        n.packageName = ctx.getPackageName();
        n.when = begin;
        n.title = TextUtils.isEmpty(title) ? ctx.getString(R.string.cal_untitled) : title;

        java.text.DateFormat tf = DateFormat.getTimeFormat(ctx);
        StringBuilder text = new StringBuilder(tf.format(begin)).append('–').append(tf.format(end));
        String place = location != null ? location.trim() : "";
        if (!place.isEmpty() && !MEETING.matcher(place).find() && !place.startsWith("http")) {
            text.append(" · ").append(place);
        }
        n.text = text;

        long left = begin - now;
        if (left > 0) {
            long minutes = (left + 59_999) / 60_000;
            n.compactValue = ctx.getString(R.string.cal_in_short, minutes);
            n.headerValue = ctx.getString(R.string.cal_in, minutes);
            n.valueColor = Palette.get(ctx, R.color.island_orange);
        } else {
            n.compactValue = ctx.getString(R.string.cal_now);
            n.headerValue = ctx.getString(R.string.cal_started);
            n.valueColor = Palette.get(ctx, R.color.island_green);
        }

        n.accent = color != 0 ? (color | 0xFF000000) : 0;
        n.smallIcon = ctx.getDrawable(R.drawable.ic_event);
        Drawable big = ctx.getDrawable(R.drawable.ic_event);
        if (big != null) {
            big = big.mutate();
            big.setTint(n.accent != 0 ? n.accent : 0xFFFFFFFF);
        }
        n.icon = big;

        Intent view = new Intent(Intent.ACTION_VIEW,
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        n.contentIntent = PendingIntent.getActivity(ctx, 41, view,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        describeApp(n, view);

        String link = meetingLink(id, eventId, location, description);
        if (link != null) {
            Intent join = new Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            n.actions.add(new NotifInfo.Action(ctx.getString(R.string.cal_join),
                    PendingIntent.getActivity(ctx, 42, join,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)));
        }
        n.actions.add(new NotifInfo.Action(ctx.getString(R.string.cal_hide), null, () -> hide(id)));
        return n;
    }

    /** Ikona a název aplikace, která událost otevře (Google Kalendář, aCalendar…). */
    private void describeApp(NotifInfo n, Intent view) {
        PackageManager pm = ctx.getPackageManager();
        try {
            ResolveInfo ri = pm.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
                n.appName = ri.activityInfo.applicationInfo.loadLabel(pm);
                n.appIcon = ri.activityInfo.applicationInfo.loadIcon(pm);
            }
        } catch (RuntimeException ignored) {
        }
        if (n.appName == null) n.appName = ctx.getString(R.string.cal_app);
        if (n.appIcon == null) n.appIcon = n.icon;
    }

    /** Odkaz na online schůzku z místa, popisu nebo doplňujících údajů události. */
    private String meetingLink(String id, long eventId, String location, String description) {
        if (id.equals(linkCacheId)) return linkCache;
        String link = findMeetingLink(location);
        if (link == null) link = findMeetingLink(description);
        if (link == null) link = findInExtendedProperties(eventId);
        linkCacheId = id;
        linkCache = link;
        return link;
    }

    private String findInExtendedProperties(long eventId) {
        ContentResolver cr = ctx.getContentResolver();
        try (Cursor c = cr.query(CalendarContract.ExtendedProperties.CONTENT_URI,
                new String[]{CalendarContract.ExtendedProperties.VALUE},
                CalendarContract.ExtendedProperties.EVENT_ID + "=?", new String[]{String.valueOf(eventId)}, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String link = findMeetingLink(c.getString(0));
                if (link != null) return link;
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Vybere z textu odkaz do schůzky; odkazy na nápovědu a stažení aplikace přeskočí. */
    static String findMeetingLink(String text) {
        if (TextUtils.isEmpty(text)) return null;
        Matcher m = MEETING.matcher(text.replace("&amp;", "&"));
        String first = null;
        while (m.find()) {
            String url = m.group().replaceAll("[.,;:!?)]+$", "");
            if (!url.regionMatches(true, 0, "http", 0, 4)) url = "https://" + url;
            if (JOIN_PATH.matcher(url).find()) return url;
            if (first == null) first = url;
        }
        return first;
    }
}
