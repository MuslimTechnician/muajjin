package org.muslimtechnician.muajjin.plugins;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.muslimtechnician.muajjin.widget.PrayerAlarmScheduler;
import org.muslimtechnician.muajjin.widget.PrayerWidgetProvider;

@CapacitorPlugin(name = "WidgetBridge")
public class WidgetBridgePlugin extends Plugin {
    private static final String PREFS_NAME = "MuajjinWidgetPrefs";
    private static final String KEY_DATA = "widget_prayer_data";

    @PluginMethod
    public void updateWidgetData(PluginCall call) {
        String data = call.getString("data");
        if (data == null) {
            call.reject("Data string is required");
            return;
        }

        Context context = getContext();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_DATA, data).apply();

        // Update all active widgets immediately
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        ComponentName widgetComponent = new ComponentName(context, PrayerWidgetProvider.class);
        int[] widgetIds = appWidgetManager.getAppWidgetIds(widgetComponent);
        if (widgetIds != null && widgetIds.length > 0) {
            for (int widgetId : widgetIds) {
                PrayerWidgetProvider.updateAppWidget(context, appWidgetManager, widgetId);
            }
        }

        // Schedule next exact alarm
        PrayerAlarmScheduler.scheduleNextPrayerUpdate(context);

        call.resolve();
    }
}
