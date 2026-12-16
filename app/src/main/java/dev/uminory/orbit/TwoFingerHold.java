package dev.uminory.orbit;

import android.view.*;

// Observe without swallowing WebView pinch, scroll or single-finger text selection.
final class TwoFingerHold {
    private final int slop;
    private final Runnable open;
    private final View view;
    private float x0, y0, x1, y1;
    private boolean armed;

    TwoFingerHold(View view, Runnable open) {
        this.view = view;
        this.open = open;
        slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
    }

    private final Runnable hold = this::activate;
    private void activate() {
        armed = false;
        if (!view.hasWindowFocus() || !view.isShown()) return;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        open.run();
    }

    void cancel() {
        armed = false;
        view.removeCallbacks(hold);
    }

    void observe(MotionEvent e) {
        if (e.getPointerCount() == 2 && e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN
                && e.getEventTime() - e.getDownTime() < 250) {
            x0 = e.getX(0); y0 = e.getY(0);
            x1 = e.getX(1); y1 = e.getY(1);
            armed = true;
            view.postDelayed(hold, 600);
        } else if (armed && (e.getActionMasked() != MotionEvent.ACTION_MOVE || e.getPointerCount() != 2
                || Math.hypot(e.getX(0)-x0, e.getY(0)-y0) > slop
                || Math.hypot(e.getX(1)-x1, e.getY(1)-y1) > slop)) cancel();
    }
}
