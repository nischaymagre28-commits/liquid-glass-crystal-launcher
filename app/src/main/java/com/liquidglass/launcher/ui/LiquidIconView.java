package com.liquidglass.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Displays a single cached 3D optical liquid-glass icon with live animations:
 *  - Gentle organic breathing float (ANIM_FULL)
 *  - Periodic diagonal crystal specular shimmer sweep (ANIM_FULL / ANIM_SHIMMER)
 *  - Gyroscope tilt reflection glow
 *  - Water-drop elastic squash-and-stretch press bounce
 *  - Adaptive label contrast halo
 */
public class LiquidIconView extends View {
    private final LauncherPrefs prefs;
    private final LiquidGlassIconEngine engine;
    private AppItem item;
    private Bitmap iconBitmap;
    private boolean showLabel = true;
    private float tiltX = 0f, tiltY = 0f;
    private float phaseOffset = 0f;
    private boolean lifted = false;

    private float pressScaleX = 1f, pressScaleY = 1f;
    private ValueAnimator bounceAnim;
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint labelPaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF drawRect = new RectF();
    private final Path clipCircle = new Path();
    private boolean hostActive = true;
    private long shimmerCycleSeed = 0L;
    private String cachedLabelSrc = "";
    private float cachedLabelWidth = -1f;
    private float cachedLabelSize = -1f;
    private String cachedLabelEllipsized = "";

    public LiquidIconView(Context context, LauncherPrefs prefs, LiquidGlassIconEngine engine) {
        super(context);
        this.prefs = prefs;
        this.engine = engine;
        setWillNotDraw(false);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setFakeBoldText(false);
    }

    public void bind(AppItem item, boolean showLabel) {
        this.item = item;
        this.showLabel = showLabel;
        this.phaseOffset = ((item.seed & 0xFFF) / 4096f) * 6.28318f;
        this.shimmerCycleSeed = Math.abs(item.seed % 4200);
        this.cachedLabelWidth = -1f;
        this.iconBitmap = engine.getCachedIfPresent(item);
        final String key = item.componentKey;
        if (this.iconBitmap == null) {
            engine.loadIcon(item, (componentKey, bitmap, dom, acc) -> {
                if (this.item != null && this.item.componentKey.equals(key)) {
                    this.iconBitmap = bitmap;
                    invalidate();
                }
            });
        }
        invalidate();
    }

    public AppItem getItem() {
        return item;
    }

    public void setShowLabel(boolean showLabel) {
        this.showLabel = showLabel;
        invalidate();
    }

    public void setTilt(float tx, float ty) {
        this.tiltX = tx;
        this.tiltY = ty;
    }

    public void setHostActive(boolean active) {
        this.hostActive = active;
        if (active) invalidate();
    }

    public void setLifted(boolean lifted) {
        this.lifted = lifted;
        animate().scaleX(lifted ? 1.18f : 1f).scaleY(lifted ? 1.18f : 1f)
                .alpha(lifted ? 0.94f : 1f)
                .setDuration(180)
                .setInterpolator(new OvershootInterpolator(2.0f))
                .start();
    }

    public void animatePressDown() {
        cancelBounce();
        bounceAnim = ValueAnimator.ofFloat(0f, 1f);
        bounceAnim.setDuration(120);
        bounceAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            // Water drop flattens slightly wider when pressed!
            pressScaleX = 1f + 0.06f * f;
            pressScaleY = 1f - 0.10f * f;
            invalidate();
        });
        bounceAnim.start();
    }

    public void animatePressRelease() {
        cancelBounce();
        final float sx = pressScaleX, sy = pressScaleY;
        bounceAnim = ValueAnimator.ofFloat(0f, 1f);
        bounceAnim.setDuration(320);
        bounceAnim.setInterpolator(new OvershootInterpolator(2.8f));
        bounceAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            pressScaleX = sx + (1f - sx) * f;
            pressScaleY = sy + (1f - sy) * f;
            invalidate();
        });
        bounceAnim.start();
    }

    public void playEntrancePop(long delayMs) {
        setScaleX(0.55f);
        setScaleY(0.55f);
        setAlpha(0f);
        animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setStartDelay(delayMs)
                .setDuration(380)
                .setInterpolator(new OvershootInterpolator(1.9f))
                .start();
    }

    private void cancelBounce() {
        if (bounceAnim != null) {
            bounceAnim.cancel();
            bounceAnim = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (item == null) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        int animMode = prefs.getIconAnimMode();
        boolean batteryMode = prefs.getPerfMode() == LauncherPrefs.PERF_BATTERY;
        float speedMult = prefs.getAnimSpeedPercent() / 100f;
        long now = SystemClock.uptimeMillis();

        float labelSpace = (showLabel && prefs.isShowLabels())
                ? DisplayUtil.sp(getContext(), prefs.getLabelSizeSp()) + DisplayUtil.dp(getContext(), 7f)
                : 0f;

        float availW = w - DisplayUtil.dp(getContext(), 4f);
        float availH = h - labelSpace - DisplayUtil.dp(getContext(), 2f);
        float sizeScale = prefs.getIconSizePercent() / 100f;
        float iconSize = Math.min(availW, availH) * 0.94f * Math.min(1.16f, sizeScale);

        float cx = w * 0.5f;
        float cy = (h - labelSpace) * 0.5f;

        // Continuous organic liquid floating breath
        float floatY = 0f;
        float breath = 1f;
        if (hostActive && !batteryMode && !lifted && animMode == LauncherPrefs.ANIM_FULL) {
            double t = now * 0.0018 * speedMult + phaseOffset;
            floatY = (float) Math.sin(t) * DisplayUtil.dp(getContext(), 1.9f);
            breath = 1f + (float) Math.cos(t * 0.85) * 0.015f;
        }

        float finalScaleX = pressScaleX * breath;
        float finalScaleY = pressScaleY * breath;
        float half = iconSize * 0.5f;
        drawRect.set(cx - half, cy - half + floatY, cx + half, cy + half + floatY);

        canvas.save();
        canvas.scale(finalScaleX, finalScaleY, cx, cy + floatY);

        if (iconBitmap != null && !iconBitmap.isRecycled()) {
            canvas.drawBitmap(iconBitmap, null, drawRect, bmpPaint);
        } else {
            // Delicate temporary crystal loading placeholder circle
            bmpPaint.setColor(0x55FFFFFF);
            canvas.drawCircle(cx, cy + floatY, iconSize * 0.36f, bmpPaint);
            bmpPaint.setColor(0xFFFFFFFF);
        }

        // Animated diagonal crystal specular shimmer + gyro tilt glint
        if (hostActive && !batteryMode && (animMode == LauncherPrefs.ANIM_FULL || animMode == LauncherPrefs.ANIM_SHIMMER)) {
            long period = Math.round(5200 / Math.max(0.4f, speedMult));
            long local = (now + shimmerCycleSeed) % period;
            if (local < 720L) {
                float p = local / 720f;
                float bandX = drawRect.left - iconSize * 0.4f + iconSize * 1.8f * p;
                clipCircle.reset();
                clipCircle.addCircle(cx, cy + floatY - iconSize * 0.022f, iconSize * 0.405f, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clipCircle);
                shimmerPaint.setShader(new LinearGradient(
                        bandX - iconSize * 0.22f, drawRect.top,
                        bandX + iconSize * 0.22f, drawRect.bottom,
                        new int[]{0x00FFFFFF, 0x76FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(drawRect, shimmerPaint);
                shimmerPaint.setShader(null);
                canvas.restore();
            }
        }

        // Subtle live gyroscope specular dot shifting inside glass dome
        if (Math.abs(tiltX) + Math.abs(tiltY) > 0.06f && iconBitmap != null) {
            float gx = cx + tiltX * iconSize * 0.16f;
            float gy = cy + floatY - iconSize * 0.14f + tiltY * iconSize * 0.12f;
            bmpPaint.setColor(0x32FFFFFF);
            canvas.drawCircle(gx, gy, iconSize * 0.07f, bmpPaint);
            bmpPaint.setColor(0xFFFFFFFF);
        }

        canvas.restore();

        // Crisp label below icon with smart contrast halo (zero per-frame allocation!)
        if (showLabel && prefs.isShowLabels()) {
            String rawLabel = item.getDisplayLabel();
            float ts = DisplayUtil.sp(getContext(), prefs.getLabelSizeSp());
            labelPaint.setTextSize(ts);
            int labelCol = prefs.getResolvedLabelColor();
            boolean isLightText = DisplayUtil.luminance(labelCol) > 0.5f;
            labelPaint.setColor(labelCol);
            labelPaint.setShadowLayer(
                    DisplayUtil.dp(getContext(), isLightText ? 3.5f : 2.5f),
                    0f, DisplayUtil.dp(getContext(), 1f),
                    isLightText ? 0xBB050B16 : 0xAAFFFFFF);

            float maxLabelW = w - DisplayUtil.dp(getContext(), 4f);
            if (!rawLabel.equals(cachedLabelSrc) || Math.abs(maxLabelW - cachedLabelWidth) > 1f
                    || Math.abs(ts - cachedLabelSize) > 0.5f) {
                cachedLabelSrc = rawLabel;
                cachedLabelWidth = maxLabelW;
                cachedLabelSize = ts;
                cachedLabelEllipsized = TextUtils.ellipsize(rawLabel, labelPaint,
                        maxLabelW, TextUtils.TruncateAt.END).toString();
            }
            float ly = h - DisplayUtil.dp(getContext(), 3.5f);
            canvas.drawText(cachedLabelEllipsized, cx, ly, labelPaint);
        }

        // Schedule next frame only when animating continuously
        if (hostActive && !batteryMode && (animMode == LauncherPrefs.ANIM_FULL || animMode == LauncherPrefs.ANIM_SHIMMER)) {
            postInvalidateOnAnimation();
        }
    }
}
