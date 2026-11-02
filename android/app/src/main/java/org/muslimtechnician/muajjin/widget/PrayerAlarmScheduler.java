package org.muslimtechnician.muajjin.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

public class PrayerAlarmScheduler {
    private static final String TAG = "PrayerAlarmScheduler";
    public static final String ACTION_PRAYER_WIDGET_UPDATE = "org.muslimtechnician.muajjin.ACTION_PRAYER_WIDGET_UPDATE";
    private static final String PREFS_NAME = "MuajjinWidgetPrefs";
    private static final String KEY_DATA = "widget_prayer_data";

    public static void scheduleNextPrayerUpdate(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String rawJson = prefs.getString(KEY_DATA, null);

            long nextTriggerMillis = 0;
            long now = System.currentTimeMillis();

            if (rawJson != null) {
                JSONObject data = new JSONObject(rawJson);
                if (data.has("transitionTimestamps")) {
                    JSONArray timestamps = data.getJSONArray("transitionTimestamps");
                    for (int i = 0; i < timestamps.length(); i++) {
                        long ts = timestamps.getLong(i);
                        if (ts > now + 1000) { // at least 1s in the future
                            nextTriggerMillis = ts;
                            break;
                        }
                    }
                }
            }

            // Fallback: If no prayer transition found, schedule at midnight + 1 minute for daily rollover
            if (nextTriggerMillis == 0) {
                Calendar midnight = Calendar.getInstance();
                midnight.set(Calendar.HOUR_OF_DAY, 0);
                midnight.set(Calendar.MINUTE, 1);
                midnight.set(Calendar.SECOND, 0);
                midnight.set(Calendar.MILLISECOND, 0);
                midnight.add(Calendar.DAY_OF_YEAR, 1);
                nextTriggerMillis = midnight.getTimeInMillis();
            }

            AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarmManager == null) return;

            Intent intent = new Intent(context, PrayerAlarmReceiver.class);
            intent.setAction(ACTION_PRAYER_WIDGET_UPDATE);

            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 1001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pendingIntent);
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pendingIntent);
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pendingIntent);
            }

            Log.d(TAG, "Next prayer widget update scheduled for: " + nextTriggerMillis);
        } catch (Exception e) {
            Log.e(TAG, "Error scheduling prayer alarm", e);
        }
    }

    /** Cancels the pending transition alarm (last widget removed). */
    public static void cancel(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        Intent intent = new Intent(context, PrayerAlarmReceiver.class);
        intent.setAction(ACTION_PRAYER_WIDGET_UPDATE);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 1001, intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent);
            Log.d(TAG, "Prayer widget update alarm cancelled");
        }
    }
}
