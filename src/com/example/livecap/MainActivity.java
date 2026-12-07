package com.example.livecap;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String[] LANG_LABELS = {
            "English (US)", "English (UK)", "Deutsch", "Français", "Español",
            "Português (BR)", "Italiano", "日本語", "한국어", "中文 (简体)"
    };
    private static final String[] LANG_TAGS = {
            "en-US", "en-GB", "de-DE", "fr-FR", "es-ES", "pt-BR",
            "it-IT", "ja-JP", "ko-KR", "zh-CN"
    };

    private TextView statusView;
    private TextView lastView;
    private TextView infoView;
    private Button startButton;
    private Spinner languageSpinner;
    private CheckBox offlineBox;
    private CheckBox batteryBox;
    private CheckBox streamBox;
    private CheckBox autostartBox;

    private boolean mRecording;
    private String mStatus = "Idle";
    private String mLast = "";
    private String mIp = "unknown";
    private int mClients;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refreshUi();
            handler.postDelayed(this, 1000);
        }
    };
    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            mRecording = i.getBooleanExtra("recording", false);
            mStatus = i.getStringExtra("status");
            mLast = i.getStringExtra("last");
            mIp = i.getStringExtra("ip");
            mClients = i.getIntExtra("clients", 0);
            if (mStatus == null) mStatus = "";
            if (mLast == null) mLast = "";
            refreshUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        requestNeededPermissions();
        mIp = Util.localIp(this);
        refreshUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(CaptionService.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(statusReceiver, filter);
        }
        handler.post(ticker);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(ticker);
        try { unregisterReceiver(statusReceiver); } catch (Throwable ignored) {}
        super.onStop();
    }

    private void requestNeededPermissions() {
        List<String> needed = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), 7);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        refreshUi();
    }

    private View buildUi() {
        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("LiveCap Offline");
        title.setTextSize(24);
        title.setTextColor(0xFF101828);
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("On-device captions, crash-safe saving, and live text streaming to another device.");
        note.setTextSize(13);
        note.setTextColor(0xFF526071);
        root.addView(note);

        statusView = addText(root, "", 17, 0xFF101828, dp(16));

        startButton = new Button(this);
        startButton.setText("Start recording");
        startButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) { toggleRecording(); }
        });
        root.addView(startButton, fullWidth());

        TextView langLabel = addText(root, "Recognition language (offline pack must be installed)", 13, 0xFF526071, dp(14));
        langLabel.setAllCaps(false);
        languageSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, LANG_LABELS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        languageSpinner.setAdapter(adapter);
        String currentLang = Prefs.lang(this);
        for (int k = 0; k < LANG_TAGS.length; k++) {
            if (LANG_TAGS[k].equals(currentLang)) { languageSpinner.setSelection(k); break; }
        }
        root.addView(languageSpinner, fullWidth());

        offlineBox = addCheck(root, "Offline only (no cloud, no data used)", Prefs.offline(this));
        batteryBox = addCheck(root, "Battery saver (voice-gated listening)", Prefs.batterySaver(this));
        streamBox = addCheck(root, "Stream text to other devices on Wi-Fi", Prefs.stream(this));
        autostartBox = addCheck(root, "Auto-start recording after reboot", Prefs.autoStart(this));

        Button batteryButton = button(root, "Remove battery optimisation (recommended)");
        batteryButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) { requestBatteryExemption(); }
        });

        Button testButton = button(root, "Send test caption (validate save + stream)");
        testButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                String text = "Test caption " + java.text.DateFormat.getTimeInstance().format(new java.util.Date());
                CaptionService.injectCaption(getApplicationContext(), text);
                mLast = text;
                refreshUi();
                Toast.makeText(MainActivity.this, "Test caption saved and broadcast", Toast.LENGTH_SHORT).show();
            }
        });

        Button copyButton = button(root, "Copy connection info + caption folder");
        copyButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) { copyInfo(); }
        });

        addText(root, "LATEST CAPTION", 12, 0xFF526071, dp(18));
        lastView = addText(root, "(none yet)", 16, 0xFF101828, dp(2));

        addText(root, "CONNECTION & STORAGE", 12, 0xFF526071, dp(18));
        infoView = addText(root, "", 13, 0xFF101828, dp(2));

        ScrollView sv = new ScrollView(this);
        sv.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private TextView addText(LinearLayout parent, String text, float size, int color, int topMargin) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(size);
        tv.setTextColor(color);
        LinearLayout.LayoutParams lp = fullWidth();
        lp.topMargin = topMargin;
        parent.addView(tv, lp);
        return tv;
    }

    private CheckBox addCheck(LinearLayout parent, String label, boolean checked) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setChecked(checked);
        cb.setTextColor(0xFF101828);
        parent.addView(cb, fullWidth());
        return cb;
    }

    private Button button(LinearLayout parent, String label) {
        Button b = new Button(this);
        b.setText(label);
        parent.addView(b, fullWidth());
        return b;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void toggleRecording() {
        boolean on = CaptionService.INSTANCE != null && CaptionService.INSTANCE.isRecording();
        Intent i = new Intent(this, CaptionService.class);
        i.setAction(on ? CaptionService.ACTION_STOP : CaptionService.ACTION_START);
        if (on) startService(i); else startForegroundService(i);
        Prefs.setOffline(this, offlineBox.isChecked());
        Prefs.setBatterySaver(this, batteryBox.isChecked());
        Prefs.setStream(this, streamBox.isChecked());
        Prefs.setAutoStart(this, autostartBox.isChecked());
        Prefs.setLang(this, LANG_TAGS[languageSpinner.getSelectedItemPosition()]);
    }

    private void requestBatteryExemption() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Battery optimisation is already disabled for LiveCap", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Throwable ignored) {}
        }
    }

    private void copyInfo() {
        String text = "LiveCap captions on the lockscreen: press play.\n"
                + "Browser (same Wi-Fi): http://" + mIp + ":" + CaptionStreamer.HTTP_PORT + "/\n"
                + "PowerShell: see live-caption.ps1 in the windows folder of this project.\n"
                + "TCP: " + mIp + ":" + CaptionStreamer.TCP_PORT + " (newline JSON)\n"
                + "Caption files: " + CaptionStore.getInstance(this).dir().getAbsolutePath();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("LiveCap", text));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void refreshUi() {
        if (statusView == null) return;
        if (!offlineBox.isChecked() && !Prefs.offline(this)) offlineBox.setChecked(false);
        startButton.setText(mRecording ? "Stop recording" : "Start recording");
        statusView.setText(mRecording ? ("RECORDING - " + mStatus) : ("Stopped - " + mStatus));
        lastView.setText(mLast.length() > 0 ? mLast : "(none yet)");

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean ignored = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        infoView.setText("Phone IP: " + mIp
                + "\nBrowser: http://" + mIp + ":" + CaptionStreamer.HTTP_PORT + "/"
                + "\nTCP: " + mIp + ":" + CaptionStreamer.TCP_PORT
                + "\nConnected laptop clients: " + mClients
                + "\nSaved to: " + CaptionStore.getInstance(this).dir().getAbsolutePath()
                + "\nBattery optimisation: " + (ignored ? "DISABLED (good)" : "ON - tap the button below")
                + "\nOffline recognition: " + (Prefs.offline(this) ? "on" : "off"));
    }
}
