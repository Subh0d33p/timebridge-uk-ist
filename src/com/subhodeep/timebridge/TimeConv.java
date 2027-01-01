package com.subhodeep.timebridge;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Pure UK (GMT/BST) <-> IST conversion logic. No Android dependencies,
 * so it can be unit-tested on a plain JVM (see test/TimeConvTest.java).
 *
 * Everything is computed from the Europe/London and Asia/Kolkata zone
 * rules for the actual date involved - never from a hardcoded offset -
 * so the GMT/BST switch is automatic.
 */
public final class TimeConv {

    public static final ZoneId LONDON = ZoneId.of("Europe/London");
    public static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK);

    /** Widget pair-list: one row every 30 minutes, 144 rows (3 days). */
    public static final int ROW_STEP_MINUTES = 30;
    public static final int ROW_COUNT = 144;
    /** Index of the selected row; the list is centred on the selection. */
    public static final int SELECTED_ROW_INDEX = ROW_COUNT / 2;
    /** Rows visible in the widget list: previous / selected / next. */
    public static final int VISIBLE_ROWS = 3;
    /** First visible row when the selected pair is the middle row. */
    public static final int FIRST_VISIBLE_ROW_INDEX =
            SELECTED_ROW_INDEX - VISIBLE_ROWS / 2;
    /**
     * Centring scroll targets (see WidgetProvider): first scroll to
     * {@code CENTER_STEP1_INDEX} (above the selection), then to
     * {@code CENTER_STEP2_INDEX} (below it). RemoteViews
     * setScrollPosition is smoothScrollToPosition, which stops as soon
     * as the target is barely visible: approaching step 2 from above
     * lands it on the bottom row, which puts the selected row in the
     * middle of the 3 visible rows.
     */
    public static final int CENTER_STEP1_INDEX = SELECTED_ROW_INDEX - 2;
    public static final int CENTER_STEP2_INDEX = SELECTED_ROW_INDEX + 1;

    private TimeConv() {
    }

    /**
     * Snap an instant to the nearest half hour (ties round up). London's
     * offset is always a whole number of hours, so snapping on the epoch
     * grid gives UK times on :00/:30 and IST times on :30/:00 in both
     * GMT and BST. E.g. 6:11 -&gt; 6:00, 6:16 -&gt; 6:30, 5:40 -&gt; 5:30.
     */
    public static Instant snapToHalfHour(Instant instant) {
        long stepSeconds = ROW_STEP_MINUTES * 60L;
        long snapped = Math.floorDiv(
                instant.getEpochSecond() + stepSeconds / 2, stepSeconds)
                * stepSeconds;
        return Instant.ofEpochSecond(snapped);
    }

    /**
     * Instant shown on widget row {@code index}. Rows always sit on the
     * half-hour grid (:00/:30 UK), centred on the selection snapped to
     * the nearest half hour — the app keeps exact minutes (12:38), and
     * the widget centres on 12:30 without changing the app's selection.
     * Tapping a widget row selects that half-hour pair exactly. Each
     * row is one instant, so UK and IST times on a row always match.
     */
    public static Instant rowInstant(Instant selected, int index) {
        long steps = (long) index - SELECTED_ROW_INDEX;
        return snapToHalfHour(selected)
                .plusSeconds(steps * ROW_STEP_MINUTES * 60L);
    }

    /** Result of converting one selected instant in a chosen direction. */
    public static final class Result {
        public final ZonedDateTime source;
        public final ZonedDateTime target;
        /** Target calendar date minus source calendar date, in days. */
        public final long dayDelta;
        /** True when the London time is 9am-5pm, Monday to Friday. */
        public final boolean londonWorkingHours;

        Result(ZonedDateTime source, ZonedDateTime target, long dayDelta,
               boolean londonWorkingHours) {
            this.source = source;
            this.target = target;
            this.dayDelta = dayDelta;
            this.londonWorkingHours = londonWorkingHours;
        }
    }

    /** "GMT" or "BST" for London at that instant; "IST" for Kolkata. */
    public static String zoneLabel(ZoneId zone, Instant instant) {
        if (KOLKATA.equals(zone)) {
            return "IST";
        }
        return LONDON.getRules().isDaylightSavings(instant) ? "BST" : "GMT";
    }

    /** How far IST is ahead of London time at that instant, in minutes. */
    public static int diffMinutes(Instant instant) {
        int london = LONDON.getRules().getOffset(instant).getTotalSeconds();
        int kolkata = KOLKATA.getRules().getOffset(instant).getTotalSeconds();
        return (kolkata - london) / 60;
    }

    /** e.g. "IST is 5h 30m ahead" in winter, "IST is 4h 30m ahead" in BST. */
    public static String diffText(Instant instant) {
        int diff = diffMinutes(instant);
        int abs = Math.abs(diff);
        String amount = (abs / 60) + "h " + String.format(Locale.US, "%02dm", abs % 60);
        return diff >= 0
                ? "IST is " + amount + " ahead"
                : "IST is " + amount + " behind";
    }

    /** 9am-5pm Monday-Friday in London. 5:00pm itself counts as outside. */
    public static boolean isLondonWorkingHours(ZonedDateTime londonTime) {
        DayOfWeek day = londonTime.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return false;
        }
        int hour = londonTime.getHour();
        return hour >= 9 && hour < 17;
    }

    /**
     * Convert the selected instant. When ukToIst is true the selected time
     * is read as London time and converted to IST, and vice versa.
     */
    public static Result convert(Instant selected, boolean ukToIst) {
        ZoneId sourceZone = ukToIst ? LONDON : KOLKATA;
        ZoneId targetZone = ukToIst ? KOLKATA : LONDON;
        ZonedDateTime source = selected.atZone(sourceZone);
        ZonedDateTime target = selected.atZone(targetZone);
        long dayDelta = ChronoUnit.DAYS.between(
                source.toLocalDate(), target.toLocalDate());
        boolean working = isLondonWorkingHours(selected.atZone(LONDON));
        return new Result(source, target, dayDelta, working);
    }

    /** Default selection: 9:00am London today. */
    public static Instant defaultSelected(Instant now) {
        LocalDate todayLondon = now.atZone(LONDON).toLocalDate();
        return todayLondon.atTime(9, 0).atZone(LONDON).toInstant();
    }

    /**
     * If the stored selection is stale (before yesterday in the source
     * zone), roll it forward to the same local time today, so the widget
     * never shows a date from days ago. Yesterday/today/future selections
     * are kept as-is, so browsing the widget list into yesterday (or
     * tapping an early-morning row) is not yanked back to today.
     */
    public static Instant normalizeSelected(Instant selected, boolean ukToIst,
                                            Instant now) {
        ZoneId sourceZone = ukToIst ? LONDON : KOLKATA;
        ZonedDateTime sel = selected.atZone(sourceZone);
        LocalDate today = now.atZone(sourceZone).toLocalDate();
        if (sel.toLocalDate().isBefore(today.minusDays(1))) {
            return today.atTime(sel.toLocalTime()).atZone(sourceZone).toInstant();
        }
        return selected;
    }

    /** "9:00am", "2:30pm", "12:05pm". */
    public static String formatTime(LocalTime time) {
        int hour = time.getHour();
        String suffix = hour < 12 ? "am" : "pm";
        int hour12 = hour % 12;
        if (hour12 == 0) {
            hour12 = 12;
        }
        return hour12 + ":"
                + String.format(Locale.US, "%02d", time.getMinute()) + suffix;
    }

    /** "Wed 30 Dec". */
    public static String formatDate(LocalDate date) {
        return DATE_FMT.format(date);
    }

    /** "+1 day" / "-1 day" marker, or "" when both sides share a date. */
    public static String dayMarker(long dayDelta) {
        if (dayDelta == 0) {
            return "";
        }
        return (dayDelta > 0 ? "+" : "") + dayDelta
                + (Math.abs(dayDelta) == 1 ? " day" : " days");
    }

    private static String describe(ZonedDateTime time, boolean londonSide) {
        if (londonSide) {
            return formatTime(time.toLocalTime()) + " London ("
                    + zoneLabel(LONDON, time.toInstant()) + ")";
        }
        return formatTime(time.toLocalTime()) + " IST";
    }

    /**
     * Shareable one-liner, e.g.
     * "9:00am London (GMT) = 2:30pm IST - Wed 30 Dec" (with a middle dot).
     * When the two sides fall on different dates both dates are shown.
     */
    public static String copyText(Instant selected, boolean ukToIst) {
        Result r = convert(selected, ukToIst);
        String text = describe(r.source, ukToIst) + " = "
                + describe(r.target, !ukToIst);
        if (r.dayDelta == 0) {
            text += " \u00B7 " + formatDate(r.source.toLocalDate());
        } else {
            text += " \u00B7 " + formatDate(r.source.toLocalDate())
                    + " \u2192 " + formatDate(r.target.toLocalDate());
        }
        return text;
    }
}
