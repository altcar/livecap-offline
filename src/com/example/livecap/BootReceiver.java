package com.example.livecap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Optional auto-resume after reboot (off by default in Settings). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (!Prefs.autoStart(c)) return;
        String action = intent != null ? intent.getAction() : null;
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)) return;
        Intent start = new Intent(c, CaptionService.class).setAction(CaptionService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(start);
        else c.startService(start);
    }
}
