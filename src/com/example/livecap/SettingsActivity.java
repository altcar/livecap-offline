package com.example.livecap;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/** All configuration lives here; the main screen stays caption-first. */
public class SettingsActivity extends Activity {
    private Spinner language, language2;
    private CheckBox offline, battery, autoLaunch, autoBoot, remote, lan, saveLocal,
            dual, punctuate, keepOn, soundAlert, fallback, cloud, sherpa;
    private EditText workerUrl, room, token, textSizeField;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#080D18"));
        setContentView(buildUi());
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#080D18"));
        root.setPadding(dp(22), dp(28), dp(22), dp(40));

        TextView title = new TextView(this);
        title.setText("Settings");
        title.setTextSize(28);
        title.setTextColor(Color.WHITE);
        Button back = smallButton("Done");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); finish(); }
        });
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        h.addView(back);
        root.addView(h);

        section(root, "SPEECH (ANDROID BUILT-IN, OFFLINE)");
        LinearLayout speech = card();
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, Languages.LABELS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        language = new Spinner(this);
        language.setAdapter(adapter);
        language.setSelection(Languages.indexOf(Prefs.lang(this)));
        speech.addView(label("Primary language"));
        speech.addView(language, fullWidth());

        Spinner language2Spinner = new Spinner(this);
        language2Spinner.setAdapter(adapter);
        language2Spinner.setSelection(Languages.indexOf(Prefs.lang2(this)));
        language2 = language2Spinner;
        speech.addView(label("Second language (for bilingual mode)"));
        speech.addView(language2Spinner, fullWidth());

        sherpa = check(speech, "Sherpa offline - on-device SenseVoice (Cantonese, 237 MB model)", Prefs.sherpaEngine(this));
        cloud = check(speech, "Cloud Whisper - high accuracy via workers.dev (needs internet)", Prefs.cloudEngine(this));
        offline = check(speech, "Offline only - never send audio to the cloud", Prefs.offline(this));
        fallback = check(speech, "If offline pack is missing, try other languages then network", Prefs.fallback(this));
        dual = check(speech, "Bilingual mode - alternate between both languages", Prefs.dual(this));
        punctuate = check(speech, "Capitalise and add punctuation", Prefs.punctuate(this));
        soundAlert = check(speech, "Sound detected alert on loud noises", Prefs.soundAlert(this));
        keepOn = check(speech, "Keep screen on while captions are shown", Prefs.keepOn(this));
        battery = check(speech, "Battery saver - voice-gated listening", Prefs.batterySaver(this));
        autoLaunch = check(speech, "Start recording when app opens", Prefs.autoStartLaunch(this));
        autoBoot = check(speech, "Start recording after reboot", Prefs.autoStart(this));

        EditText size = new EditText(this);
        size.setText(String.valueOf(Prefs.textSize(this)));
        size.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        size.setTextColor(Color.WHITE);
        size.setBackgroundColor(Color.parseColor("#182238"));
        size.setPadding(dp(12), dp(10), dp(12), dp(10));
        textSizeField = size;
        speech.addView(label("Caption text size (sp)"), topMargin(dp(10)));
        speech.addView(size, fullWidth());
        Button downloadModel = bigButton("Download offline model (237 MB)", Color.parseColor("#182238"));
        downloadModel.setTextColor(Color.parseColor("#9FD4FF"));
        downloadModel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save();
                SherpaOfflineAsr.download(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this, "Downloading offline model in background", Toast.LENGTH_LONG).show();
            }
        });
        speech.addView(downloadModel, topMargin(dp(12)));
        root.addView(speech, fullWidth());

        section(root, "SHARE CAPTIONS - WORKERS.DEV");
        LinearLayout share = card();
        remote = check(share, "Stream captions to workers.dev (anywhere)", Prefs.remote(this));
        workerUrl = field(share, "Worker base URL", Prefs.workerUrl(this));
        room = field(share, "Room name", Prefs.room(this));
        token = field(share, "Publish token", Prefs.token(this));
        Button openPage = bigButton("Open live caption page", Color.parseColor("#182238"));
        openPage.setTextColor(Color.parseColor("#9FD4FF"));
        openPage.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save();
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                        CaptionRelay.getInstance(SettingsActivity.this).watchUrl(SettingsActivity.this))));
            }
        });
        share.addView(openPage, topMargin(dp(12)));
        lan = check(share, "Also enable local LAN stream (ports 8765/8766)", Prefs.lan(this));
        root.addView(share, fullWidth());

        section(root, "STORAGE & POWER");
        LinearLayout storage = card();
        saveLocal = check(storage, "Save captions locally (crash-safe JSONL)", Prefs.saveLocal(this));
        TextView path = new TextView(this);
        path.setText("Folder: " + CaptionStore.getInstance(this).dir().getAbsolutePath());
        path.setTextSize(12);
        path.setTextColor(Color.parseColor("#7F96B8"));
        storage.addView(path, topMargin(dp(8)));
        Button batteryBtn = bigButton("Remove battery optimisation", Color.parseColor("#182238"));
        batteryBtn.setTextColor(Color.parseColor("#9FD4FF"));
        batteryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestBatteryExemption(); }
        });
        storage.addView(batteryBtn, topMargin(dp(12)));
        Button historyBtn = bigButton("Transcript history / copy / share", Color.parseColor("#182238"));
        historyBtn.setTextColor(Color.parseColor("#9FD4FF"));
        historyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save();
                startActivity(new Intent(SettingsActivity.this, HistoryActivity.class));
            }
        });
        storage.addView(historyBtn, topMargin(dp(10)));
        root.addView(storage, fullWidth());

        Button test = bigButton("Send test caption", Color.parseColor("#2D8CFF"));
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                save();
                CaptionService.injectCaption(getApplicationContext(),
                        "Test caption " + java.text.DateFormat.getTimeInstance().format(new java.util.Date()));
                Toast.makeText(SettingsActivity.this, "Test caption saved and streamed", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(test, topMargin(dp(22)));

        Button save = bigButton("Save settings", Color.parseColor("#1D8F5A"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); Toast.makeText(SettingsActivity.this, "Saved", Toast.LENGTH_SHORT).show(); }
        });
        root.addView(save, topMargin(dp(10)));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#080D18"));
        sv.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private void save() {
        Prefs.setSherpaEngine(this, sherpa.isChecked());
        Prefs.setCloudEngine(this, cloud.isChecked());
        Prefs.setLang(this, Languages.tag(language.getSelectedItemPosition()));
        Prefs.setLang2(this, Languages.tag(language2.getSelectedItemPosition()));
        Prefs.setDual(this, dual.isChecked());
        Prefs.setPunctuate(this, punctuate.isChecked());
        Prefs.setSoundAlert(this, soundAlert.isChecked());
        Prefs.setKeepOn(this, keepOn.isChecked());
        try { Prefs.setTextSize(this, Integer.parseInt(textSizeField.getText().toString())); }
        catch (Throwable ignored) {}
        Prefs.setOffline(this, offline.isChecked());
        Prefs.setFallback(this, fallback.isChecked());
        Prefs.setBatterySaver(this, battery.isChecked());
        Prefs.setAutoStartLaunch(this, autoLaunch.isChecked());
        Prefs.setAutoStart(this, autoBoot.isChecked());
        Prefs.setRemote(this, remote.isChecked());
        Prefs.setWorkerUrl(this, workerUrl.getText().toString().trim());
        Prefs.setRoom(this, room.getText().toString().trim());
        Prefs.setToken(this, token.getText().toString().trim());
        Prefs.setLan(this, lan.isChecked());
        Prefs.setSaveLocal(this, saveLocal.isChecked());
    }

    private void requestBatteryExemption() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Already exempt from battery optimisation", Toast.LENGTH_LONG).show();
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

    private void section(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTextColor(Color.parseColor("#6D84A6"));
        parent.addView(tv, topMargin(dp(22)));
    }

    private TextView label(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor("#8EA1BD"));
        return tv;
    }

    private CheckBox check(LinearLayout parent, String text, boolean checked) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setChecked(checked);
        c.setTextColor(Color.parseColor("#DCE7F7"));
        parent.addView(c, topMargin(dp(6)));
        return c;
    }

    private EditText field(LinearLayout parent, String hint, String value) {
        TextView l = label(hint);
        parent.addView(l, topMargin(dp(10)));
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.parseColor("#6D84A6"));
        e.setBackgroundColor(Color.parseColor("#182238"));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        parent.addView(e, fullWidth());
        return e;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor("#111B2E"));
        d.setCornerRadius(dp(18));
        d.setStroke(1, Color.parseColor("#24334D"));
        c.setBackground(d);
        c.setPadding(dp(16), dp(16), dp(16), dp(18));
        return c;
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
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        return b;
    }
}
