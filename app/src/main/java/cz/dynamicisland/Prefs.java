package cz.dynamicisland;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Uživatelské nastavení. Služba ostrůvku poslouchá změny a projeví je okamžitě.
 * Nová volba uložená jako číslo nebo seznam patří i do {@link Backup} (INTS, SETS), jinak ji obnova ze zálohy vynechá.
 */
final class Prefs {
    static final String FILE = "island";

    /** Hlavní vypínač ostrůvku (aplikace i dlaždice v rychlém nastavení). */
    static final String ENABLED = "enabled";
    static final String MEDIA = "show_media";
    static final String NOTIFICATIONS = "show_notifications";
    static final String CALLS = "show_calls";
    static final String CHARGING = "show_charging";
    static final String LIVE = "show_live";
    /** Hlavní vypínač systémových událostí; jednotlivé události mají vlastní přepínače EV_*. */
    static final String SYSTEM = "show_system";
    static final String HIDE_FULLSCREEN = "hide_fullscreen";
    static final String HIDE_IN_APP = "hide_in_app";
    static final String ALWAYS_SHOW = "always_show";
    static final String HAPTICS = "haptics";
    static final String SHOW_ON_LOCK = "show_on_lock";
    /** Po odemknutí na chvíli ukázat, co přišlo, nejbližší schůzku a baterii. */
    static final String UNLOCK_SUMMARY = "unlock_summary";
    /** Fotky v oznámeních (náhled pod textem). */
    static final String NOTIF_PICTURES = "notif_pictures";
    /** Oznámení odhozené v ostrůvku do strany smazat i z lišty (s možností vrátit). */
    static final String NOTIF_SWIPE_DELETE = "notif_swipe_delete";
    /** Přehled dne: události z kalendáře (když je povolený) a čekající oznámení. */
    static final String DAY_EVENTS = "day_events", DAY_NOTIFS = "day_notifs";
    /** Co hraje kolem tebe: skladba, kterou Pixel sám rozpoznal (Co právě hraje). */
    static final String AMBIENT_MUSIC = "ambient_music";
    /** Vzhled ostrůvku: indexy voleb (výchozí 1 = Výchozí, u průhlednosti 0 = Plné). */
    static final String LOOK_CORNERS = "look_corners";
    static final String LOOK_SPEED = "look_speed";
    static final String LOOK_OPACITY = "look_opacity";
    static final String LOOK_TEXT = "look_text";
    /** Druh písma v ostrůvku ({@link IslandView#FONT_DEFAULT}…). */
    static final String ISLAND_FONT = "island_font";
    /** Obrys a stín: 0 nic, 1 obrys, 2 stín, 3 obojí. */
    static final String LOOK_EDGE = "look_edge";
    /** Styl rozbalení: 0 plynulý, 1 výchozí s odskokem, 2 pružný. */
    static final String LOOK_MOTION = "look_motion";
    /** Barva rozbaleného ostrůvku: 0 černá, 1 šedá, 2 podle tapety. */
    static final String LOOK_BG = "look_bg";
    /** V noci (22–7 h) jiná barva a průhlednost rozbaleného ostrůvku. */
    static final String LOOK_NIGHT = "look_night";
    static final String LOOK_BG_NIGHT = "look_bg_night";
    static final String LOOK_OPACITY_NIGHT = "look_opacity_night";
    /** Od kolika a do kolika hodin je noc: index do NIGHT_FROM_VALUES a NIGHT_TO_VALUES. */
    static final String LOOK_NIGHT_FROM = "look_night_from";
    static final String LOOK_NIGHT_TO = "look_night_to";
    static final int[] NIGHT_FROM_VALUES = {20, 21, 22, 23};
    static final int[] NIGHT_TO_VALUES = {5, 6, 7, 8};
    /** Malý ostrůvek se pod prstem jemně zmáčkne. */
    static final String LOOK_PRESS = "look_press";
    static final String ART_GLOW = "art_glow";
    /** Barvy ostrůvku: {@link Palette#VIVID} pestré, {@link Palette#WALLPAPER} podle tapety. */
    static final String ISLAND_COLORS = "island_colors";
    /** Dvě aktivity naráz: druhá (hudba, minutka…) jako bublina vedle malého ostrůvku. */
    static final String TWO_ACTIVITIES = "two_activities";
    /** Dvě aktivity naráz: co má přednost (0 živá aktivita, 1 hudba) a kde je ta druhá (0 bublina, 1 druhá strana kamery). */
    static final String TWO_FIRST = "two_first";
    static final String TWO_PLACE = "two_place";
    /** Vzhled nastavení: 0 podle telefonu, 1 světlý, 2 tmavý ({@link Ui#applyTheme}). */
    static final String APP_THEME = "app_theme";
    static final String APP_LANGUAGE = "app_language";   // 0 podle telefonu, 1 čeština, 2 angličtina
    static final float[] CORNERS_VALUES = {0.55f, 1f, 1.5f};
    static final float[] SPEED_VALUES = {0.7f, 1f, 1.4f};
    static final float[] OPACITY_VALUES = {1f, 0.9f, 0.75f};
    static final float[] TEXT_VALUES = {0.9f, 1f, 1.15f};
    /** Řádky textu oznámení: index do NOTIF_LINES_VALUES. */
    static final String NOTIF_LINES = "notif_lines";
    static final int[] NOTIF_LINES_VALUES = {2, 3, 5};
    /** Po odemknutí se v ostrůvku krátce otevře zámek. */
    static final String UNLOCK_ANIM = "unlock_anim";
    /** Síla vibrací: 0 jemná, 1 střední, 2 výrazná. */
    static final String HAPTIC_STRENGTH = "haptic_strength";
    /** U čeho vibrovat (jen když je zapnutá Haptická odezva). */
    static final String HAPTIC_TOUCH = "haptic_touch";
    static final String HAPTIC_CHARGING = "haptic_charging";
    static final String HAPTIC_EVENTS = "haptic_events";
    /** Sluchátka a Bluetooth – vypnuto, dokud uživatel nepovolí Bluetooth. */
    static final String BLUETOOTH = "show_bluetooth";
    /** Zvonící budík a doběhlá minutka. */
    static final String ALARMS = "show_alarms";
    /** Události z kalendáře – vypnuto, dokud uživatel nepovolí kalendář. */
    static final String CALENDAR = "show_calendar";
    /** Kolik minut před začátkem se událost ukáže. */
    static final String CALENDAR_LEAD = "calendar_lead_min";
    /** Pokročilé (Shizuku): hlavní přepínač a funkce pod ním. */
    static final String USE_SHIZUKU = "use_shizuku";
    static final String SHIZUKU_NO_HEADSUP = "shizuku_no_headsup";
    static final String SHIZUKU_KEEP_SERVICE = "shizuku_keep_service";
    static final String SHIZUKU_HIDE_ICONS = "shizuku_hide_icons";
    /** Které skupiny ikon stavového řádku schovat ({@link ShizukuSupport#ICON_KEYS}). */
    static final String HIDDEN_ICONS = "hidden_icons";
    static final String SHIZUKU_OTP = "shizuku_otp";
    /** Schovat ostrůvek při stažené liště oznámení (ShadeWatcher, potřebuje běžící Shizuku). */
    static final String SHIZUKU_HIDE_SHADE = "shizuku_hide_shade";
    /** Říct, když Shizuku neběží a něco kvůli tomu nefunguje ({@link ShizukuReminder}). */
    static final String SHIZUKU_REMIND = "shizuku_remind";
    /** Sloupce podle skutečné hudby (AudioViz, potřebuje povolení k mikrofonu). */
    static final String PLAYER_VIZ_REAL = "player_viz_real";
    /** Texty písní z LRCLIB pod rozbaleným přehrávačem (posílá název písničky na internet). */
    static final String PLAYER_LYRICS = "player_lyrics";
    /** Spořič při nabíjení: zapnutý, kdy se spustí (StandbyActivity.WHEN_*), v noci ztlumit. */
    static final String STANDBY = "standby";
    static final String STANDBY_WHEN = "standby_when";
    static final String STANDBY_NIGHT = "standby_night";
    /** Vzhled hodin spořiče: StandbyClock.SIMPLE…OVAL. */
    static final String STANDBY_CLOCK = "standby_clock";
    /** Oznámení na spořiči (nové nahoře, na hodinách ikony s počtem). */
    static final String STANDBY_NOTIFS = "standby_notifs";
    /** Zadní světlo HiLight (Pixel 11 Pro, přes Shizuku): hlavní vypínač a u čeho svítit. */
    static final String HILIGHT = "hilight";
    static final String HILIGHT_NOTIF = "hilight_notif";
    static final String HILIGHT_CALLS = "hilight_calls";
    static final String HILIGHT_CHARGING = "hilight_charging";
    static final String HILIGHT_ALARMS = "hilight_alarms";
    /** V noci (stejné hodiny jako „Jinak v noci“) nesvítit, kromě hovorů a budíku. */
    static final String HILIGHT_NIGHT = "hilight_night";
    /** Efekt oznámení: HiLight.FX_*; jas 0 nízký, 1 střední, 2 vysoký. */
    static final String HILIGHT_FX = "hilight_fx";
    static final String HILIGHT_LEVEL = "hilight_level";
    /** Animace lemu: styl (IslandGlow.OFF…) a kdy se spouští. */
    static final String EDGE_STYLE = "edge_style";
    /** Barva lemu: 0 původní, 1 podle tapety, 2 vlastní (EDGE_COLOR = index v IslandGlow.SWATCHES). */
    static final String EDGE_COLOR_MODE = "edge_color_mode";
    static final String EDGE_COLOR = "edge_color";
    /** Vzhled rozbaleného přehrávače: skin, tvar obalu, pozadí a logo aplikace na obalu. */
    static final String PLAYER_SKIN = "player_skin";
    static final String ART_SHAPE = "art_shape";
    static final String PLAYER_BG = "player_bg";
    static final String ART_LOGO = "art_logo";
    /** Vpravo v malém ostrůvku s hudbou: IslandView.VIZ_*. */
    static final String PLAYER_VIZ = "player_viz";
    /** Časová osa: 0 vlnitá, 1 rovná. */
    static final String PLAYER_TIMELINE = "player_timeline";
    /** Barva přehrávače: IslandView.COLOR_*. */
    static final String PLAYER_COLOR = "player_color";
    /** Pořadí barvy z {@link IslandGlow#SWATCHES} pro „Vlastní“ barvu přehrávače. */
    static final String PLAYER_CUSTOM_COLOR = "player_custom_color";
    /** Vlastní tlačítka hudební aplikace (oblíbit, náhodně…) v rozbaleném přehrávači. */
    static final String MEDIA_ACTIONS = "media_actions";
    /** Tlačítka hlasitosti ukážou proužek v ostrůvku místo systémového panelu (volitelné). */
    static final String VOLUME = "volume_island";
    /** Tipy na Přehledu: které je na řadě a jestli je uživatel skryl. */
    static final String TIP_INDEX = "tip_index";
    static final String TIPS_HIDDEN = "tips_hidden";
    /** Kdy uživatel naposledy uložil zálohu nastavení (ms). */
    static final String LAST_BACKUP = "last_backup";
    static final String EDGE_ON_NOTIF = "edge_on_notif";
    static final String EDGE_ON_CHARGING = "edge_on_charging";
    static final String EDGE_ON_MUSIC = "edge_on_music";
    static final String EDGE_ON_ALARM = "edge_on_alarm";
    static final String EDGE_ON_CALL = "edge_on_call";

    // Výběr aplikací: balíčky, u kterých se chování liší od výchozího.
    /** Oznámení těchto aplikací ostrůvek neukazuje. */
    static final String APPS_NO_NOTIF = "apps_no_notif";
    /** Hudbu a živé aktivity těchto aplikací ostrůvek neukazuje. */
    static final String APPS_NO_ACTIVITY = "apps_no_activity";
    /** V těchto aplikacích se ostrůvek úplně schová. */
    static final String APPS_HIDE_IN = "apps_hide_in";
    /** Živé aktivity těchto aplikací se při spuštění hned rozbalí. */
    static final String APPS_EXPAND = "apps_expand";
    /** Spořič: oznámení těchto aplikací celé i na zamčeném telefonu / jen že přišlo / vůbec. */
    static final String APPS_SB_FULL = "apps_sb_full", APPS_SB_BRIEF = "apps_sb_brief", APPS_SB_NONE = "apps_sb_none";
    static final String[] APP_RULE_KEYS = {APPS_NO_NOTIF, APPS_NO_ACTIVITY, APPS_HIDE_IN, APPS_EXPAND,
            APPS_SB_FULL, APPS_SB_BRIEF, APPS_SB_NONE};
    /** Druhy oznámení, které do ostrůvku nesmějí: položky „balíček|klíč druhu“ (viz {@link NotifKinds}). */
    static final String APPS_NO_KIND = "apps_no_kind";
    /** Vlastní barva aplikace: položky „balíček=pořadí barvy“ z {@link IslandGlow#SWATCHES}. */
    static final String APP_COLORS = "app_colors";

    // Systémové události (obrazovka Systémové události).
    static final String EV_TORCH = "ev_torch";
    static final String EV_RINGER = "ev_ringer";
    static final String EV_DND = "ev_dnd";
    static final String EV_AIRPLANE = "ev_airplane";
    static final String EV_BATTERY_LOW = "ev_battery_low";
    static final String EV_BATTERY_FULL = "ev_battery_full";
    static final String EV_UNPLUGGED = "ev_unplugged";
    static final String EV_WIFI = "ev_wifi";
    static final String EV_VPN = "ev_vpn";
    static final String EV_APPS = "ev_apps";
    static final String EV_HOTSPOT = "ev_hotspot";
    /** Kamera nebo mikrofon v použití: tečka v ostrůvku. */
    static final String EV_PRIVACY = "ev_privacy";
    static final String[] EVENT_KEYS = {EV_TORCH, EV_RINGER, EV_DND, EV_AIRPLANE, EV_BATTERY_LOW, EV_BATTERY_FULL,
            EV_UNPLUGGED, EV_WIFI, EV_VPN, EV_HOTSPOT, EV_APPS, EV_PRIVACY};

    /** Posun středu ostrůvku vůči detekované kameře, v px. */
    static final String OFFSET_X = "offset_x";
    static final String OFFSET_Y = "offset_y";
    /** Okraj kolem kamery, v px (přičítá se k výchozímu). */
    static final String SIZE = "size_adjust";
    /** Šířka jedné strany kompaktního režimu, v dp. */
    static final String COMPACT_WIDTH = "compact_width";
    static final String NOTIF_SECONDS = "notif_seconds";
    /** Za kolik sekund se rozbalený ostrůvek sám zavře; EXPANDED_NEVER = nezavírat. */
    static final String EXPANDED_SECONDS = "expanded_seconds";

    static final String[] CALIBRATION_KEYS = {OFFSET_X, OFFSET_Y, SIZE, COMPACT_WIDTH};
    /** Kratší strana displeje v px, pro kterou platí posun a okraj (Samsung umí měnit rozlišení). */
    static final String CAL_REF = "cal_ref_px";
    /** Oprava polohy kamery pro model už byla promítnuta do uloženého posunu. */
    static final String MODEL_FIX = "model_fix_v1";
    /** Kalibrace v pixelech – po změně rozlišení se přepočítá. */
    private static final String[] CALIBRATION_PX = {OFFSET_X, OFFSET_Y, SIZE};

    /** Průvodce prvním spuštěním byl dokončen nebo přeskočen. */
    static final String ONBOARDING_DONE = "onboarding_done";
    /** Verze (versionName), jejíž novinky už uživatel viděl. */
    static final String LAST_SEEN_VERSION = "last_seen_version";
    /** Záložky s novinkou, které uživatel ještě neotevřel (indexy jako text). */
    static final String NEW_TABS = "new_tabs";

    static final int DEF_COMPACT_WIDTH = 62;
    static final int DEF_NOTIF_SECONDS = 5;
    static final int DEF_EXPANDED_SECONDS = 8;
    static final int EXPANDED_NEVER = 31;
    static final int DEF_CALENDAR_LEAD = 10;

    /** Přepínače, které jsou po instalaci vypnuté: buď ruší často, nebo jsou jen pro někoho. */
    private static final Set<String> OFF_BY_DEFAULT = new HashSet<>(Arrays.asList(
            ALWAYS_SHOW, EV_WIFI, EV_VPN, EV_APPS, BLUETOOTH, CALENDAR, USE_SHIZUKU, ART_LOGO, VOLUME,
            UNLOCK_SUMMARY, UNLOCK_ANIM, AMBIENT_MUSIC, ART_GLOW, SHIZUKU_HIDE_ICONS, LOOK_NIGHT,
            PLAYER_VIZ_REAL, PLAYER_LYRICS, HILIGHT, STANDBY, NOTIF_SWIPE_DELETE));

    boolean enabled, media, notifications, calls, charging, live, system, hideFullscreen, hideInApp, alwaysShow, haptics;
    boolean hapticTouch, hapticCharging, hapticEvents;
    int hapticStrength, notifLines, islandColors;
    boolean notifPictures, notifSwipeDelete, dayEvents, dayNotifs, ambientMusic, artGlow, twoActivities, mediaFirst, twoSplit;
    float lookCorners, lookSpeed, lookOpacity, lookText, lookOpacityNight;
    int islandFont, lookEdge, lookMotion, lookBg, lookBgNight, nightFrom, nightTo;
    boolean lookNight, lookPress;
    boolean showOnLock, unlockSummary, unlockAnim, bluetooth, alarms, calendar, useShizuku, shizukuNoHeadsUp, shizukuKeepService, shizukuOtp;
    boolean shizukuHideIcons, shizukuHideShade, shizukuRemind, playerVizReal, playerLyrics;
    boolean hilight, hlNotif, hlCalls, hlCharging, hlAlarms, hlNight;
    int hlFx, hlLevel;
    boolean standby, standbyNight, standbyNotifs;
    Set<String> sbFull, sbBrief, sbNone;
    int standbyWhen, standbyClock;
    Set<String> hiddenIcons;
    int edgeColorMode, edgeColor;
    int calendarLead, edgeStyle, playerSkin, artShape, playerBg, playerViz, playerTimeline, playerColor, playerCustomColor;
    boolean artLogo, mediaActions, volume;
    boolean edgeOnNotif, edgeOnCharging, edgeOnMusic, edgeOnAlarm, edgeOnCall;
    /** Vlastní gesta prázdného ostrůvku v pořadí {@link Gestures#KEYS}. */
    String[] gestures;
    boolean gesturesActive;
    Set<String> noNotif, noKind, noActivity, hideIn, expandApps;
    /** Balíček → pořadí barvy z {@link IslandGlow#SWATCHES}. */
    java.util.Map<String, Integer> appColors;
    boolean evTorch, evRinger, evDnd, evAirplane, evBatteryLow, evBatteryFull, evUnplugged, evWifi, evVpn, evApps;
    boolean evHotspot, evPrivacy;
    int offsetX, offsetY, sizeAdjust, compactWidthDp, notifSeconds, expandedSeconds, calRef;

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static float pick(float[] values, int i) {
        return values[Math.max(0, Math.min(values.length - 1, i))];
    }

    static boolean defaultBool(String key) {
        return !OFF_BY_DEFAULT.contains(key);
    }

    private static boolean b(SharedPreferences s, String key) {
        return s.getBoolean(key, defaultBool(key));
    }

    /** Kopie množiny (tu z SharedPreferences se nesmí měnit). */
    static Set<String> appSet(SharedPreferences s, String key) {
        return new HashSet<>(s.getStringSet(key, Collections.emptySet()));
    }

    static boolean appRule(SharedPreferences s, String key, String pkg) {
        return s.getStringSet(key, Collections.emptySet()).contains(pkg);
    }

    static void setAppRule(SharedPreferences s, String key, String pkg, boolean on) {
        Set<String> set = appSet(s, key);
        if (on ? set.add(pkg) : set.remove(pkg)) s.edit().putStringSet(key, set).apply();
    }

    /** Aplikace s jakoukoli vlastní volbou. */
    static Set<String> customizedApps(SharedPreferences s) {
        Set<String> all = new HashSet<>();
        for (String k : APP_RULE_KEYS) all.addAll(s.getStringSet(k, Collections.emptySet()));
        all.addAll(appColors(s).keySet());
        for (String e : s.getStringSet(APPS_NO_KIND, Collections.emptySet())) {
            int bar = e.indexOf('|');
            if (bar > 0) all.add(e.substring(0, bar));
        }
        return all;
    }

    /** Klíče druhů oznámení, které má aplikace vypnuté. */
    static Set<String> kindsOff(SharedPreferences s, String pkg) {
        Set<String> off = new HashSet<>();
        for (String e : s.getStringSet(APPS_NO_KIND, Collections.emptySet())) {
            if (e.startsWith(pkg + "|")) off.add(e.substring(pkg.length() + 1));
        }
        return off;
    }

    static void setKindOff(SharedPreferences s, String pkg, String kind, boolean off) {
        setAppRule(s, APPS_NO_KIND, pkg + "|" + kind, off);
    }

    /** Smí oznámení do ostrůvku podle voleb jeho aplikace? */
    boolean allows(NotifInfo n) {
        return !noNotif.contains(n.packageName)
                && (n.kind == null || !noKind.contains(n.packageName + "|" + n.kind));
    }

    static java.util.Map<String, Integer> appColors(SharedPreferences s) {
        java.util.Map<String, Integer> map = new java.util.HashMap<>();
        for (String e : s.getStringSet(APP_COLORS, Collections.emptySet())) {
            int eq = e.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                int i = Integer.parseInt(e.substring(eq + 1));
                if (i >= 0 && i < IslandGlow.SWATCHES.length) map.put(e.substring(0, eq), i);
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    /** Vlastní barva aplikace jako pořadí v {@link IslandGlow#SWATCHES}, -1 = výchozí barvy. */
    static int appColor(SharedPreferences s, String pkg) {
        Integer i = appColors(s).get(pkg);
        return i != null ? i : -1;
    }

    static void setAppColor(SharedPreferences s, String pkg, int index) {
        Set<String> set = new HashSet<>();
        for (String e : s.getStringSet(APP_COLORS, Collections.emptySet())) {
            if (!e.startsWith(pkg + "=")) set.add(e);
        }
        if (index >= 0) set.add(pkg + "=" + index);
        s.edit().putStringSet(APP_COLORS, set).apply();
    }

    /** Barva aplikace pro ostrůvek (ARGB), 0 = výchozí barvy. */
    int appColorArgb(String pkg) {
        Integer i = pkg != null ? appColors.get(pkg) : null;
        return i != null ? 0xFF000000 | IslandGlow.SWATCHES[i] : 0;
    }

    /** Co spořič u aplikace ukáže: {@link StandbyNotifs#MODE_AUTO} a další. */
    static int standbyMode(SharedPreferences s, String pkg) {
        if (appRule(s, APPS_SB_FULL, pkg)) return StandbyNotifs.MODE_FULL;
        if (appRule(s, APPS_SB_BRIEF, pkg)) return StandbyNotifs.MODE_BRIEF;
        if (appRule(s, APPS_SB_NONE, pkg)) return StandbyNotifs.MODE_NONE;
        return StandbyNotifs.MODE_AUTO;
    }

    int standbyMode(String pkg) {
        if (sbFull.contains(pkg)) return StandbyNotifs.MODE_FULL;
        if (sbBrief.contains(pkg)) return StandbyNotifs.MODE_BRIEF;
        if (sbNone.contains(pkg)) return StandbyNotifs.MODE_NONE;
        return StandbyNotifs.MODE_AUTO;
    }

    static void setStandbyMode(SharedPreferences s, String pkg, int mode) {
        setAppRule(s, APPS_SB_FULL, pkg, mode == StandbyNotifs.MODE_FULL);
        setAppRule(s, APPS_SB_BRIEF, pkg, mode == StandbyNotifs.MODE_BRIEF);
        setAppRule(s, APPS_SB_NONE, pkg, mode == StandbyNotifs.MODE_NONE);
    }

    static void resetApp(SharedPreferences s, String pkg) {
        SharedPreferences.Editor e = s.edit();
        for (String k : APP_RULE_KEYS) {
            Set<String> set = appSet(s, k);
            if (set.remove(pkg)) e.putStringSet(k, set);
        }
        Set<String> kinds = appSet(s, APPS_NO_KIND);
        if (kinds.removeIf(k -> k.startsWith(pkg + "|"))) e.putStringSet(APPS_NO_KIND, kinds);
        e.apply();
        if (appColor(s, pkg) >= 0) setAppColor(s, pkg, -1);
    }

    String gesture(String key) {
        for (int i = 0; i < Gestures.KEYS.length; i++) {
            if (Gestures.KEYS[i].equals(key)) return gestures[i];
        }
        return Gestures.NONE;
    }

    static Prefs load(Context c) {
        SharedPreferences s = sp(c);
        applyModelFix(s);
        Prefs p = new Prefs();
        p.enabled = b(s, ENABLED);
        p.media = b(s, MEDIA);
        p.notifications = b(s, NOTIFICATIONS);
        p.calls = b(s, CALLS);
        p.charging = b(s, CHARGING);
        p.live = b(s, LIVE);
        p.system = b(s, SYSTEM);
        p.hideFullscreen = b(s, HIDE_FULLSCREEN);
        p.hideInApp = b(s, HIDE_IN_APP);
        p.alwaysShow = b(s, ALWAYS_SHOW);
        p.haptics = b(s, HAPTICS);
        p.hapticTouch = b(s, HAPTIC_TOUCH);
        p.hapticCharging = b(s, HAPTIC_CHARGING);
        p.hapticEvents = b(s, HAPTIC_EVENTS);
        p.showOnLock = b(s, SHOW_ON_LOCK);
        p.unlockSummary = b(s, UNLOCK_SUMMARY);
        p.unlockAnim = b(s, UNLOCK_ANIM);
        p.hapticStrength = s.getInt(HAPTIC_STRENGTH, 1);
        p.notifPictures = b(s, NOTIF_PICTURES);
        p.notifSwipeDelete = b(s, NOTIF_SWIPE_DELETE);
        p.dayEvents = b(s, DAY_EVENTS);
        p.dayNotifs = b(s, DAY_NOTIFS);
        p.ambientMusic = b(s, AMBIENT_MUSIC);
        p.artGlow = b(s, ART_GLOW);
        p.twoActivities = b(s, TWO_ACTIVITIES);
        p.mediaFirst = s.getInt(TWO_FIRST, 0) == 1;
        p.twoSplit = s.getInt(TWO_PLACE, 0) == 1;
        p.islandColors = s.getInt(ISLAND_COLORS, Palette.VIVID);
        Palette.set(p.islandColors);   // barvy čte i ostrůvek a oznámení, které nemají Prefs po ruce
        p.lookCorners = pick(CORNERS_VALUES, s.getInt(LOOK_CORNERS, 1));
        p.lookSpeed = pick(SPEED_VALUES, s.getInt(LOOK_SPEED, 1));
        p.lookOpacity = pick(OPACITY_VALUES, s.getInt(LOOK_OPACITY, 0));
        p.lookText = pick(TEXT_VALUES, s.getInt(LOOK_TEXT, 1));
        p.islandFont = s.getInt(ISLAND_FONT, IslandView.FONT_DEFAULT);
        p.lookEdge = s.getInt(LOOK_EDGE, IslandView.EDGE_NONE);
        p.lookMotion = s.getInt(LOOK_MOTION, IslandView.MOTION_DEFAULT);
        p.lookBg = s.getInt(LOOK_BG, IslandView.ISLAND_BLACK);
        p.lookNight = b(s, LOOK_NIGHT);
        p.lookBgNight = s.getInt(LOOK_BG_NIGHT, IslandView.ISLAND_BLACK);
        p.lookOpacityNight = pick(OPACITY_VALUES, s.getInt(LOOK_OPACITY_NIGHT, 0));
        p.nightFrom = NIGHT_FROM_VALUES[Math.max(0, Math.min(NIGHT_FROM_VALUES.length - 1, s.getInt(LOOK_NIGHT_FROM, 2)))];
        p.nightTo = NIGHT_TO_VALUES[Math.max(0, Math.min(NIGHT_TO_VALUES.length - 1, s.getInt(LOOK_NIGHT_TO, 2)))];
        p.lookPress = b(s, LOOK_PRESS);
        int li = s.getInt(NOTIF_LINES, 1);
        p.notifLines = NOTIF_LINES_VALUES[Math.max(0, Math.min(NOTIF_LINES_VALUES.length - 1, li))];
        p.bluetooth = b(s, BLUETOOTH);
        p.alarms = b(s, ALARMS);
        p.calendar = b(s, CALENDAR);
        p.calendarLead = s.getInt(CALENDAR_LEAD, DEF_CALENDAR_LEAD);
        p.useShizuku = b(s, USE_SHIZUKU);
        p.edgeStyle = s.getInt(EDGE_STYLE, IslandGlow.OFF);
        p.edgeColorMode = s.getInt(EDGE_COLOR_MODE, 0);
        p.edgeColor = s.getInt(EDGE_COLOR, 0);
        p.playerSkin = s.getInt(PLAYER_SKIN, IslandView.SKIN_DEFAULT);
        p.artShape = s.getInt(ART_SHAPE, IslandView.SHAPE_ROUNDED);
        p.playerBg = s.getInt(PLAYER_BG, IslandView.BG_BLACK);
        p.artLogo = b(s, ART_LOGO);
        p.playerViz = s.getInt(PLAYER_VIZ, IslandView.VIZ_BARS);
        p.playerTimeline = s.getInt(PLAYER_TIMELINE, 0);
        p.playerColor = s.getInt(PLAYER_COLOR, IslandView.COLOR_ART);
        p.playerCustomColor = s.getInt(PLAYER_CUSTOM_COLOR, 0);
        p.mediaActions = b(s, MEDIA_ACTIONS);
        p.volume = b(s, VOLUME);
        p.edgeOnNotif = b(s, EDGE_ON_NOTIF);
        p.edgeOnCharging = b(s, EDGE_ON_CHARGING);
        p.edgeOnMusic = b(s, EDGE_ON_MUSIC);
        p.edgeOnAlarm = b(s, EDGE_ON_ALARM);
        p.edgeOnCall = b(s, EDGE_ON_CALL);
        p.gestures = new String[Gestures.KEYS.length];
        for (int i = 0; i < Gestures.KEYS.length; i++) p.gestures[i] = Gestures.get(s, Gestures.KEYS[i]);
        p.gesturesActive = Gestures.active(s);
        p.shizukuNoHeadsUp = b(s, SHIZUKU_NO_HEADSUP);
        p.shizukuKeepService = b(s, SHIZUKU_KEEP_SERVICE);
        p.shizukuOtp = b(s, SHIZUKU_OTP);
        p.shizukuHideIcons = b(s, SHIZUKU_HIDE_ICONS);
        p.shizukuHideShade = b(s, SHIZUKU_HIDE_SHADE);
        p.shizukuRemind = b(s, SHIZUKU_REMIND);
        p.playerVizReal = b(s, PLAYER_VIZ_REAL);
        p.playerLyrics = b(s, PLAYER_LYRICS);
        p.standby = b(s, STANDBY);
        p.standbyWhen = s.getInt(STANDBY_WHEN, StandbyActivity.WHEN_ALWAYS);
        p.standbyClock = s.getInt(STANDBY_CLOCK, StandbyClock.SIMPLE);
        p.standbyNight = b(s, STANDBY_NIGHT);
        p.standbyNotifs = b(s, STANDBY_NOTIFS);
        p.sbFull = appSet(s, APPS_SB_FULL);
        p.sbBrief = appSet(s, APPS_SB_BRIEF);
        p.sbNone = appSet(s, APPS_SB_NONE);
        p.hilight = b(s, HILIGHT) && p.useShizuku && HiLight.supported() && HiLight.tested();
        p.hlNotif = b(s, HILIGHT_NOTIF);
        p.hlCalls = b(s, HILIGHT_CALLS);
        p.hlCharging = b(s, HILIGHT_CHARGING);
        p.hlAlarms = b(s, HILIGHT_ALARMS);
        p.hlNight = b(s, HILIGHT_NIGHT);
        p.hlFx = s.getInt(HILIGHT_FX, HiLight.FX_PULSE);
        p.hlLevel = s.getInt(HILIGHT_LEVEL, 1);
        p.hiddenIcons = new HashSet<>(s.getStringSet(HIDDEN_ICONS, ShizukuSupport.ICON_DEFAULTS));
        p.noNotif = appSet(s, APPS_NO_NOTIF);
        p.noKind = appSet(s, APPS_NO_KIND);
        p.noActivity = appSet(s, APPS_NO_ACTIVITY);
        p.hideIn = appSet(s, APPS_HIDE_IN);
        p.expandApps = appSet(s, APPS_EXPAND);
        p.appColors = appColors(s);
        p.evTorch = b(s, EV_TORCH);
        p.evRinger = b(s, EV_RINGER);
        p.evDnd = b(s, EV_DND);
        p.evAirplane = b(s, EV_AIRPLANE);
        p.evBatteryLow = b(s, EV_BATTERY_LOW);
        p.evBatteryFull = b(s, EV_BATTERY_FULL);
        p.evUnplugged = b(s, EV_UNPLUGGED);
        p.evWifi = b(s, EV_WIFI);
        p.evVpn = b(s, EV_VPN);
        p.evApps = b(s, EV_APPS);
        p.evHotspot = b(s, EV_HOTSPOT);
        p.evPrivacy = b(s, EV_PRIVACY);
        p.offsetX = s.getInt(OFFSET_X, 0);
        p.offsetY = s.getInt(OFFSET_Y, 0);
        p.sizeAdjust = s.getInt(SIZE, 0);
        p.calRef = s.getInt(CAL_REF, 0);
        p.compactWidthDp = s.getInt(COMPACT_WIDTH, DEF_COMPACT_WIDTH);
        p.notifSeconds = s.getInt(NOTIF_SECONDS, DEF_NOTIF_SECONDS);
        p.expandedSeconds = s.getInt(EXPANDED_SECONDS, DEF_EXPANDED_SECONDS);
        return p;
    }

    /** Kolik systémových událostí je zapnutých (pro shrnutí v nastavení). */
    static int enabledEvents(Context c) {
        SharedPreferences s = sp(c);
        int n = 0;
        for (String k : EVENT_KEYS) if (b(s, k)) n++;
        return n;
    }

    /** Kolikrát zvětšit posun a okraj na displeji s kratší stranou {@code shortSide} px. */
    float calScale(int shortSide) {
        return calRef > 0 && shortSide > 0 ? shortSide / (float) calRef : 1f;
    }

    /**
     * Telefon s opravou polohy kamery (Device.cameraShiftY): kdo si ostrůvek už ručně posunul
     * nahoru o zhruba stejný kus, tomu se ruční posun jednou vynuluje – jinak by se oprava sečetla.
     */
    private static void applyModelFix(SharedPreferences s) {
        if (s.getBoolean(MODEL_FIX, false)) return;
        SharedPreferences.Editor e = s.edit().putBoolean(MODEL_FIX, true);
        if (Device.cameraShiftY(32f) != 0f && s.contains(OFFSET_Y)) {
            int y = s.getInt(OFFSET_Y, 0);
            if (y <= -8 && y >= -26) e.remove(OFFSET_Y);
        }
        e.apply();
    }

    /**
     * Přepočítá uložený posun a okraj na aktuální rozlišení, aby jezdce ukazovaly skutečné pixely
     * a další úprava navázala na to, co je vidět.
     */
    static void normalizeCalibration(SharedPreferences sp, int shortSide) {
        int ref = sp.getInt(CAL_REF, 0);
        if (shortSide <= 0 || ref == shortSide) return;
        SharedPreferences.Editor e = sp.edit();
        if (ref > 0) {
            float k = shortSide / (float) ref;
            for (String key : CALIBRATION_PX) {
                if (sp.contains(key)) e.putInt(key, Math.round(sp.getInt(key, 0) * k));
            }
        }
        e.putInt(CAL_REF, shortSide).apply();
    }
}
