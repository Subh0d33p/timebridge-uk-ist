package com.subhodeep.timebridge;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Full-screen version of the widget: both live clocks up top, and below
 * two side-by-side vertical minute wheels (UK left, IST right). Scroll
 * either wheel and the other follows live to the corresponding time,
 * snapping to 1 minute with a haptic tick per minute crossed (stronger
 * at :00/:30). Tap a wheel's centre time to type an exact time, or use
 * the :00/:15/:30/:45 chips. State is shared with the widget via
 * SharedPreferences, so both always show the same selected pair.
 *
 * Haptics use View.performHapticFeedback, which needs no VIBRATE
 * permission — the app stays at zero permissions.
 */
public class MainActivity extends Activity implements TimeWheelView.Listener {

    private TextView londonLabel;
    private TextView londonDate;
    private TextView kolkataDate;
    private TextView diffText;
    private TextView ukCenterText;
    private TextView istCenterText;
    private TextView pairText;
    private ImageView workingDot;
    private TimeWheelView ukWheel;
    private TimeWheelView istWheel;

    /** Shared selected instant as fractional epoch minutes (scrolling). */
    private double epochMinute;
    /** Which side the user last touched; chips/dialog/copy follow it. */
    private boolean lastTouchedUk = true;
    private long lastHapticMinute = Long.MIN_VALUE;
    private long lastHapticMs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyEdgeToEdgeInsets();

        londonLabel = findViewById(R.id.act_london_label);
        londonDate = findViewById(R.id.act_london_date);
        kolkataDate = findViewById(R.id.act_kolkata_date);
        diffText = findViewById(R.id.act_diff);
        ukCenterText = findViewById(R.id.act_uk_center);
        istCenterText = findViewById(R.id.act_ist_center);
        pairText = findViewById(R.id.act_pair);
        workingDot = findViewById(R.id.act_working_dot);
        ukWheel = findViewById(R.id.wheel_uk);
        istWheel = findViewById(R.id.wheel_ist);
        ukWheel.setListener(this);
        istWheel.setListener(this);

        ukCenterText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showExactTimeDialog(true);
            }
        });
        istCenterText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showExactTimeDialog(false);
            }
        });

        bindChip(R.id.chip_00, 0);
        bindChip(R.id.chip_15, 15);
        bindChip(R.id.chip_30, 30);
        bindChip(R.id.chip_45, 45);

        findViewById(R.id.btn_copy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String text = TimeConv.copyText(selectedInstant(), lastTouchedUk);
                ClipboardManager clipboard = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(
                            ClipData.newPlainText("TimeBridge", text));
                }
                Toast.makeText(MainActivity.this, "Copied: " + text,
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void bindChip(int viewId, final int minute) {
        findViewById(viewId).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Chips set the minute of the side last touched
                // (UK if the user has not touched either yet).
                ZoneId zone = lastTouchedUk ? TimeConv.LONDON : TimeConv.KOLKATA;
                ZonedDateTime z = selectedInstant().atZone(zone);
                setSelected(z.withMinute(minute).withSecond(0).withNano(0)
                        .toInstant());
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        State state = State.load(this);
        lastTouchedUk = state.ukToIst;
        epochMinute = state.selected.toEpochMilli() / 60000.0;
        lastHapticMinute = Math.round(epochMinute);
        refresh();
    }

    @Override
    protected void onPause() {
        persist();
        // Keep the widget in sync even if the last wheel movement had
        // not settled (and so had not broadcast) before leaving.
        WidgetProvider.updateAll(this);
        super.onPause();
    }

    // --- TimeWheelView.Listener -------------------------------------------

    @Override
    public void onWheelScroll(TimeWheelView wheel, double deltaMinutes) {
        lastTouchedUk = wheel == ukWheel;
        epochMinute += deltaMinutes;
        long rounded = Math.round(epochMinute);
        if (rounded != lastHapticMinute) {
            lastHapticMinute = rounded;
            long now = System.currentTimeMillis();
            // Throttle during fast flings so ticks stay distinct.
            if (now - lastHapticMs >= 25) {
                lastHapticMs = now;
                int minuteOfHour = (int) ((rounded % 60 + 60) % 60);
                wheel.performHapticFeedback(minuteOfHour % 30 == 0
                        ? HapticFeedbackConstants.CONTEXT_CLICK
                        : HapticFeedbackConstants.CLOCK_TICK);
            }
        }
        refresh();
    }

    @Override
    public void onWheelSettled(TimeWheelView wheel) {
        epochMinute = Math.round(epochMinute);
        lastHapticMinute = Math.round(epochMinute);
        persist();
        refresh();
        WidgetProvider.updateAll(this);
    }

    @Override
    public void onWheelCenterTap(TimeWheelView wheel) {
        showExactTimeDialog(wheel == ukWheel);
    }

    // --- Exact time entry --------------------------------------------------

    private void showExactTimeDialog(final boolean ukSide) {
        lastTouchedUk = ukSide;
        final ZoneId zone = ukSide ? TimeConv.LONDON : TimeConv.KOLKATA;
        ZonedDateTime current = selectedInstant().atZone(zone);
        TimePickerDialog dialog = new TimePickerDialog(this,
                new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker view, int hour, int minute) {
                        ZonedDateTime z = selectedInstant().atZone(zone);
                        setSelected(z.withHour(hour).withMinute(minute)
                                .withSecond(0).withNano(0).toInstant());
                    }
                }, current.getHour(), current.getMinute(), true);
        dialog.setTitle(ukSide ? "London time" : "IST time");
        dialog.show();
    }

    // --- State / rendering -------------------------------------------------

    private Instant selectedInstant() {
        return Instant.ofEpochMilli(Math.round(epochMinute) * 60000L);
    }

    private void setSelected(Instant instant) {
        epochMinute = instant.toEpochMilli() / 60000.0;
        lastHapticMinute = Math.round(epochMinute);
        persist();
        refresh();
        WidgetProvider.updateAll(this);
    }

    private void persist() {
        State state = State.load(this);
        state.selected = selectedInstant();
        state.ukToIst = lastTouchedUk;
        state.save(this);
    }

    private void refresh() {
        Instant now = Instant.now();
        Instant selected = Instant.ofEpochMilli(
                Math.round(epochMinute * 60000.0));
        ZonedDateTime londonNow = now.atZone(TimeConv.LONDON);
        ZonedDateTime kolkataNow = now.atZone(TimeConv.KOLKATA);
        ZonedDateTime londonSel = selected.atZone(TimeConv.LONDON);
        ZonedDateTime kolkataSel = selected.atZone(TimeConv.KOLKATA);

        londonLabel.setText(
                "LONDON \u00B7 " + TimeConv.zoneLabel(TimeConv.LONDON, now));
        londonDate.setText(TimeConv.formatDate(londonNow.toLocalDate()));
        kolkataDate.setText(TimeConv.formatDate(kolkataNow.toLocalDate()));
        diffText.setText(TimeConv.diffText(now));

        // Feed wheels the exact fractional minute (from the shared
        // epochMinute plus each zone's offset) so a slow drag moves both
        // wheels immediately instead of fighting second-level rounding.
        ukWheel.setValue(fractionalMinuteOfDay(TimeConv.LONDON, selected));
        istWheel.setValue(fractionalMinuteOfDay(TimeConv.KOLKATA, selected));
        ukCenterText.setText(TimeConv.formatTime(londonSel.toLocalTime()));
        long dayDelta = ChronoUnit.DAYS.between(
                londonSel.toLocalDate(), kolkataSel.toLocalDate());
        String marker = TimeConv.dayMarker(dayDelta);
        istCenterText.setText(TimeConv.formatTime(kolkataSel.toLocalTime())
                + (marker.isEmpty() ? "" : " (" + marker + ")"));
        pairText.setText(TimeConv.copyText(selectedInstant(), lastTouchedUk));
        workingDot.setImageResource(
                TimeConv.isLondonWorkingHours(londonSel)
                        ? R.drawable.dot_green : R.drawable.dot_red);
    }

    private double fractionalMinuteOfDay(ZoneId zone, Instant approx) {
        double offsetMinutes = zone.getRules().getOffset(approx)
                .getTotalSeconds() / 60.0;
        double local = epochMinute + offsetMinutes;
        double wrapped = local % 1440.0;
        return wrapped < 0 ? wrapped + 1440.0 : wrapped;
    }

    /**
     * targetSdk 35+ enforces edge-to-edge on Android 15/16, so pad the
     * content by the system bar insets instead of drawing under them.
     */
    private void applyEdgeToEdgeInsets() {
        final View root = findViewById(R.id.act_root);
        final int base = (int) (16 * getResources().getDisplayMetrics().density);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int left, top, right, bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars =
                            insets.getInsets(WindowInsets.Type.systemBars());
                    left = bars.left;
                    top = bars.top;
                    right = bars.right;
                    bottom = bars.bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(base + left, base + top, base + right, base + bottom);
                return insets;
            }
        });
    }
}
