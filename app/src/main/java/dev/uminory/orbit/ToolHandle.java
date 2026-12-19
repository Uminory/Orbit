package dev.uminory.orbit;

import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageButton;

// Lives inside the workspace, with no system overlay permission.
final class ToolHandle {
    private final ImageButton button;
    private final SharedPreferences prefs;
    private final int slop;
    private float downX, downY, startX, startY;
    private boolean dragging;

    ToolHandle(FrameLayout frame, SharedPreferences prefs, Runnable open) {
        this.prefs = prefs;
        var context = frame.getContext();
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        button = new ImageButton(context, null, android.R.attr.borderlessButtonStyle);
        button.setVisibility(View.INVISIBLE);
        button.setContentDescription("打开 Orbit 工具，可拖动到另一侧");
        button.setImageResource(R.drawable.orbit);
        button.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int size = Math.round(48 * context.getResources().getDisplayMetrics().density);
        int pad = size / 7;
        button.setPadding(pad, pad, pad, pad);
        button.setAlpha(.88f);
        frame.addView(button, size, size);
        frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol || b-t != ob-ot) position();
        });
        button.setOnClickListener(v -> open.run());
        button.setOnTouchListener(this::touch);
    }

    void show(boolean visible) {
        button.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        if (visible) button.post(this::position);
    }

    private float width() { return Math.max(0, ((View)button.getParent()).getWidth()-button.getWidth()); }
    private float height() { return Math.max(0, ((View)button.getParent()).getHeight()-button.getHeight()); }

    private void position() {
        if (!button.isAttachedToWindow() || button.getVisibility() != View.VISIBLE) return;
        button.setX(prefs.getBoolean("left", false) ? 0 : width());
        button.setY(prefs.getFloat("height", .56f) * height());
    }

    private boolean touch(View v, MotionEvent e) {
        float dx = e.getRawX()-downX, dy = e.getRawY()-downY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                dragging = false;
                downX = e.getRawX();
                downY = e.getRawY();
                startX = v.getX();
                startY = v.getY();
                v.setPressed(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging && Math.hypot(dx, dy) <= slop) return true;
                dragging = true;
                v.setPressed(false);
                v.setX(Math.max(0, Math.min(width(), startX+dx)));
                v.setY(Math.max(0, Math.min(height(), startY+dy)));
            }
            case MotionEvent.ACTION_UP -> {
                v.setPressed(false);
                if (!dragging) v.performClick();
                else {
                    prefs.edit().putBoolean("left", v.getX() < width()/2)
                            .putFloat("height", v.getY()/Math.max(1, height())).apply();
                    position();
                }
            }
            case MotionEvent.ACTION_CANCEL -> { v.setPressed(false); position(); }
        }
        return true;
    }
}
