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

        System.out.println(failures == 0
                ? "ALL TESTS PASSED" : failures + " TEST(S) FAILED");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
