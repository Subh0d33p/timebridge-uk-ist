# TimeBridge — UK ⇄ IST

An Android homescreen widget for converting between UK time (GMT/BST)
and IST, built for anyone in India who works with UK clients and is
tired of doing the maths. It handles the BST/GMT switch automatically,
so the difference is 4h 30m in summer and 5h 30m in winter without you
thinking about it. The two clocks are labelled London and Kolkata —
the `Europe/London` and `Asia/Kolkata` zones they track.

Originally built for a CMF Phone 1 (Nothing OS 4.1, Android 16), but
it's a plain Android app widget — it works on any Android 8+ phone,
no Play Store and no account needed. Not affiliated with Nothing.

- **Package:** `com.subhodeep.timebridge`
- **Version:** 1.1.4
- **minSdk 26, targetSdk 35** (runs on Android 16; edge-to-edge insets
  handled in the main activity)
- **Permissions:** none. No network, no analytics.
- **Signing:** debug key, generated locally by `build.sh` on first run
  (`debug.keystore`, gitignored — never committed), so your rebuilt
  versions install over the top of each other. Personal use only —
  a debug key must never be used for a Play Store release.

## What it does

Widget (4×3 by default, resizable, black/white with a red accent):

- Upper half: live **London** clock with automatic **GMT/BST** label and
  date, and live **Kolkata (IST)** clock with date. The clocks are
  `TextClock` views pinned to `Europe/London` / `Asia/Kolkata`, so they
  tick every minute by themselves. Below them, a difference line —
  "IST is 5h 30m ahead" in winter, "4h 30m" during BST, always computed
  from the zone rules for the actual date, never hardcoded — and a dot
  that's green when the selected London time is 9am–5pm Mon–Fri.
- Lower half: **one scrollable list of matched pairs** — UK on the
  left, IST on the right, split like the clocks above, one row every
  30 minutes over 3 days. Exactly 3 rows are visible (fixed list
  height, however tall the widget is resized) and the
  **highlighted middle row is the selected pair**; because each row is
  a single instant, the side-by-side times always match. **Swipe up or
  down to scroll** through times; **tap a row** to select it and it
  re-centres as the middle row. A **(+1 day) / (-1 day)** marker
  appears on the IST time when the calendar day differs. Rows always
  sit on the half-hour grid (**7:00 / 7:30 / 8:00** UK, :30/:00 IST):
  an exact app selection like 12:38 centres the widget on the nearest
  half hour (12:30) without changing the app's exact time, and tapping
  a widget row selects that half-hour pair exactly. The selected row
  is a subtle dark band with white text — no coloured outline.
  Selection persists across reboots. Resizing the widget taller adds
  breathing room around the list, never more rows.
- Tapping the clocks at the top opens the app.

App screen:

- The same live clocks up top, then two side-by-side **vertical minute
  wheels** (UK left, IST right). Scroll either wheel — the other
  follows live to the corresponding time. Wheels snap to **1 minute**
  (so 12:38 or 21:19 is easy), fling to jump hours, and give a
  **haptic tick per minute** crossed, stronger at :00 and :30.
  Haptics use `performHapticFeedback`, so the app still needs **zero
  permissions**.
- Tap a wheel's centre time to **type an exact time**; the
  **:00 / :15 / :30 / :45** chips set the minute of the side you last
  touched.
- **Copy as text**, e.g. `9:00am London (GMT) = 2:30pm IST · Wed 30 Dec`.
- App and widget share one selected time: the app keeps exact
  minutes, the widget shows the nearest half-hour pair; tapping a
  widget row sets both to that half hour.

Labels refresh on widget updates and an inexact ~1-minute alarm (no
exact-alarm permission; Android may batch it, which is fine since
that text changes rarely). The per-minute refresh never reloads or
re-centres the list, so it cannot interrupt scrolling.

## Install

Download `timebridge-uk-ist.apk` from the GitHub Releases page
(or build it yourself, below), then:

1. Copy `timebridge-uk-ist.apk` to the phone (or download it there)
   and tap it.
2. If Android asks, allow **Install unknown apps** for the app you
   opened it from (Files/browser), then tap **Install**. Play Protect
   may warn about an unknown developer because it's debug-signed —
   choose **More details → Install anyway** if that appears.
3. Add the widget: long-press an empty area of the homescreen →
   **Widgets** → find **TimeBridge — UK ⇄ IST** → drag it onto the
   homescreen. Resize by long-pressing the placed widget if you want
   it bigger.

To update later, install a newer APK over the top (same debug key, so
your converter selection is kept). To remove it, uninstall like any
app; the widget goes with it.

## Rebuild

Pure Java, no Gradle/Kotlin/AndroidX. The build is
`aapt2 → javac → d8 → zipalign → apksigner`, driven by `build.sh`,
which also runs the conversion tests first and fails if any break.

Toolchain expected at `~/workspace/android-toolchain` (override with
`ANDROID_TOOLCHAIN=/path`):

```
android-toolchain/
  jdk/                                   # Temurin JDK 17
  sdk/platforms/android-35/android.jar
  sdk/build-tools/35.0.0/{aapt2,d8,zipalign,apksigner}
```

It was set up by downloading the JDK from Adoptium and the platform /
build-tools zips directly from `dl.google.com/android/repository/`
(`platform-35_r02.zip`, `build-tools_r35_linux.zip`) and unzipping them
into that layout — no sdkmanager needed.

```bash
./build.sh            # tests + build -> ~/workspace/your_files/timebridge-uk-ist.apk
./build.sh out.apk    # ...or to a path you choose
```

## Tests

`test/TimeConvTest.java` is a plain-JVM test of the conversion logic
(`src/.../TimeConv.java` has no Android dependencies). It covers
winter/summer offsets and labels, 9am conversions both seasons,
IST → UK, midnight crossings with day markers, working-hours dot,
copy-text format, stale-selection rollover, minute-precision
conversions (12:38 London, 21:19 IST, both seasons), and the
widget pair-list row math (144 rows / 3 days, centre = selection
snapped to the half-hour grid, day marker):

```bash
javac -encoding UTF-8 -d /tmp/tc \
  src/com/subhodeep/timebridge/TimeConv.java test/TimeConvTest.java
java -cp /tmp/tc TimeConvTest
```

## Source layout

```
AndroidManifest.xml
build.sh
res/                        layouts, drawables, widget info, adaptive icon
src/com/subhodeep/timebridge/
  TimeConv.java             pure conversion logic (testable on JVM)
  State.java                SharedPreferences state shared by widget + app
  WidgetProvider.java       AppWidgetProvider, pair list, refresh alarm
  PairListService.java      RemoteViewsService feeding the pair list
  MainActivity.java         full-screen clocks, minute wheels, copy-as-text
  TimeWheelView.java        custom vertical minute wheel (scroll/fling/snap)
test/TimeConvTest.java
```

## License

MIT — see [LICENSE](LICENSE).
