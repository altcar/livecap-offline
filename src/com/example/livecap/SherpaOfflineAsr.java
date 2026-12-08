package com.example.livecap;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * On-device high-accuracy engine: sherpa-onnx SenseVoiceSmall int8 (zh/en/ja/ko/yue).
 * Runs entirely offline once the ~237 MB model has been downloaded.
 */
public final class SherpaOfflineAsr {
    private static final String TAG = "LiveCap";
    private static final String MODEL_URL =
            "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/model.int8.onnx";
    private static final String TOKENS_URL =
            "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/tokens.txt";
    private static final int RATE = 16000;
    private static SherpaOfflineAsr INSTANCE;

    public static synchronized SherpaOfflineAsr getInstance(Context c) {
        if (INSTANCE == null) INSTANCE = new SherpaOfflineAsr(c.getApplicationContext());
        return INSTANCE;
    }

    private final Context app;
    private volatile boolean running;
    private Thread thread;
    private AudioRecord record;
    private OfflineRecognizer recognizer;

    private SherpaOfflineAsr(Context c) { this.app = c; }

    public static File modelDir(Context c) {
        File d = new File(c.getExternalFilesDir(null), "sherpa");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static boolean modelReady(Context c) {
        return new File(modelDir(c), "model.int8.onnx").exists()
                && new File(modelDir(c), "tokens.txt").exists();
    }

    public static void download(final Context c) {
        if (modelReady(c)) { status(c, "Offline model already installed", false); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    downloadFile(MODEL_URL, new File(modelDir(c), "model.int8.onnx"));
                    downloadFile(TOKENS_URL, new File(modelDir(c), "tokens.txt"));
                    status(c, "Offline model installed", false);
                } catch (Throwable t) {
                    Log.e(TAG, "model download failed", t);
                    status(c, "Offline model download failed: " + t, false);
                }
            }
        }, "livecap-model").start();
    }

    private static void downloadFile(String url, File dest) throws Exception {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".part");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        InputStream in = conn.getInputStream();
        FileOutputStream out = new FileOutputStream(tmp, false);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
        out.getFD().sync();
        out.close();
        in.close();
        conn.disconnect();
        if (!tmp.renameTo(dest)) throw new Exception("cannot rename model file");
    }

    public synchronized void start() {
        if (running) return;
        if (!modelReady(app)) {
            status(app, "Download offline model in Settings first", false);
            return;
        }
        running = true;
        status(app, "Sherpa offline listening", true);
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "livecap-sherpa");
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (record != null) {
            try { record.stop(); } catch (Throwable ignored) {}
            try { record.release(); } catch (Throwable ignored) {}
            record = null;
        }
        if (thread != null) thread.interrupt();
        if (recognizer != null) {
            try { recognizer.release(); } catch (Throwable ignored) {}
            recognizer = null;
        }
    }

    private void loop() {
        try {
            File dir = modelDir(app);
            OfflineSenseVoiceModelConfig sv = new OfflineSenseVoiceModelConfig();
            sv.setModel(new File(dir, "model.int8.onnx").getAbsolutePath());
            sv.setLanguage("auto");
            sv.setUseInverseTextNormalization(true);
            OfflineModelConfig mc = new OfflineModelConfig();
            mc.setSenseVoice(sv);
            mc.setTokens(new File(dir, "tokens.txt").getAbsolutePath());
            mc.setNumThreads(4);
            mc.setDebug(false);
            OfflineRecognizerConfig config = new OfflineRecognizerConfig();
            config.setFeatConfig(new FeatureConfig());
            config.setModelConfig(mc);
            config.setDecodingMethod("greedy");
            recognizer = new OfflineRecognizer(app.getAssets(), config);

            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = 6400;
            record = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min, RATE));
            record.startRecording();

            int chunkSamples = RATE * 10;
            float[] samples = new float[chunkSamples];
            short[] raw = new short[1600];
            int filled = 0;
            while (running) {
                int n = record.read(raw, 0, raw.length);
                if (n <= 0) continue;
                for (int i = 0; i < n && filled < chunkSamples; i++) {
                    samples[filled++] = raw[i] / 32768.0f;
                }
                if (filled >= chunkSamples) {
                    status(app, "Transcribing on device...", true);
                    OfflineStream stream = recognizer.createStream();
                    stream.acceptWaveform(samples, samples.length);
                    recognizer.decode(stream);
                    String text = recognizer.getResult(stream).getText().trim();
                    stream.release();
                    if (text.length() > 0) CaptionService.injectFinal(app, text);
                    filled = 0;
                    status(app, "Sherpa offline listening", true);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "sherpa failed", t);
            status(app, "Sherpa offline failed: " + t, true);
        }
    }

    private static void status(Context c, String text, boolean recording) {
        Intent i = new Intent(CaptionService.ACTION_STATUS).setPackage(c.getPackageName());
        i.putExtra("status", text);
        i.putExtra("recording", recording);
        i.putExtra("watchUrl", CaptionRelay.getInstance(c).watchUrl(c));
        c.sendBroadcast(i);
    }

    public boolean isRunning() { return running; }
}
