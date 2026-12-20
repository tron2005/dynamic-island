package cz.dynamicisland;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Dlaždice v rychlém nastavení: jedním klepnutím ostrůvek vypne nebo zapne. */
public class IslandTileService extends TileService {

    @Override
    public void onStartListening() {
        update();
    }

    @Override
    public void onClick() {
        boolean on = !Prefs.load(this).enabled;
        Prefs.sp(this).edit().putBoolean(Prefs.ENABLED, on).apply();
        update();
    }

    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = Prefs.load(this).enabled;
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.tile_label));
        tile.setSubtitle(getString(on ? R.string.tile_on : R.string.tile_off));
        tile.updateTile();
    }
}
