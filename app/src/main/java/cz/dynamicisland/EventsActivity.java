package cz.dynamicisland;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Podstránka Systémové události: hlavní vypínač a výběr jednotlivých událostí po skupinách. */
public class EventsActivity extends Activity {

    private SharedPreferences sp;
    private ViewGroup groups;
    private final List<Runnable> refreshers = new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (s, key) -> {
        if (Prefs.SYSTEM.equals(key)) updateDimming();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_events);
        sp = Prefs.sp(this);
        groups = findViewById(R.id.ev_groups);
        findViewById(R.id.back).setOnClickListener(v -> finish());

        add(findViewById(R.id.ev_master), Prefs.SYSTEM, R.string.events_master, R.string.events_master_sub);

        ViewGroup sound = findViewById(R.id.ev_sound);
        add(sound, Prefs.EV_TORCH, R.string.ev_torch, R.string.ev_torch_sub);
        add(sound, Prefs.EV_RINGER, R.string.ev_ringer, R.string.ev_ringer_sub);
        add(sound, Prefs.EV_DND, R.string.ev_dnd, R.string.ev_dnd_sub);
        add(sound, Prefs.EV_AIRPLANE, R.string.ev_airplane, R.string.ev_airplane_sub);

        ViewGroup battery = findViewById(R.id.ev_battery);
        add(battery, Prefs.EV_BATTERY_LOW, R.string.ev_battery_low, R.string.ev_battery_low_sub);
        add(battery, Prefs.EV_BATTERY_FULL, R.string.ev_battery_full, R.string.ev_battery_full_sub);
        add(battery, Prefs.EV_UNPLUGGED, R.string.ev_unplugged, R.string.ev_unplugged_sub);

        ViewGroup connection = findViewById(R.id.ev_connection);
        add(connection, Prefs.EV_WIFI, R.string.ev_wifi, R.string.ev_wifi_sub);
        add(connection, Prefs.EV_VPN, R.string.ev_vpn, R.string.ev_vpn_sub);
        add(connection, Prefs.EV_HOTSPOT, R.string.ev_hotspot, R.string.ev_hotspot_sub);

        ViewGroup apps = findViewById(R.id.ev_apps);
        add(apps, Prefs.EV_APPS, R.string.ev_apps, R.string.ev_apps_sub);
        add(apps, Prefs.EV_PRIVACY, R.string.ev_privacy, R.string.ev_privacy_sub);

        findViewById(R.id.ev_try).setOnClickListener(v -> tryEvents());
    }

    private void add(ViewGroup parent, String key, int title, int subtitle) {
        refreshers.add(Rows.addSwitch(this, sp, parent, key, title, subtitle));
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Runnable r : refreshers) r.run();
        updateDimming();
        sp.registerOnSharedPreferenceChangeListener(listener);
    }

    @Override
    protected void onPause() {
        sp.unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }

    /** Když jsou události vypnuté hlavním vypínačem, výběr zešedne (dá se ale dál upravovat). */
    private void updateDimming() {
        groups.setAlpha(sp.getBoolean(Prefs.SYSTEM, Prefs.defaultBool(Prefs.SYSTEM)) ? 1f : 0.45f);
    }

    private void tryEvents() {
        int msg = 0;
        IslandService s = IslandService.get();
        if (!sp.getBoolean(Prefs.ENABLED, true)) msg = R.string.island_off;
        else if (s == null) msg = R.string.need_service;
        else if (!sp.getBoolean(Prefs.SYSTEM, Prefs.defaultBool(Prefs.SYSTEM))) msg = R.string.events_master_off;
        else if (!s.testEvents()) msg = R.string.events_none;
        if (msg != 0) Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
