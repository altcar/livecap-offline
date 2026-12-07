package com.example.livecap;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Append-only JSONL caption journal.
 *
 * Every event is written, flushed and fsync'ed with a fresh FileOutputStream that is
 * immediately closed. A force-stop, crash or sudden power loss can therefore lose at
 * most the current in-flight line, never a line that was already acknowledged.
 */
public final class CaptionStore {
    private static CaptionStore INSTANCE;

    public static synchronized CaptionStore getInstance(Context c) {
        if (INSTANCE == null) INSTANCE = new CaptionStore(c.getApplicationContext());
        return INSTANCE;
    }

    private final File dir;
    private File current;
    private String currentName;
    private final SimpleDateFormat stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
    private final SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US);

    private CaptionStore(Context c) {
        File external = null;
        try { external = c.getExternalFilesDir(null); } catch (Throwable ignored) {}
        dir = new File(external != null ? external : c.getFilesDir(), "captions");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    public File dir() { return dir; }
    public synchronized String currentName() { return currentName; }

    /** Opens the session referenced by current.txt, finalising it if this is a restart. */
    public synchronized void ensureOpen() {
        if (current != null) return;
        File pointer = new File(dir, "current.txt");
        String name = readFirstLine(pointer);
        if (name != null && name.length() > 0) {
            File previous = new File(dir, name);
            if (previous.isFile()) {
                writeEvent(previous, "session_end", "Recovered after app restart", true, true);
            }
        }
        newSession();
    }

    private void newSession() {
        String base = stamp.format(new Date());
        String name = "session_" + base + ".jsonl";
        int n = 2;
        while (new File(dir, name).exists()) name = "session_" + base + "_" + (n++) + ".jsonl";
        currentName = name;
        current = new File(dir, name);
        writeEvent(current, "session_start", "Session started", true, true);
        writePointer();
    }

    /** @return the exact JSON line that was persisted, for streaming to other devices. */
    public synchronized String append(String text, boolean isFinal, String kind) {
        ensureOpen();
        return writeEvent(current, kind, text == null ? "" : text, isFinal, isFinal);
    }

    public synchronized void endSession(String reason) {
        if (current == null) return;
        writeEvent(current, "session_end", reason, true, true);
        current = null;
        currentName = null;
        File pointer = new File(dir, "current.txt");
        //noinspection ResultOfMethodCallIgnored
        pointer.delete();
    }

    /** Called from the crash handler / onDestroy / onTaskRemoved. Best effort, never throws. */
    public synchronized void emergencyFlush(String reason) {
        try {
            ensureOpen();
            writeEvent(current, "interrupted", reason, true, true);
            current = null;
            currentName = null;
        } catch (Throwable ignored) {}
    }

    /** Final caption lines of the active session, for restoring the on-screen transcript. */
    public synchronized List<String> loadFinals() {
        List<String> out = new ArrayList<String>();
        String name = readFirstLine(new File(dir, "current.txt"));
        if (name == null || name.length() == 0) return out;
        File f = new File(dir, name);
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                try {
                    JSONObject o = new JSONObject(line);
                    String kind = o.optString("kind", "");
                    if ("final".equals(kind) || "test".equals(kind)) {
                        String text = o.optString("text", "");
                        if (text.length() > 0) out.add(text);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignored) {}
        }
        return out;
    }

    /** Replace the last final line with an extended version of the same utterance. */
    public synchronized void reviseLastFinal(String text) {
        String name = readFirstLine(new File(dir, "current.txt"));
        if (name == null || name.length() == 0) return;
        File f = new File(dir, name);
        List<String> lines = new ArrayList<String>();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) lines.add(line);
        } catch (Throwable ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignored) {}
        }
        for (int i = lines.size() - 1; i >= 0; i--) {
            try {
                JSONObject o = new JSONObject(lines.get(i));
                if ("final".equals(o.optString("kind", ""))) {
                    JSONObject n = new JSONObject();
                    n.put("ts", iso.format(new Date()));
                    n.put("kind", "final");
                    n.put("text", text);
                    n.put("final", true);
                    lines.set(i, n.toString());
                    break;
                }
            } catch (Throwable ignored) {}
        }
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(f, false);
            for (String line : lines) fos.write((line + "\n").getBytes("UTF-8"));
            fos.flush();
            fos.getFD().sync();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
        }
    }

    /** Last n JSON lines of the active session, used to catch up a freshly connected laptop. */
    public synchronized List<String> tail(int n) {
        ensureOpen();
        List<String> out = new ArrayList<String>();
        try {
            BufferedReader r = new BufferedReader(new FileReader(current));
            try {
                String line;
                Deque<String> ring = new ArrayDeque<String>();
                while ((line = r.readLine()) != null) {
                    ring.addLast(line);
                    if (ring.size() > n) ring.removeFirst();
                }
                out.addAll(ring);
            } finally { r.close(); }
        } catch (Throwable ignored) {}
        return out;
    }

    private void writePointer() {
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(new File(dir, "current.txt"), false);
            fos.write(currentName.getBytes("UTF-8"));
            fos.flush();
            fos.getFD().sync();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
        }
    }

    private String readFirstLine(File f) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            return r.readLine();
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (r != null) try { r.close(); } catch (Throwable ignored) {}
        }
    }

    private String writeEvent(File f, String kind, String text, boolean isFinal, boolean sync) {
        String line = null;
        try {
            JSONObject o = new JSONObject();
            o.put("ts", iso.format(new Date()));
            o.put("kind", kind);
            o.put("text", text);
            o.put("final", isFinal);
            line = o.toString();
            FileOutputStream fos = new FileOutputStream(f, true);
            try {
                fos.write((line + "\n").getBytes("UTF-8"));
                fos.flush();
                if (sync) fos.getFD().sync();
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {
            line = null;
        }
        return line;
    }
}
