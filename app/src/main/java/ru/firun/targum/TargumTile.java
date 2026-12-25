package ru.firun.targum;

import android.content.Intent;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings button that starts and stops Targum. Main thread only. */
public final class TargumTile extends TileService {
    /** Set only while the panel is showing the tile. */
    private static TargumTile listening;

    /** Call when Targum starts, stops, connects or disconnects. */
    static void refresh() {
        if (listening != null) listening.draw();
    }

    @Override public void onStartListening() {
        listening = this;
        draw();
    }

    @Override public void onStopListening() {
        if (listening == this) listening = null;
    }

    @Override public void onDestroy() {
        if (listening == this) listening = null;
        super.onDestroy();
    }

    @Override public void onClick() {
        TranslatorService service = TranslatorService.running;
        if (service != null) {
            service.setEnabled(!Store.get(this).enabled());
            return;
        }
        // An app can't switch on its own accessibility service, so lead the way there.
        Store.get(this).setEnabled(true);
        startActivityAndCollapse(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void draw() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = TranslatorService.running != null && Store.get(this).enabled();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
