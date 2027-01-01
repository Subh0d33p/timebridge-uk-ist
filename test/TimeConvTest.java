import com.subhodeep.timebridge.TimeConv;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Plain-JVM tests for the conversion logic. Run with:
 *   javac -d /tmp/tc src/com/subhodeep/timebridge/TimeConv.java test/TimeConvTest.java
 *   java -cp /tmp/tc TimeConvTest
 * Exits non-zero if any check fails.
 */
public class TimeConvTest {

    private static int failures = 0;

    private static void check(String name, Object actual, Object expected) {
        boolean ok = expected.equals(actual);
        System.out.println((ok ? "PASS" : "FAIL") + "  " + name
                + "  ->  " + actual + (ok ? "" : "  (expected " + expected + ")"));
        if (!ok) {
            failures++;
        }
    }

    private static boolean allRowsOnGrid(Instant selected, ZoneId zone) {
        for (int i = 0; i < TimeConv.ROW_COUNT; i++) {
            int minute = TimeConv.rowInstant(selected, i)
                    .atZone(zone).getMinute();
            if (minute != 0 && minute != 30) {
                return false;
            }
        }
        return true;
    }

    private static Instant at(String localDateTime, ZoneId zone) {
        return LocalDateTime.parse(localDateTime).atZone(zone).toInstant();
    }

    public static void main(String[] args) {
        ZoneId london = TimeConv.LONDON;
        ZoneId kolkata = TimeConv.KOLKATA;

        // Winter (GMT): 12:00 London 15 Jan 2027 -> 17:30 IST, diff 5h30.
        Instant winterNoon = at("2027-01-15T12:00", london);
        TimeConv.Result r = TimeConv.convert(winterNoon, true);
        check("winter label", TimeConv.zoneLabel(london, winterNoon), "GMT");
        check("winter 12:00 London -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "5:30pm");
        check("winter diff minutes", TimeConv.diffMinutes(winterNoon), 330);
        check("winter diff text", TimeConv.diffText(winterNoon),
                "IST is 5h 30m ahead");

        // Summer (BST): 12:00 London 15 Jul 2027 -> 16:30 IST, diff 4h30.
        Instant summerNoon = at("2027-07-15T12:00", london);
        r = TimeConv.convert(summerNoon, true);
        check("summer label", TimeConv.zoneLabel(london, summerNoon), "BST");
        check("summer 12:00 London -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "4:30pm");
        check("summer diff minutes", TimeConv.diffMinutes(summerNoon), 270);
        check("summer diff text", TimeConv.diffText(summerNoon),
                "IST is 4h 30m ahead");

        // 9:00 London -> 14:30 IST winter / 13:30 IST summer.
        r = TimeConv.convert(at("2027-01-15T09:00", london), true);
        check("9am London winter -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "2:30pm");
        r = TimeConv.convert(at("2027-07-15T09:00", london), true);
        check("9am London summer -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "1:30pm");

        // Reverse: 23:00 IST winter -> 17:30 GMT, same calendar day.
        r = TimeConv.convert(at("2027-01-15T23:00", kolkata), false);
        check("11pm IST winter -> London",
                TimeConv.formatTime(r.target.toLocalTime()), "5:30pm");
        check("11pm IST day delta", r.dayDelta, 0L);

        // Crossing midnight, IST -> UK: 01:00 IST 16 Jan -> 19:30 GMT 15 Jan.
        r = TimeConv.convert(at("2027-01-16T01:00", kolkata), false);
        check("1am IST -> London time",
                TimeConv.formatTime(r.target.toLocalTime()), "7:30pm");
        check("1am IST day delta", r.dayDelta, -1L);
        check("day marker -1", TimeConv.dayMarker(r.dayDelta), "-1 day");

        // Crossing midnight, UK -> IST: 20:00 London 15 Jan -> 01:30 IST 16 Jan.
        r = TimeConv.convert(at("2027-01-15T20:00", london), true);
        check("8pm London -> IST time",
                TimeConv.formatTime(r.target.toLocalTime()), "1:30am");
        check("8pm London day delta", r.dayDelta, 1L);
        check("day marker +1", TimeConv.dayMarker(r.dayDelta), "+1 day");

        // Working-hours dot: Wed 13 Jan 2027 10:00 London = working;
        // Sat 16 Jan 10:00 = not; Wed 18:00 = not.
        check("working Wed 10am London",
                TimeConv.convert(at("2027-01-13T10:00", london), true)
                        .londonWorkingHours, true);
        check("working Sat 10am London",
                TimeConv.convert(at("2027-01-16T10:00", london), true)
                        .londonWorkingHours, false);
        check("working Wed 6pm London",
                TimeConv.convert(at("2027-01-13T18:00", london), true)
                        .londonWorkingHours, false);

        // Copy text, exact format.
        check("copy text winter 9am",
                TimeConv.copyText(at("2026-12-30T09:00", london), true),
                "9:00am London (GMT) = 2:30pm IST \u00B7 Wed 30 Dec");
        check("copy text summer 9am",
                TimeConv.copyText(at("2027-07-15T09:00", london), true),
                "9:00am London (BST) = 1:30pm IST \u00B7 Thu 15 Jul");

        // Stale selection rolls forward to today at the same local time.
        Instant now = at("2027-01-20T08:00", london);
        Instant stale = at("2027-01-15T09:00", london);
        check("normalize stale selection",
                TimeConv.normalizeSelected(stale, true, now),
                at("2027-01-20T09:00", london));

        // Default selection is 9:00am London today.
        check("default selection",
                TimeConv.defaultSelected(now), at("2027-01-20T09:00", london));


        // Minute precision (v1.1 wheels): exact minutes survive conversion.
        // 12:38 London winter (GMT) -> 18:08 IST.
        r = TimeConv.convert(at("2027-01-15T12:38", london), true);
        check("12:38 London winter -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "6:08pm");
        check("12:38 copy text",
                TimeConv.copyText(at("2027-01-15T12:38", london), true),
                "12:38pm London (GMT) = 6:08pm IST \u00B7 Fri 15 Jan");
        // 21:19 IST winter -> 15:49 London.
        r = TimeConv.convert(at("2027-01-15T21:19", kolkata), false);
        check("21:19 IST winter -> London",
                TimeConv.formatTime(r.target.toLocalTime()), "3:49pm");
        check("21:19 IST day delta", r.dayDelta, 0L);
        // BST minute precision: 12:38 London summer -> 17:08 IST.
        r = TimeConv.convert(at("2027-07-15T12:38", london), true);
        check("12:38 London summer -> IST",
                TimeConv.formatTime(r.target.toLocalTime()), "5:08pm");
        // 21:19 IST summer -> 16:49 London (BST).
        r = TimeConv.convert(at("2027-07-15T21:19", kolkata), false);
        check("21:19 IST summer -> London",
                TimeConv.formatTime(r.target.toLocalTime()), "4:49pm");
        // Widget rows sit on the half-hour grid (Roy, v1.1.4): an exact
        // app selection of 12:38 centres the widget on 12:30, rows
        // 12:00 / 12:30 / 13:00 UK = 5:30 / 6:00 / 6:30pm IST winter.
        java.time.Instant sel1238 = at("2027-01-15T12:38", london);
        check("snap 12:38 -> 12:30",
                TimeConv.snapToHalfHour(sel1238),
                at("2027-01-15T12:30", london));
        check("snap 6:11 -> 6:00",
                TimeConv.snapToHalfHour(at("2026-12-31T06:11", london)),
                at("2026-12-31T06:00", london));
        check("snap 6:16 -> 6:30",
                TimeConv.snapToHalfHour(at("2026-12-31T06:16", london)),
                at("2026-12-31T06:30", london));
        check("snap 5:40 -> 5:30",
                TimeConv.snapToHalfHour(at("2026-12-31T17:40", london)),
                at("2026-12-31T17:30", london));
        check("snap tie 6:15 -> 6:30 (up)",
                TimeConv.snapToHalfHour(at("2026-12-31T06:15", london)),
                at("2026-12-31T06:30", london));
        check("snap on-grid 7:30 stays",
                TimeConv.snapToHalfHour(at("2026-12-31T07:30", london)),
                at("2026-12-31T07:30", london));
        // BST: grid is still :00/:30 UK, :30/:00 IST.
        check("snap BST 12:38 -> 12:30 UK",
                TimeConv.formatTime(TimeConv.snapToHalfHour(
                        at("2027-07-15T12:38", london))
                        .atZone(london).toLocalTime()), "12:30pm");
        check("snap BST IST on :00",
                TimeConv.formatTime(TimeConv.snapToHalfHour(
                        at("2027-07-15T12:38", london))
                        .atZone(kolkata).toLocalTime()), "5:00pm");

        // Widget pair-list rows: 144 rows over 3 days, centre = snapped
        // selection, always :00/:30 UK, each row a matched UK/IST pair.
        check("row count spans 3 days", TimeConv.ROW_COUNT, 144);
        check("centre row is snapped selection",
                TimeConv.rowInstant(sel1238, TimeConv.SELECTED_ROW_INDEX),
                at("2027-01-15T12:30", london));
        check("row above centre on grid (UK)",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel1238, TimeConv.SELECTED_ROW_INDEX - 1)
                        .atZone(london).toLocalTime()), "12:00pm");
        check("row below centre IST matches",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel1238, TimeConv.SELECTED_ROW_INDEX + 1)
                        .atZone(kolkata).toLocalTime()), "6:30pm");
        check("every row UK minute is 00 or 30",
                allRowsOnGrid(sel1238, london), true);
        check("first row is 36h before snapped selection",
                TimeConv.rowInstant(sel1238, 0),
                at("2027-01-15T12:30", london).minusSeconds(36 * 3600L));
        check("last row is 35.5h after snapped selection",
                TimeConv.rowInstant(sel1238, TimeConv.ROW_COUNT - 1),
                at("2027-01-15T12:30", london)
                        .plusSeconds(35 * 3600L + 1800L));
        // Tapping a widget row selects that half-hour pair exactly:
        // row above centre of a 5:40pm selection is 5:00pm UK.
        check("tap row above gives exact half hour",
                TimeConv.rowInstant(at("2026-12-31T17:40", london),
                        TimeConv.SELECTED_ROW_INDEX - 1),
                at("2026-12-31T17:00", london));
        // A late-evening row carries the +1 day marker on the IST side.
        java.time.Instant rowEvening = TimeConv.rowInstant(
                at("2027-01-15T20:00", london), TimeConv.SELECTED_ROW_INDEX);
        check("evening row IST time",
                TimeConv.formatTime(rowEvening.atZone(kolkata).toLocalTime()),
                "1:30am");
        check("evening row day delta",
                java.time.temporal.ChronoUnit.DAYS.between(
                        rowEvening.atZone(london).toLocalDate(),
                        rowEvening.atZone(kolkata).toLocalDate()), 1L);
        // Yesterday selections survive normalisation (list browsing);
        // only stale selections older than yesterday roll to today.
        check("yesterday selection kept",
                TimeConv.normalizeSelected(
                        at("2027-01-19T23:30", london), true, now),
                at("2027-01-19T23:30", london));

        // App->widget sync: app selection 6:11am London (exact minutes
        // kept in the app) centres the widget on the nearest half hour:
        // rows 5:30 / 6:00 / 6:30 UK = 11:00 / 11:30 / 12:00 IST.
        java.time.Instant sel611 = at("2026-12-31T06:11", london);
        check("sync row above UK",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel611, TimeConv.FIRST_VISIBLE_ROW_INDEX)
                        .atZone(london).toLocalTime()), "5:30am");
        check("sync middle row UK",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel611, TimeConv.SELECTED_ROW_INDEX)
                        .atZone(london).toLocalTime()), "6:00am");
        check("sync row below UK",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel611, TimeConv.SELECTED_ROW_INDEX + 1)
                        .atZone(london).toLocalTime()), "6:30am");
        check("sync middle row IST",
                TimeConv.formatTime(TimeConv.rowInstant(
                        sel611, TimeConv.SELECTED_ROW_INDEX)
                        .atZone(kolkata).toLocalTime()), "11:30am");
        // Centring index math: exactly 3 visible rows, selected in the
        // middle, scroll steps straddle the selection.
        check("visible rows", TimeConv.VISIBLE_ROWS, 3);
        check("first visible is selected-1",
                TimeConv.FIRST_VISIBLE_ROW_INDEX,
                TimeConv.SELECTED_ROW_INDEX - 1);
        check("center step1 above selection",
                TimeConv.CENTER_STEP1_INDEX,
                TimeConv.SELECTED_ROW_INDEX - 2);
        check("center step2 below selection",
                TimeConv.CENTER_STEP2_INDEX,
                TimeConv.SELECTED_ROW_INDEX + 1);

        System.out.println(failures == 0
                ? "ALL TESTS PASSED" : failures + " TEST(S) FAILED");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
