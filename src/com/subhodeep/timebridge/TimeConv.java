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

    private TimeConv() {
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
     * If the stored selection's source-zone date is in the past, roll it
     * forward to the same local time today (so the widget never shows a
     * stale date from days ago). Future selections are kept as-is.
     */
    public static Instant normalizeSelected(Instant selected, boolean ukToIst,
                                            Instant now) {
        ZoneId sourceZone = ukToIst ? LONDON : KOLKATA;
        ZonedDateTime sel = selected.atZone(sourceZone);
        LocalDate today = now.atZone(sourceZone).toLocalDate();
        if (sel.toLocalDate().isBefore(today)) {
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
