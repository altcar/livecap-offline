package com.example.livecap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Validation hook used by the emulator test script. It injects a caption through the
 * same store + streamer path as real recognition, so the crash-safe save and the
 * laptop stream can be verified without an installed offline speech pack.
 */
public class TestReceiver extends BroadcastReceiver {
    public static final String TOKEN = "livecap-validate-2026";

    @Override
    public void onReceive(Context c, Intent intent) {
        Log.d("LiveCap", "TestReceiver onReceive " + (intent == null ? "null" : intent.toString()));
        if (intent == null || !TOKEN.equals(intent.getStringExtra("secret"))) {
            Log.d("LiveCap", "TestReceiver rejected token");
            return;
        }
        String text = intent.getStringExtra("text");
        if (text != null && text.length() > 0) {
            try { CaptionService.injectCaption(c, text); }
            catch (Throwable t) { Log.e("LiveCap", "inject failed", t); }
        }
        if ("com.example.livecap.TEST_CRASH".equals(intent.getAction())) {
            throw new RuntimeException("LiveCap validation crash - captions must survive");
        }
    }
}
