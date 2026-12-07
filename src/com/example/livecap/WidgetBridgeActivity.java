package com.example.livecap;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Transparent, instant bridge so a widget tap is a user-initiated foreground start. */
public class WidgetBridgeActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String action = getIntent() != null ? getIntent().getAction() : null;
        if (action == null) action = CaptionService.ACTION_TOGGLE;
        Intent i = new Intent(this, CaptionService.class).setAction(action);
        if (CaptionService.ACTION_STOP.equals(action) || CaptionService.ACTION_EXIT.equals(action)) {
            startService(i);
        } else {
            startForegroundService(i);
        }
        finish();
    }
}
