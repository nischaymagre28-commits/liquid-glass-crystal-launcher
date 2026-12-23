package com.liquidglass.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.widget.LinearLayout;

import com.liquidglass.launcher.engine.GlassStyleHelper;
import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Floating frosted liquid-glass dock pill holding pinned favorite apps (NO app drawer button!).
 */
public class LiquidDockView extends LinearLayout {
    public interface Listener {
        void onDockItemClick(AppItem item, LiquidIconView view, float rawX, float rawY);
        void onDockItemLongPress(AppItem item, LiquidIconView view, float rawX, float rawY);
    }

    private final LauncherPrefs prefs;
    private final LiquidGlassIconEngine iconEngine;
    private final Listener listener;
    private final RectF panelRect = new RectF();
    private final List<LiquidIconView> iconViews = new ArrayList<>();
    private int highlightSlot = -1;

    public LiquidDockView(Context context, LauncherPrefs prefs, LiquidGlassIconEngine iconEngine, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.iconEngine = iconEngine;
        this.listener = listener;
        setOrientation(HORIZONTAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        int padH = DisplayUtil.dpInt(context, 10f);
        int padV = DisplayUtil.dpInt(context, 8f);
        setPadding(padH, padV, padH, padV);
    }

    public void setDockItems(List<AppItem> dockItems) {
        removeAllViews();
        iconViews.clear();
        int maxSlots = prefs.getDockSize();
        for (int i = 0; i < Math.min(maxSlots, dockItems.size()); i++) {
            final AppItem item = dockItems.get(i);
            final LiquidIconView iv = new LiquidIconView(getContext(), prefs, iconEngine);
            iv.bind(item, false);
            LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
            addView(iv, lp);
            iconViews.add(iv);
            attachIconTouch(iv, item);
        }
        invalidate();
    }

    private void attachIconTouch(final LiquidIconView iv, final AppItem item) {
        final Runnable[] lpRef = new Runnable[1];
        final boolean[] longPressed = new boolean[1];
        final float[] down = new float[2];

        iv.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ev.getRawX();
                    down[1] = ev.getRawY();
                    longPressed[0] = false;
                    iv.animatePressDown();
                    lpRef[0] = () -> {
                        longPressed[0] = true;
                        iv.animatePressRelease();
                        if (listener != null) listener.onDockItemLongPress(item, iv, down[0], down[1]);
                    };
                    iv.postDelayed(lpRef[0], 420);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!longPressed[0] && (Math.abs(ev.getRawX() - down[0]) > 22f || Math.abs(ev.getRawY() - down[1]) > 22f)) {
                        if (lpRef[0] != null) iv.removeCallbacks(lpRef[0]);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (lpRef[0] != null) iv.removeCallbacks(lpRef[0]);
                    iv.animatePressRelease();
                    if (!longPressed[0] && listener != null) {
                        listener.onDockItemClick(item, iv, ev.getRawX(), ev.getRawY());
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (lpRef[0] != null) iv.removeCallbacks(lpRef[0]);
                    iv.animatePressRelease();
                    return true;
            }
            return false;
        });
    }

    public void setTilt(float tx, float ty) {
        for (int i = 0; i < iconViews.size(); i++) {
            iconViews.get(i).setTilt(tx, ty);
        }
    }

    public void setHostActive(boolean active) {
        for (int i = 0; i < iconViews.size(); i++) {
            iconViews.get(i).setHostActive(active);
        }
    }

    public void setHighlightSlot(int slot) {
        if (this.highlightSlot != slot) {
            this.highlightSlot = slot;
            invalidate();
        }
    }

    public int getSlotAtRawX(float rawX) {
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        float relX = rawX - loc[0] - getPaddingLeft();
        float innerW = Math.max(1f, getWidth() - getPaddingLeft() - getPaddingRight());
        int slots = Math.max(1, prefs.getDockSize());
        return DisplayUtil.clamp((int) ((relX / innerW) * slots), 0, slots - 1);
    }

    public List<LiquidIconView> getIconViews() {
        return iconViews;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = Math.min(h * 0.46f, DisplayUtil.dp(getContext(), 32f));
        panelRect.set(DisplayUtil.dp(getContext(), 2f), DisplayUtil.dp(getContext(), 2f),
                w - DisplayUtil.dp(getContext(), 2f), h - DisplayUtil.dp(getContext(), 2f));
        GlassStyleHelper.drawLiquidGlassPanel(canvas, panelRect, r, prefs, true);

        if (highlightSlot >= 0) {
            int slots = Math.max(1, prefs.getDockSize());
            float innerW = w - getPaddingLeft() - getPaddingRight();
            float cellW = innerW / slots;
            float cx = getPaddingLeft() + (highlightSlot + 0.5f) * cellW;
            float cy = h * 0.5f;
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(0x5575D6FF);
            canvas.drawCircle(cx, cy, Math.min(cellW, h) * 0.42f, p);
        }
    }
}
