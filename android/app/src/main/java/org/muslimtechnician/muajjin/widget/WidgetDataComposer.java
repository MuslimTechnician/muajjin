package org.muslimtechnician.muajjin.widget;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * Derives the widget's two visible rows from a v2 payload at render time.
 * Pure logic (org.json only) so it can run in local unit tests; the clock
 * is injected via nowMillis.
 */
public final class WidgetDataComposer {
    private WidgetDataComposer() {}

    public static final class ComposedRow {
        public final String name;
        public final String badge;
        public final String heroLabel;
        public final String heroTime;
        public final String subLabel;
        public final String subTime;

        ComposedRow(String name, String badge, String heroLabel, String heroTime,
                    String subLabel, String subTime) {
            this.name = name;
            this.badge = badge;
            this.heroLabel = heroLabel;
            this.heroTime = heroTime;
            this.subLabel = subLabel;
            this.subTime = subTime;
        }
    }

    public static final class Composed {
        public final ComposedRow current;
        public final ComposedRow next;

        Composed(ComposedRow current, ComposedRow next) {
            this.current = current;
            this.next = next;
        }
    }

    /** True when the payload carries raw per-salat data (v2 contract). */
    public static boolean isV2(JSONObject payload) {
        if (payload == null) return false;
        JSONArray salats = payload.optJSONArray("salats");
        return salats != null && salats.length() >= 5;
    }

    /**
     * Selects the current/next rows for the given wall clock. Isha wraps
     * midnight and ends at tomorrowFajr.start; gaps render as the between
     * row. Missing fields degrade to "--:--" / ""; never throws.
     */
    public static Composed compose(JSONObject payload, long nowMillis) {
        try {
            if (!isV2(payload)) return null;
            JSONObject labels = payload.optJSONObject("labels");
            if (labels == null) return null;

            JSONArray arr = payload.optJSONArray("salats");
            JSONObject tomorrowFajr = payload.optJSONObject("tomorrowFajr");
            if (tomorrowFajr == null) return null;

            int n = arr.length() + 1; // salats + tomorrowFajr
            JSONObject[] src = new JSONObject[n];
            int[] start = new int[n];
            int[] end = new int[n];
            boolean[] wraps = new boolean[n];
            for (int i = 0; i < n - 1; i++) src[i] = arr.optJSONObject(i);
            src[n - 1] = tomorrowFajr;

            // Pass 1: parse all starts (period i's end may fall back to start[i+1]).
            for (int i = 0; i < n; i++) {
                start[i] = parseMinutes(src[i].optString("start", ""));
            }
            // Pass 2: parse ends; a missing end means the period runs until the
            // next listed period starts.
            for (int i = 0; i < n; i++) {
                int parsedEnd = parseMinutes(src[i].optString("end", ""));
                wraps[i] = parsedEnd >= 0 && parsedEnd <= start[i];
                if (parsedEnd >= 0) {
                    end[i] = parsedEnd;
                } else {
                    end[i] = i < n - 1 ? start[i + 1] : -1;
                    wraps[i] = false;
                }
            }

            int nowMin = minutesOf(nowMillis);

            int cur = -1;
            for (int i = 0; i < n; i++) {
                if (contains(i, start, end, wraps, nowMin)) {
                    cur = i;
                    break;
                }
            }

            int nextIdx;
            ComposedRow currentRow;
            if (cur >= 0) {
                currentRow = activeCurrentRow(src[cur], labels);
                nextIdx = cur < n - 1 ? cur + 1 : successorPastTomorrowFajr(start, nowMin);
            } else {
                // In a gap: current card becomes the between row for the upcoming salat.
                nextIdx = firstStartAfter(start, wraps, nowMin);
                if (nextIdx < 0) nextIdx = 1;
                currentRow = new ComposedRow(
                        labelText(labels, "between"),
                        labelText(labels, "between"),
                        labelText(labels, "startsAt"),
                        displayOf(src[nextIdx], "startDisplay", "start", "--:--"),
                        labelText(labels, "waiting"),
                        "");
                return new Composed(currentRow, nextRow(src[nextIdx], labels));
            }
            return new Composed(currentRow, nextRow(src[nextIdx], labels));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean contains(int i, int[] start, int[] end, boolean[] wraps, int nowMin) {
        if (start[i] < 0) return false;
        if (end[i] < 0) return false;
        return wraps[i]
                ? (nowMin >= start[i] || nowMin < end[i])
                : (nowMin >= start[i] && nowMin < end[i]);
    }

    /**
     * Current period is tomorrowFajr (its index is n-1): the stored day has
     * rolled over, so the next salat is the first stored salat after dhuhr
     * whose start is still ahead of the clock — never the passed fajr.
     */
    private static int successorPastTomorrowFajr(int[] start, int nowMin) {
        for (int j = 1; j < start.length - 1; j++) {
            if (start[j] > nowMin) return j;
        }
        return 1;
    }

    private static int firstStartAfter(int[] start, boolean[] wraps, int nowMin) {
        for (int j = 0; j < start.length; j++) {
            if (!wraps[j] && start[j] > nowMin) return j;
        }
        return -1;
    }

    /** Active period row: jamaah hero when set, else start; sub is always End. */
    private static ComposedRow activeCurrentRow(JSONObject s, JSONObject labels) {
        String jamaah = raw(s, "jamaah");
        boolean hasJamaah = !jamaah.isEmpty();
        return new ComposedRow(
                s.optString("name", ""),
                labelText(labels, "current"),
                hasJamaah ? labelText(labels, "jamaahTime") : labelText(labels, "startsAt"),
                hasJamaah
                        ? displayOf(s, "jamaahDisplay", "jamaah", "--:--")
                        : displayOf(s, "startDisplay", "start", "--:--"),
                labelText(labels, "endsAt"),
                displayOf(s, "endDisplay", "end", "--:--"));
    }

    /** Upcoming period row: start hero; sub is jamaah when set, else end. */
    private static ComposedRow nextRow(JSONObject s, JSONObject labels) {
        String jamaah = raw(s, "jamaah");
        boolean hasJamaah = !jamaah.isEmpty();
        return new ComposedRow(
                s.optString("name", ""),
                labelText(labels, "next"),
                labelText(labels, "startsAt"),
                displayOf(s, "startDisplay", "start", "--:--"),
                hasJamaah ? labelText(labels, "jamaah") : labelText(labels, "endsAt"),
                hasJamaah
                        ? displayOf(s, "jamaahDisplay", "jamaah", "--:--")
                        : displayOf(s, "endDisplay", "end", "--:--"));
    }

    /** Raw value with absent / JSON-null / "null" treated as empty. */
    private static String raw(JSONObject s, String key) {
        String v = s.optString(key, "");
        if (v.isEmpty() || "null".equals(v)) return "";
        return v;
    }

    /** Prefer the pre-formatted display string; fall back to the raw value. */
    private static String displayOf(JSONObject s, String displayKey, String rawKey, String fallback) {
        String d = raw(s, displayKey);
        if (!d.isEmpty()) return d;
        String r = raw(s, rawKey);
        return r.isEmpty() ? fallback : r;
    }

    private static String labelText(JSONObject labels, String key) {
        String v = labels.optString(key, "");
        return v.isEmpty() ? key : v;
    }

    /** "HH:MM" -> minutes of day; -1 when blank or malformed. */
    private static int parseMinutes(String hhmm) {
        if (hhmm == null || hhmm.length() < 4) return -1;
        int colon = hhmm.indexOf(':');
        if (colon <= 0 || colon == hhmm.length() - 1) return -1;
        try {
            int h = Integer.parseInt(hhmm.substring(0, colon));
            int m = Integer.parseInt(hhmm.substring(colon + 1));
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int minutesOf(long nowMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMillis);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }
}
