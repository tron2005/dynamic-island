package cz.dynamicisland;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.JulianFields;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Data pro Přehled dne: co tě čeká v příštích 24 hodinách (události z kalendáře a budík), baterie a čekající
 * oznámení. Všechno se čte až ve chvíli, kdy přehled otevřeš, nic se neukládá ani neposílá.
 */
final class DayInfo {
    private static final long HOUR = 3600_000L;
    /** Kolik nejbližších věcí vypsat slovy; na ose jsou puntíky všech. */
    private static final int ROWS = 3;

    /** Jedna věc na ose: událost, nebo budík. */
    static final class Item {
        long begin, end;
        CharSequence title;
        int color;
        boolean alarm;
        /** Celodenní, která začíná až zítra. */
        boolean tomorrow;
        /** Otevření: událost v kalendáři (view), nebo budík v Hodinách (pending, jinak view). */
        Intent view;
        PendingIntent pending;

        /** „za 50 min“, „za 2 h 10 min“, „za 11 h“; u události, která už běží, „do 19:00“. */
        CharSequence when(Context c, long now) {
            if (begin <= now) return c.getString(R.string.day_until, DateFormat.getTimeFormat(c).format(new Date(end)));
            long min = (begin - now + 59_999) / 60_000;
            if (min < 60) return c.getString(R.string.cal_in, min);
            long h = min / 60, rest = min % 60;
            return h < 3 && rest > 0 ? c.getString(R.string.day_in_h_min, h, rest)
                    : c.getString(R.string.day_in_h, rest >= 30 ? h + 1 : h);
        }
    }

    final long now = System.currentTimeMillis();
    /** Všechno na ose podle času. */
    final List<Item> items = new ArrayList<>();
    /** Nejbližší věci vypsané pod osou a kolik se jich už nevešlo. */
    final List<Item> rows = new ArrayList<>();
    int more;
    /** Celodenní události (narozeniny, svátky, dovolená): nejvýš řádek za dnešek a řádek za zítřek. */
    final List<Item> allDay = new ArrayList<>();
    /** Délka osy v hodinách: aby se na ni vešlo všechno vypsané, ale nebyla zbytečně dlouhá. */
    int spanHours = 12;
    boolean calendar;

    CharSequence date, time, batteryNote = "";
    int battery;
    boolean charging;

    final List<Drawable> notifIcons = new ArrayList<>();
    int notifCount;

    /** @param sample ukázkové události místo skutečných (Vyzkoušet, když zrovna nic nemáš) */
    static DayInfo load(Context c, Prefs p, boolean sample) {
        DayInfo d = new DayInfo();
        Locale loc = c.getResources().getConfiguration().getLocales().get(0);
        d.date = DateFormat.format(DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), d.now);
        d.time = DateFormat.format(DateFormat.is24HourFormat(c) ? "H:mm" : "h:mm", d.now);
        d.loadBattery(c, loc);
        d.calendar = p.dayEvents && Permissions.calendar(c);
        if (sample) {
            d.addSamples(c);
        } else {
            if (d.calendar) d.loadEvents(c);
            if (d.calendar) d.loadAllDay(c, LocalDate.now());
            d.loadAlarm(c);
        }
        d.arrange();
        if (p.dayNotifs) d.notifCount = NotificationListener.waiting(c, d.notifIcons);
        return d;
    }

    /** Nečeká nic s časem ani nic celodenního. */
    boolean isEmpty() {
        return items.isEmpty() && allDay.isEmpty();
    }

    /** Jen pro zkoušku přes adb: celodenní události k vybranému dni. */
    static DayInfo allDayOn(Context c, LocalDate day) {
        DayInfo d = new DayInfo();
        if (Permissions.calendar(c)) d.loadAllDay(c, day);
        return d;
    }

    /** Dnešní celodenní události a pod nimi ty, které přibudou zítra. Co začíná dnes, je před delší dovolenou. */
    private void loadAllDay(Context c, LocalDate today) {
        long day = today.getLong(JulianFields.JULIAN_DAY);
        Uri.Builder b = Instances.CONTENT_BY_DAY_URI.buildUpon();
        ContentUris.appendId(b, day);
        ContentUris.appendId(b, day + 1);
        Item now = null, next = null;
        Set<String> seen = new HashSet<>();                 // stejný svátek bývá ve více kalendářích
        try (Cursor q = c.getContentResolver().query(b.build(),
                new String[]{Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE,
                        Instances.DISPLAY_COLOR, Instances.START_DAY},
                CalendarWatcher.SHOWN_ALL_DAY, null, "(" + Instances.START_DAY + ">" + day + "), "
                        + Instances.START_DAY + " DESC, " + Instances.TITLE)) {
            while (q != null && q.moveToNext()) {
                String title = TextUtils.isEmpty(q.getString(3)) ? c.getString(R.string.cal_untitled) : q.getString(3).trim();
                if (!seen.add(title.toLowerCase(Locale.ROOT))) continue;
                boolean tomorrow = q.getInt(5) > day;
                Item i = tomorrow ? next : now;
                if (i != null) {                            // další téhož dne: připsat a otevírat celý den
                    i.title = i.title + ", " + title;
                    i.view = new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                            .appendPath(String.valueOf(today.plusDays(tomorrow ? 1 : 0).atTime(12, 0)
                                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())).build());
                    continue;
                }
                i = new Item();
                i.tomorrow = tomorrow;
                i.title = title;
                i.color = q.getInt(4) != 0 ? q.getInt(4) | 0xFF000000 : Palette.get(c, R.color.island_blue);
                i.view = eventView(q.getLong(0), q.getLong(1), q.getLong(2));
                if (tomorrow) next = i;
                else now = i;
                allDay.add(i);
            }
        } catch (RuntimeException e) {                      // chyba kalendáře: přehled bez celodenních událostí
            allDay.clear();
        }
    }

    private static Intent eventView(long id, long begin, long end) {
        return new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end);
    }

    private void loadBattery(Context c, Locale loc) {
        BatteryManager bm = c.getSystemService(BatteryManager.class);
        if (bm == null) return;
        battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        charging = bm.isCharging();
        if (charging) {
            long ms = bm.computeChargeTimeRemaining();
            // Když ochrana baterie drží nabití (třeba na 80 %), systém vrací skoro nulový zbytek: pak čas nepsat.
            batteryNote = ms >= 60_000 && battery < 100
                    ? c.getString(R.string.charging_full_at, DateFormat.getTimeFormat(c).format(new Date(now + ms)))
                    : c.getString(R.string.charging);
            return;
        }
        PowerManager pm = c.getSystemService(PowerManager.class);
        Duration left = pm != null ? pm.getBatteryDischargePrediction() : null;
        if (left == null || left.isNegative() || left.toMinutes() < 5) return;
        long until = now + left.toMillis();
        String at = DateFormat.getTimeFormat(c).format(new Date(until));
        if (!DateUtils.isToday(until)) {
            at = left.toHours() < 24 * 6 ? DateFormat.format("EEE", until) + " " + at
                    : DateFormat.format(DateFormat.getBestDateTimePattern(loc, "dMMM"), until).toString();
        }
        batteryNote = c.getString(R.string.day_battery_until, at);
    }

    private void loadEvents(Context c) {
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, now);
        ContentUris.appendId(b, now + 24 * HOUR);
        try (Cursor q = c.getContentResolver().query(b.build(),
                new String[]{Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.DISPLAY_COLOR},
                CalendarWatcher.SHOWN_EVENTS, null, Instances.BEGIN + " ASC")) {
            while (q != null && q.moveToNext() && items.size() < 20) {
                Item i = new Item();
                i.begin = q.getLong(1);
                i.end = Math.max(q.getLong(2), i.begin);
                if (i.end <= now && i.begin <= now) continue;
                i.title = TextUtils.isEmpty(q.getString(3)) ? c.getString(R.string.cal_untitled) : q.getString(3);
                i.color = q.getInt(4) != 0 ? q.getInt(4) | 0xFF000000 : Palette.get(c, R.color.island_blue);
                i.view = eventView(q.getLong(0), i.begin, q.getLong(2));
                items.add(i);
            }
        } catch (RuntimeException e) {          // povolení mezitím odebrané nebo chyba kalendáře: přehled bez událostí
            calendar = false;
        }
    }

    private void loadAlarm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
        if (next == null || next.getTriggerTime() <= now || next.getTriggerTime() > now + 24 * HOUR) return;
        Item i = alarm(c, next.getTriggerTime());
        i.pending = next.getShowIntent();
        i.view = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        items.add(i);
    }

    private static Item alarm(Context c, long at) {
        Item i = new Item();
        i.alarm = true;
        i.begin = i.end = at;
        i.title = c.getString(R.string.day_alarm);
        i.color = Palette.get(c, R.color.island_orange);
        return i;
    }

    private void addSamples(Context c) {
        long half = HOUR / 2, base = (now / half + 1) * half;
        int[] titles = {R.string.day_sample_1, R.string.day_sample_2, R.string.day_sample_3};
        int[] colors = {R.color.island_green, R.color.island_purple, R.color.island_blue};
        long[] begin = {base + half, base + 3 * HOUR, base + 5 * HOUR}, length = {HOUR, 2 * HOUR, half};
        for (int k = 0; k < titles.length; k++) {
            Item i = new Item();
            i.begin = begin[k];
            i.end = begin[k] + length[k];
            i.title = c.getString(titles[k]);
            i.color = Palette.get(c, colors[k]);
            items.add(i);
        }
        items.add(alarm(c, base + 10 * HOUR));
        Item day = new Item();
        day.title = c.getString(R.string.day_sample_all_day);
        day.color = Palette.get(c, R.color.island_orange);
        allDay.add(day);
    }

    /** Seřadí, vybere nejbližší věci pod osu (budík mezi nimi vždycky) a podle nich určí délku osy. */
    private void arrange() {
        items.sort((a, b) -> Long.compare(a.begin, b.begin));
        for (Item i : items) {
            if (rows.size() < ROWS) rows.add(i);
            else if (i.alarm) rows.set(ROWS - 1, i);
        }
        more = items.size() - rows.size();
        if (rows.isEmpty()) return;
        double last = (rows.get(rows.size() - 1).begin - now) / (double) HOUR;
        spanHours = last < 5.5 ? 6 : last < 11 ? 12 : last < 17 ? 18 : 24;
    }
}
