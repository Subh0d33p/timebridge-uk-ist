package com.subhodeep.timebridge;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.Instant;

/** Persisted converter state, shared by the widget and the activity. */
final class State {

    private static final String PREFS = "widget_state";
    private static final String KEY_SELECTED_MS = "selected_ms";
    private static final String KEY_UK_TO_IST = "uk_to_ist";

    Instant selected;
    boolean ukToIst;

    private State(Instant selected, boolean ukToIst) {
        this.selected = selected;
        this.ukToIst = ukToIst;
    }

    static State load(Context context) {
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean ukToIst = prefs.getBoolean(KEY_UK_TO_IST, true);
        Instant now = Instant.now();
        long storedMs = prefs.getLong(KEY_SELECTED_MS, -1L);
        Instant selected = storedMs >= 0
                ? Instant.ofEpochMilli(storedMs)
                : TimeConv.defaultSelected(now);
        Instant normalized = TimeConv.normalizeSelected(selected, ukToIst, now);
        State state = new State(normalized, ukToIst);
        if (!normalized.equals(selected) || storedMs < 0) {
            state.save(context);
        }
        return state;
    }

    void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_SELECTED_MS, selected.toEpochMilli())
                .putBoolean(KEY_UK_TO_IST, ukToIst)
                .apply();
    }

    void adjust(Context context, long deltaMinutes) {
        selected = selected.plusSeconds(deltaMinutes * 60L);
        save(context);
    }

    void toggleDirection(Context context) {
        ukToIst = !ukToIst;
        save(context);
    }
}
