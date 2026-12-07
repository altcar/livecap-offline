package com.example.livecap;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen widget: one tap starts/stops recording (no need to open the app). */
public class CaptionWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        mgr.updateAppWidget(ids, views(c));
    }

    public static void refresh(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(c, CaptionWidget.class));
            if (ids.length > 0) mgr.updateAppWidget(ids, views(c));
        } catch (Throwable ignored) {}
    }

    private static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_layout);
        Intent i = new Intent(c, WidgetBridgeActivity.class).setAction(CaptionService.ACTION_TOGGLE);
        PendingIntent pi = PendingIntent.getActivity(c, 11, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(R.id.widget_button, pi);
        v.setTextViewText(R.id.widget_label,
                Prefs.running(c) ? c.getString(R.string.widget_on) : c.getString(R.string.widget_idle));
        return v;
    }
}
