package com.example.livecap;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Caption-first screen. Recording starts automatically when the app is opened. */
public class MainActivity extends Activity {
    private TextView statusView;
    private TextView captionView;
    private TextView metaView;
    private Button recordButton;
    private View statusDot;
    private String watchUrl = "";

    private boolean recording;
    private String status = "Starting...";
    private String caption = "Tap the microphone and start speaking - captions appear here.";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 1000); }
    };
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            recording = i.getBooleanExtra("recording", false);
            String s = i.getStringExtra("status");
            String t = i.getStringExtra("text");
            String full = i.getStringExtra("transcript");
            String u = i.getStringExtra("watchUrl");
            if (s != null) status = s;
            if (full != null) caption = full.length() > 0 ? full : "Tap the microphone and start speaking - captions appear here.";
            else if (t != null && t.length() > 0) caption = t;
            if (u != null) watchUrl = u;
            refresh();
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#080D18"));
        setContentView(buildUi());
        requestPermissionsIfNeeded();
        autoStart();
        watchUrl = CaptionRelay.getInstance(this).watchUrl(this);
        refresh();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(CaptionService.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, filter);
        handler.post(ticker);
    }

    @Override protected void onStop() {
        handler.removeCallbacks(ticker);
        try { unregisterReceiver(receiver); } catch (Throwable ignored) {}
        super.onStop();
    }

    private boolean hasPermissions() {
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        boolean notif = Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        return mic && notif;
    }

    private void requestPermissionsIfNeeded() {
        if (hasPermissions()) return;
        java.util.List<String> needed = new java.util.ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        requestPermissions(needed.toArray(new String[0]), 7);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        autoStart();
    }

    private void autoStart() {
        if (!Prefs.autoStartLaunch(this) || !hasPermissions()) return;
        if (CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording()) return;
        startForegroundService(new Intent(this, CaptionService.class).setAction(CaptionService.ACTION_START));
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#080D18"));
        root.setPadding(dp(22), dp(28), dp(22), dp(28));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("LiveCap");
        title.setTextSize(30);
        title.setTextColor(Color.WHITE);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button settings = smallButton("Settings");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, SettingsActivity.class)); }
        });
        header.addView(settings);
        root.addView(header);

        TextView subtitle = new TextView(this);
        subtitle.setText("On-device captions • streamed to any device");
        subtitle.setTextSize(13);
        subtitle.setTextColor(Color.parseColor("#8EA1BD"));
        root.addView(subtitle, topMargin(dp(2)));

        LinearLayout pill = card(14, 14, 0, 18);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        statusDot.setBackground(dot(Color.parseColor("#FF5470")));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(10);
        pill.addView(statusDot, dotLp);
        statusView = new TextView(this);
        statusView.setText("Starting...");
        statusView.setTextSize(13);
        statusView.setTextColor(Color.parseColor("#B8C8E0"));
        pill.addView(statusView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(pill, fullWidth());

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        Button online = smallButton("Use online recognition");
        online.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Prefs.setOffline(MainActivity.this, false);
                Prefs.setFallback(MainActivity.this, false);
                status = "Switching to online recognition...";
                refresh();
                if (CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording()) {
                    startService(new Intent(MainActivity.this, CaptionService.class)
                            .setAction(CaptionService.ACTION_STOP));
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            startForegroundService(new Intent(MainActivity.this, CaptionService.class)
                                    .setAction(CaptionService.ACTION_START));
                        }
                    }, 400);
                }
            }
        });
        Button speechSettings = smallButton("Speech settings");
        speechSettings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)); }
                catch (Throwable t) {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
                    catch (Throwable ignored) {}
                }
            }
        });
        quick.addView(online, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        quick.addView(speechSettings, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(quick, topMargin(dp(8)));

        LinearLayout card = card(22, 22, 0, 24);
        card.setOrientation(LinearLayout.VERTICAL);
        TextView live = new TextView(this);
        live.setText("●  LIVE CAPTION");
        live.setTextSize(12);
        live.setTextColor(Color.parseColor("#FF7A90"));
        card.addView(live);
        captionView = new TextView(this);
        captionView.setText(caption);
        captionView.setTextSize(27);
        captionView.setTextColor(Color.WHITE);
        captionView.setKeepScreenOn(true);
        card.addView(captionView, topMargin(dp(14)));
        root.addView(card, fullWidth());

        recordButton = bigButton("Stop recording", Color.parseColor("#2D8CFF"));
        recordButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggle(); }
        });
        root.addView(recordButton, topMargin(dp(6)));

        Button open = bigButton("Open live caption page", Color.parseColor("#182238"));
        open.setTextColor(Color.parseColor("#9FD4FF"));
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (watchUrl.length() > 0) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl)));
            }
        });
        root.addView(open, topMargin(dp(10)));

        Button history = bigButton("Transcript history", Color.parseColor("#182238"));
        history.setTextColor(Color.parseColor("#9FD4FF"));
        history.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }
        });
        root.addView(history, topMargin(dp(10)));

        metaView = new TextView(this);
        metaView.setTextSize(12);
        metaView.setTextColor(Color.parseColor("#6D84A6"));
        root.addView(metaView, topMargin(dp(20)));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#080D18"));
        sv.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private void toggle() {
        boolean on = CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording();
        Intent i = new Intent(this, CaptionService.class);
        i.setAction(on ? CaptionService.ACTION_STOP : CaptionService.ACTION_START);
        if (on) startService(i); else startForegroundService(i);
    }

    private void refresh() {
        if (statusView == null) return;
        statusView.setText(status);
        statusDot.setBackground(dot(recording ? Color.parseColor("#3DDC84") : Color.parseColor("#FF5470")));
        captionView.setText(caption);
        captionView.setTextSize(Prefs.textSize(this));
        captionView.setKeepScreenOn(Prefs.keepOn(this));
        recordButton.setText(recording ? "Stop recording" : "Start recording");
        recordButton.setBackgroundColor(recording ? Color.parseColor("#2D8CFF") : Color.parseColor("#1D8F5A"));
        metaView.setText("Language: " + Prefs.lang(this)
                + (Prefs.dual(this) ? " / " + Prefs.lang2(this) : "")
                + "\nStream: " + (Prefs.remote(this) ? "workers.dev / " + Prefs.room(this) : "off")
                + "\nLocal save: " + (Prefs.saveLocal(this) ? "on" : "off")
                + "\n" + watchUrl);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams topMargin(int m) {
        LinearLayout.LayoutParams lp = fullWidth();
        lp.topMargin = m;
        return lp;
    }

    private LinearLayout card(int l, int t, int r, int b) {
        LinearLayout c = new LinearLayout(this);
        c.setBackground(cardDrawable());
        c.setPadding(dp(l), dp(t), dp(r), dp(b));
        return c;
    }

    private GradientDrawable cardDrawable() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor("#111B2E"));
        d.setCornerRadius(dp(18));
        d.setStroke(1, Color.parseColor("#24334D"));
        return d;
    }

    private GradientDrawable dot(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(Color.parseColor("#9FD4FF"));
        b.setBackgroundColor(Color.parseColor("#182238"));
        return b;
    }

    private Button bigButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        return b;
    }
}
