package com.liquidglass.launcher.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.liquidglass.launcher.R;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Multi-layer 3D parallax Depth Wallpaper & Depth Clock engine.
 * Layers from back to front:
 *   0: Overscanned high-res wallpaper (or transparent for live/system wallpaper)
 *   1: Subtle far depth ridge / atmospheric haze
 *   2: Giant translucent liquid-glass Depth Clock + frosted Date Pill (on Page 1)
 *   3: Sculptural translucent glass foreground subject overlapping clock base (true depth!)
 *   4: Ambient floating bokeh glass bubbles
 */
public class DepthWallpaperView extends View {
    private final LauncherPrefs prefs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clockFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clockStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clockShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path fgPath = new Path();
    private final Path backPath = new Path();
    private final Path crestPath = new Path();
    private final RectF tmpRect = new RectF();

    private Bitmap wallpaperBitmap;
    private int loadedWpMode = -999;
    private long loadedCustomStamp = -1L;

    private float tiltX = 0f, tiltY = 0f;
    private float pageScrollProgress = 0f; // 0 = Page 1, 1 = Page 2, etc.
    private int totalPages = 1;
    private float topInsetPx = 0f;

    private boolean isResumed = false;
    private long lastTickMs = 0L;
    private final Bubble[] bubbles = new Bubble[18];

    private final SimpleDateFormat fmt12 = new SimpleDateFormat("h:mm", Locale.getDefault());
    private final SimpleDateFormat fmt24 = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat fmtSec = new SimpleDateFormat(":ss", Locale.getDefault());
    private final SimpleDateFormat fmtDate = new SimpleDateFormat("EEE, d MMM", Locale.getDefault());
    private final Handler clockHandler = new Handler(Looper.getMainLooper());

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            if (!isResumed) return;
            invalidate();
            long delay = prefs.isShowSeconds() ? 1000L : 15000L;
            clockHandler.postDelayed(this, delay);
        }
    };

    private static final class Bubble {
        float x, y;      // normalized 0..1
        float r;         // dp
        float speed;     // drift speed
        float phase;
        float depth;     // 0.3..1.0
    }

    public DepthWallpaperView(Context context, LauncherPrefs prefs) {
        super(context);
        this.prefs = prefs;
        setWillNotDraw(false);
        initBubbles();
        strokePaint.setStyle(Paint.Style.STROKE);
        clockStrokePaint.setStyle(Paint.Style.STROKE);
        clockFillPaint.setTextAlign(Paint.Align.CENTER);
        clockStrokePaint.setTextAlign(Paint.Align.CENTER);
        clockShadowPaint.setTextAlign(Paint.Align.CENTER);
        datePaint.setTextAlign(Paint.Align.CENTER);
        reloadWallpaperIfNeeded();
    }

    private void initBubbles() {
        Random rnd = new Random(2026);
        for (int i = 0; i < bubbles.length; i++) {
            Bubble b = new Bubble();
            b.x = rnd.nextFloat();
            b.y = rnd.nextFloat();
            b.r = 4f + rnd.nextFloat() * 14f;
            b.speed = 0.008f + rnd.nextFloat() * 0.018f;
            b.phase = rnd.nextFloat() * 6.28318f;
            b.depth = 0.35f + rnd.nextFloat() * 0.75f;
            bubbles[i] = b;
        }
    }

    public void setTopInset(float topInsetPx) {
        if (Math.abs(this.topInsetPx - topInsetPx) > 1f) {
            this.topInsetPx = topInsetPx;
            invalidate();
        }
    }

    public void setTilt(float tx, float ty) {
        this.tiltX = tx;
        this.tiltY = ty;
        invalidate();
    }

    public void setPageScroll(float pageProgress, int totalPages) {
        this.pageScrollProgress = pageProgress;
        this.totalPages = Math.max(1, totalPages);
        invalidate();
    }

    public void onHostResume() {
        isResumed = true;
        lastTickMs = System.currentTimeMillis();
        reloadWallpaperIfNeeded();
        clockHandler.removeCallbacks(clockTicker);
        clockHandler.post(clockTicker);
        invalidate();
    }

    public void onHostPause() {
        isResumed = false;
        clockHandler.removeCallbacks(clockTicker);
    }

    public void forceReloadWallpaper() {
        loadedWpMode = -999;
        reloadWallpaperIfNeeded();
        invalidate();
    }

    public void reloadWallpaperIfNeeded() {
        int mode = prefs.getWallpaperMode();
        long customStamp = prefs.getCustomWallpaperFile().exists()
                ? prefs.getCustomWallpaperFile().lastModified() : 0L;
        if (mode == loadedWpMode && (mode != LauncherPrefs.WP_CUSTOM_GALLERY || customStamp == loadedCustomStamp)) {
            return;
        }
        loadedWpMode = mode;
        loadedCustomStamp = customStamp;

        if (wallpaperBitmap != null && !wallpaperBitmap.isRecycled()) {
            wallpaperBitmap.recycle();
            wallpaperBitmap = null;
        }

        if (mode == LauncherPrefs.WP_SYSTEM_TRANSPARENT) {
            return; // let Android system/live wallpaper show right through!
        }

        try {
            if (mode == LauncherPrefs.WP_CUSTOM_GALLERY) {
                File f = prefs.getCustomWallpaperFile();
                if (f.exists()) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 1;
                    opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                    if (b != null) {
                        wallpaperBitmap = downscaleIfHuge(b, 1440);
                        return;
                    }
                }
            }
            int resId = getWallpaperResId(mode);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565; // ultra RAM-friendly for Realme C83!
            wallpaperBitmap = BitmapFactory.decodeResource(getResources(), resId, opts);
        } catch (Throwable ignored) {
            wallpaperBitmap = null;
        }
    }

    private Bitmap downscaleIfHuge(Bitmap b, int maxDim) {
        int w = b.getWidth(), h = b.getHeight();
        if (Math.max(w, h) <= maxDim) return b;
        float sc = maxDim / (float) Math.max(w, h);
        Bitmap out = Bitmap.createScaledBitmap(b, Math.round(w * sc), Math.round(h * sc), true);
        if (out != b) b.recycle();
        return out;
    }

    private int getWallpaperResId(int mode) {
        switch (mode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA: return R.drawable.wp_midnight_aqua;
            case LauncherPrefs.WP_ROSE_AURA: return R.drawable.wp_rose_aura;
            case LauncherPrefs.WP_EMERALD_MIST: return R.drawable.wp_emerald_mist;
            case LauncherPrefs.WP_OBSIDIAN_PRISM: return R.drawable.wp_obsidian_prism;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default: return R.drawable.wp_crystal_alpine;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        int wpMode = prefs.getWallpaperMode();
        boolean isLight = prefs.isWallpaperLight();
        float pStrength = prefs.getParallaxStrength() / 100f;
        float scrollShift = (totalPages > 1)
                ? (pageScrollProgress / Math.max(1, totalPages - 1) - 0.5f) : 0f;

        // Parallax shifts (in px)
        float maxPx = DisplayUtil.dp(getContext(), 22f) * pStrength;
        float bgOx = -tiltX * maxPx * 0.55f - scrollShift * DisplayUtil.dp(getContext(), 26f);
        float bgOy = -tiltY * maxPx * 0.45f;

        float backRidgeOx = -tiltX * maxPx * 0.80f - scrollShift * DisplayUtil.dp(getContext(), 38f);
        float backRidgeOy = -tiltY * maxPx * 0.55f;

        float clockOx = tiltX * maxPx * 0.30f;
        float clockOy = tiltY * maxPx * 0.25f;

        float fgOx = tiltX * maxPx * 1.10f - scrollShift * DisplayUtil.dp(getContext(), 54f);
        float fgOy = tiltY * maxPx * 0.72f;

        // ====== LAYER 0: FAR WALLPAPER (or transparent for live wallpaper) ======
        if (wpMode != LauncherPrefs.WP_SYSTEM_TRANSPARENT && wallpaperBitmap != null && !wallpaperBitmap.isRecycled()) {
            drawOverscannedBitmap(canvas, wallpaperBitmap, w, h, 1.09f, bgOx, bgOy);
        } else if (wpMode == LauncherPrefs.WP_SYSTEM_TRANSPARENT) {
            // Subtle atmospheric glass veil keeps icons & depth clock super legible over ANY live wallpaper
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x240A1424, 0x08000000, 0x260A1424},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        } else {
            paint.setShader(new LinearGradient(0, 0, w, h,
                    isLight ? 0xFFEAF0FA : 0xFF0A1628,
                    isLight ? 0xFFD2DCEE : 0xFF13485E, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        // ====== LAYER 1: SOFT FAR DEPTH RIDGE (behind clock) ======
        boolean showFg = prefs.isShowDepthForeground();
        float horizonY = h * (0.285f + (prefs.getClockDepthOffset() / 100f) * 0.14f);
        if (showFg) {
            drawBackAtmosphereLayer(canvas, w, h, horizonY, wpMode, backRidgeOx, backRidgeOy);
        }

        // ====== LAYER 2: GIANT TRANSLUCENT LIQUID-GLASS DEPTH CLOCK ======
        float clockVis = DisplayUtil.clampf(1f - Math.abs(pageScrollProgress) * 1.15f, 0f, 1f);
        if (prefs.getClockStyle() != LauncherPrefs.CLOCK_HIDDEN && clockVis > 0.01f) {
            drawDepthClock(canvas, w, h, horizonY, clockVis, clockOx, clockOy, wpMode, isLight);
        }

        // ====== LAYER 3: SCULPTURAL GLASS FOREGROUND CUTOUT (IN FRONT OF CLOCK BASE!) ======
        if (showFg && clockVis > 0.01f) {
            drawForegroundDepthSubject(canvas, w, h, horizonY, clockVis, fgOx, fgOy, wpMode);
        }

        // ====== LAYER 4: AMBIENT FLOATING WATER/GLASS BOKEH BUBBLES ======
        boolean animateBubbles = prefs.isShowFloatingBubbles()
                && prefs.getPerfMode() != LauncherPrefs.PERF_BATTERY
                && prefs.getIconAnimMode() != LauncherPrefs.ANIM_OFF;
        if (animateBubbles) {
            drawFloatingBubbles(canvas, w, h, wpMode, isLight, tiltX, tiltY, maxPx);
        }
    }

    private void drawOverscannedBitmap(Canvas canvas, Bitmap bmp, int w, int h,
                                       float overscan, float ox, float oy) {
        int bw = bmp.getWidth(), bh = bmp.getHeight();
        float scale = Math.max(w / (float) bw, h / (float) bh) * overscan;
        float dw = bw * scale;
        float dh = bh * scale;
        float left = (w - dw) * 0.5f + ox;
        float top = (h - dh) * 0.5f + oy;
        tmpRect.set(left, top, left + dw, top + dh);
        paint.setFilterBitmap(true);
        paint.setAlpha(255);
        canvas.drawBitmap(bmp, null, tmpRect, paint);
    }

    private void drawBackAtmosphereLayer(Canvas canvas, int w, int h, float horizonY,
                                         int wpMode, float ox, float oy) {
        backPath.reset();
        float startY = horizonY + h * 0.02f + oy;
        float ext = w * 0.16f;
        backPath.moveTo(-ext, h);
        backPath.lineTo(-ext, startY);
        backPath.cubicTo(w * 0.18f + ox, startY - h * 0.08f,
                w * 0.34f + ox, startY - h * 0.12f,
                w * 0.52f + ox, startY - h * 0.03f);
        backPath.cubicTo(w * 0.72f + ox, startY - h * 0.13f,
                w * 0.88f + ox, startY - h * 0.06f,
                w + ext, startY - h * 0.02f);
        backPath.lineTo(w + ext, h);
        backPath.close();

        int cTop, cBot;
        switch (wpMode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA:
                cTop = 0x48105478; cBot = 0x10041428; break;
            case LauncherPrefs.WP_ROSE_AURA:
                cTop = 0x55E2B8D8; cBot = 0x10B482AC; break;
            case LauncherPrefs.WP_EMERALD_MIST:
                cTop = 0x4A1D5D5A; cBot = 0x0C0F2E2F; break;
            case LauncherPrefs.WP_OBSIDIAN_PRISM:
                cTop = 0x42263358; cBot = 0x080A0C16; break;
            case LauncherPrefs.WP_SYSTEM_TRANSPARENT:
                cTop = 0x1CFFFFFF; cBot = 0x04FFFFFF; break;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default:
                cTop = 0x62C6DAEE; cBot = 0x10EBF2FA; break;
        }
        paint.setShader(new LinearGradient(0, startY - h * 0.12f, 0, startY + h * 0.24f,
                cTop, cBot, Shader.TileMode.CLAMP));
        canvas.drawPath(backPath, paint);
        paint.setShader(null);
    }

    private void drawDepthClock(Canvas canvas, int w, int h, float horizonY,
                                float clockVis, float ox, float oy, int wpMode, boolean isLight) {
        int style = prefs.getClockStyle();
        Date now = new Date();
        String timeStr = (prefs.isClock24Hour() ? fmt24 : fmt12).format(now);
        if (prefs.isShowSeconds()) timeStr += fmtSec.format(now);
        String dateStr = fmtDate.format(now).toUpperCase(Locale.getDefault());

        float sizeScale = prefs.getClockSizePercent() / 100f;
        float baseAlpha = prefs.getClockOpacityPercent() / 100f * clockVis;
        float textSize = Math.min(w * 0.30f, DisplayUtil.sp(getContext(), 116f)) * sizeScale;

        if (prefs.isShowSeconds()) textSize *= 0.72f;

        Typeface tf;
        float scaleX = 1f;
        float strokeW = DisplayUtil.dp(getContext(), 1.8f);
        switch (style) {
            case LauncherPrefs.CLOCK_GLASS_SERIF:
                tf = Typeface.create(Typeface.SERIF, Typeface.BOLD);
                scaleX = 0.94f;
                break;
            case LauncherPrefs.CLOCK_TALL_CRYSTAL:
                tf = Typeface.create("sans-serif-condensed", Typeface.BOLD);
                scaleX = 0.86f;
                textSize *= 1.12f;
                break;
            case LauncherPrefs.CLOCK_MINIMAL_BOLD:
                tf = Typeface.create("sans-serif", Typeface.BOLD);
                scaleX = 1.0f;
                break;
            case LauncherPrefs.CLOCK_NEON_FROST:
                tf = Typeface.create("sans-serif-light", Typeface.NORMAL);
                scaleX = 0.98f;
                strokeW = DisplayUtil.dp(getContext(), 2.2f);
                break;
            case LauncherPrefs.CLOCK_MODERN_ROUNDED:
            default:
                tf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
                scaleX = 0.98f;
                break;
        }

        // Clock rests slightly behind the foreground ridge so ridge overlaps lower ~18% of numerals!
        float clockBaseline = horizonY - h * 0.008f + oy;
        float cx = w * 0.5f + ox;

        canvas.save();
        float recedeScale = 0.88f + 0.12f * clockVis;
        canvas.scale(recedeScale, recedeScale, w * 0.5f, clockBaseline - textSize * 0.3f);

        // Date pill floating cleanly above the clock
        if (prefs.isShowDatePill()) {
            datePaint.setTextSize(DisplayUtil.sp(getContext(), 12.5f));
            datePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            datePaint.setLetterSpacing(0.14f);
            float tw = datePaint.measureText(dateStr);
            float pillW = tw + DisplayUtil.dp(getContext(), 28f);
            float pillH = DisplayUtil.dp(getContext(), 28f);
            float pillY = Math.max(topInsetPx + DisplayUtil.dp(getContext(), 12f),
                    clockBaseline - textSize * 0.96f - pillH * 0.5f);
            RectF pillRect = new RectF(cx - pillW * 0.5f, pillY - pillH * 0.5f,
                    cx + pillW * 0.5f, pillY + pillH * 0.5f);

            canvas.save();
            // Apply clock fade softly
            int save = canvas.saveLayerAlpha(pillRect.left - 8, pillRect.top - 8,
                    pillRect.right + 8, pillRect.bottom + 8, Math.round(255 * clockVis));
            GlassStyleHelper.drawLiquidGlassPanel(canvas, pillRect, pillH * 0.5f, prefs, false);
            datePaint.setColor(isLight ? 0xDD1A2540 : 0xF0F5FAFF);
            Paint.FontMetrics dfm = datePaint.getFontMetrics();
            canvas.drawText(dateStr, cx, pillY - (dfm.ascent + dfm.descent) * 0.5f, datePaint);
            canvas.restoreToCount(save);
            canvas.restore();
        }

        // Soft 3D depth cast shadow behind numerals
        clockShadowPaint.setTypeface(tf);
        clockShadowPaint.setTextSize(textSize);
        clockShadowPaint.setTextScaleX(scaleX);
        clockShadowPaint.setColor(DisplayUtil.withAlpha(isLight ? 0xFF1A3058 : 0xFF000612,
                Math.round((isLight ? 52 : 118) * baseAlpha)));
        canvas.drawText(timeStr, cx + DisplayUtil.dp(getContext(), 3f),
                clockBaseline + DisplayUtil.dp(getContext(), 6f), clockShadowPaint);

        // Translucent frosted liquid-glass gradient fill
        clockFillPaint.setTypeface(tf);
        clockFillPaint.setTextSize(textSize);
        clockFillPaint.setTextScaleX(scaleX);
        int topCol, botCol;
        if (style == LauncherPrefs.CLOCK_NEON_FROST) {
            topCol = DisplayUtil.withAlpha(0xFFE0FAFF, Math.round(215 * baseAlpha));
            botCol = DisplayUtil.withAlpha(wpMode == LauncherPrefs.WP_ROSE_AURA ? 0xFFFF9BD6 : 0xFF56E0FF,
                    Math.round(135 * baseAlpha));
        } else if (isLight) {
            topCol = DisplayUtil.withAlpha(0xFF1D2C4D, Math.round(195 * baseAlpha));
            botCol = DisplayUtil.withAlpha(0xFF5A79A8, Math.round(88 * baseAlpha));
        } else {
            topCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(238 * baseAlpha));
            botCol = DisplayUtil.withAlpha(0xFFBFE4FF, Math.round(108 * baseAlpha));
        }
        clockFillPaint.setShader(new LinearGradient(0, clockBaseline - textSize * 0.85f,
                0, clockBaseline + textSize * 0.08f, topCol, botCol, Shader.TileMode.CLAMP));
        canvas.drawText(timeStr, cx, clockBaseline, clockFillPaint);
        clockFillPaint.setShader(null);

        // Crisp liquid-crystal specular outline
        clockStrokePaint.setTypeface(tf);
        clockStrokePaint.setTextSize(textSize);
        clockStrokePaint.setTextScaleX(scaleX);
        clockStrokePaint.setStrokeWidth(strokeW);
        clockStrokePaint.setShader(new LinearGradient(cx - textSize, clockBaseline - textSize * 0.8f,
                cx + textSize, clockBaseline,
                new int[]{
                        DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((isLight ? 210 : 225) * baseAlpha)),
                        DisplayUtil.withAlpha(0xFF9AD8FF, Math.round(115 * baseAlpha)),
                        DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((isLight ? 150 : 185) * baseAlpha))
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawText(timeStr, cx, clockBaseline, clockStrokePaint);
        clockStrokePaint.setShader(null);

        canvas.restore();
    }

    /**
     * Sculptural translucent liquid-glass foreground ridge rendered IN FRONT OF the
     * clock's lower edge — delivering authentic 3D depth-wallpaper occlusion!
     */
    private void drawForegroundDepthSubject(Canvas canvas, int w, int h, float horizonY,
                                            float vis, float ox, float oy, int wpMode) {
        float ext = w * 0.18f;
        // Base peaks rise slightly above clockBaseline (~6% of clock height) to overlap numerals convincingly!
        float baseLine = horizonY + h * 0.014f + oy;

        fgPath.reset();
        crestPath.reset();

        if (wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE || wpMode == LauncherPrefs.WP_EMERALD_MIST) {
            // Crisp crystalline alpine mountain peaks (sharp sculpted glass facets!)
            float x0 = -ext, y0 = baseLine + h * 0.04f;
            float x1 = w * 0.16f + ox, y1 = baseLine - h * 0.036f;
            float x2 = w * 0.31f + ox, y2 = baseLine - h * 0.004f;
            float x3 = w * 0.50f + ox, y3 = baseLine - h * 0.062f; // center crystal peak overlaps clock!
            float x4 = w * 0.67f + ox, y4 = baseLine - h * 0.010f;
            float x5 = w * 0.85f + ox, y5 = baseLine - h * 0.044f;
            float x6 = w + ext, y6 = baseLine + h * 0.045f;

            fgPath.moveTo(x0, h);
            fgPath.lineTo(x0, y0);
            fgPath.quadTo(x1 * 0.6f, y0 * 0.5f + y1 * 0.5f, x1, y1);
            fgPath.lineTo(x2, y2);
            fgPath.lineTo(x3, y3);
            fgPath.lineTo(x4, y4);
            fgPath.lineTo(x5, y5);
            fgPath.lineTo(x6, y6);
            fgPath.lineTo(x6, h);
            fgPath.close();

            crestPath.moveTo(x0, y0);
            crestPath.quadTo(x1 * 0.6f, y0 * 0.5f + y1 * 0.5f, x1, y1);
            crestPath.lineTo(x2, y2);
            crestPath.lineTo(x3, y3);
            crestPath.lineTo(x4, y4);
            crestPath.lineTo(x5, y5);
            crestPath.lineTo(x6, y6);
        } else {
            // Smooth liquid-glass ocean wave / frosted quartz dune crest
            float yStart = baseLine + h * 0.012f;
            fgPath.moveTo(-ext, h);
            fgPath.lineTo(-ext, yStart);
            fgPath.cubicTo(w * 0.16f + ox, baseLine - h * 0.056f,
                    w * 0.34f + ox, baseLine - h * 0.048f,
                    w * 0.50f + ox, baseLine - h * 0.012f);
            fgPath.cubicTo(w * 0.68f + ox, baseLine - h * 0.058f,
                    w * 0.86f + ox, baseLine - h * 0.046f,
                    w + ext, baseLine + h * 0.015f);
            fgPath.lineTo(w + ext, h);
            fgPath.close();

            crestPath.moveTo(-ext, yStart);
            crestPath.cubicTo(w * 0.16f + ox, baseLine - h * 0.056f,
                    w * 0.34f + ox, baseLine - h * 0.048f,
                    w * 0.50f + ox, baseLine - h * 0.012f);
            crestPath.cubicTo(w * 0.68f + ox, baseLine - h * 0.058f,
                    w * 0.86f + ox, baseLine - h * 0.046f,
                    w + ext, baseLine + h * 0.015f);
        }

        int a = Math.round(255 * vis);
        int topFill, midFill, botFill, rimCol;
        switch (wpMode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA:
                topFill = DisplayUtil.withAlpha(0xFF0E6884, Math.round(168 * vis));
                midFill = DisplayUtil.withAlpha(0xFF082C46, Math.round(125 * vis));
                botFill = 0x00041424;
                rimCol = DisplayUtil.withAlpha(0xFF7AF4FF, Math.round(195 * vis));
                break;
            case LauncherPrefs.WP_ROSE_AURA:
                topFill = DisplayUtil.withAlpha(0xFFF6D9EB, Math.round(195 * vis));
                midFill = DisplayUtil.withAlpha(0xFFE0B4D8, Math.round(128 * vis));
                botFill = 0x00D8A6D0;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(230 * vis));
                break;
            case LauncherPrefs.WP_EMERALD_MIST:
                topFill = DisplayUtil.withAlpha(0xFF28736E, Math.round(182 * vis));
                midFill = DisplayUtil.withAlpha(0xFF144244, Math.round(115 * vis));
                botFill = 0x000C282B;
                rimCol = DisplayUtil.withAlpha(0xFFD6FFE8, Math.round(170 * vis));
                break;
            case LauncherPrefs.WP_OBSIDIAN_PRISM:
                topFill = DisplayUtil.withAlpha(0xFF1C2438, Math.round(188 * vis));
                midFill = DisplayUtil.withAlpha(0xFF0E111C, Math.round(125 * vis));
                botFill = 0x0006070B;
                rimCol = DisplayUtil.withAlpha(0xFFBA9BFF, Math.round(185 * vis));
                break;
            case LauncherPrefs.WP_SYSTEM_TRANSPARENT:
                topFill = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(62 * vis));
                midFill = DisplayUtil.withAlpha(0xFFDDEEFF, Math.round(24 * vis));
                botFill = 0x00FFFFFF;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(145 * vis));
                break;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default:
                topFill = DisplayUtil.withAlpha(0xFFD8E6F5, Math.round(215 * vis));
                midFill = DisplayUtil.withAlpha(0xFFE8EFF9, Math.round(135 * vis));
                botFill = 0x00EAF0F8;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(245 * vis));
                break;
        }

        paint.setShader(new LinearGradient(0, baseLine - h * 0.065f, 0, baseLine + h * 0.16f,
                new int[]{topFill, midFill, botFill},
                new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(fgPath, paint);
        paint.setShader(null);

        // Specular faceted glass peak highlight for Crystal Alpine
        if (wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE || wpMode == LauncherPrefs.WP_OBSIDIAN_PRISM) {
            Path facet = new Path();
            facet.moveTo(w * 0.50f + ox, baseLine - h * 0.062f);
            facet.lineTo(w * 0.43f + ox, baseLine + h * 0.04f);
            facet.lineTo(w * 0.51f + ox, baseLine + h * 0.055f);
            facet.close();
            paint.setShader(new LinearGradient(w * 0.50f + ox, baseLine - h * 0.062f,
                    w * 0.44f + ox, baseLine + h * 0.055f,
                    DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE ? 140 : 65) * vis)),
                    0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawPath(facet, paint);
            paint.setShader(null);
        }

        // Sharp translucent crystal crest rim line
        strokePaint.setStrokeWidth(DisplayUtil.dp(getContext(), 2.2f));
        if (wpMode == LauncherPrefs.WP_OBSIDIAN_PRISM) {
            strokePaint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x4442E2FF, DisplayUtil.withAlpha(0xFFA078FF, a), DisplayUtil.withAlpha(0xFFFF68B8, a), 0x4442E2FF},
                    null, Shader.TileMode.CLAMP));
        } else {
            strokePaint.setColor(rimCol);
        }
        canvas.drawPath(crestPath, strokePaint);
        strokePaint.setShader(null);
    }

    private void drawFloatingBubbles(Canvas canvas, int w, int h, int wpMode, boolean isLight,
                                     float tx, float ty, float maxPx) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastTickMs) / 1000f));
        lastTickMs = now;
        float speedMult = prefs.getAnimSpeedPercent() / 100f;

        for (Bubble b : bubbles) {
            if (isResumed) {
                b.y -= b.speed * dt * speedMult;
                if (b.y < -0.06f) {
                    b.y = 1.06f;
                    b.x = (b.x + 0.37f) % 1.0f;
                }
            }
            float px = b.x * w + (float) Math.sin(now * 0.0008 + b.phase) * DisplayUtil.dp(getContext(), 10f)
                    + tx * maxPx * 1.45f * b.depth;
            float py = b.y * h + ty * maxPx * 1.25f * b.depth;
            float rad = DisplayUtil.dp(getContext(), b.r) * (0.75f + 0.35f * b.depth);

            int rimAlpha = isLight ? 72 : 52;
            int coreAlpha = isLight ? 36 : 22;
            paint.setShader(new RadialGradient(px - rad * 0.32f, py - rad * 0.34f, rad * 1.1f,
                    new int[]{
                            DisplayUtil.withAlpha(0xFFFFFFFF, coreAlpha + 36),
                            DisplayUtil.withAlpha(wpMode == LauncherPrefs.WP_MIDNIGHT_AQUA ? 0xFF7AF4FF : 0xFFFFFFFF, coreAlpha),
                            DisplayUtil.withAlpha(0xFFFFFFFF, 0)
                    },
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(px, py, rad, paint);
            paint.setShader(null);

            strokePaint.setStrokeWidth(DisplayUtil.dp(getContext(), 0.9f));
            strokePaint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF, rimAlpha));
            canvas.drawCircle(px, py, rad, strokePaint);
        }

        if (isResumed && prefs.getPerfMode() != LauncherPrefs.PERF_BATTERY) {
            postInvalidateOnAnimation();
        }
    }
}
