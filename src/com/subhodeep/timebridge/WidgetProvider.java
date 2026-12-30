package com.subhodeep.timebridge;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * Homescreen widget: live London (GMT/BST) and Kolkata (IST) clocks plus
 * a +/-30 minute meeting-time converter.
 *
 * The clocks themselves are TextClock views with a fixed timeZone, so the
 * launcher ticks them every minute without waking this app. Labels, the
 * difference line and the converter are refreshed on widget updates,
 * button taps, and an inexact repeating alarm (no exact-alarm
 * permission needed; Android may batch it, which is fine because the
 * text it refreshes changes rarely).
 */
public class WidgetProvider extends AppWidgetProvider {

    static final String ACTION_MINUS =
            "com.subhodeep.timebridge.action.MINUS";
    static final String ACTION_PLUS =
            "com.subhodeep.timebridge.action.PLUS";
    static final String ACTION_TOGGLE =
            "com.subhodeep.timebridge.action.TOGGLE";
    static final String ACTION_REFRESH =
            "com.subhodeep.timebridge.action.REFRESH";

    private static final int REQ_ALARM = 100;
    private static final int REQ_MINUS = 101;
    private static final int REQ_PLUS = 102;
    private static final int REQ_TOGGLE = 103;
    private static final int REQ_OPEN = 104;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager,
                         int[] appWidgetIds) {
        RemoteViews views = buildRemoteViews(context);
        for (int id : appWidgetIds) {
            manager.updateAppWidget(id, views);
        }
        scheduleAlarm(context);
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
        if (ACTION_MINUS.equals(action)) {
            State.load(context).adjust(context, -30);
            updateAll(context);
        } else if (ACTION_PLUS.equals(action)) {
            State.load(context).adjust(context, 30);
            updateAll(context);
        } else if (ACTION_TOGGLE.equals(action)) {
            State.load(context).toggleDirection(context);
            updateAll(context);
        } else if (ACTION_REFRESH.equals(action)) {
            updateAll(context);
        } else {
            super.onReceive(context, intent);
        }
    }

    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, WidgetProvider.class));
        if (ids.length == 0) {
            return;
        }
        RemoteViews views = buildRemoteViews(context);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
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

    private static RemoteViews buildRemoteViews(Context context) {
        Instant now = Instant.now();
        State state = State.load(context);
        TimeConv.Result result = TimeConv.convert(state.selected, state.ukToIst);

        ZonedDateTime londonNow = now.atZone(TimeConv.LONDON);
        ZonedDateTime kolkataNow = now.atZone(TimeConv.KOLKATA);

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

        views.setTextViewText(R.id.btn_direction,
                state.ukToIst ? "UK \u2192 IST" : "IST \u2192 UK");
        views.setTextViewText(R.id.conv_selected,
                TimeConv.formatTime(result.source.toLocalTime())
                        + (state.ukToIst ? " London" : " IST"));
        String marker = TimeConv.dayMarker(result.dayDelta);
        views.setTextViewText(R.id.conv_result,
                TimeConv.formatTime(result.target.toLocalTime())
                        + (state.ukToIst ? " IST" : " London")
                        + (marker.isEmpty() ? "" : " (" + marker + ")"));
        views.setImageViewResource(R.id.working_dot,
                result.londonWorkingHours
                        ? R.drawable.dot_green : R.drawable.dot_red);

        views.setOnClickPendingIntent(R.id.btn_minus,
                broadcastIntent(context, ACTION_MINUS, REQ_MINUS));
        views.setOnClickPendingIntent(R.id.btn_plus,
                broadcastIntent(context, ACTION_PLUS, REQ_PLUS));
        views.setOnClickPendingIntent(R.id.btn_direction,
                broadcastIntent(context, ACTION_TOGGLE, REQ_TOGGLE));

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(R.id.widget_root,
                PendingIntent.getActivity(context, REQ_OPEN, open,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }
}
