package org.muslimtechnician.muajjin.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;
import org.muslimtechnician.muajjin.MainActivity;
import org.muslimtechnician.muajjin.R;

public class PrayerWidgetProvider extends AppWidgetProvider {
    private static final String TAG = "PrayerWidgetProvider";
    private static final String PREFS_NAME = "MuajjinWidgetPrefs";
    private static final String KEY_DATA = "widget_prayer_data";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        // The system's periodic tick must also recompute (exact alarms may be
        // deferred by Doze), otherwise a stale payload survives all day.
        refreshAll(context);
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        PrayerAlarmScheduler.scheduleNextPrayerUpdate(context);
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        // Last widget removed: stop waking the device for transitions.
        PrayerAlarmScheduler.cancel(context);
    }

    /**
     * One-stop refresh used by the alarm and system-event receivers: if the
     * payload carries a compute snapshot, recompute times natively first
     * (midnight rollover / timezone / clock changes without the app), then
     * re-render every widget and schedule the next transition alarm.
     */
    public static void refreshAll(Context context) {
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String rawJson = prefs.getString(KEY_DATA, null);
        if (rawJson != null) {
            try {
                JSONObject updated = WidgetPrayerComputer.recompute(
                        new JSONObject(rawJson), System.currentTimeMillis());
                if (updated != null) {
                    prefs.edit().putString(KEY_DATA, updated.toString()).apply();
                }
            } catch (Exception e) {
                Log.w(TAG, "Native recompute skipped", e);
            }
        }

        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName component = new ComponentName(context, PrayerWidgetProvider.class);
        int[] widgetIds = manager.getAppWidgetIds(component);
        if (widgetIds != null && widgetIds.length > 0) {
            for (int widgetId : widgetIds) {
                updateAppWidget(context, manager, widgetId);
            }
            PrayerAlarmScheduler.scheduleNextPrayerUpdate(context);
        }
    }

    public static void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {        try {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_prayer_times);

            // Click anywhere on widget to open MainActivity
            Intent intent = new Intent(context, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);

            // Read serialized data
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String rawJson = prefs.getString(KEY_DATA, null);

            if (rawJson == null) {
                // Default placeholders before first sync. RemoteViews are
                // applied as diffs over the current view tree, so every
                // field must be reset here — anything left unset keeps the
                // values of the previous render (stale times would sit
                // next to the "Open app to sync" header).
                views.setTextViewText(R.id.tv_widget_city, "Muajjin");
                views.setTextViewText(R.id.tv_widget_hijri, "• Open app to sync");
                views.setTextViewText(R.id.tv_widget_suhoor, "");
                views.setTextViewText(R.id.tv_widget_iftar, "");
                resetRows(views);
            } else {
                JSONObject data = new JSONObject(rawJson);

                // Header info (empty city: fall back to the app name like
                // the JS side does for unset locations)
                String city = data.optString("city", "Location");
                if (city.isEmpty()) {
                    city = "Muajjin";
                }
                String hijriDate = data.optString("hijriDate", "");
                String suhoor = data.optString("suhoor", "--:--");
                String iftar = data.optString("iftar", "--:--");

                views.setTextViewText(R.id.tv_widget_city, city);
                views.setTextViewText(R.id.tv_widget_hijri, hijriDate.isEmpty() ? "" : "• " + hijriDate);
                views.setTextViewText(R.id.tv_widget_suhoor, suhoor);
                views.setTextViewText(R.id.tv_widget_iftar, iftar);
                applyFastingHighlight(context, views, data, suhoor, iftar);

                if (WidgetDataComposer.isV2(data)) {
                    // Derive the two rows from raw salat data + the current clock
                    WidgetDataComposer.Composed composed =
                            WidgetDataComposer.compose(data, System.currentTimeMillis());
                    if (composed != null) {
                        applyCurrentSlot(views, composed);
                        setRow(views, R.id.tv_next_name, R.id.tv_next_status,
                                R.id.tv_next_hero_label, R.id.tv_next_hero_time,
                                R.id.tv_next_sub_label, R.id.tv_next_sub_time,
                                composed.next);
                    } else {
                        // v2 payload is missing labels/tomorrowFajr: blank the
                        // rows instead of leaving whatever was shown before.
                        resetRows(views);
                    }
                } else {
                    // Legacy v1 payload carries no raw salat rows.
                    resetRows(views);
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views);
        } catch (Exception e) {
            Log.e(TAG, "Error updating app widget", e);
        }
    }

    /**
     * Highlights the next fasting event in the header: while the fasting
     * window is open (suhoor <= now < iftar) iftar is bold/teal and suhoor
     * muted; any other time the emphasis swaps to suhoor. Legacy payloads
     * without raw salats keep the layout's static defaults.
     */
    private static void applyFastingHighlight(Context context, RemoteViews views,
            JSONObject data, String suhoor, String iftar) {
        Boolean fasting = WidgetDataComposer.isFastingWindow(data, System.currentTimeMillis());
        if (fasting == null) return;
        int primary = context.getColor(R.color.widget_primary);
        int secondary = context.getColor(R.color.widget_text_secondary);
        views.setTextViewText(R.id.tv_widget_suhoor,
                styled(context, suhoor, !fasting, primary, secondary));
        views.setTextViewText(R.id.tv_widget_iftar,
                styled(context, iftar, fasting, primary, secondary));
    }

    /** Whole-string span style: bold + primary when highlighted, plain secondary otherwise. */
    private static CharSequence styled(Context context, String text, boolean highlight,
            int primaryColor, int secondaryColor) {
        SpannableStringBuilder sb = new SpannableStringBuilder(text == null ? "" : text);
        if (sb.length() == 0) return sb;
        sb.setSpan(new StyleSpan(highlight ? Typeface.BOLD : Typeface.NORMAL),
                0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(highlight ? primaryColor : secondaryColor),
                0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /**
     * Current slot: the salat row while a period is active, or a centered
     * "no fixed salat" line in a gap. Visibility is always set both ways
     * because RemoteViews apply as diffs over the previous render.
     */
    private static void applyCurrentSlot(RemoteViews views, WidgetDataComposer.Composed composed) {
        if (composed.inGap) {
            views.setViewVisibility(R.id.row_current, View.GONE);
            views.setViewVisibility(R.id.tv_current_gap, View.VISIBLE);
            views.setTextViewText(R.id.tv_current_gap, composed.current.name);
        } else {
            views.setViewVisibility(R.id.tv_current_gap, View.GONE);
            views.setViewVisibility(R.id.row_current, View.VISIBLE);
            setRow(views, R.id.tv_current_name, R.id.tv_current_status,
                    R.id.tv_current_hero_label, R.id.tv_current_hero_time,
                    R.id.tv_current_sub_label, R.id.tv_current_sub_time,
                    composed.current);
        }
    }

    /** Clears the two salat rows (placeholder / payload-without-rows state). */
    private static void resetRows(RemoteViews views) {
        views.setViewVisibility(R.id.tv_current_gap, View.GONE);
        views.setViewVisibility(R.id.row_current, View.VISIBLE);
        views.setTextViewText(R.id.tv_current_gap, "");
        views.setTextViewText(R.id.tv_current_name, "");
        views.setTextViewText(R.id.tv_current_status, "");
        views.setTextViewText(R.id.tv_current_hero_label, "");
        views.setTextViewText(R.id.tv_current_hero_time, "--:--");
        views.setTextViewText(R.id.tv_current_sub_label, "");
        views.setTextViewText(R.id.tv_current_sub_time, "--:--");
        views.setTextViewText(R.id.tv_next_name, "");
        views.setTextViewText(R.id.tv_next_status, "");
        views.setTextViewText(R.id.tv_next_hero_label, "");
        views.setTextViewText(R.id.tv_next_hero_time, "--:--");
        views.setTextViewText(R.id.tv_next_sub_label, "");
        views.setTextViewText(R.id.tv_next_sub_time, "--:--");
    }

    private static void setRow(RemoteViews views, int nameId, int statusId, int heroLabelId,
                               int heroTimeId, int subLabelId, int subTimeId,
                               WidgetDataComposer.ComposedRow row) {
        views.setTextViewText(nameId, row.name);
        views.setTextViewText(statusId, row.badge);
        views.setTextViewText(heroLabelId, row.heroLabel);
        views.setTextViewText(heroTimeId, row.heroTime);
        views.setTextViewText(subLabelId, row.subLabel);
        views.setTextViewText(subTimeId, row.subTime);
    }
}
