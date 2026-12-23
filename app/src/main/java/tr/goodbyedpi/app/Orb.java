package tr.goodbyedpi.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

final class Orb extends View {
    private static final long PERIOD = 3600;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color = 0xFF7C5CFF;
    private boolean running;
    private ValueAnimator fade, sink;
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float depth;
    private boolean armed, hovering, down;
    private int target = 0xFF7C5CFF;
    private final Runnable frame = new Runnable() {
        public void run() {
            if (!running) return;
            invalidate();
            postDelayed(this, 32);
        }
    };

    Orb(Context c) {
        super(c);
        glyph.setStyle(Paint.Style.STROKE);
        glyph.setStrokeCap(Paint.Cap.ROUND);
        glyph.setColor(0xFFFFFFFF);
        setClickable(true);
        setFocusable(true);
    }

    void set(int c) {
        if (c == target) return;
        target = c;
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofObject(new ArgbEvaluator(), color, c);
        fade.setDuration(180);
        fade.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator animation) {
                color = (Integer) animation.getAnimatedValue();
                shade();
                invalidate();
            }
        });
        fade.start();
    }

    void run(boolean value) {
        running = value;
        removeCallbacks(frame);
        if (value) post(frame);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        run(running);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }

    private float radius() {
        return Math.min(getWidth(), getHeight()) * 0.26f;
    }

    private void shade() {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = radius();
        if (r <= 0) return;
        fill.setShader(new LinearGradient(x - r, y - r, x + r, y + r, color, 0xFF4B2FD6, Shader.TileMode.CLAMP));
        glyph.setStrokeWidth(r * 0.09f);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        shade();
    }

    private boolean inside(MotionEvent e) {
        return Math.hypot(e.getX() - getWidth() / 2f, e.getY() - getHeight() / 2f) <= radius() * 1.1f;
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

    @Override public boolean onHoverEvent(MotionEvent e) {
        boolean over = e.getActionMasked() != MotionEvent.ACTION_HOVER_EXIT && inside(e);
        if (over != hovering) {
            hovering = over;
            press(over);
        }
        return super.onHoverEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = radius();
        float phase = (SystemClock.uptimeMillis() % PERIOD) / (float) PERIOD;
        ring.setColor(color);
        for (int i = 0; i < 3; i++) {
            float k = (phase + i / 3f) % 1;
            ring.setAlpha((int) (70 * (1 - k)));
            c.drawCircle(x, y, r * (1 + 0.85f * k), ring);
        }
        float body = r * (1 - 0.045f * depth);
        c.drawCircle(x, y, body, fill);
        shadow.setColor(0xFF000000);
        shadow.setAlpha((int) (28 * depth));
        c.drawCircle(x, y, body, shadow);
        float s = body * 0.36f;
        c.save();
        c.translate(x - s, y - s);
        oval.set(0, 0, 2 * s, 2 * s);
        c.drawArc(oval, -55, 290, false, glyph);
        c.restore();
        c.drawLine(x, y - s * 1.25f, x, y - s * 0.2f, glyph);
    }

    private final android.graphics.RectF oval = new android.graphics.RectF();
}
