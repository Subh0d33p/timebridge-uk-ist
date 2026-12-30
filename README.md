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
- **minSdk 26, targetSdk 35** (runs on Android 16; edge-to-edge insets
  handled in the main activity)
- **Permissions:** none. No network, no analytics.
- **Signing:** debug key, generated locally by `build.sh` on first run
  (`debug.keystore`, gitignored — never committed), so your rebuilt
  versions install over the top of each other. Personal use only —
  a debug key must never be used for a Play Store release.

## What it does

Widget (4×2, resizable, black/white with a red accent dot):

- Live **London** clock with automatic **GMT/BST** label and date, and
  live **Kolkata (IST)** clock with date. The clocks are `TextClock`
  views pinned to `Europe/London` / `Asia/Kolkata`, so they tick every
  minute by themselves.
- A difference line — "IST is 5h 30m ahead" in winter, "4h 30m" during
  BST — always computed from the zone rules for the actual date, never
  hardcoded.
- Meeting converter: selected time (starts at 9:00am London today),
  **-30m / +30m** buttons, a **UK → IST / IST → UK** direction toggle,
  the converted time large, a **(+1 day) / (-1 day)** marker when the
  calendar day differs, and a dot that's green when the London time is
  9am–5pm Mon–Fri, red otherwise. Selection persists across reboots.
- Tapping the widget body opens the app: bigger clocks and converter,
  plus **Copy as text**, e.g. `9:00am London (GMT) = 2:30pm IST · Wed 30 Dec`.

Labels/converter refresh on taps, widget updates, and an inexact
~1-minute alarm (no exact-alarm permission; Android may batch it,
which is fine since that text changes rarely).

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
copy-text format, and stale-selection rollover:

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
  WidgetProvider.java       AppWidgetProvider, buttons, refresh alarm
  MainActivity.java         full-screen clocks, converter, copy-as-text
test/TimeConvTest.java
```

## License

MIT — see [LICENSE](LICENSE).
