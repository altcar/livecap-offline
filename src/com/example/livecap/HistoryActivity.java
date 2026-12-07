package com.example.livecap;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Saved transcripts with copy/share, like a basic Live Transcribe history. */
public class HistoryActivity extends Activity {
    private File[] files;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#080D18"));
        File dir = CaptionStore.getInstance(this).dir();
        File[] found = dir.listFiles();
        List<File> sessions = new ArrayList<File>();
        if (found != null) {
            for (File f : found) if (f.isFile() && f.getName().startsWith("session_")) sessions.add(f);
        }
        Collections.sort(sessions, new Comparator<File>() {
            @Override public int compare(File a, File b) { return b.getName().compareTo(a.getName()); }
        });
        files = sessions.toArray(new File[0]);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#080D18"));
        root.setPadding(dp(22), dp(28), dp(22), dp(28));

        Button back = new Button(this);
        back.setText("Back");
        back.setTextColor(Color.parseColor("#9FD4FF"));
        back.setBackgroundColor(Color.parseColor("#182238"));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        root.addView(back);

        ListView list = new ListView(this);
        list.setBackgroundColor(Color.parseColor("#080D18"));
        final String[] names = new String[files.length];
        for (int i = 0; i < files.length; i++) names[i] = files[i].getName();
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names));
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> parent, View v,
                                              int position, long id) {
                showTranscript(files[position]);
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void showTranscript(File file) {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(file));
            String line;
            List<String> lines = new ArrayList<String>();
            while ((line = r.readLine()) != null) lines.add(line);
            int from = Math.max(0, lines.size() - 200);
            for (int i = from; i < lines.size(); i++) {
                try {
                    JSONObject o = new JSONObject(lines.get(i));
                    String kind = o.optString("kind", "");
                    if ("session_start".equals(kind) || "session_end".equals(kind)
                            || "interrupted".equals(kind) || "system".equals(kind)) continue;
                    sb.append(o.optString("text", "")).append('\n');
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            sb.append("Could not read transcript: ").append(t);
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignored) {}
        }
        final String text = sb.toString();

        new AlertDialog.Builder(this)
                .setTitle(file.getName())
                .setMessage(text.length() > 0 ? text : "(empty)")
                .setPositiveButton("Copy", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("LiveCap transcript", text));
                    }
                })
                .setNeutralButton("Share", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_TEXT, text);
                        startActivity(Intent.createChooser(i, "Share transcript"));
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
