package com.subhodeep.timebridge;

import android.content.Context;
import android.content.Intent;
import android.util.TypedValue;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Feeds the widget's scrollable pair list. Each row is ONE instant shown
 * as a matched pair — UK time on the left, IST on the right — every 30
 * minutes over 3 days, centred on the shared selection. Because a row
 * is a pair, scrolling the single list moves both sides together and
 * the side-by-side times always match; the highlighted middle row is
 * the selected pair. Tapping a row sends its instant back to
 * WidgetProvider via the fill-in intent.
 */
public class PairListService extends RemoteViewsService {

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new PairFactory(getApplicationContext());
    }

    private static final class PairFactory implements RemoteViewsFactory {

        private final Context context;
        private Instant selected = Instant.now();

        PairFactory(Context context) {
            this.context = context;
        }

        @Override
        public void onCreate() {
            reload();
        }

        @Override
        public void onDataSetChanged() {
            reload();
        }

        private void reload() {
            // Called on a binder thread; SharedPreferences is fine here.
            selected = State.load(context).selected;
        }

        @Override
        public void onDestroy() {
        }

        @Override
        public int getCount() {
            return TimeConv.ROW_COUNT;
        }

        @Override
        public RemoteViews getViewAt(int position) {
            Instant row = TimeConv.rowInstant(selected, position);
            ZonedDateTime london = row.atZone(TimeConv.LONDON);
            ZonedDateTime kolkata = row.atZone(TimeConv.KOLKATA);
            long dayDelta = ChronoUnit.DAYS.between(
                    london.toLocalDate(), kolkata.toLocalDate());
            String marker = TimeConv.dayMarker(dayDelta);
            boolean isSelected = position == TimeConv.SELECTED_ROW_INDEX;

            RemoteViews views = new RemoteViews(context.getPackageName(),
                    R.layout.widget_row);
            views.setTextViewText(R.id.row_uk,
                    TimeConv.formatTime(london.toLocalTime()));
            views.setTextViewText(R.id.row_ist,
                    TimeConv.formatTime(kolkata.toLocalTime())
                            + (marker.isEmpty() ? "" : " (" + marker + ")"));
            views.setInt(R.id.row_root, "setBackgroundResource",
                    isSelected ? R.drawable.sel_bg : 0);
            int color = isSelected ? 0xFFFFFFFF : 0xFF8A8A8A;
            float sizeSp = isSelected ? 19f : 16f;
            views.setTextColor(R.id.row_uk, color);
            views.setTextColor(R.id.row_ist, color);
            views.setTextViewTextSize(R.id.row_uk,
                    TypedValue.COMPLEX_UNIT_SP, sizeSp);
            views.setTextViewTextSize(R.id.row_ist,
                    TypedValue.COMPLEX_UNIT_SP, sizeSp);

            Intent fillIn = new Intent();
            fillIn.putExtra(WidgetProvider.EXTRA_SELECTED_MS,
                    row.toEpochMilli());
            // Fill-in on the row root and on both time labels, so the
            // tap registers whichever child the launcher host reports
            // as the clicked view.
            views.setOnClickFillInIntent(R.id.row_root, fillIn);
            views.setOnClickFillInIntent(R.id.row_uk, fillIn);
            views.setOnClickFillInIntent(R.id.row_ist, fillIn);
            return views;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            // Stable id = the row's instant, so the host list can sync
            // its scroll position to the same instant across the data
            // reload that re-centres rows on a new selection.
            return TimeConv.rowInstant(selected, position)
                    .getEpochSecond() / 60L;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }
    }
}
