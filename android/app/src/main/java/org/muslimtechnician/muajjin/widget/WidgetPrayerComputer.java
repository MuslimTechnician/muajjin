package org.muslimtechnician.muajjin.widget;

import com.batoulapps.adhan.CalculationMethod;
import com.batoulapps.adhan.CalculationParameters;
import com.batoulapps.adhan.Coordinates;
import com.batoulapps.adhan.Madhab;
import com.batoulapps.adhan.PrayerTimes;
import com.batoulapps.adhan.data.DateComponents;
import com.batoulapps.adhan.data.TimeComponents;
import com.batoulapps.adhan.internal.SolarTime;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Recomputes the widget payload's raw prayer times natively with adhan, so
 * the widget stays correct at midnight rollovers, timezone changes and clock
 * changes without opening the app.
 *
 * Mirrors src/services/prayer-times-local.ts (same adhan algorithm family)
 * and the display formatting of src/utils/time-utils.ts (12/24h, AM/PM
 * labels, optional Bangla digits). Payloads without a "compute" snapshot
 * (legacy v2) pass through untouched, returning null.
 */
public final class WidgetPrayerComputer {
    private WidgetPrayerComputer() {}

    private static final char[] BN_DIGITS = {'০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯'};

    /**
     * Recomputes raw salat times, display strings, suhoor/iftar and
     * transition timestamps for the date containing nowMillis. Labels,
     * names, city, hijri date and user jamaah values are preserved.
     *
     * @return the same payload with fresh times, or null when the payload
     *         predates the compute snapshot (caller keeps the old render).
     */
    public static JSONObject recompute(JSONObject payload, long nowMillis) {
        try {
            JSONObject compute = payload.optJSONObject("compute");
            JSONObject display = payload.optJSONObject("display");
            if (compute == null || display == null) {
                return null;
            }

            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(nowMillis);
            DateComponents today = new DateComponents(
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH));

            Calendar tomorrow = (Calendar) cal.clone();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            DateComponents tomorrowComponents = new DateComponents(
                    tomorrow.get(Calendar.YEAR),
                    tomorrow.get(Calendar.MONTH) + 1,
                    tomorrow.get(Calendar.DAY_OF_MONTH));

            Coordinates coordinates = new Coordinates(
                    compute.optDouble("latitude", 21.3891),
                    compute.optDouble("longitude", 39.8579));
            CalculationParameters params =
                    parametersFor(compute.optInt("method", 1));
            params.madhab = compute.optInt("madhab", 0) == 1
                    ? Madhab.HANAFI
                    : Madhab.SHAFI;

            PrayerTimes times =
                    new PrayerTimes(coordinates, today, params);
            PrayerTimes tomorrowTimes =
                    new PrayerTimes(coordinates, tomorrowComponents, params);

            long fajr = times.fajr.getTime();
            long shuruq = times.sunrise.getTime();
            long dhuhr = times.dhuhr.getTime();
            long asr = times.asr.getTime();
            long ghurub = times.maghrib.getTime();
            long isha = times.isha.getTime();

            // Tehran (method 7): adhan-js also applies the method's 4.5°
            // maghrib angle (angle-based maghrib when it lands between
            // sunset and isha). adhan-java has no Tehran, so reproduce it
            // here or Maghrib/iftar would be ~18 min early vs the app.
            if (compute.optInt("method", 1) == 7) {
                SolarTime solarTime = new SolarTime(today, coordinates);
                TimeComponents angleMaghrib =
                        TimeComponents.fromDouble(solarTime.hourAngle(-4.5, true));
                if (angleMaghrib != null) {
                    long angleEpoch = roundedMinute(angleMaghrib.dateComponents(today).getTime());
                    if (ghurub < angleEpoch && isha > angleEpoch) {
                        ghurub = angleEpoch;
                    }
                }
            }
            long maghrib = ghurub;
            long tomorrowFajr = tomorrowTimes.fajr.getTime();

            // Raw 24h values ("HH:MM"), exactly what the TS side pushes.
            String fajrRaw = rawClock(fajr);
            String shuruqRaw = rawClock(shuruq);
            String dhuhrRaw = rawClock(dhuhr);
            String asrRaw = rawClock(asr);
            String ghurubRaw = rawClock(ghurub);
            String maghribRaw = rawClock(maghrib);
            String ishaRaw = rawClock(isha);
            String tomorrowFajrRaw = rawClock(tomorrowFajr);

            String[][] raw = {
                    {fajrRaw, shuruqRaw},
                    {dhuhrRaw, asrRaw},
                    {asrRaw, ghurubRaw},
                    {maghribRaw, ishaRaw},
                    {ishaRaw, tomorrowFajrRaw},
            };
            long[][] epochs = {
                    {fajr, shuruq},
                    {dhuhr, asr},
                    {asr, ghurub},
                    {maghrib, isha},
                    {isha, tomorrowFajr},
            };

            JSONArray salats = payload.getJSONArray("salats");
            for (int i = 0; i < salats.length() && i < raw.length; i++) {
                JSONObject salat = salats.getJSONObject(i);
                salat.put("start", raw[i][0]);
                salat.put("end", raw[i][1]);
                salat.put("startDisplay", formatDisplay(raw[i][0], display));
                // The app's table renders each period as ending one minute
                // BEFORE the next salat starts (inclusive last minute), so
                // mirror that here or every End would read +1 vs the app.
                salat.put("endDisplay", formatDisplay(shiftMinutes(raw[i][1], -1), display));
                String jamaah = WidgetTimes.rawValue(salat, "jamaah");
                if (!jamaah.isEmpty()) {
                    salat.put("jamaahDisplay", formatDisplay(jamaah, display));
                }
            }

            JSONObject tomorrowFajrObject = payload.optJSONObject("tomorrowFajr");
            if (tomorrowFajrObject != null) {
                tomorrowFajrObject.put("start", tomorrowFajrRaw);
                tomorrowFajrObject.put("end", rawClock(tomorrowTimes.sunrise.getTime()));
                tomorrowFajrObject.put("startDisplay",
                        formatDisplay(tomorrowFajrRaw, display));
                tomorrowFajrObject.put("endDisplay",
                        formatDisplay(shiftMinutes(
                                rawClock(tomorrowTimes.sunrise.getTime()), -1), display));
            }

            // Suhoor/Iftar follow Fajr/Maghrib with the user's minute shifts.
            int suhoorAdjustment = display.optInt("suhoorAdjustment", 0);
            int iftarAdjustment = display.optInt("iftarAdjustment", 0);
            JSONObject labels = payload.optJSONObject("labels");
            String suhoorLabel = labels != null ? labels.optString("suhoor", "") : "";
            String iftarLabel = labels != null ? labels.optString("iftar", "") : "";
            payload.put("suhoor", (suhoorLabel.isEmpty() ? "" : suhoorLabel + " ")
                    + formatDisplay(shiftMinutes(fajrRaw, suhoorAdjustment), display));
            payload.put("iftar", (iftarLabel.isEmpty() ? "" : iftarLabel + " ")
                    + formatDisplay(shiftMinutes(maghribRaw, iftarAdjustment), display));

            // Transition alarm instants: 7 today + tomorrow's Fajr + the next
            // local midnight, ascending. Midnight is needed because when the
            // hijri date flips at midnight (not Maghrib) no salat transition
            // may fire until Fajr, leaving a stale hijri header for hours.
            JSONArray transitions = new JSONArray();
            transitions.put(fajr);
            transitions.put(shuruq);
            transitions.put(dhuhr);
            transitions.put(asr);
            transitions.put(ghurub);
            transitions.put(maghrib);
            transitions.put(isha);
            transitions.put(tomorrowFajr);
            Calendar nextMidnight = (Calendar) cal.clone();
            nextMidnight.add(Calendar.DAY_OF_YEAR, 1);
            nextMidnight.set(Calendar.HOUR_OF_DAY, 0);
            nextMidnight.set(Calendar.MINUTE, 0);
            nextMidnight.set(Calendar.SECOND, 0);
            nextMidnight.set(Calendar.MILLISECOND, 0);
            transitions.put(nextMidnight.getTimeInMillis());
            sortLongs(transitions);
            payload.put("transitionTimestamps", transitions);

            // Hijri header (JDK HijrahDate = same Umm al-Qura table as the
            // app's @umalqura/core, verified value-for-value).
            payload.put("hijriDate", hijriDateString(compute, display, cal, maghrib));

            return payload;
        } catch (Exception e) {
            // Never crash a widget tick; the caller keeps the stale render.
            return null;
        }
    }

    /** App method id -> adhan parameters. Tehran (7) is absent from
     * adhan-java and is reproduced with its published angles (17.7 / 14). */
    private static CalculationParameters parametersFor(int methodId) {
        switch (methodId) {
            case 1: return CalculationMethod.KARACHI.getParameters();
            case 2: return CalculationMethod.NORTH_AMERICA.getParameters();
            case 3: return CalculationMethod.MUSLIM_WORLD_LEAGUE.getParameters();
            case 4: return CalculationMethod.UMM_AL_QURA.getParameters();
            case 5: return CalculationMethod.EGYPTIAN.getParameters();
            case 7: return new CalculationParameters(17.7, 14.0);
            case 8: return CalculationMethod.DUBAI.getParameters();
            case 9: return CalculationMethod.KUWAIT.getParameters();
            case 10: return CalculationMethod.QATAR.getParameters();
            case 11: return CalculationMethod.SINGAPORE.getParameters();
            case 12:
            case 15: return CalculationMethod.MOON_SIGHTING_COMMITTEE.getParameters();
            default: return CalculationMethod.KARACHI.getParameters();
        }
    }

    /** "HH:MM" in the device timezone. */
    private static String rawClock(long epochMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(epochMillis);
        return String.format(Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /**
     * Both adhan implementations round to the NEAREST minute with a
     * seconds >= 30 tiebreak; reproduce that for values computed outside
     * PrayerTimes (Tehran's angle-based Maghrib).
     */
    private static long roundedMinute(long epochMillis) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(epochMillis);
        int seconds = utc.get(Calendar.SECOND);
        return epochMillis - seconds * 1000L + (seconds >= 30 ? 60000L : 0);
    }

    /** Mirrors time-utils.ts formatTime: 24h padded, 12h with labels. */
    private static String formatDisplay(String hhmm, JSONObject display) {
        int minutes = WidgetTimes.parseMinutes(hhmm);
        if (minutes < 0) return "--:--";
        int h = minutes / 60;
        int m = minutes % 60;
        String timeText;
        if ("24h".equals(display.optString("timeFormat", "24h"))) {
            timeText = String.format(Locale.US, "%02d:%02d", h, m);
        } else {
            String ampm = h >= 12
                    ? display.optString("pmLabel", "PM")
                    : display.optString("amLabel", "AM");
            int hours12 = h % 12 == 0 ? 12 : h % 12;
            timeText = hours12 + String.format(Locale.US, ":%02d", m) + " " + ampm;
        }
        return display.optBoolean("bnDigits", false)
                ? toBanglaDigits(timeText)
                : timeText;
    }

    private static String shiftMinutes(String hhmm, int adjustment) {
        int minutes = WidgetTimes.parseMinutes(hhmm);
        if (minutes < 0) return "--:--";
        int shifted = ((minutes + adjustment) % 1440 + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", shifted / 60, shifted % 60);
    }

    private static String toBanglaDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            sb.append(ch >= '0' && ch <= '9' ? BN_DIGITS[ch - '0'] : ch);
        }
        return sb.toString();
    }

    private static final String[] HIJRI_MONTHS = {
            "Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani",
            "Jumada al-Ula", "Jumada al-Akhirah", "Rajab", "Sha'ban",
            "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
    };

    /** Mirrors hijri-utils.ts: Umm al-Qura conversion with the optional
     * day shift at Maghrib and the user's day adjustment. The Maghrib
     * comparison uses wall-clock minutes (not epochs) — that is what the
     * TS side does, so the widget must not flip at a different moment
     * when the device timezone differs from the location's timezone. */
    private static String hijriDateString(JSONObject compute, JSONObject display,
                                          Calendar now, long maghribEpoch) {
        LocalDate gregorian = LocalDate.of(now.get(Calendar.YEAR),
                now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        if (compute.optBoolean("hijriChangeAtMaghrib", false)) {
            int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            int maghribMin = WidgetTimes.parseMinutes(rawClock(maghribEpoch));
            if (maghribMin >= 0 && nowMin >= maghribMin) {
                gregorian = gregorian.plusDays(1);
            }
        }
        int adjustment = compute.optInt("hijriAdjustment", 0);
        if (adjustment != 0) {
            gregorian = gregorian.plusDays(adjustment);
        }
        HijrahDate hijri = HijrahDate.from(gregorian);
        // hijri-utils.ts zero-pads the day (String(hd).padStart(2, '0'));
        // keep the same format or the header flips "09" -> "9" at every
        // native recompute.
        String text = String.format(Locale.US, "%02d %s %d",
                hijri.get(ChronoField.DAY_OF_MONTH),
                HIJRI_MONTHS[hijri.get(ChronoField.MONTH_OF_YEAR) - 1],
                hijri.get(ChronoField.YEAR));
        return display.optBoolean("bnDigits", false)
                ? toBanglaDigits(text)
                : text;
    }

    private static void sortLongs(JSONArray array) throws org.json.JSONException {
        int n = array.length();
        for (int i = 1; i < n; i++) {
            long key = array.optLong(i);
            int j = i - 1;
            while (j >= 0 && array.optLong(j) > key) {
                array.put(j + 1, array.optLong(j));
                j--;
            }
            array.put(j + 1, key);
        }
    }
}
