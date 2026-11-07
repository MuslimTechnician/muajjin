package org.muslimtechnician.muajjin.widget;

import org.json.JSONObject;

/** Tiny text/time helpers shared by the composer and the computer so the
 * two can never disagree on period boundaries. */
final class WidgetTimes {
    private WidgetTimes() {}

    /** "HH:MM" -> minutes of day; -1 when blank or malformed. */
    static int parseMinutes(String hhmm) {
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

    /** Raw value with absent / JSON-null / "null" treated as empty. */
    static String rawValue(JSONObject object, String key) {
        String v = object.optString(key, "");
        if (v.isEmpty() || "null".equals(v)) return "";
        return v;
    }
}
