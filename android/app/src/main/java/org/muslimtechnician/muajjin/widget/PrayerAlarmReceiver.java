package org.muslimtechnician.muajjin.widget;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public class PrayerAlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName widgetComponent = new ComponentName(context, PrayerWidgetProvider.class);
        int[] widgetIds = manager.getAppWidgetIds(widgetComponent);

        if (widgetIds == null || widgetIds.length == 0) {
            // No widgets left: stop the alarm chain.
            PrayerAlarmScheduler.cancel(context);
            return;
        }

        // Recompute (if the payload has a compute snapshot) + re-render + reschedule.
        PrayerWidgetProvider.refreshAll(context);
    }
}
