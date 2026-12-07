package com.example.livecap;

import android.content.Context;
import android.content.SharedPreferences;

/** Small SharedPreferences wrapper. All settings are local to the device. */
public final class Prefs {
    private static final String NAME = "livecap";
    private static final String LANG = "lang";
    private static final String OFFLINE = "offline";
    private static final String BATTERY = "battery";
    private static final String STREAM = "stream";
    private static final String AUTOSTART = "autostart";
    private static final String RUNNING = "running";
    private static final String LAST = "last";
    private static final String SAVE_LOCAL = "save_local";
    private static final String REMOTE = "remote";
    private static final String URL = "worker_url";
    private static final String ROOM = "room";
    private static final String TOKEN = "token";
    private static final String LAN = "lan";
    private static final String AUTOSTART_LAUNCH = "autostart_launch";

    private Prefs() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String lang(Context c) {
        return p(c).getString(LANG, "en-US");
    }

    public static void setLang(Context c, String tag) {
        p(c).edit().putString(LANG, tag).apply();
    }

    public static boolean offline(Context c) {
        return p(c).getBoolean(OFFLINE, true);
    }

    public static void setOffline(Context c, boolean v) {
        p(c).edit().putBoolean(OFFLINE, v).apply();
    }

    public static boolean batterySaver(Context c) {
        return p(c).getBoolean(BATTERY, false);
    }

    public static void setBatterySaver(Context c, boolean v) {
        p(c).edit().putBoolean(BATTERY, v).apply();
    }

    public static boolean stream(Context c) {
        return p(c).getBoolean(STREAM, true);
    }

    public static void setStream(Context c, boolean v) {
        p(c).edit().putBoolean(STREAM, v).apply();
    }

    public static boolean autoStart(Context c) {
        return p(c).getBoolean(AUTOSTART, false);
    }

    public static void setAutoStart(Context c, boolean v) {
        p(c).edit().putBoolean(AUTOSTART, v).apply();
    }

    public static boolean running(Context c) {
        return p(c).getBoolean(RUNNING, false);
    }

    public static void setRunning(Context c, boolean v) {
        p(c).edit().putBoolean(RUNNING, v).apply();
    }

    public static String last(Context c) {
        return p(c).getString(LAST, "");
    }

    public static void setLast(Context c, String s) {
        p(c).edit().putString(LAST, s).apply();
    }

    public static boolean saveLocal(Context c) { return p(c).getBoolean(SAVE_LOCAL, true); }
    public static void setSaveLocal(Context c, boolean v) { p(c).edit().putBoolean(SAVE_LOCAL, v).apply(); }

    public static boolean remote(Context c) { return p(c).getBoolean(REMOTE, true); }
    public static void setRemote(Context c, boolean v) { p(c).edit().putBoolean(REMOTE, v).apply(); }

    public static String workerUrl(Context c) {
        return p(c).getString(URL, "https://livecap-share.hheylau.workers.dev");
    }
    public static void setWorkerUrl(Context c, String s) { p(c).edit().putString(URL, s).apply(); }

    public static String room(Context c) { return p(c).getString(ROOM, "live"); }
    public static void setRoom(Context c, String s) { p(c).edit().putString(ROOM, s).apply(); }

    public static String token(Context c) { return p(c).getString(TOKEN, "livecap-2026-public"); }
    public static void setToken(Context c, String s) { p(c).edit().putString(TOKEN, s).apply(); }

    public static boolean lan(Context c) { return p(c).getBoolean(LAN, false); }
    public static void setLan(Context c, boolean v) { p(c).edit().putBoolean(LAN, v).apply(); }

    public static boolean autoStartLaunch(Context c) { return p(c).getBoolean(AUTOSTART_LAUNCH, true); }
    public static void setAutoStartLaunch(Context c, boolean v) { p(c).edit().putBoolean(AUTOSTART_LAUNCH, v).apply(); }
}
