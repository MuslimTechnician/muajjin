package org.muslimtechnician.muajjin.plugins;

import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.getcapacitor.JSObject;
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
            // Schedule next exact alarm only while at least one widget exists,
            // so a removed widget never leaves a device-waking alarm behind.
            PrayerAlarmScheduler.scheduleNextPrayerUpdate(context);
        }

        call.resolve();
    }

    /** True when exact alarms may be scheduled (always true below Android 12). */
    @PluginMethod
    public void canScheduleExactAlarms(PluginCall call) {
        boolean granted = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am =
                    (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            granted = am != null && am.canScheduleExactAlarms();
        }
        JSObject result = new JSObject();
        result.put("granted", granted);
        call.resolve(result);
    }

    /** Opens the system exact-alarm permission page when it is denied. */
    @PluginMethod
    public void requestExactAlarmPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am =
                    (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                try {
                    Intent intent =
                            new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    intent.setData(Uri.parse("package:" + getContext().getPackageName()));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(intent);
                } catch (Exception e) {
                    // Fallback: some builds require the action without a data URI.
                    try {
                        Intent fallback =
                                new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        getContext().startActivity(fallback);
                    } catch (Exception ignored) {
                        call.reject("Exact-alarm settings screen unavailable");
                        return;
                    }
                }
            }
        }
        call.resolve();
    }
}
