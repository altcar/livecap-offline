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
}
