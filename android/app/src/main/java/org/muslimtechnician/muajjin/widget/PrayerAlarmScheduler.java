package org.muslimtechnician.muajjin.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Calendar;

public class PrayerAlarmScheduler {
    private static final String TAG = "PrayerAlarmScheduler";
    public static final String ACTION_PRAYER_WIDGET_UPDATE = "org.muslimtechnician.muajjin.ACTION_PRAYER_WIDGET_UPDATE";
    private static final String PREFS_NAME = "MuajjinWidgetPrefs";
    private static final String KEY_DATA = "widget_prayer_data";

    public static void scheduleNextPrayerUpdate(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean hasData = prefs.getString(KEY_DATA, null) != null;

            long nextTriggerMillis;
            if (hasData) {
                // Per-minute tick: every re-render recomputes the current/next
                // salat rows and the suhoor/iftar header highlight against the
                // live clock. Inexact + allow-idle: Doze may batch or defer a
                // tick (each fire reschedules, so it catches up afterwards).
                nextTriggerMillis = System.currentTimeMillis() + 60_000L;
            } else {
                // No payload yet: nothing to tick for. Wake once after the
                // daily rollover; a later sync starts the minute chain.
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

            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTriggerMillis, pendingIntent);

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
