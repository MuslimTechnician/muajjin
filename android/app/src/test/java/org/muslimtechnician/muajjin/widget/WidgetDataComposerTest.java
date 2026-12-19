package org.muslimtechnician.muajjin.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Calendar;

public class WidgetDataComposerTest {

    // --- fixture helpers -------------------------------------------------

    private static final String DAY = "2026-11-02";

    private JSONObject labels() throws JSONException {
        JSONObject l = new JSONObject();
        l.put("jamaahTime", "Jama'ah Time");
        l.put("startsAt", "Start");
        l.put("endsAt", "End");
        l.put("jamaah", "Jama'ah");
        l.put("current", "Current");
        l.put("next", "Next");
        l.put("between", "Between");
        l.put("waiting", "Waiting");
        l.put("noFixedSalat", "No salat time is currently active.");
        return l;
    }

    /** jamaah/jamaahDisplay null = unset; displays null = omit (raw fallback test). */
    private JSONObject salat(String id, String name, String start, String end,
                             String jamaah, String startD, String endD, String jamaahD) throws JSONException {
        JSONObject s = new JSONObject();
        s.put("id", id);
        s.put("name", name);
        s.put("start", start);
        s.put("end", end);
        if (jamaah != null) s.put("jamaah", jamaah);
        if (startD != null) s.put("startDisplay", startD);
        if (endD != null) s.put("endDisplay", endD);
        if (jamaahD != null) s.put("jamaahDisplay", jamaahD);
        return s;
    }

    /**
     * Full v2 fixture. With-jamaah variant: dhuhr jamaah "12:30".
     * No-jamaah variant: dhuhr jamaah null.
     * No-display variant: all display fields omitted.
     */
    private JSONObject v2Payload(boolean dhuhrHasJamaah, boolean withDisplays,
                                 String dhuhrEnd, String dhuhrJamaahOverride) throws JSONException {
        JSONObject payload = new JSONObject();
        payload.put("city", "Dhaka");
        payload.put("labels", labels());
        JSONArray salats = new JSONArray();
        if (withDisplays) {
            String dhuhrEndD = dhuhrEnd == null || dhuhrEnd.isEmpty() ? null : "1:45 PM";
            salats.put(salat("fajr", "Fajr", "05:00", "06:15", "05:30", "5:00 AM", "6:15 AM", "5:30 AM"));
            salats.put(salat("dhuhr", "Dhuhr", "12:15", dhuhrEnd,
                    dhuhrJamaahOverride != null ? dhuhrJamaahOverride : (dhuhrHasJamaah ? "12:30" : null),
                    "12:15 PM", dhuhrEndD, dhuhrHasJamaah || dhuhrJamaahOverride != null ? "12:30 PM" : null));
            salats.put(salat("asr", "Asr", "15:20", "16:30", "15:45", "3:20 PM", "4:30 PM", "3:45 PM"));
            salats.put(salat("maghrib", "Maghrib", "17:31", "18:45", null, "5:31 PM", "6:45 PM", null));
            salats.put(salat("isha", "Isha", "19:00", "05:00", "19:45", "7:00 PM", "5:00 AM", "7:45 PM"));
        } else {
            salats.put(salat("fajr", "Fajr", "05:00", "06:15", "05:30", null, null, null));
            salats.put(salat("dhuhr", "Dhuhr", "12:15", dhuhrEnd,
                    dhuhrJamaahOverride != null ? dhuhrJamaahOverride : (dhuhrHasJamaah ? "12:30" : null),
                    null, null, null));
            salats.put(salat("asr", "Asr", "15:20", "16:30", "15:45", null, null, null));
            salats.put(salat("maghrib", "Maghrib", "17:31", "18:45", null, null, null, null));
            salats.put(salat("isha", "Isha", "19:00", "05:00", "19:45", null, null, null));
        }
        payload.put("salats", salats);
        JSONObject tf = withDisplays
                ? salat("fajr", "Fajr", "05:00", "06:15", "05:30", "5:00 AM", "6:15 AM", "5:30 AM")
                : salat("fajr", "Fajr", "05:00", "06:15", "05:30", null, null, null);
        payload.put("tomorrowFajr", tf);
        return payload;
    }

    private long at(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.NOVEMBER, 2, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private void assertRow(WidgetDataComposer.ComposedRow row, String name, String badge,
                           String heroLabel, String heroTime, String subLabel, String subTime) {
        assertEquals(name, row.name);
        assertEquals(badge, row.badge);
        assertEquals(heroLabel, row.heroLabel);
        assertEquals(heroTime, row.heroTime);
        assertEquals(subLabel, row.subLabel);
        assertEquals(subTime, row.subTime);
    }

    // --- tests -----------------------------------------------------------

    @Test
    public void midDhuhrWithJamaah() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(true, true, "13:45", null), at(13, 0));
        assertFalse(c.inGap);
        assertRow(c.current, "Dhuhr", "Current", "Jama'ah Time", "12:30 PM", "End", "1:45 PM");
        assertRow(c.next, "Asr", "Next", "Start", "3:20 PM", "Jama'ah", "3:45 PM");
    }

    @Test
    public void midDhuhrNoJamaah() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(13, 0));
        assertRow(c.current, "Dhuhr", "Current", "Start", "12:15 PM", "End", "1:45 PM");
        assertRow(c.next, "Asr", "Next", "Start", "3:20 PM", "Jama'ah", "3:45 PM");
    }

    @Test
    public void nextWithoutJamaahShowsEnd() throws JSONException {
        // asr active (has jamaah) -> next is maghrib (no jamaah) -> sub = End
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(16, 0));
        assertRow(c.current, "Asr", "Current", "Jama'ah Time", "3:45 PM", "End", "4:30 PM");
        assertRow(c.next, "Maghrib", "Next", "Start", "5:31 PM", "End", "6:45 PM");
    }

    @Test
    public void gapBetweenSalats() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(10, 0));
        assertTrue(c.inGap);
        assertEquals("No salat time is currently active.", c.current.name);
        assertRow(c.next, "Dhuhr", "Next", "Start", "12:15 PM", "End", "1:45 PM");
    }

    @Test
    public void gapAfterAsrKeepsNextMaghrib() throws JSONException {
        // fixture asr ends 16:30, maghrib starts 17:31
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(17, 0));
        assertTrue(c.inGap);
        assertEquals("No salat time is currently active.", c.current.name);
        assertRow(c.next, "Maghrib", "Next", "Start", "5:31 PM", "End", "6:45 PM");
    }

    @Test
    public void gapLabelFallsBackWhenPayloadOmitsKey() throws JSONException {
        JSONObject payload = v2Payload(false, true, "13:45", null);
        payload.getJSONObject("labels").remove("noFixedSalat");
        WidgetDataComposer.Composed c = WidgetDataComposer.compose(payload, at(10, 0));
        assertTrue(c.inGap);
        assertEquals("No salat time is currently active.", c.current.name);
        assertRow(c.next, "Dhuhr", "Next", "Start", "12:15 PM", "End", "1:45 PM");
    }

    @Test
    public void ishaWrapBeforeMidnight() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(20, 0));
        assertRow(c.current, "Isha", "Current", "Jama'ah Time", "7:45 PM", "End", "5:00 AM");
        assertRow(c.next, "Fajr", "Next", "Start", "5:00 AM", "Jama'ah", "5:30 AM");
    }

    @Test
    public void postMidnightIshaContinues() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(3, 0));
        assertRow(c.current, "Isha", "Current", "Jama'ah Time", "7:45 PM", "End", "5:00 AM");
        assertRow(c.next, "Fajr", "Next", "Start", "5:00 AM", "Jama'ah", "5:30 AM");
    }

    @Test
    public void postTomorrowFajrNextIsDhuhr() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(5, 30));
        assertFalse(c.inGap);
        assertRow(c.current, "Fajr", "Current", "Jama'ah Time", "5:30 AM", "End", "6:15 AM");
        assertRow(c.next, "Dhuhr", "Next", "Start", "12:15 PM", "End", "1:45 PM");
    }

    @Test
    public void gapAfterFajrBeforeDhuhr() throws JSONException {
        // fixture fajr ends 06:15, dhuhr starts 12:15
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", null), at(6, 15));
        assertTrue(c.inGap);
        assertRow(c.next, "Dhuhr", "Next", "Start", "12:15 PM", "End", "1:45 PM");
    }

    @Test
    public void emptyJamaahStringTreatedAsUnset() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "13:45", ""), at(13, 0));
        assertRow(c.current, "Dhuhr", "Current", "Start", "12:15 PM", "End", "1:45 PM");
    }

    @Test
    public void missingDisplayFallsBackToRaw() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, false, "13:45", null), at(13, 0));
        assertEquals("12:15", c.current.heroTime);
        assertEquals("13:45", c.current.subTime);
    }

    @Test
    public void missingEndDegrades() throws JSONException {
        WidgetDataComposer.Composed c =
                WidgetDataComposer.compose(v2Payload(false, true, "", null), at(13, 0));
        assertEquals("--:--", c.current.subTime);
    }

    @Test
    public void nullAndGarbageAreSafe() throws JSONException {
        assertFalse(WidgetDataComposer.isV2(null));
        assertNull(WidgetDataComposer.compose(null, at(13, 0)));
        assertNull(WidgetDataComposer.compose(new JSONObject(), at(13, 0)));
    }

    // --- suhoor/iftar header highlight ------------------------------------

    /** v2 fixture + user adjustments: suhoor 05:10 (fajr 05:00 +10), iftar 17:46 (maghrib 17:31 +15). */
    private JSONObject fastingPayload() throws JSONException {
        JSONObject p = v2Payload(false, true, "13:45", null);
        JSONObject display = new JSONObject();
        display.put("suhoorAdjustment", 10);
        display.put("iftarAdjustment", 15);
        p.put("display", display);
        return p;
    }

    @Test
    public void fastingWindowIsInclusiveAtSuhoorExclusiveAtIftar() throws JSONException {
        JSONObject p = fastingPayload();
        // Before suhoor -> suhoor chip highlighted (next fasting event).
        assertFalse(WidgetDataComposer.isFastingWindow(p, at(4, 59)));
        // Suhoor minute inclusive -> fasting window open, iftar highlighted.
        assertTrue(WidgetDataComposer.isFastingWindow(p, at(5, 10)));
        assertTrue(WidgetDataComposer.isFastingWindow(p, at(12, 0)));
        // Last minute of the window.
        assertTrue(WidgetDataComposer.isFastingWindow(p, at(17, 45)));
        // Iftar minute exclusive -> window over, suhoor highlighted again.
        assertFalse(WidgetDataComposer.isFastingWindow(p, at(17, 46)));
        // Evening after iftar.
        assertFalse(WidgetDataComposer.isFastingWindow(p, at(21, 0)));
    }

    @Test
    public void fastingHighlightDegradesSafely() throws JSONException {
        // Legacy v1 payload (no raw salats): null -> caller keeps static defaults.
        assertNull(WidgetDataComposer.isFastingWindow(new JSONObject(), at(12, 0)));
        // v2 payload without display adjustments: adjustments default to 0.
        JSONObject p = v2Payload(false, true, "13:45", null);
        assertTrue(WidgetDataComposer.isFastingWindow(p, at(8, 0)));   // suhoor 05:00..iftar 17:31
        assertFalse(WidgetDataComposer.isFastingWindow(p, at(18, 0)));
    }
}
