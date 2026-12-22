package cz.dynamicisland;

import android.app.PendingIntent;
import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Dlaždice Nezhasínat displej. Každé klepnutí prodlouží čas
 * (5 min → 15 min → 30 min → 1 h → bez omezení), další klepnutí ji vypne.
 * Displej drží rozsvícený okno ostrůvku, proto musí běžet služba přístupnosti.
 */
public class KeepAwakeTileService extends TileService {

    private static final int[] LABELS = {R.string.awake_5, R.string.awake_15, R.string.awake_30, R.string.awake_60,
            R.string.awake_forever};

    @Override
    public void onStartListening() {
        update();
    }

    @Override
    public void onClick() {
        IslandService s = IslandService.get();
        if (s == null) {
            // Bez služby to nejde – otevři aplikaci, kde je vidět, co zapnout.
            Intent i = new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
            return;
        }
        s.cycleKeepAwake();
        update();
    }

    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        IslandService s = IslandService.get();
        int step = s != null ? s.keepAwakeStep() : -1;
        tile.setLabel(getString(R.string.awake_tile));
        if (s == null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(getString(R.string.awake_tile_no_service));
        } else if (step < 0) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(getString(R.string.tile_off));
        } else {
            tile.setState(Tile.STATE_ACTIVE);
            tile.setSubtitle(getString(LABELS[Math.min(step, LABELS.length - 1)]));
        }
        tile.updateTile();
    }
}
