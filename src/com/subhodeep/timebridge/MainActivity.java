package com.subhodeep.timebridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * Full-screen version of the widget: both live clocks, the converter,
 * and a "Copy as text" button for pasting a meeting time to a client.
 * State is shared with the widget via SharedPreferences.
 */
public class MainActivity extends Activity {

    private TextView londonLabel;
    private TextView londonDate;
    private TextView kolkataDate;
    private TextView diffText;
    private TextView directionButton;
    private TextView selectedText;
    private TextView resultText;
    private ImageView workingDot;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applyEdgeToEdgeInsets();

        londonLabel = findViewById(R.id.act_london_label);
        londonDate = findViewById(R.id.act_london_date);
        kolkataDate = findViewById(R.id.act_kolkata_date);
        diffText = findViewById(R.id.act_diff);
        directionButton = findViewById(R.id.btn_direction);
        selectedText = findViewById(R.id.act_selected);
        resultText = findViewById(R.id.act_result);
        workingDot = findViewById(R.id.act_working_dot);

        findViewById(R.id.btn_minus).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                State.load(MainActivity.this).adjust(MainActivity.this, -30);
                refresh();
            }
        });
        findViewById(R.id.btn_plus).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                State.load(MainActivity.this).adjust(MainActivity.this, 30);
                refresh();
            }
        });
        directionButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                State.load(MainActivity.this).toggleDirection(MainActivity.this);
                refresh();
            }
        });
        findViewById(R.id.btn_copy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                State state = State.load(MainActivity.this);
                String text = TimeConv.copyText(state.selected, state.ukToIst);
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

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        Instant now = Instant.now();
        State state = State.load(this);
        TimeConv.Result result = TimeConv.convert(state.selected, state.ukToIst);
        ZonedDateTime londonNow = now.atZone(TimeConv.LONDON);
        ZonedDateTime kolkataNow = now.atZone(TimeConv.KOLKATA);

        londonLabel.setText(
                "LONDON \u00B7 " + TimeConv.zoneLabel(TimeConv.LONDON, now));
        londonDate.setText(TimeConv.formatDate(londonNow.toLocalDate()));
        kolkataDate.setText(TimeConv.formatDate(kolkataNow.toLocalDate()));
        diffText.setText(TimeConv.diffText(now));

        directionButton.setText(state.ukToIst ? "UK \u2192 IST" : "IST \u2192 UK");
        selectedText.setText(TimeConv.formatTime(result.source.toLocalTime())
                + (state.ukToIst ? " London" : " IST"));
        String marker = TimeConv.dayMarker(result.dayDelta);
        resultText.setText(TimeConv.formatTime(result.target.toLocalTime())
                + (state.ukToIst ? " IST" : " London")
                + (marker.isEmpty() ? "" : " (" + marker + ")"));
        workingDot.setImageResource(result.londonWorkingHours
                ? R.drawable.dot_green : R.drawable.dot_red);

        WidgetProvider.updateAll(this);
    }

    /**
     * targetSdk 35+ enforces edge-to-edge on Android 15/16, so pad the
     * content by the system bar insets instead of drawing under them.
     */
    private void applyEdgeToEdgeInsets() {
        final View root = findViewById(R.id.act_root);
        final int base = (int) (24 * getResources().getDisplayMetrics().density);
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
