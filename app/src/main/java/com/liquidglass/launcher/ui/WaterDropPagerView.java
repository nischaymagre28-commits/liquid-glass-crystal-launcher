package com.liquidglass.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom physics-based paginated home screen workspace (NO App Drawer!).
 * ALL installed system & user apps live right here across smooth liquid pages.
 *
 * Features:
 *  - 5 selectable transition effects: Water Drop, Liquid Wave, Crystal Depth, Ripple Cascade, Elastic Slide
 *  - Specular curved liquid meniscus wave drawn across edge during Water Drop swipe
 *  - Elastic surface-tension overscroll bounce on first & last page
 *  - Vertical swipe down/up gestures (notifications / quick glass search)
 *  - Full drag & drop icon rearranging across cells, across pages, and into the dock
 *  - VSYNC-driven ValueAnimator so it hits native 120Hz (Pixel 10a) & 144Hz (Realme C83)!
 */
public class WaterDropPagerView extends ViewGroup {
    public interface Listener {
        void onAppClick(AppItem item, LiquidIconView view, float rawX, float rawY);
        void onAppLongPress(AppItem item, LiquidIconView view, float rawX, float rawY);
        void onEmptyLongPress(float rawX, float rawY);
        void onTapWallpaper(float rawX, float rawY);
        void onSwipeDown();
        void onSwipeUp();
        void onScrollChanged(float pageProgress, int totalPages);
        void onDragStateChanged(boolean dragging, AppItem item, float rawX, float rawY);
        void onItemDropped(AppItem dragged, int targetPage, int targetCell, float rawX, float rawY);
    }

    private final LauncherPrefs prefs;
    private final LiquidGlassIconEngine iconEngine;
    private final Listener listener;
    private final int touchSlop;

    private final List<PageData> pages = new ArrayList<>();
    private final List<LiquidIconView> allIconViews = new ArrayList<>();

    private float scrollPage = 0f; // continuous 0 .. pageCount-1 (with overscroll)
    private int currentPage = 0;
    private float tiltX = 0f, tiltY = 0f;
    private boolean hostActive = true;
    private boolean playPopNext = true;

    private ValueAnimator settleAnim;
    private VelocityTracker velocityTracker;

    // Touch state
    private float downX, downY, lastX, lastY;
    private int activePointerId = -1;
    private int dragMode = 0; // 0=none, 1=horiz, 2=vert, 3=iconDrag
    private LiquidIconView pressedIcon = null;
    private AppItem draggedItem = null;
    private Runnable longPressTask = null;
    private boolean longPressTriggered = false;
    private float dragRawX, dragRawY;
    private long lastEdgeTurnMs = 0L;

    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();

    private static final class PageData {
        final int pageIndex;
        final List<CellEntry> entries = new ArrayList<>();
        PageData(int idx) { this.pageIndex = idx; }
    }

    private static final class CellEntry {
        final AppItem item;
        final LiquidIconView view;
        final int col;
        final int row;
        final int cellIndex;
        CellEntry(AppItem item, LiquidIconView view, int col, int row, int cellIndex) {
            this.item = item; this.view = view; this.col = col; this.row = row; this.cellIndex = cellIndex;
        }
    }

    public WaterDropPagerView(Context context, LauncherPrefs prefs,
                              LiquidGlassIconEngine iconEngine, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.iconEngine = iconEngine;
        this.listener = listener;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
    }

    public int getPageCount() {
        return Math.max(1, pages.size());
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public void setHostActive(boolean active) {
        this.hostActive = active;
        for (int i = 0; i < allIconViews.size(); i++) {
            allIconViews.get(i).setHostActive(active);
        }
    }

    public void setTilt(float tx, float ty) {
        this.tiltX = tx;
        this.tiltY = ty;
        for (int i = 0; i < allIconViews.size(); i++) {
            allIconViews.get(i).setTilt(tx, ty);
        }
        if (prefs.getParallaxStrength() > 0 && prefs.getPerfMode() != LauncherPrefs.PERF_BATTERY) {
            applyPageTransforms();
        }
    }

    public void cancelDrag() {
        if (dragMode == 3 && pressedIcon != null) {
            pressedIcon.setLifted(false);
            pressedIcon.setTranslationX(0f);
            pressedIcon.setTranslationY(0f);
        }
        dragMode = 0;
        draggedItem = null;
        pressedIcon = null;
        if (listener != null) listener.onDragStateChanged(false, null, 0, 0);
    }

    public void setApps(List<AppItem> homeApps, boolean animatePop) {
        removeAllViews();
        pages.clear();
        allIconViews.clear();

        int maxPage = 0;
        for (AppItem a : homeApps) {
            if (!a.isDock && a.page > maxPage) maxPage = a.page;
        }
        for (int p = 0; p <= maxPage; p++) pages.add(new PageData(p));

        int cols = prefs.getGridCols();
        for (AppItem a : homeApps) {
            if (a.isDock) continue;
            int pg = DisplayUtil.clamp(a.page, 0, maxPage);
            int cell = Math.max(0, a.cellIndex);
            int col = cell % cols;
            int row = cell / cols;

            LiquidIconView iv = new LiquidIconView(getContext(), prefs, iconEngine);
            iv.bind(a, prefs.isShowLabels());
            iv.setHostActive(hostActive);
            addView(iv);
            allIconViews.add(iv);
            pages.get(pg).entries.add(new CellEntry(a, iv, col, row, cell));
        }

        currentPage = DisplayUtil.clamp(currentPage, 0, Math.max(0, pages.size() - 1));
        scrollPage = currentPage;
        playPopNext = animatePop;
        requestLayout();
        if (listener != null) listener.onScrollChanged(scrollPage, getPageCount());
    }

    public void refreshAllIcons() {
        for (LiquidIconView iv : allIconViews) {
            if (iv.getItem() != null) {
                iv.bind(iv.getItem(), prefs.isShowLabels());
            }
        }
    }

    public void snapToPage(int target) {
        target = DisplayUtil.clamp(target, 0, getPageCount() - 1);
        currentPage = target;
        if (settleAnim != null) settleAnim.cancel();
        final float start = scrollPage;
        final float end = target;
        settleAnim = ValueAnimator.ofFloat(0f, 1f);
        settleAnim.setDuration(prefs.getScrollEffect() == LauncherPrefs.SCROLL_WATER_DROP ? 460L : 360L);
        settleAnim.setInterpolator(new OvershootInterpolator(
                prefs.getScrollEffect() == LauncherPrefs.SCROLL_ELASTIC_SLIDE ? 1.0f : 0.72f));
        settleAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            scrollPage = start + (end - start) * f;
            applyPageTransforms();
            invalidate();
            if (listener != null) listener.onScrollChanged(scrollPage, getPageCount());
        });
        settleAnim.start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        if (w <= 0 || h <= 0) return;

        int padH = DisplayUtil.dpInt(getContext(), 14f);
        int innerW = w - padH * 2;
        int cols = prefs.getGridCols();
        int rows = prefs.getGridRows();
        float cellW = innerW / (float) cols;

        for (PageData pd : pages) {
            boolean isHeroClockPage = (pd.pageIndex == 0 && prefs.getClockStyle() != LauncherPrefs.CLOCK_HIDDEN);
            float topStart = isHeroClockPage ? h * 0.455f : DisplayUtil.dp(getContext(), 22f);
            float botEnd = h - DisplayUtil.dp(getContext(), 12f);
            int visibleRows = isHeroClockPage ? Math.max(2, Math.min(3, rows - 2)) : rows;
            float cellH = Math.max(DisplayUtil.dp(getContext(), 68f), (botEnd - topStart) / visibleRows);

            for (int i = 0; i < pd.entries.size(); i++) {
                CellEntry ce = pd.entries.get(i);
                int cl = Math.round(padH + ce.col * cellW);
                int ct = Math.round(topStart + Math.min(ce.row, visibleRows - 1) * cellH);
                int cr = Math.round(cl + cellW);
                int cb = Math.round(ct + cellH);
                ce.view.measure(
                        MeasureSpec.makeMeasureSpec(cr - cl, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cb - ct, MeasureSpec.EXACTLY));
                ce.view.layout(cl, ct, cr, cb);

                if (playPopNext && pd.pageIndex == currentPage) {
                    ce.view.playEntrancePop(Math.min(260L, i * 24L));
                }
            }
        }
        playPopNext = false;
        applyPageTransforms();
    }

    /**
     * Core water-drop & depth transition physics applied directly to every icon!
     */
    private void applyPageTransforms() {
        int w = getWidth();
        if (w <= 0) return;

        int effect = prefs.getScrollEffect();
        int cols = prefs.getGridCols();
        float pStrength = prefs.getParallaxStrength() / 100f;
        float iconParallaxX = tiltX * DisplayUtil.dp(getContext(), 10f) * pStrength;
        float iconParallaxY = tiltY * DisplayUtil.dp(getContext(), 7f) * pStrength;

        for (PageData pd : pages) {
            float relPage = pd.pageIndex - scrollPage; // 0 = centered, -1 = left, +1 = right
            float absRel = Math.abs(relPage);
            boolean visible = absRel < 1.35f;

            for (int i = 0; i < pd.entries.size(); i++) {
                CellEntry ce = pd.entries.get(i);
                LiquidIconView v = ce.view;
                if (dragMode == 3 && ce.item == draggedItem) {
                    continue;
                }
                if (!visible) {
                    v.setVisibility(INVISIBLE);
                    continue;
                }
                v.setVisibility(VISIBLE);

                float tx = relPage * w + iconParallaxX;
                float ty = iconParallaxY;
                float scX = 1f, scY = 1f, alpha = 1f, rotY = 0f;

                float colNorm = cols > 1 ? (ce.col / (float) (cols - 1)) - 0.5f : 0f;
                float waveSeed = (ce.row * 0.65f + ce.col * 0.35f);

                switch (effect) {
                    case LauncherPrefs.SCROLL_WATER_DROP: {
                        // Surface-tension pinch & droplet swell along a curved vertical arc!
                        float arc = (float) Math.sin(DisplayUtil.clampf(relPage, -1f, 1f) * Math.PI);
                        float edgeLag = arc * colNorm * DisplayUtil.dp(getContext(), 28f);
                        tx += edgeLag;
                        float radial = (float) Math.sin(absRel * Math.PI * 0.5f);
                        float dropStretch = 1f + radial * 0.16f * (1f - Math.abs(colNorm));
                        float dropPinch = 1f - radial * 0.24f;
                        // Elongate vertically like falling droplet at page crossing!
                        scX = Math.max(0.55f, dropPinch);
                        scY = Math.max(0.55f, dropStretch * (1f - absRel * 0.18f));
                        ty += (float) Math.sin((relPage * 2.4f) + waveSeed) * DisplayUtil.dp(getContext(), 10f) * Math.min(1f, absRel * 1.4f);
                        alpha = DisplayUtil.clampf(1f - absRel * 0.85f, 0f, 1f);
                        break;
                    }
                    case LauncherPrefs.SCROLL_LIQUID_WAVE: {
                        float phase = relPage * 3.14159f + ce.col * 0.55f + ce.row * 0.35f;
                        ty += (float) Math.sin(phase) * DisplayUtil.dp(getContext(), 18f) * Math.min(1f, absRel * 1.5f);
                        float s = 1f - 0.18f * Math.abs((float) Math.sin(phase * 0.5f)) * Math.min(1f, absRel * 1.2f);
                        scX = s; scY = s;
                        alpha = DisplayUtil.clampf(1f - absRel * 0.72f, 0f, 1f);
                        break;
                    }
                    case LauncherPrefs.SCROLL_CRYSTAL_DEPTH: {
                        float zoom = 1f - Math.min(0.42f, absRel * 0.42f);
                        scX = zoom; scY = zoom;
                        tx = relPage * w * 0.62f + iconParallaxX;
                        alpha = DisplayUtil.clampf(1f - absRel * 1.05f, 0f, 1f);
                        break;
                    }
                    case LauncherPrefs.SCROLL_RIPPLE_CASCADE: {
                        // Columns trail slightly with juicy ripple delay!
                        float lag = (relPage >= 0 ? ce.col : (cols - 1 - ce.col)) * 0.09f * Math.min(1f, absRel * 2.2f);
                        float adj = relPage >= 0 ? (relPage + lag) : (relPage - lag);
                        tx = adj * w + iconParallaxX;
                        float bounce = 1f + (float) Math.sin(Math.min(1f, absRel) * Math.PI) * 0.12f;
                        scX = bounce; scY = bounce;
                        alpha = DisplayUtil.clampf(1f - absRel * 0.75f, 0f, 1f);
                        break;
                    }
                    case LauncherPrefs.SCROLL_ELASTIC_SLIDE:
                    default:
                        alpha = DisplayUtil.clampf(1f - absRel * 0.55f, 0f, 1f);
                        break;
                }

                v.setTranslationX(tx);
                v.setTranslationY(ty);
                v.setScaleX(scX);
                v.setScaleY(scY);
                v.setAlpha(alpha);
            }
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);

        // Draw delicate specular vertical liquid meniscus wave crest sweeping during Water Drop swipe!
        if (prefs.getScrollEffect() == LauncherPrefs.SCROLL_WATER_DROP) {
            float frac = scrollPage - (float) Math.floor(scrollPage);
            if (frac > 0.02f && frac < 0.98f) {
                int w = getWidth(), h = getHeight();
                float edgeX = (1f - frac) * w;
                float bulge = (float) Math.sin(frac * Math.PI) * DisplayUtil.dp(getContext(), 34f);

                wavePath.reset();
                wavePath.moveTo(edgeX + bulge * 0.3f, 0);
                wavePath.cubicTo(
                        edgeX - bulge, h * 0.28f,
                        edgeX + bulge * 1.15f, h * 0.66f,
                        edgeX - bulge * 0.25f, h);

                wavePaint.setStyle(Paint.Style.STROKE);
                wavePaint.setStrokeWidth(DisplayUtil.dp(getContext(), 22f));
                wavePaint.setShader(new LinearGradient(edgeX - bulge, 0, edgeX + bulge, 0,
                        new int[]{0x00FFFFFF, 0x26A8ECFF, 0x00FFFFFF},
                        null, Shader.TileMode.CLAMP));
                canvas.drawPath(wavePath, wavePaint);

                wavePaint.setStrokeWidth(DisplayUtil.dp(getContext(), 2.2f));
                wavePaint.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0x00FFFFFF, 0x92FFFFFF, 0x60A6F4FF, 0x00FFFFFF},
                        null, Shader.TileMode.CLAMP));
                canvas.drawPath(wavePath, wavePaint);
                wavePaint.setShader(null);
            }
        }
    }

    private LiquidIconView findIconAt(float x, float y) {
        for (PageData pd : pages) {
            if (pd.pageIndex != currentPage) continue;
            for (CellEntry ce : pd.entries) {
                View v = ce.view;
                if (v.getVisibility() != VISIBLE) continue;
                float l = v.getLeft() + v.getTranslationX();
                float t = v.getTop() + v.getTranslationY();
                float r = l + v.getWidth();
                float b = t + v.getHeight();
                if (x >= l && x <= r && y >= t && y <= b) {
                    return ce.view;
                }
            }
        }
        return null;
    }

    private int findCellAt(int page, float x, float y) {
        int w = getWidth(), h = getHeight();
        int padH = DisplayUtil.dpInt(getContext(), 14f);
        int innerW = Math.max(1, w - padH * 2);
        int cols = prefs.getGridCols();
        int rows = prefs.getGridRows();
        boolean isHero = (page == 0 && prefs.getClockStyle() != LauncherPrefs.CLOCK_HIDDEN);
        float topStart = isHero ? h * 0.455f : DisplayUtil.dp(getContext(), 22f);
        float botEnd = h - DisplayUtil.dp(getContext(), 12f);
        int visibleRows = isHero ? Math.max(2, Math.min(3, rows - 2)) : rows;
        float cellH = Math.max(DisplayUtil.dp(getContext(), 68f), (botEnd - topStart) / visibleRows);

        int col = DisplayUtil.clamp((int) (((x - padH) / innerW) * cols), 0, cols - 1);
        int row = DisplayUtil.clamp((int) ((y - topStart) / cellH), 0, visibleRows - 1);
        return row * cols + col;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        velocityTracker.addMovement(ev);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (settleAnim != null) settleAnim.cancel();
                activePointerId = ev.getPointerId(0);
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                dragRawX = ev.getRawX();
                dragRawY = ev.getRawY();
                dragMode = 0;
                longPressTriggered = false;
                pressedIcon = findIconAt(downX, downY);
                if (pressedIcon != null) {
                    pressedIcon.animatePressDown();
                }

                // Schedule long press (icon popup menu + start drag OR empty wallpaper settings!)
                cancelLongPressTask();
                longPressTask = () -> {
                    longPressTriggered = true;
                    if (prefs.isHapticFeedback()) {
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    }
                    if (pressedIcon != null && pressedIcon.getItem() != null) {
                        pressedIcon.animatePressRelease();
                        draggedItem = pressedIcon.getItem();
                        if (listener != null) {
                            listener.onAppLongPress(draggedItem, pressedIcon, dragRawX, dragRawY);
                        }
                    } else {
                        if (listener != null) {
                            listener.onEmptyLongPress(dragRawX, dragRawY);
                        }
                    }
                };
                postDelayed(longPressTask, 430L);
                return true;

            case MotionEvent.ACTION_MOVE: {
                float x = ev.getX();
                float y = ev.getY();
                dragRawX = ev.getRawX();
                dragRawY = ev.getRawY();
                float dx = x - downX;
                float dy = y - downY;

                if (dragMode == 3 && pressedIcon != null && draggedItem != null) {
                    // Dragging an icon across the screen / pages / dock!
                    pressedIcon.bringToFront();
                    float centerX = (pressedIcon.getLeft() + pressedIcon.getRight()) * 0.5f;
                    float centerY = (pressedIcon.getTop() + pressedIcon.getBottom()) * 0.5f;
                    pressedIcon.setTranslationX(x - centerX);
                    pressedIcon.setTranslationY(y - centerY);
                    if (listener != null) listener.onDragStateChanged(true, draggedItem, dragRawX, dragRawY);

                    // Auto turn page when hovering near left/right edge
                    long now = System.currentTimeMillis();
                    if (now - lastEdgeTurnMs > 650L) {
                        if (x < DisplayUtil.dp(getContext(), 28f) && currentPage > 0) {
                            lastEdgeTurnMs = now;
                            snapToPage(currentPage - 1);
                        } else if (x > getWidth() - DisplayUtil.dp(getContext(), 28f) && currentPage < getPageCount() - 1) {
                            lastEdgeTurnMs = now;
                            snapToPage(currentPage + 1);
                        }
                    }
                    return true;
                }

                if (longPressTriggered && pressedIcon != null && draggedItem != null) {
                    // Moving finger right after long-press transitions smoothly into drag & drop!
                    if (Math.hypot(dx, dy) > touchSlop * 1.15f) {
                        dragMode = 3;
                        pressedIcon.setLifted(true);
                        if (listener != null) listener.onDragStateChanged(true, draggedItem, dragRawX, dragRawY);
                    }
                    return true;
                }

                if (dragMode == 0 && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    cancelLongPressTask();
                    if (pressedIcon != null) {
                        pressedIcon.animatePressRelease();
                        pressedIcon = null;
                    }
                    if (Math.abs(dx) >= Math.abs(dy) * 0.9f) {
                        dragMode = 1;
                    } else {
                        dragMode = 2;
                    }
                }

                if (dragMode == 1) {
                    float stepX = x - lastX;
                    int w = Math.max(1, getWidth());
                    float deltaPage = -stepX / w;
                    float next = scrollPage + deltaPage;
                    // Water surface-tension rubber-band resistance at first & last page!
                    if (next < 0f) next = scrollPage + deltaPage * 0.28f;
                    else if (next > getPageCount() - 1) next = scrollPage + deltaPage * 0.28f;
                    scrollPage = DisplayUtil.clampf(next, -0.32f, getPageCount() - 1 + 0.32f);
                    applyPageTransforms();
                    invalidate();
                    if (listener != null) listener.onScrollChanged(scrollPage, getPageCount());
                }
                lastX = x;
                lastY = y;
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                cancelLongPressTask();
                velocityTracker.computeCurrentVelocity(1000);
                float vx = velocityTracker.getXVelocity();
                float vy = velocityTracker.getYVelocity();
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;

                if (dragMode == 3 && draggedItem != null && pressedIcon != null) {
                    int targetCell = findCellAt(currentPage, ev.getX(), ev.getY());
                    pressedIcon.setLifted(false);
                    AppItem dropped = draggedItem;
                    dragMode = 0;
                    draggedItem = null;
                    pressedIcon = null;
                    if (listener != null) {
                        listener.onDragStateChanged(false, dropped, ev.getRawX(), ev.getRawY());
                        listener.onItemDropped(dropped, currentPage, targetCell, ev.getRawX(), ev.getRawY());
                    }
                } else if (dragMode == 1) {
                    int target = Math.round(scrollPage);
                    if (Math.abs(vx) > 480f) {
                        target = vx < 0 ? (int) Math.floor(scrollPage) + 1 : (int) Math.ceil(scrollPage) - 1;
                    }
                    snapToPage(target);
                } else if (dragMode == 2) {
                    if (dy > DisplayUtil.dp(getContext(), 55f) || vy > 700f) {
                        if (listener != null) listener.onSwipeDown();
                    } else if (dy < -DisplayUtil.dp(getContext(), 55f) || vy < -700f) {
                        if (listener != null) listener.onSwipeUp();
                    }
                } else if (!longPressTriggered && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                    if (pressedIcon != null && pressedIcon.getItem() != null) {
                        pressedIcon.animatePressRelease();
                        if (prefs.isHapticFeedback()) {
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        }
                        if (listener != null) {
                            listener.onAppClick(pressedIcon.getItem(), pressedIcon, ev.getRawX(), ev.getRawY());
                        }
                    } else if (listener != null) {
                        listener.onTapWallpaper(ev.getRawX(), ev.getRawY());
                    }
                } else if (pressedIcon != null) {
                    pressedIcon.animatePressRelease();
                }

                pressedIcon = null;
                dragMode = 0;
                if (velocityTracker != null) {
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                return true;
            }
        }
        return super.onTouchEvent(ev);
    }

    private void cancelLongPressTask() {
        if (longPressTask != null) {
            removeCallbacks(longPressTask);
            longPressTask = null;
        }
    }
}
