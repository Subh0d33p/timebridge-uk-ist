package com.subhodeep.timebridge;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * Homescreen widget: live London (GMT/BST) and Kolkata (IST) clocks on
 * top, and below ONE vertically scrollable list of matched pairs
 * (UK left, IST right, every 30 minutes over 3 days). Each row is a
 * single instant, so the side-by-side times always match; exactly
 * 3 rows are visible (fixed list height) and the highlighted middle
 * row is the selected pair. Swipe
 * to scroll the list; tap a row to select it, which re-centres it as
 * the middle row. Tap the clocks to open the app.
 *
 * The clocks are TextClock views with a fixed timeZone, so the launcher
 * ticks them every minute without waking this app. Labels and the
 * difference line refresh on widget updates and an inexact repeating
 * alarm (no exact-alarm permission needed). The per-minute alarm
 * refresh deliberately does NOT re-centre or reload the list, so it
 * never yanks the list away while the user is scrolling it.
 */
public class WidgetProvider extends AppWidgetProvider {

    static final String ACTION_SELECT_ROW =
            "com.subhodeep.timebridge.action.SELECT_ROW";
    static final String ACTION_REFRESH =
            "com.subhodeep.timebridge.action.REFRESH";
    static final String EXTRA_SELECTED_MS = "selected_ms";

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    /** Delay before centring step 1, letting the data reload land. */
    private static final long CENTER_STEP1_DELAY_MS = 150L;
    /** Delay before centring step 2, letting step 1's scroll settle. */
    private static final long CENTER_STEP2_DELAY_MS = 900L;

    private static final int REQ_ALARM = 100;
    private static final int REQ_OPEN = 104;
    private static final int REQ_ROW_TEMPLATE_BASE = 200;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager,
                         int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            manager.notifyAppWidgetViewDataChanged(id, R.id.pair_list);
            manager.updateAppWidget(id, buildRemoteViews(context, id));
            scheduleCenterList(context, id);
        }
        scheduleAlarm(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context,
                                          AppWidgetManager manager,
                                          int appWidgetId,
                                          Bundle newOptions) {
        // Resized: re-centre so the selected pair stays the middle row.
        manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.pair_list);
        manager.updateAppWidget(appWidgetId,
                buildRemoteViews(context, appWidgetId));
        scheduleCenterList(context, appWidgetId);
    }

    @Override
    public void onEnabled(Context context) {
        scheduleAlarm(context);
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager alarms =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) {
            alarms.cancel(alarmPendingIntent(context));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ACTION_SELECT_ROW.equals(action)) {
            long selectedMs = intent.getLongExtra(EXTRA_SELECTED_MS, -1L);
            if (selectedMs >= 0) {
                State state = State.load(context);
                state.selected = Instant.ofEpochMilli(selectedMs);
                state.save(context);
            }
            updateAll(context);
            keepAliveForCentering();
        } else if (ACTION_REFRESH.equals(action)) {
            refreshAll(context);
        } else {
            super.onReceive(context, intent);
            if (AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
                    || AppWidgetManager
                            .ACTION_APPWIDGET_OPTIONS_CHANGED.equals(action)) {
                keepAliveForCentering();
            }
        }
    }

    /**
     * Selection changed (row tap, or the app changed it): reload the
     * list data and re-centre the selected row as the middle row.
     */
    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, WidgetProvider.class));
        for (int id : ids) {
            manager.notifyAppWidgetViewDataChanged(id, R.id.pair_list);
            manager.updateAppWidget(id, buildRemoteViews(context, id));
            scheduleCenterList(context, id);
        }
    }

    /**
     * Centre the selected row as the middle of the 3 visible rows.
     *
     * RemoteViews.setScrollPosition is ListView.smoothScrollToPosition,
     * which stops as soon as the target row is barely visible: coming
     * from above it lands on the BOTTOM row, from below on the TOP row,
     * and if already visible it does not move at all. (v1.1.1 scrolled
     * to selected-1 in one step, so that row landed at the bottom and
     * the selected row was clipped below the widget edge.)
     *
     * Two partial updates make the landing deterministic: first scroll
     * to selected-2, then — once that has settled — scroll to
     * selected+1. Whatever the starting position, after step 1 the
     * first visible row is selected-4, selected-3 or selected-2
     * (step 1 lands its target at the bottom, leaves it visible, or
     * lands it at the top respectively), so step 2 always approaches
     * from above and lands
     * selected+1 on the bottom row, i.e. rows selected-1 / selected /
     * selected+1 with the selected pair in the middle. Partial updates
     * are used so the scroll actions are applied to the live list
     * after the data reload, not merged away or applied to stale data.
     */
    private static void scheduleCenterList(final Context context,
                                           final int appWidgetId) {
        final Context appContext = context.getApplicationContext();
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                scrollListTo(appContext, appWidgetId,
                        TimeConv.CENTER_STEP1_INDEX);
            }
        }, CENTER_STEP1_DELAY_MS);
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                scrollListTo(appContext, appWidgetId,
                        TimeConv.CENTER_STEP2_INDEX);
            }
        }, CENTER_STEP2_DELAY_MS);
    }

    private static void scrollListTo(Context context, int appWidgetId,
                                     int position) {
        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_layout);
        views.setScrollPosition(R.id.pair_list, position);
        AppWidgetManager.getInstance(context)
                .partiallyUpdateAppWidget(appWidgetId, views);
    }

    /** Keep the process alive long enough for the centring steps. */
    private void keepAliveForCentering() {
        final PendingResult result = goAsync();
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                result.finish();
            }
        }, CENTER_STEP2_DELAY_MS + 600L);
    }

    /**
     * Per-minute label refresh only, as a PARTIAL update carrying just
     * the label/dot actions: the host applies them to the live view
     * hierarchy without rebinding the list adapter or the row-tap
     * PendingIntent template, and without touching scroll position —
     * scrolling and row taps are never interrupted. (A full
     * updateAppWidget here re-applied adapter + template every minute,
     * which some launchers handle by rebuilding the list view.)
     */
    private static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, WidgetProvider.class));
        for (int id : ids) {
            manager.partiallyUpdateAppWidget(id, buildLabelViews(context));
        }
    }

    /** Label/date/difference/dot actions only (partial updates). */
    private static RemoteViews buildLabelViews(Context context) {
        Instant now = Instant.now();
        State state = State.load(context);
        ZonedDateTime londonNow = now.atZone(TimeConv.LONDON);
        ZonedDateTime kolkataNow = now.atZone(TimeConv.KOLKATA);
        ZonedDateTime londonSel = state.selected.atZone(TimeConv.LONDON);

        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_layout);
        views.setTextViewText(R.id.london_label,
                "LONDON \u00B7 " + TimeConv.zoneLabel(TimeConv.LONDON, now));
        views.setTextViewText(R.id.london_date,
                TimeConv.formatDate(londonNow.toLocalDate()));
        views.setTextViewText(R.id.kolkata_label, "KOLKATA \u00B7 IST");
        views.setTextViewText(R.id.kolkata_date,
                TimeConv.formatDate(kolkataNow.toLocalDate()));
        views.setTextViewText(R.id.diff_text, TimeConv.diffText(now));
        views.setImageViewResource(R.id.working_dot,
                TimeConv.isLondonWorkingHours(londonSel)
                        ? R.drawable.dot_green : R.drawable.dot_red);
        return views;
    }

    private static PendingIntent broadcastIntent(Context context,
                                                 String action,
                                                 int requestCode) {
        Intent intent = new Intent(context, WidgetProvider.class);
        intent.setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent alarmPendingIntent(Context context) {
        return broadcastIntent(context, ACTION_REFRESH, REQ_ALARM);
    }

    private static void scheduleAlarm(Context context) {
        AlarmManager alarms =
                (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) {
            return;
        }
        // Inexact on purpose: no SCHEDULE_EXACT_ALARM permission, and
        // Android 15/16 batching is acceptable for label refreshes.
        alarms.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + 60_000L, 60_000L,
                alarmPendingIntent(context));
    }

    private static RemoteViews buildRemoteViews(Context context,
                                                int appWidgetId) {
        RemoteViews views = buildLabelViews(context);

        // Scrollable pair list. The service intent is identical on every
        // update for a given widget id (same component + data URI +
        // extras), so label-only refreshes don't rebind/reset the list.
        Intent service = new Intent(context, PairListService.class);
        service.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        service.setData(Uri.parse(
                "timebridge://widget/" + appWidgetId));
        views.setRemoteAdapter(R.id.pair_list, service);
        views.setEmptyView(R.id.pair_list, R.id.pair_empty);

        // Row taps: template broadcast + per-row fill-in instant,
        // exactly the documented collection-widget pattern.
        // FLAG_MUTABLE is required so the fill-in extras can be merged.
        // Per-widget uniqueness comes from the request code; no custom
        // data URI (a non-standard scheme is one more thing a launcher
        // host can mishandle when dispatching the merged intent).
        Intent rowTemplate = new Intent(context, WidgetProvider.class);
        rowTemplate.setAction(ACTION_SELECT_ROW);
        PendingIntent rowPendingIntent = PendingIntent.getBroadcast(
                context, REQ_ROW_TEMPLATE_BASE + appWidgetId, rowTemplate,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_MUTABLE);
        views.setPendingIntentTemplate(R.id.pair_list, rowPendingIntent);

        // No scroll action here: centring is done by the delayed
        // partial updates in scheduleCenterList, after the data reload.

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(
                context, REQ_OPEN, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | PendingIntent.FLAG_IMMUTABLE);
        // Open-app click on the clock header ONLY. v1.1.3 also put it
        // on widget_root, making the whole widget one big clickable
        // view; on Roy's Nothing Launcher that swallowed taps meant
        // for the pair list, so rows could not be selected. With no
        // root click handler, list item taps reach the template above.
        views.setOnClickPendingIntent(R.id.widget_header, openIntent);
        return views;
    }
}
