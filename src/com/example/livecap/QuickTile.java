package com.example.livecap;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: a second one-tap record control. */
public class QuickTile extends TileService {
    @Override
    public void onClick() {
        boolean on = CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording();
        Intent i = new Intent(this, CaptionService.class)
                .setAction(on ? CaptionService.ACTION_STOP : CaptionService.ACTION_START);
        if (on) startService(i); else startForegroundService(i);
        update();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        update();
    }

    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(on ? "Recording" : "Record");
        tile.updateTile();
    }
}
