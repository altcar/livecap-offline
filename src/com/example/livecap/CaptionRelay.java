package com.example.livecap;

import android.content.Context;
import android.util.Log;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Publishes each caption event to a workers.dev relay so any device with the URL can
 * watch captions from anywhere - no same-Wi-Fi requirement.
 */
public final class CaptionRelay {
    private static final String TAG = "LiveCap";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static CaptionRelay INSTANCE;

    public static synchronized CaptionRelay getInstance(Context c) {
        if (INSTANCE == null) INSTANCE = new CaptionRelay();
        return INSTANCE;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public void publish(final Context c, final String json) {
        if (!Prefs.remote(c) || json == null) return;
        executor.execute(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    String base = Prefs.workerUrl(c).replaceAll("/+$", "");
                    String room = URLEncoder.encode(Prefs.room(c), "UTF-8");
                    URL url = new URL(base + "/r/" + room + "/publish");
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(6000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    conn.setRequestProperty("X-LiveCap-Token", Prefs.token(c));
                    byte[] data = json.getBytes(UTF8);
                    conn.setFixedLengthStreamingMode(data.length);
                    OutputStream os = conn.getOutputStream();
                    os.write(data);
                    os.close();
                    int code = conn.getResponseCode();
                    if (code != 200) Log.w(TAG, "relay HTTP " + code);
                } catch (Throwable t) {
                    Log.w(TAG, "relay failed: " + t);
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    public String watchUrl(Context c) {
        try {
            return Prefs.workerUrl(c).replaceAll("/+$", "")
                    + "/r/" + URLEncoder.encode(Prefs.room(c), "UTF-8");
        } catch (Throwable t) {
            return Prefs.workerUrl(c) + "/r/live";
        }
    }
}
