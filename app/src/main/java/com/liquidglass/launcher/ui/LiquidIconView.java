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
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Displays a 3D glossy liquid-glass icon with DISTINCT per-app wobbling/tilting animations!
 * When ANIM_STYLE_MIXED is active, every app gets its own unique motion personality:
 *   0: 3D Pendulum Tilt (rotation + rotationX/rotationY perspective sway)
 *   1: Water-Drop Jelly Wobble (squash-and-stretch organic breathing)
 *   2: Orbital Figure-8 Float (smooth floating hover + tilt)
 *   3: Crystal Shimmer Pulse (rhythmic pulse + gleaming rainbow-white sweep)
 *   4: 3D Gyro Rock / Swing (expressive side-to-side 3D swing reacting to phone tilt)
 *   5: Rippling Wave Bob (vertical bobbing + delicate tilt rock at crest)
 */
public class LiquidIconView extends View {
    private final LauncherPrefs prefs;
    private final LiquidGlassIconEngine engine;
    private AppItem item;
    private Bitmap iconBitmap;
    private boolean showLabel = true;
    private float tiltX = 0f, tiltY = 0f;
    private float phaseOffset = 0f;
    private int autoPersonality = 0; // 0..5 unique per app!
    private boolean lifted = false;

    private float pressScaleX = 1f, pressScaleY = 1f;
    private ValueAnimator bounceAnim;
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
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
        // Deep crisp 3D perspective camera distance for rotationX / rotationY
        setCameraDistance(getResources().getDisplayMetrics().density * 4600f);
    }

    public void bind(AppItem item, boolean showLabel) {
        this.item = item;
        this.showLabel = showLabel;
        this.phaseOffset = ((item.seed & 0xFFF) / 4096f) * 6.28318f;
        this.autoPersonality = Math.abs(item.seed % 6);
        this.shimmerCycleSeed = Math.abs(item.seed % 3800);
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

    public int getPersonalityIndex() {
        int pref = prefs.getIconAnimStyle();
        if (pref == LauncherPrefs.ANIM_STYLE_MIXED) return autoPersonality;
        return Math.max(0, pref - 1);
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
        if (!active) {
            setRotation(0f);
            setRotationX(0f);
            setRotationY(0f);
        } else {
            invalidate();
        }
    }

    public void setLifted(boolean lifted) {
        this.lifted = lifted;
        animate().scaleX(lifted ? 1.20f : 1f).scaleY(lifted ? 1.20f : 1f)
                .alpha(lifted ? 0.94f : 1f)
                .rotation(0f).rotationX(0f).rotationY(0f)
                .setDuration(180)
                .setInterpolator(new OvershootInterpolator(2.0f))
                .start();
    }

    public void animatePressDown() {
        cancelBounce();
        bounceAnim = ValueAnimator.ofFloat(0f, 1f);
        bounceAnim.setDuration(110);
        bounceAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            pressScaleX = 1f + 0.08f * f;
            pressScaleY = 1f - 0.12f * f;
            invalidate();
        });
        bounceAnim.start();
    }

    public void animatePressRelease() {
        cancelBounce();
        final float sx = pressScaleX, sy = pressScaleY;
        bounceAnim = ValueAnimator.ofFloat(0f, 1f);
        bounceAnim.setDuration(360);
        bounceAnim.setInterpolator(new OvershootInterpolator(3.0f));
        bounceAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            pressScaleX = sx + (1f - sx) * f;
            pressScaleY = sy + (1f - sy) * f;
            invalidate();
        });
        bounceAnim.start();
    }

    public void playEntrancePop(long delayMs) {
        setScaleX(0.45f);
        setScaleY(0.45f);
        setAlpha(0f);
        setRotation((autoPersonality % 2 == 0 ? -12f : 12f));
        animate().scaleX(1f).scaleY(1f).alpha(1f).rotation(0f)
                .setStartDelay(delayMs)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(2.1f))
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
        float wobbleAmt = prefs.getIconWobbleStrength() / 100f;
        long now = SystemClock.uptimeMillis();

        float labelSpace = (showLabel && prefs.isShowLabels())
                ? DisplayUtil.sp(getContext(), prefs.getLabelSizeSp()) + DisplayUtil.dp(getContext(), 6f)
                : 0f;

        float availW = w - DisplayUtil.dp(getContext(), 2f);
        float availH = h - labelSpace - DisplayUtil.dp(getContext(), 1f);
        float sizeScale = prefs.getIconSizePercent() / 100f;
        // Let the larger crystal glass layer breathe prominently inside each grid cell!
        float iconSize = Math.min(availW, availH) * 0.96f * Math.min(1.18f, sizeScale);

        float cx = w * 0.5f;
        float cy = (h - labelSpace) * 0.5f;

        // Per-app distinct 3D "hilte hue" animation personality!
        float offX = 0f, offY = 0f;
        float animSX = 1f, animSY = 1f;
        float rotZ = 0f, rotX = 0f, rotY = 0f;
        float dpUnit = DisplayUtil.dp(getContext(), 1f);

        if (hostActive && !batteryMode && !lifted && animMode == LauncherPrefs.ANIM_FULL && wobbleAmt > 0.01f) {
            double t = now * 0.0022 * speedMult + phaseOffset;
            int personality = getPersonalityIndex();
            switch (personality) {
                case 0: // 3D Pendulum Sway
                    rotZ = (float) Math.sin(t) * 4.8f * wobbleAmt;
                    rotY = (float) Math.cos(t * 0.85) * 10.5f * wobbleAmt;
                    rotX = (float) Math.sin(t * 0.7) * 6.5f * wobbleAmt;
                    offY = (float) Math.sin(t * 1.1) * 1.8f * dpUnit * wobbleAmt;
                    break;
                case 1: // Water-Drop Jelly Wobble (squash & stretch!)
                    float j = (float) Math.sin(t * 1.35);
                    animSX = 1f + j * 0.055f * wobbleAmt;
                    animSY = 1f - j * 0.052f * wobbleAmt;
                    offY = (float) Math.cos(t * 1.35) * 2.2f * dpUnit * wobbleAmt;
                    rotZ = (float) Math.sin(t * 0.65) * 2.4f * wobbleAmt;
                    break;
                case 2: // Orbital Figure-8 Float
                    offX = (float) Math.sin(t * 0.9) * 2.6f * dpUnit * wobbleAmt;
                    offY = (float) Math.sin(t * 1.8) * 2.1f * dpUnit * wobbleAmt;
                    rotY = (float) Math.sin(t * 0.9) * 8.5f * wobbleAmt;
                    rotX = (float) Math.cos(t * 1.8) * 5.0f * wobbleAmt;
                    break;
                case 3: // Crystal Shimmer Pulse
                    float pulse = (float) Math.sin(t * 1.25);
                    float ps = 1f + pulse * 0.042f * wobbleAmt;
                    animSX = ps; animSY = ps;
                    rotZ = (float) Math.cos(t * 0.8) * 3.0f * wobbleAmt;
                    rotX = pulse * 6.0f * wobbleAmt;
                    break;
                case 4: // 3D Gyro Rock / Swing
                    rotY = (float) Math.sin(t * 1.05) * 14.5f * wobbleAmt;
                    rotZ = (float) Math.cos(t * 1.05) * 3.6f * wobbleAmt;
                    offX = (float) Math.sin(t * 1.05) * 1.8f * dpUnit * wobbleAmt;
                    break;
                case 5: // Rippling Wave Bob
                default:
                    float wv = (float) Math.sin(t * 1.45);
                    offY = wv * 3.2f * dpUnit * wobbleAmt;
                    rotZ = (float) Math.cos(t * 1.45) * 4.2f * wobbleAmt;
                    rotX = -wv * 8.0f * wobbleAmt;
                    break;
            }
        }

        // Layer live phone gyroscope tilt on top for genuine 3D/4D holographic depth!
        if (!lifted && !batteryMode) {
            float gFactor = (prefs.getParallaxStrength() / 100f);
            rotY += tiltX * 12f * gFactor;
            rotX -= tiltY * 10f * gFactor;
            setRotation(rotZ);
            setRotationX(rotX);
            setRotationY(rotY);
        }

        float finalScaleX = pressScaleX * animSX;
        float finalScaleY = pressScaleY * animSY;
        float half = iconSize * 0.5f;
        drawRect.set(cx - half + offX, cy - half + offY, cx + half + offX, cy + half + offY);

        canvas.save();
        canvas.scale(finalScaleX, finalScaleY, cx + offX, cy + offY);

        if (iconBitmap != null && !iconBitmap.isRecycled()) {
            canvas.drawBitmap(iconBitmap, null, drawRect, bmpPaint);
        } else {
            bmpPaint.setColor(0x55FFFFFF);
            canvas.drawCircle(cx + offX, cy + offY, iconSize * 0.36f, bmpPaint);
            bmpPaint.setColor(0xFFFFFFFF);
        }

        // Dynamic sweeping glossy crystal specular glint (matched with app accent!)
        if (hostActive && !batteryMode && (animMode == LauncherPrefs.ANIM_FULL || animMode == LauncherPrefs.ANIM_SHIMMER)) {
            long period = Math.round((getPersonalityIndex() == 3 ? 2800 : 4200) / Math.max(0.4f, speedMult));
            long local = (now + shimmerCycleSeed) % period;
            if (local < 780L) {
                float p = local / 780f;
                float bandX = drawRect.left - iconSize * 0.45f + iconSize * 1.9f * p;
                clipCircle.reset();
                clipCircle.addCircle(cx + offX, cy + offY - iconSize * 0.025f, iconSize * 0.435f, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clipCircle);
                shimmerPaint.setShader(new LinearGradient(
                        bandX - iconSize * 0.24f, drawRect.top,
                        bandX + iconSize * 0.24f, drawRect.bottom,
                        new int[]{0x00FFFFFF, DisplayUtil.withAlpha(item.accentColor, 76), 0xA8FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.32f, 0.58f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(drawRect, shimmerPaint);
                shimmerPaint.setShader(null);
                canvas.restore();
            }
        }

        // Subtle live gyroscope specular dot glinting inside 3D dome
        if (Math.abs(tiltX) + Math.abs(tiltY) > 0.04f && iconBitmap != null) {
            float gx = cx + offX + tiltX * iconSize * 0.14f;
            float gy = cy + offY - iconSize * 0.13f + tiltY * iconSize * 0.11f;
            glintPaint.setColor(0x46FFFFFF);
            canvas.drawCircle(gx, gy, iconSize * 0.062f, glintPaint);
        }

        canvas.restore();

        // Crisp label below icon (zero per-frame allocations!)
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
            float ly = h - DisplayUtil.dp(getContext(), 3f);
            canvas.drawText(cachedLabelEllipsized, cx, ly, labelPaint);
        }

        if (hostActive && !batteryMode && (animMode == LauncherPrefs.ANIM_FULL || animMode == LauncherPrefs.ANIM_SHIMMER)) {
            postInvalidateOnAnimation();
        }
    }
}
