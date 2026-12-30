package tr.goodbyedpi.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class Orb extends View {
    static final int MODE_IDLE = 0, MODE_BUSY = 1, MODE_ACTIVE = 2, MODE_ERROR = 3;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint diskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pulsePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float density;

    private int preferredDp = 240;
    private int accent = 0xFF8B949E;
    private int targetAccent = 0xFF8B949E;
    private int surface = 0xFF16191D;
    private int border = 0xFF2B313A;
    private int tickColor = 0xFF3A424E;
    private int iconColor = 0xFFF2F4F7;
    private int diskTint = 0xFF16191D;
    private int targetDiskTint = 0xFF16191D;

    private int mode = MODE_IDLE;
    private boolean running;
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable frame = new Runnable() {
        public void run() {
            if (!running) return;
            invalidate();
            postDelayed(this, 32);
        }
    };
    private float depth;
    private float sweepAngle;
    private boolean armed, hovering, down;
    private ValueAnimator fade, tintFade, sink, spinner;

    Orb(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        trackPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        diskPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        glyphPaint.setStyle(Paint.Style.STROKE);
        glyphPaint.setStrokeCap(Paint.Cap.ROUND);
        pulsePaint.setStyle(Paint.Style.STROKE);
        setClickable(true);
        setFocusable(true);
    }

    void setPreferredDp(int sizeDp) {
        if (preferredDp == sizeDp) return;
        preferredDp = sizeDp;
        requestLayout();
    }

    void setPalette(int surfaceColor, int borderColor, int ticks, int icon) {
        surface = surfaceColor;
        border = borderColor;
        tickColor = ticks;
        iconColor = icon;
        if (mode == MODE_IDLE) {
            diskTint = surfaceColor;
            targetDiskTint = surfaceColor;
        }
        invalidate();
    }

    void setState(int nextMode, int nextAccent, int nextDiskTint) {
        boolean modeChanged = mode != nextMode;
        mode = nextMode;
        boolean canAnimate = isAttachedToWindow() && getWindowVisibility() == VISIBLE;
        if (nextAccent != targetAccent) {
            targetAccent = nextAccent;
            if (fade != null) fade.cancel();
            if (!canAnimate) {
                accent = nextAccent;
            } else {
                fade = ValueAnimator.ofObject(new ArgbEvaluator(), accent, nextAccent);
                fade.setDuration(220);
                fade.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator animation) {
                        accent = (Integer) animation.getAnimatedValue();
                        invalidate();
                    }
                });
                fade.start();
            }
        }
        if (nextDiskTint != targetDiskTint) {
            targetDiskTint = nextDiskTint;
            if (tintFade != null) tintFade.cancel();
            if (!canAnimate) {
                diskTint = nextDiskTint;
            } else {
                tintFade = ValueAnimator.ofObject(new ArgbEvaluator(), diskTint, nextDiskTint);
                tintFade.setDuration(220);
                tintFade.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator animation) {
                        diskTint = (Integer) animation.getAnimatedValue();
                        invalidate();
                    }
                });
                tintFade.start();
            }
        }
        if (modeChanged) syncSpinner();
        invalidate();
    }

    void run(boolean value) {
        running = value;
        removeCallbacks(frame);
        if (value) post(frame);
        syncSpinner();
    }

    private void syncSpinner() {
        boolean needSpin = running && mode == MODE_BUSY;
        if (needSpin) {
            if (spinner == null) {
                spinner = ValueAnimator.ofFloat(0f, 360f);
                spinner.setDuration(1400);
                spinner.setRepeatCount(ValueAnimator.INFINITE);
                spinner.setInterpolator(new LinearInterpolator());
                spinner.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator animation) {
                        sweepAngle = (Float) animation.getAnimatedValue();
                        invalidate();
                    }
                });
            }
            if (!spinner.isStarted()) spinner.start();
        } else if (spinner != null) {
            spinner.cancel();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        run(running);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        if (spinner != null) spinner.cancel();
        if (fade != null) fade.cancel();
        if (tintFade != null) tintFade.cancel();
        if (sink != null) sink.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = MeasureSpec.getSize(widthMeasureSpec);
        int maxH = MeasureSpec.getSize(heightMeasureSpec);
        int size = Math.round(preferredDp * density);
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && maxW > 0) {
            size = Math.min(size, maxW);
        }
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED && maxH > 0) {
            size = Math.min(size, maxH);
        }
        int minSize = Math.round(112 * density);
        if (size < minSize && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY
                && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.EXACTLY) {
            size = minSize;
        }
        setMeasuredDimension(size, size);
    }

    private float outerRadius() {
        return Math.min(getWidth(), getHeight()) * 0.45f;
    }

    private float innerRadius() {
        return outerRadius() * 0.70f;
    }

    private boolean inside(MotionEvent e) {
        return Math.hypot(e.getX() - getWidth() / 2f, e.getY() - getHeight() / 2f) <= outerRadius() * 1.05f;
    }

    private void press(boolean value) {
        if (value == down) return;
        down = value;
        if (sink != null) sink.cancel();
        sink = ValueAnimator.ofFloat(depth, value ? 1f : 0f);
        sink.setDuration(90);
        sink.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator animation) {
                depth = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        sink.start();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                armed = inside(e);
                press(armed);
                return armed;
            case MotionEvent.ACTION_MOVE:
                if (armed && !inside(e)) {
                    armed = false;
                    press(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                boolean click = armed && inside(e);
                armed = false;
                press(false);
                if (click) performClick();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                armed = false;
                press(false);
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override public boolean onHoverEvent(MotionEvent e) {
        boolean over = e.getActionMasked() != MotionEvent.ACTION_HOVER_EXIT && inside(e);
        if (over != hovering) {
            hovering = over;
            press(over);
        }
        return super.onHoverEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float outer = outerRadius();
        float bodyBase = innerRadius();
        if (outer <= 0f || bodyBase <= 0f) return;

        trackPaint.setColor(border);
        trackPaint.setStrokeWidth(Math.max(1f, 1.25f * density));
        c.drawCircle(cx, cy, outer, trackPaint);

        innerRingPaint.setColor(border);
        innerRingPaint.setAlpha(110);
        innerRingPaint.setStrokeWidth(Math.max(1f, 0.9f * density));
        c.drawCircle(cx, cy, outer * 0.80f, innerRingPaint);

        int tickCount = 48;
        float tickInner = outer * 0.885f;
        float tickOuter = outer * 0.938f;
        for (int i = 0; i < tickCount; i++) {
            double rad = Math.toRadians(i * (360.0 / tickCount) - 90.0);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            boolean cardinal = i % 12 == 0;
            boolean quarter = i % 4 == 0;
            float r0 = cardinal ? outer * 0.832f : quarter ? outer * 0.860f : tickInner;
            tickPaint.setStrokeWidth((cardinal ? 2.0f : 1.2f) * density);
            if (mode == MODE_ACTIVE) {
                tickPaint.setColor(accent);
                tickPaint.setAlpha(cardinal ? 235 : quarter ? 150 : 85);
            } else {
                tickPaint.setColor(tickColor);
                tickPaint.setAlpha(cardinal ? 225 : quarter ? 140 : 80);
            }
            c.drawLine(cx + cos * r0, cy + sin * r0, cx + cos * tickOuter, cy + sin * tickOuter, tickPaint);
        }
        tickPaint.setAlpha(255);

        if (mode == MODE_ACTIVE || mode == MODE_ERROR) {
            arcPaint.setColor(accent);
            arcPaint.setStrokeWidth(2.6f * density);
            oval.set(cx - outer, cy - outer, cx + outer, cy + outer);
            c.drawArc(oval, -90f, 360f, false, arcPaint);
        } else if (mode == MODE_BUSY) {
            arcPaint.setColor(accent);
            arcPaint.setStrokeWidth(2.8f * density);
            oval.set(cx - outer, cy - outer, cx + outer, cy + outer);
            c.drawArc(oval, sweepAngle - 90f, 92f, false, arcPaint);
            arcPaint.setAlpha(90);
            c.drawArc(oval, sweepAngle + 90f, 44f, false, arcPaint);
            arcPaint.setAlpha(255);
        }

        float scale = 1f - 0.045f * depth;
        float body = bodyBase * scale;

        if (mode == MODE_ACTIVE) {
            pulsePaint.setColor(accent);
            pulsePaint.setAlpha(46);
            pulsePaint.setStrokeWidth(5f * density);
            c.drawCircle(cx, cy, body + 4.5f * density, pulsePaint);
        }

        float phase = (android.os.SystemClock.uptimeMillis() % 3600) / 3600f;
        ripplePaint.setColor(mode == MODE_IDLE ? 0xFF10B981 : accent);
        for (int i = 0; i < 3; i++) {
            float k = (phase + i / 3f) % 1;
            ripplePaint.setAlpha((int) (45 * (1 - k)));
            c.drawCircle(cx, cy, body * (1 + 0.55f * k), ripplePaint);
        }

        diskPaint.setColor(mode == MODE_IDLE ? surface : diskTint);
        c.drawCircle(cx, cy, body, diskPaint);

        if (depth > 0) {
            ripplePaint.setColor(0xFF000000);
            ripplePaint.setAlpha((int) (28 * depth));
            c.drawCircle(cx, cy, body, ripplePaint);
        }

        rimPaint.setColor(mode == MODE_IDLE ? border : accent);
        rimPaint.setStrokeWidth((mode == MODE_IDLE ? 1.5f : 2.0f) * density);
        rimPaint.setAlpha(mode == MODE_IDLE ? 255 : 200);
        c.drawCircle(cx, cy, body, rimPaint);
        rimPaint.setAlpha(255);

        float glyphSize = body * 0.29f;
        glyphPaint.setColor(mode == MODE_IDLE ? iconColor : accent);
        glyphPaint.setStrokeWidth(Math.max(2.4f * density, body * 0.07f));
        oval.set(cx - glyphSize, cy - glyphSize + glyphSize * 0.08f, cx + glyphSize, cy + glyphSize + glyphSize * 0.08f);
        c.drawArc(oval, -52f, 284f, false, glyphPaint);
        c.drawLine(cx, cy - glyphSize * 1.12f, cx, cy - glyphSize * 0.08f, glyphPaint);
    }
}
