package com.example.livecap;

import android.app.Application;
import android.util.Log;

/** Last-ditch flush if any thread throws an uncaught exception. */
public class LiveCapApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    Log.e("LiveCap", "Uncaught exception - flushing captions", e);
                    CaptionService.emergencyFlush(getApplicationContext());
                } catch (Throwable ignored) {}
                if (previous != null) {
                    previous.uncaughtException(t, e);
                } else {
                    System.exit(1);
                }
            }
        });
    }
}
