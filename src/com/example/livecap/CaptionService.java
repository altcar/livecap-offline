package com.example.livecap;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Continuous, on-device caption recorder.
 *
 * SpeechRecognizer is restarted after every utterance (Android's built-in recognizer is
 * single-shot). Each result is committed synchronously to disk before it is streamed, so
 * a force-stop, crash or reboot cannot lose already-spoken captions.
 */
public class CaptionService extends Service {
    private static final String TAG = "LiveCap";
    private static final String CHANNEL = "livecap_caption";
    private static final int NOTIFICATION_ID = 1;

    public static final String ACTION_START = "com.example.livecap.START";
    public static final String ACTION_STOP = "com.example.livecap.STOP";
    public static final String ACTION_TOGGLE = "com.example.livecap.TOGGLE";
    public static final String ACTION_EXIT = "com.example.livecap.EXIT";
    public static final String ACTION_STATUS = "com.example.livecap.STATUS";

    public static CaptionService INSTANCE;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object restartToken = new Object();

    private SpeechRecognizer recognizer;
    private MediaSession mediaSession;
    private PowerManager.WakeLock wakeLock;
    private CaptionStore store;
    private CaptionStreamer streamer;

    private volatile boolean recording;
    private volatile boolean listening;
    private volatile boolean gateActive;
    private Thread gateThread;
    private String status = "Idle";
    private String lastFinal = "";
    private String currentText = "";
    private String currentKind = "";
    private String currentLang = "";
    private String languageOverride;
    private int offlineAttempt;
    private final List<String> transcript = new ArrayList<String>();
    private String lastStoredFinal = "";
    private int languageTurn;
    private long lastSoundAt;
    private long lastPartialWrite;
    private int backoff = 400;
    private final SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US);

    @Override
    public void onCreate() {
        super.onCreate();
        INSTANCE = this;
        store = CaptionStore.getInstance(this);
        try {
            for (String line : store.loadFinals()) transcript.add(stripPunctuation(line));
        } catch (Throwable ignored) {}
        streamer = CaptionStreamer.getInstance(this);
        createChannel();

        mediaSession = new MediaSession(this, "LiveCap");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { startRecording(); }
            @Override public void onPause() { stopRecording(); }
            @Override public void onStop() { exit(); }
            @Override public void onSkipToNext() { startRecording(); }
            @Override public void onSkipToPrevious() { stopRecording(); }
        });
        mediaSession.setActive(true);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "livecap:caption");
        wakeLock.setReferenceCounted(false);

        startForeground(NOTIFICATION_ID, buildNotification());
        updatePlaybackState();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_START.equals(action)) startRecording();
            else if (ACTION_STOP.equals(action)) stopRecording();
            else if (ACTION_TOGGLE.equals(action)) {
                if (recording) stopRecording(); else startRecording();
            } else if (ACTION_EXIT.equals(action)) {
                exit();
                return START_NOT_STICKY;
            }
        }
        startForeground(NOTIFICATION_ID, buildNotification());
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CHANNEL,
                    getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(getString(R.string.channel_desc));
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(recording ? ("Live: " + status) : "Paused - press play to record")
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT);

        int toggleIcon = recording ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
        PendingIntent togglePi = PendingIntent.getService(this, 2,
                new Intent(this, CaptionService.class).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent exitPi = PendingIntent.getService(this, 3,
                new Intent(this, CaptionService.class).setAction(ACTION_EXIT),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        b.addAction(toggleIcon, recording ? "Stop recording" : "Start recording", togglePi);
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Exit", exitPi);
        b.setStyle(new Notification.MediaStyle()
                .setMediaSession(mediaSession.getSessionToken())
                .setShowActionsInCompactView(0));
        return b.build();
    }

    private void updatePlaybackState() {
        if (mediaSession == null) return;
        int state = recording ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(state, 0, 1f).build());
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIFICATION_ID, buildNotification());
        updatePlaybackState();
        CaptionWidget.refresh(this);
        sendStatus();
    }

    public boolean isRecording() { return recording; }

    private void acquireWakeLock() {
        long timeout = Prefs.batterySaver(this) ? 2 * 60 * 1000L : 10 * 60 * 1000L;
        wakeLock.acquire(timeout);
    }

    public void startRecording() {
        if (recording) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            status = "Microphone permission needed - open the app";
            updateNotification();
            return;
        }
        recording = true;
        offlineAttempt = 0;
        languageOverride = null;
        Prefs.setRunning(this, true);
        status = "Starting...";
        store.ensureOpen();
        acquireWakeLock();
        if (Prefs.lan(this)) streamer.start();
        updateNotification();
        if (Prefs.sherpaEngine(this)) {
            status = "Sherpa offline listening";
            SherpaOfflineAsr.getInstance(this).start();
            updateNotification();
            return;
        }
        if (Prefs.cloudEngine(this)) {
            status = "Cloud Whisper listening";
            CaptionCloudAsr.getInstance(this).start(Prefs.lang(this));
            updateNotification();
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(listener);
        }
        if (Prefs.batterySaver(this)) startGate();
        else handler.postDelayed(new Runnable() { public void run() { startListening(); } }, 150);
    }

    public void stopRecording() {
        if (!recording && recognizer == null && !gateActive) return;
        recording = false;
        gateActive = false;
        CaptionCloudAsr.getInstance(this).stop();
        SherpaOfflineAsr.getInstance(this).stop();
        handler.removeCallbacksAndMessages(restartToken);
        if (gateThread != null) gateThread.interrupt();
        if (recognizer != null) {
            try { recognizer.stopListening(); } catch (Throwable ignored) {}
            try { recognizer.destroy(); } catch (Throwable ignored) {}
            recognizer = null;
        }
        listening = false;
        if (wakeLock.isHeld()) wakeLock.release();
        store.endSession("Recording stopped");
        Prefs.setRunning(this, false);
        status = "Stopped";
        updateNotification();
    }

    public void exit() {
        stopRecording();
        streamer.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void startListening() {
        if (!recording || listening || Prefs.cloudEngine(this) || Prefs.sherpaEngine(this)) return;
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(listener);
        }
        currentLang = languageOverride != null && languageOverride.length() > 0
                ? languageOverride
                : (Prefs.dual(this) && languageTurn % 2 == 1
                    ? Prefs.lang2(this) : Prefs.lang(this));
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLang);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, Prefs.offline(this));
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, !Prefs.batterySaver(this));
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900);
        try {
            listening = true;
            recognizer.startListening(i);
            status = Prefs.batterySaver(this) ? "Listening (voice-gated)" : "Listening...";
        } catch (Throwable t) {
            listening = false;
            status = "Recognizer error: " + t.getMessage();
            scheduleRestart(1000);
        }
        updateNotification();
    }

    private void scheduleRestart(long delay) {
        handler.removeCallbacksAndMessages(restartToken);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (!recording) return;
                if (Prefs.batterySaver(getApplicationContext())) startGate();
                else startListening();
            }
        }, restartToken, delay);
    }

    /**
     * Battery saver: keep the microphone in a cheap energy detector between utterances
     * and only start the (heavier) speech recognizer when sound is actually present.
     */
    private void startGate() {
        if (!recording || gateActive) return;
        gateActive = true;
        gateThread = new Thread(new Runnable() {
            @Override public void run() {
                AudioRecord ar = null;
                try {
                    int rate = 16000;
                    int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT);
                    if (min <= 0) min = 2048;
                    ar = new AudioRecord(MediaRecorder.AudioSource.MIC, rate,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2);
                    ar.startRecording();
                    short[] buf = new short[Math.max(256, min / 2)];
                    long deadline = System.currentTimeMillis() + 60000;
                    while (gateActive && recording) {
                        int n = ar.read(buf, 0, buf.length);
                        if (n <= 0) continue;
                        double sum = 0;
                        for (int i = 0; i < n; i++) sum += (double) buf[i] * buf[i];
                        double rms = Math.sqrt(sum / n);
                        if (rms > 250 || System.currentTimeMillis() > deadline) break;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "voice gate failed: " + t);
                } finally {
                    if (ar != null) {
                        try { ar.stop(); } catch (Throwable ignored) {}
                        try { ar.release(); } catch (Throwable ignored) {}
                    }
                }
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (recording) {
                            gateActive = false;
                            startListening();
                        }
                    }
                });
            }
        }, "livecap-gate");
        gateThread.start();
    }

    private String[] fallbackLanguages(String base) {
        if (base != null && base.startsWith("zh")) {
            return new String[]{base, "zh-HK", "zh-CN", "zh-TW"};
        }
        return new String[]{base == null ? "en-GB" : base, "en-US", "en-GB", "en-IN"};
    }

    private String errorText(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_AUDIO: return "Microphone/audio error";
            case SpeechRecognizer.ERROR_NETWORK: return "Network error (switch offline mode on)";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "Network timeout (switch offline mode on)";
            case SpeechRecognizer.ERROR_SERVER: return "Speech server error";
            case SpeechRecognizer.ERROR_CLIENT: return "Speech client error";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "No speech detected";
            case SpeechRecognizer.ERROR_NO_MATCH: return "No speech matched";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "Recognizer busy";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "Microphone permission needed";
            case SpeechRecognizer.ERROR_TOO_MANY_REQUESTS: return "Too many recognition requests";
            case SpeechRecognizer.ERROR_SERVER_DISCONNECTED: return "Speech service disconnected";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED: return "Language not supported";
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE: return "Offline language pack missing";
            default: return "Recognizer error " + code;
        }
    }

    private String cleanup(String text) {
        if (!Prefs.punctuate(this) || text == null) return text;
        String s = text.trim();
        if (s.length() == 0) return text;
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        char last = s.charAt(s.length() - 1);
        if (last != '.' && last != '?' && last != '!'
                && last != '。' && last != '？' && last != '！' && last != '…') s = s + ".";
        return s;
    }

    private String stripPunctuation(String s) {
        if (s == null) return "";
        return s.replaceAll("[.?!。？！…]+$", "").trim();
    }

    /** Merge a growing utterance into the transcript instead of stacking every hypothesis. */
    private String mergeFinal(String text) {
        String clean = text.replaceAll("\\s+", " ").trim();
        if (clean.length() == 0) return "";
        if (transcript.isEmpty()) {
            transcript.add(clean);
            return clean;
        }
        int idx = transcript.size() - 1;
        String last = transcript.get(idx);
        String a = last.toLowerCase(Locale.US);
        String b = clean.toLowerCase(Locale.US);
        if (b.startsWith(a)) {
            transcript.set(idx, clean);
            return clean;
        }
        if (a.startsWith(b)) return last;
        int max = Math.min(a.length(), b.length());
        for (int n = max; n > 0; n--) {
            if (a.substring(a.length() - n).equals(b.substring(0, n))) {
                String merged = last + clean.substring(n);
                transcript.set(idx, merged);
                return merged;
            }
        }
        transcript.add(clean);
        return clean;
    }

    private void commit(String text, boolean isFinal, String kind) {
        if (!isFinal) {
            currentText = "… " + text;
            currentKind = "partial";
            sendStatus();
            return;
        }

        // Merge raw hypotheses first; adding punctuation too early breaks prefix matching.
        int sizeBefore = transcript.size();
        String merged = mergeFinal(text);
        boolean revised = transcript.size() == sizeBefore;
        String display = cleanup(merged);

        String json = null;
        if (revised && merged.equals(lastStoredFinal)) {
            json = null;
        } else if (Prefs.saveLocal(this)) {
            if (revised) {
                store.reviseLastFinal(display);
            } else {
                store.append(display, true, "final");
            }
        }
        // Publish the raw merged text: the worker keeps its own tidy, de-duplicated transcript.
        if (!revised || !merged.equals(lastStoredFinal)) {
            try {
                json = new JSONObject().put("ts", iso.format(new Date()))
                        .put("kind", "final").put("text", merged).put("final", true).toString();
            } catch (Throwable ignored) {}
        }
        lastStoredFinal = merged;
        currentText = display;
        currentKind = "final";
        if (json != null) {
            CaptionRelay.getInstance(this).publish(this, json);
            if (Prefs.lan(this)) streamer.broadcast(json);
        }
        lastFinal = display;
        Prefs.setLast(this, display);
        acquireWakeLock();
        sendStatus();
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {
            status = "Listening...";
            updateNotification();
        }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsdB) {
            if (Prefs.soundAlert(CaptionService.this) && rmsdB > 12) {
                long now = System.currentTimeMillis();
                if (now - lastSoundAt > 8000) {
                    lastSoundAt = now;
                    status = "Sound detected";
                    sendStatus();
                }
            }
        }
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {
            listening = false;
            scheduleRestart(150);
        }
        @Override public void onError(int code) {
            listening = false;
            backoff = Math.min(backoff * 2, 10000);
            if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                status = "No speech - retrying";
                scheduleRestart(200);
            } else if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                status = "Microphone permission needed";
                stopRecording();
                return;
            } else if (code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                    || code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED) {
                if (Prefs.fallback(CaptionService.this) && Prefs.offline(CaptionService.this)) {
                    String[] candidates = fallbackLanguages(Prefs.lang(CaptionService.this));
                    offlineAttempt++;
                    if (offlineAttempt < candidates.length) {
                        languageOverride = candidates[offlineAttempt];
                        status = "Offline pack missing - trying " + languageOverride;
                        backoff = 400;
                        scheduleRestart(400);
                    } else {
                        languageOverride = null;
                        Prefs.setOffline(CaptionService.this, false);
                        status = "No offline pack available - using network recognition";
                        backoff = 400;
                        scheduleRestart(400);
                    }
                } else {
                    status = "Offline language pack missing for " + Prefs.lang(CaptionService.this)
                            + " - install it or enable online recognition in Settings";
                    scheduleRestart(30000);
                }
            } else {
                status = errorText(code) + " - retrying in " + (backoff / 1000) + "s";
                scheduleRestart(backoff);
            }
            updateNotification();
        }
        @Override public void onResults(Bundle results) {
            listening = false;
            backoff = 400;
            ArrayList<String> a = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = (a != null && !a.isEmpty()) ? a.get(0) : "";
            if (text.length() > 0 && !text.equals(lastFinal)) commit(text, true, "final");
            if (Prefs.dual(CaptionService.this)) languageTurn++;
            scheduleRestart(120);
        }
        @Override public void onPartialResults(Bundle partialResults) {
            if (Prefs.batterySaver(getApplicationContext())) return;
            ArrayList<String> a = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = (a != null && !a.isEmpty()) ? a.get(0) : "";
            if (text.length() == 0) return;
            long now = System.currentTimeMillis();
            if (now - lastPartialWrite > 700) {
                lastPartialWrite = now;
                commit(text, false, "partial");
            }
        }
        @Override public void onEvent(int eventType, Bundle params) {}
    };

    private void sendStatus() {
        Intent i = new Intent(ACTION_STATUS).setPackage(getPackageName());
        i.putExtra("recording", recording);
        i.putExtra("status", status);
        i.putExtra("last", Prefs.last(this));
        i.putExtra("ip", Util.localIp(this));
        i.putExtra("offline", Prefs.offline(this));
        i.putExtra("battery", Prefs.batterySaver(this));
        i.putExtra("stream", Prefs.stream(this));
        i.putExtra("clients", streamer.clientCount());
        i.putExtra("text", currentText);
        i.putExtra("kind", currentKind);
        i.putExtra("lang", currentLang);
        StringBuilder sb = new StringBuilder();
        for (String line : transcript) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleanup(line));
        }
        i.putExtra("transcript", sb.toString());
        i.putExtra("watchUrl", CaptionRelay.getInstance(this).watchUrl(this));
        i.putExtra("saveLocal", Prefs.saveLocal(this));
        i.putExtra("remote", Prefs.remote(this));
        sendBroadcast(i);
    }

    /** Validation hook: feed a final result through the real merge/save/relay path. */
    public static void injectFinal(final Context c, final String text) {
        final CaptionService s = INSTANCE;
        if (s != null) {
            s.handler.post(new Runnable() {
                @Override public void run() { s.commit(text, true, "final"); }
            });
        } else {
            injectCaption(c, text);
        }
    }

    /** Force-stop, crash and task-removal safety net. */
    public static void emergencyFlush(Context c) {
        try {
            CaptionStore.getInstance(c).emergencyFlush("Interrupted (force stop, crash or task removed)");
            Prefs.setRunning(c, false);
        } catch (Throwable ignored) {}
    }

    /** Validation hook: feeds a line through the exact same save + stream pipeline. */
    public static void injectCaption(Context c, String text) {
        String json;
        if (Prefs.saveLocal(c)) {
            json = CaptionStore.getInstance(c).append(text, true, "test");
        } else {
            try {
                json = new JSONObject().put("ts", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(new Date()))
                        .put("kind", "test").put("text", text).put("final", true).toString();
            } catch (Throwable t) { json = null; }
        }
        CaptionRelay.getInstance(c).publish(c, json);
        if (Prefs.lan(c) && json != null) {
            CaptionStreamer cs = CaptionStreamer.getInstance(c);
            cs.start();
            cs.broadcast(json);
        }
        Log.d(TAG, "inject " + text + " json=" + json);
        Prefs.setLast(c, text);
    }

    @Override
    public void onDestroy() {
        INSTANCE = null;
        recording = false;
        gateActive = false;
        handler.removeCallbacksAndMessages(null);
        emergencyFlush(getApplicationContext());
        CaptionCloudAsr.getInstance(this).stop();
        SherpaOfflineAsr.getInstance(this).stop();
        if (recognizer != null) { try { recognizer.destroy(); } catch (Throwable ignored) {} }
        if (wakeLock.isHeld()) wakeLock.release();
        streamer.stop();
        if (mediaSession != null) mediaSession.release();
        CaptionWidget.refresh(this);
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        emergencyFlush(getApplicationContext());
        super.onTaskRemoved(rootIntent);
    }
}
