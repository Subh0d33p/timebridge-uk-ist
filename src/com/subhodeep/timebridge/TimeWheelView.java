package com.subhodeep.timebridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import java.time.LocalTime;

/**
 * Vertical minute wheel for the app screen. The centre row is the
 * selected time; dragging up moves time forward, dragging down moves it
 * back, one minute per {@link #PX_PER_MINUTE_DP} dp, with fling and
 * snap-to-minute on release. Labels are drawn every 5 minutes (bolder
 * at :00/:30) with a tick for every minute.
 *
 * The wheel itself is stateless about conversion: it reports scroll
 * deltas in minutes to its listener, and the activity feeds back the
 * (possibly fractional) minute-of-day to display via {@link #setValue}.
 * That is what lets the UK and IST wheels follow each other live.
 */
public class TimeWheelView extends View {

    public interface Listener {
        /** User scrolled this wheel by deltaMinutes (fractional). */
        void onWheelScroll(TimeWheelView wheel, double deltaMinutes);

        /** Scrolling finished and snapped to a whole minute. */
        void onWheelSettled(TimeWheelView wheel);

        /** User tapped the centre row (type an exact time). */
        void onWheelCenterTap(TimeWheelView wheel);
    }

    private static final float PX_PER_MINUTE_DP = 7f;
    private static final float MIN_HEIGHT_DP = 260f;
    private static final float FLING_DECAY_PER_SECOND = 2.2f;
    private static final float MAX_FLING_MIN_PER_SECOND = 240f;

    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bandRect = new RectF();

    private Listener listener;
    /** Minute-of-day to display at the centre; may be fractional. */
    private double value;
    private float pxPerMinute;
    private float density;

    private VelocityTracker velocityTracker;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastRawY;
    private float downRawY;
    private long downTimeMs;
    private boolean dragging;

    private boolean flinging;
    private double flingVelocityMinPerSec;
    private long lastFrameMs;

    public TimeWheelView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        pxPerMinute = PX_PER_MINUTE_DP * density;
        labelPaint.setTextAlign(Paint.Align.CENTER);
        tickPaint.setStrokeWidth(1.5f * density);
        bandPaint.setColor(0xFF262626);
        setClickable(true);
        setFocusable(true);
        setMinimumHeight((int) (MIN_HEIGHT_DP * density));
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Set the displayed centre minute-of-day (0..1439, fractional ok). */
    public void setValue(double minuteOfDay) {
        value = minuteOfDay;
        invalidate();
    }

    public double getValue() {
        return value;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int minHeight = (int) (MIN_HEIGHT_DP * density);
        int height = resolveSize(minHeight, heightMeasureSpec);
        // Never let layout weights squeeze the drag target below minHeight
        // when the parent offered at least that much room; if the parent
        // offered less (EXACTLY), resolveSize already honoured it, so only
        // raise AT_MOST/UNSPECIFIED results.
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        if (mode != MeasureSpec.EXACTLY && height < minHeight) {
            height = minHeight;
        }
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(),
                widthMeasureSpec), height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        float centerX = width / 2f;
        float centerY = height / 2f;

        // Centre selection band.
        float bandHalf = 26f * density;
        bandRect.set(6f * density, centerY - bandHalf,
                width - 6f * density, centerY + bandHalf);
        canvas.drawRoundRect(bandRect, 14f * density, 14f * density, bandPaint);
        tickPaint.setColor(0xFFFF3B30);
        canvas.drawLine(6f * density, centerY, 20f * density, centerY, tickPaint);
        canvas.drawLine(width - 20f * density, centerY,
                width - 6f * density, centerY, tickPaint);

        int rangeMinutes = (int) Math.ceil((height / 2f) / pxPerMinute) + 1;
        int centerMinute = (int) Math.round(value);
        for (int offset = -rangeMinutes; offset <= rangeMinutes; offset++) {
            int minute = centerMinute + offset;
            float y = centerY + (float) ((minute - value) * pxPerMinute);
            if (y < -30f * density || y > height + 30f * density) {
                continue;
            }
            int minuteOfDay = ((minute % 1440) + 1440) % 1440;
            float distance = Math.abs((float) (minute - value));
            float fade = Math.max(0.12f, 1f - distance / (rangeMinutes * 0.9f));

            if (minuteOfDay % 5 == 0) {
                boolean major = minuteOfDay % 30 == 0;
                labelPaint.setTextSize((major ? 19f : 15f) * density);
                labelPaint.setFakeBoldText(major || offset == 0);
                int base = major ? 255 : 170;
                labelPaint.setColor(Color.argb((int) (255 * fade),
                        base, base, base));
                Paint.FontMetrics fm = labelPaint.getFontMetrics();
                float baseline = y - (fm.ascent + fm.descent) / 2f;
                canvas.drawText(
                        TimeConv.formatTime(LocalTime.of(
                                minuteOfDay / 60, minuteOfDay % 60)),
                        centerX, baseline, labelPaint);
            } else {
                tickPaint.setColor(Color.argb((int) (110 * fade),
                        160, 160, 160));
                float half = (minuteOfDay % 15 == 0 ? 9f : 5f) * density;
                canvas.drawLine(centerX - half, y, centerX + half, y, tickPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                stopFling();
                dragging = true;
                activePointerId = event.getPointerId(0);
                downRawY = lastRawY = event.getRawY();
                downTimeMs = event.getEventTime();
                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain();
                } else {
                    velocityTracker.clear();
                }
                velocityTracker.addMovement(event);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                setPressed(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // Keep tracking the original finger; ignore extra pointers.
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) {
                    return true;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                int index = event.findPointerIndex(activePointerId);
                if (index < 0) {
                    return true;
                }
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                }
                float rawY = event.getRawY();
                // Drag up (rawY decreases) = time moves forward. Raw Y is
                // used so layout shifts during refresh cannot eat deltas.
                double deltaMinutes = (lastRawY - rawY) / pxPerMinute;
                lastRawY = rawY;
                if (deltaMinutes != 0 && listener != null) {
                    listener.onWheelScroll(this, deltaMinutes);
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int index = event.getActionIndex();
                if (event.getPointerId(index) == activePointerId) {
                    // Hand over to another finger if one remains.
                    int newIndex = index == 0 ? 1 : 0;
                    if (newIndex < event.getPointerCount()) {
                        activePointerId = event.getPointerId(newIndex);
                        lastRawY = event.getRawY();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean wasDragging = dragging;
                dragging = false;
                setPressed(false);
                invalidate();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (!wasDragging) {
                    return true;
                }
                float totalMove = Math.abs(event.getRawY() - downRawY);
                long duration = event.getEventTime() - downTimeMs;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    settle();
                    return true;
                }
                if (totalMove < 8f * density && duration < 300) {
                    if (Math.abs(event.getY() - getHeight() / 2f)
                            < 34f * density && listener != null) {
                        listener.onWheelCenterTap(this);
                    }
                    performClick();
                    settle();
                    return true;
                }
                double velocity = 0;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    velocity = -velocityTracker.getYVelocity() / pxPerMinute;
                }
                if (Math.abs(velocity) > 4) {
                    startFling(Math.max(-MAX_FLING_MIN_PER_SECOND,
                            Math.min(MAX_FLING_MIN_PER_SECOND, velocity)));
                } else {
                    settle();
                }
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void startFling(double velocityMinPerSec) {
        flinging = true;
        flingVelocityMinPerSec = velocityMinPerSec;
        lastFrameMs = System.currentTimeMillis();
        postOnAnimation(flingRunnable);
    }

    private void stopFling() {
        flinging = false;
        removeCallbacks(flingRunnable);
    }

    private final Runnable flingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!flinging) {
                return;
            }
            long now = System.currentTimeMillis();
            double dt = Math.min(0.05, (now - lastFrameMs) / 1000.0);
            lastFrameMs = now;
            double delta = flingVelocityMinPerSec * dt;
            flingVelocityMinPerSec *= Math.exp(-FLING_DECAY_PER_SECOND * dt);
            if (listener != null && delta != 0) {
                listener.onWheelScroll(TimeWheelView.this, delta);
            }
            if (Math.abs(flingVelocityMinPerSec) < 1.5) {
                flinging = false;
                settle();
            } else {
                postOnAnimation(this);
            }
        }
    };

    /** Snap the shared selection to a whole minute via the listener. */
    private void settle() {
        if (listener != null) {
            listener.onWheelSettled(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFling();
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
        super.onDetachedFromWindow();
    }
}
