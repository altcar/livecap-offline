package com.example.livecap;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * High-accuracy online engine: captures PCM with AudioRecord, uploads 10 s WAV chunks
 * to the workers.dev /asr endpoint (Cloudflare Whisper large-v3-turbo), and feeds the
 * returned text into the same merge/save/stream pipeline as the built-in recognizer.
 */
public final class CaptionCloudAsr {
    private static final String TAG = "LiveCap";
    private static final int RATE = 16000;
    private static final int CHUNK_BYTES = RATE * 2 * 10; // 10 seconds, 16-bit mono
    private static CaptionCloudAsr INSTANCE;

    public static synchronized CaptionCloudAsr getInstance(Context c) {
        if (INSTANCE == null) INSTANCE = new CaptionCloudAsr(c.getApplicationContext());
        return INSTANCE;
    }

    private final Context app;
    private volatile boolean running;
    private AudioRecord record;
    private Thread captureThread;
    private Thread uploadThread;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<byte[]>(6);
    private String language = "en";

    private CaptionCloudAsr(Context c) { this.app = c; }

    public synchronized void start(final String lang) {
        if (running) return;
        running = true;
        language = whisperLanguage(lang);
        status("Cloud Whisper listening", true);
        captureThread = new Thread(new Runnable() {
            @Override public void run() { capture(); }
        }, "livecap-capture");
        uploadThread = new Thread(new Runnable() {
            @Override public void run() { upload(); }
        }, "livecap-upload");
        captureThread.start();
        uploadThread.start();
    }

    public synchronized void stop() {
        running = false;
        if (record != null) {
            try { record.stop(); } catch (Throwable ignored) {}
            try { record.release(); } catch (Throwable ignored) {}
            record = null;
        }
        if (captureThread != null) captureThread.interrupt();
        if (uploadThread != null) uploadThread.interrupt();
        queue.clear();
    }

    private static String whisperLanguage(String tag) {
        if (tag == null || tag.length() < 2) return "en";
        String l = tag.toLowerCase();
        if (l.startsWith("zh")) return "zh";
        if (l.startsWith("en")) return "en";
        return l.substring(0, 2);
    }

    private void capture() {
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = 6400;
            record = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min, 6400));
            record.startRecording();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            short[] samples = new short[1600]; // 100 ms
            while (running) {
                int n = record.read(samples, 0, samples.length);
                if (n > 0) {
                    byte[] pcm = new byte[n * 2];
                    for (int i = 0; i < n; i++) {
                        pcm[i * 2] = (byte) (samples[i] & 0xff);
                        pcm[i * 2 + 1] = (byte) ((samples[i] >> 8) & 0xff);
                    }
                    buffer.write(pcm, 0, pcm.length);
                }
                if (buffer.size() >= CHUNK_BYTES) {
                    queue.offer(wav(buffer.toByteArray()));
                    buffer.reset();
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "cloud capture failed", t);
            status("Microphone capture failed", false);
        }
    }

    private void upload() {
        while (running) {
            try {
                byte[] wav = queue.poll(500, TimeUnit.MILLISECONDS);
                if (wav == null) continue;
                status("Transcribing...", true);
                String base = Prefs.workerUrl(app).replaceAll("/+$", "");
                String room = java.net.URLEncoder.encode(Prefs.room(app), "UTF-8");
                URL url = new URL(base + "/r/" + room + "/asr");
                JSONObject payload = new JSONObject()
                        .put("audio", Base64.encodeToString(wav, Base64.NO_WRAP))
                        .put("language", language);
                byte[] data = payload.toString().getBytes("UTF-8");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(60000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("X-LiveCap-Token", Prefs.token(app));
                conn.setFixedLengthStreamingMode(data.length);
                OutputStream os = conn.getOutputStream();
                os.write(data);
                os.close();
                int code = conn.getResponseCode();
                Log.d(TAG, "cloud asr HTTP " + code);
                if (code != 200) {
                    status("Cloud ASR HTTP " + code, true);
                    conn.disconnect();
                    continue;
                }
                byte[] bytes = readAll(conn.getInputStream());
                conn.disconnect();
                JSONObject reply = new JSONObject(new String(bytes, "UTF-8"));
                String text = reply.optString("text", "").trim();
                Log.d(TAG, "cloud asr text='" + text + "'");
                if (text.length() > 0) CaptionService.injectFinal(app, text);
                status("Cloud Whisper listening", true);
            } catch (Throwable t) {
                Log.w(TAG, "cloud ASR failed: " + t);
                status("Cloud ASR error - check internet", true);
            }
        }
    }

    private static byte[] readAll(java.io.InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private static byte[] wav(byte[] pcm) {
        ByteBuffer b = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes());
        b.putInt(36 + pcm.length);
        b.put("WAVE".getBytes());
        b.put("fmt ".getBytes());
        b.putInt(16);
        b.putShort((short) 1);
        b.putShort((short) 1);
        b.putInt(RATE);
        b.putInt(RATE * 2);
        b.putShort((short) 2);
        b.putShort((short) 16);
        b.put("data".getBytes());
        b.putInt(pcm.length);
        b.put(pcm);
        return b.array();
    }

    private void status(String text, boolean recording) {
        Intent i = new Intent(CaptionService.ACTION_STATUS).setPackage(app.getPackageName());
        i.putExtra("status", text);
        i.putExtra("recording", recording);
        i.putExtra("watchUrl", CaptionRelay.getInstance(app).watchUrl(app));
        app.sendBroadcast(i);
    }

    public boolean isRunning() { return running; }
}
