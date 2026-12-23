package com.liquidglass.launcher.engine;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
 * Multi-plane 3D / 4D Living Parallax Depth Wallpaper & Depth Clock engine (v2.0).
 *
 * 6 exponentially separated depth planes driven by BOTH gyroscope tilt AND smooth
 * living 4D breathing/sway motion so the scene feels genuinely holographic ("hilte hue"):
 *   Plane 0 (Z = -0.60): 3D perspective-tilted wallpaper + breathing zoom
 *   Plane 1 (Z = -0.35): Sweeping volumetric aurora / prism light shafts
 *   Plane 2 (Z = -0.15): Far misty atmospheric ridge
 *   Plane 3 (Z = +0.10): 3D perspective liquid-glass Depth Clock + frosted Date Pill
 *   Plane 4 (Z = +0.45): Sculptural translucent crystal foreground cutout overlapping clock base
 *   Plane 5 (Z = +0.85): Foreground 4D drifting refractive glass spheres & sparkling droplets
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
    private final Path rayPath = new Path();
    private final RectF tmpRect = new RectF();
    private final Camera cam3d = new Camera();
    private final Matrix mat3d = new Matrix();

    private Bitmap wallpaperBitmap;
    private int loadedWpMode = -999;
    private long loadedCustomStamp = -1L;
    private int wpAccentTop = 0xFF3E689A;
    private int wpAccentMid = 0xFF7CA4DE;
    private int wpAccentBot = 0xFF5CE1FF;

    private float tiltX = 0f, tiltY = 0f;
    private float pageScrollProgress = 0f;
    private int totalPages = 1;
    private float topInsetPx = 0f;

    private boolean isResumed = false;
    private long lastTickMs = 0L;
    private final Bubble[] bubbles = new Bubble[22];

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
        float x, y;
        float r;
        float speed;
        float phase;
        float depth;
        boolean crispDrop;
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
            b.r = (i < 6) ? (12f + rnd.nextFloat() * 14f) : (3.5f + rnd.nextFloat() * 10f);
            b.speed = 0.010f + rnd.nextFloat() * 0.022f;
            b.phase = rnd.nextFloat() * 6.28318f;
            b.depth = (i < 6) ? (0.85f + rnd.nextFloat() * 0.45f) : (0.30f + rnd.nextFloat() * 0.65f);
            b.crispDrop = (i < 8);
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
            return;
        }

        try {
            if (mode == LauncherPrefs.WP_CUSTOM_GALLERY) {
                File f = prefs.getCustomWallpaperFile();
                if (f.exists()) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                    if (b != null) {
                        wallpaperBitmap = downscaleIfHuge(b, 1440);
                        extractWallpaperPalette(wallpaperBitmap);
                        return;
                    }
                }
            }
            int resId = getWallpaperResId(mode);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            wallpaperBitmap = BitmapFactory.decodeResource(getResources(), resId, opts);
            if (wallpaperBitmap != null) extractWallpaperPalette(wallpaperBitmap);
        } catch (Throwable ignored) {
            wallpaperBitmap = null;
        }
    }

    private void extractWallpaperPalette(Bitmap bmp) {
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] topAvg = new int[3], botAvg = new int[3];
            int tc = 0, bc = 0;
            int stepX = Math.max(4, w / 16);
            int stepY = Math.max(4, h / 20);
            for (int y = stepY; y < h - stepY; y += stepY) {
                for (int x = stepX; x < w - stepX; x += stepX) {
                    int p = bmp.getPixel(x, y);
                    int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                    if (y < h / 2) {
                        topAvg[0] += r; topAvg[1] += g; topAvg[2] += b; tc++;
                    } else {
                        botAvg[0] += r; botAvg[1] += g; botAvg[2] += b; bc++;
                    }
                }
            }
            if (tc > 0 && bc > 0) {
                int avgTop = android.graphics.Color.rgb(topAvg[0] / tc, topAvg[1] / tc, topAvg[2] / tc);
                int avgBot = android.graphics.Color.rgb(botAvg[0] / bc, botAvg[1] / bc, botAvg[2] / bc);
                // Keep clock legible & lustrous against its own wallpaper!
                boolean topLight = DisplayUtil.luminance(avgTop) > 0.58f;
                wpAccentTop = topLight
                        ? DisplayUtil.lerpColor(avgBot, 0xFF182A52, 0.52f)
                        : DisplayUtil.lerpColor(avgTop, 0xFFFFFFFF, 0.72f);
                wpAccentMid = DisplayUtil.boostSaturation(avgBot, 1.35f);
                wpAccentBot = topLight
                        ? DisplayUtil.boostSaturation(DisplayUtil.lerpColor(avgBot, 0xFF3E78FF, 0.40f), 1.35f)
                        : DisplayUtil.boostSaturation(DisplayUtil.lerpColor(avgBot, 0xFF66EEFF, 0.45f), 1.35f);
            }
        } catch (Throwable ignored) {}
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
        boolean batteryMode = prefs.getPerfMode() == LauncherPrefs.PERF_BATTERY;
        boolean living4D = prefs.isLivingParallax4D() && !batteryMode;
        float pStrength = prefs.getParallaxStrength() / 100f;
        float scrollShift = (totalPages > 1)
                ? (pageScrollProgress / Math.max(1, totalPages - 1) - 0.5f) : 0f;

        // Combine REAL gyroscope tilt with living 4D figure-8 camera sway ("hilte hue 4D parallax"!)
        long nowUp = SystemClock.uptimeMillis();
        float speedMult = prefs.getAnimSpeedPercent() / 100f;
        double t4 = nowUp * 0.00075 * speedMult;
        float autoSwayX = living4D ? (float) Math.sin(t4) * 0.38f : 0f;
        float autoSwayY = living4D ? (float) Math.sin(t4 * 1.65) * 0.28f : 0f;
        float breathZoom = living4D ? (1.13f + (float) Math.sin(t4 * 0.85) * 0.025f) : 1.11f;

        float effX = DisplayUtil.clampf(tiltX * 1.25f + autoSwayX, -1.35f, 1.35f);
        float effY = DisplayUtil.clampf(tiltY * 1.25f + autoSwayY, -1.35f, 1.35f);

        // Exponential Z-plane parallax shifts for true 4D holographic depth!
        float maxPx = DisplayUtil.dp(getContext(), 28f) * pStrength;
        float bgOx = -effX * maxPx * 0.58f - scrollShift * DisplayUtil.dp(getContext(), 34f);
        float bgOy = -effY * maxPx * 0.45f;

        float backRidgeOx = -effX * maxPx * 0.92f - scrollShift * DisplayUtil.dp(getContext(), 48f);
        float backRidgeOy = -effY * maxPx * 0.60f;

        float clockOx = effX * maxPx * 0.42f;
        float clockOy = effY * maxPx * 0.32f;

        float fgOx = effX * maxPx * 1.42f - scrollShift * DisplayUtil.dp(getContext(), 72f);
        float fgOy = effY * maxPx * 0.92f;

        // ====== PLANE 0: 3D PERSPECTIVE OVERSCANNED WALLPAPER ======
        if (wpMode != LauncherPrefs.WP_SYSTEM_TRANSPARENT && wallpaperBitmap != null && !wallpaperBitmap.isRecycled()) {
            draw3DWarpWallpaper(canvas, wallpaperBitmap, w, h, breathZoom, bgOx, bgOy,
                    effX * 5.2f * pStrength, effY * 4.2f * pStrength);
        } else if (wpMode == LauncherPrefs.WP_SYSTEM_TRANSPARENT) {
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x240A1424, 0x06000000, 0x260A1424},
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

        // ====== PLANE 1: SWEEPING 4D VOLUMETRIC AURORA / PRISM LIGHT SHAFTS ======
        if (living4D || pStrength > 0.05f) {
            drawVolumetricLightRays(canvas, w, h, t4, effX, wpMode, isLight);
        }

        // ====== PLANE 2: FAR ATMOSPHERIC DEPTH RIDGE ======
        boolean showFg = prefs.isShowDepthForeground();
        float horizonY = h * (0.285f + (prefs.getClockDepthOffset() / 100f) * 0.14f);
        if (showFg) {
            drawBackAtmosphereLayer(canvas, w, h, horizonY, wpMode, backRidgeOx, backRidgeOy);
        }

        // ====== PLANE 3: 3D PERSPECTIVE LIQUID-GLASS DEPTH CLOCK ======
        float clockVis = DisplayUtil.clampf(1f - Math.abs(pageScrollProgress) * 1.15f, 0f, 1f);
        if (prefs.getClockStyle() != LauncherPrefs.CLOCK_HIDDEN && clockVis > 0.01f) {
            drawDepthClock3D(canvas, w, h, horizonY, clockVis, clockOx, clockOy,
                    effX * 9.5f * pStrength, effY * 6.5f * pStrength, wpMode, isLight, (float) t4);
        }

        // ====== PLANE 4: SCULPTURAL GLASS FOREGROUND CUTOUT (OVERLAPS CLOCK BASE!) ======
        if (showFg && clockVis > 0.01f) {
            drawForegroundDepthSubject(canvas, w, h, horizonY, clockVis, fgOx, fgOy, wpMode, (float) t4);
        }

        // ====== PLANE 5: 4D FLOATING GLASS SPHERES & REFRACTIVE WATER DROPLETS ======
        boolean animateBubbles = prefs.isShowFloatingBubbles() && !batteryMode
                && prefs.getIconAnimMode() != LauncherPrefs.ANIM_OFF;
        if (animateBubbles) {
            drawFloatingBubbles(canvas, w, h, wpMode, isLight, effX, effY, maxPx);
        }

        if (isResumed && (living4D || animateBubbles)) {
            postInvalidateOnAnimation();
        }
    }

    private void draw3DWarpWallpaper(Canvas canvas, Bitmap bmp, int w, int h,
                                     float overscan, float ox, float oy,
                                     float yawDeg, float pitchDeg) {
        int bw = bmp.getWidth(), bh = bmp.getHeight();
        float scale = Math.max(w / (float) bw, h / (float) bh) * overscan;
        float dw = bw * scale;
        float dh = bh * scale;
        float left = (w - dw) * 0.5f + ox;
        float top = (h - dh) * 0.5f + oy;

        canvas.save();
        cam3d.save();
        cam3d.setLocation(0f, 0f, -26f);
        cam3d.rotateY(yawDeg);
        cam3d.rotateX(-pitchDeg);
        cam3d.getMatrix(mat3d);
        cam3d.restore();
        mat3d.preTranslate(-w * 0.5f, -h * 0.5f);
        mat3d.postTranslate(w * 0.5f, h * 0.5f);
        canvas.concat(mat3d);

        tmpRect.set(left, top, left + dw, top + dh);
        paint.setFilterBitmap(true);
        paint.setAlpha(255);
        canvas.drawBitmap(bmp, null, tmpRect, paint);
        canvas.restore();
    }

    private void drawVolumetricLightRays(Canvas canvas, int w, int h, double t4,
                                         float effX, int wpMode, boolean isLight) {
        int rayCol;
        switch (wpMode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA: rayCol = 0x264CE8FF; break;
            case LauncherPrefs.WP_ROSE_AURA: rayCol = 0x2EFFC0E4; break;
            case LauncherPrefs.WP_EMERALD_MIST: rayCol = 0x2692FFE0; break;
            case LauncherPrefs.WP_OBSIDIAN_PRISM: rayCol = 0x289D6BFF; break;
            case LauncherPrefs.WP_SYSTEM_TRANSPARENT: rayCol = 0x18FFFFFF; break;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default: rayCol = 0x38FFFFFF; break;
        }

        for (int i = 0; i < 2; i++) {
            float sweep = (float) Math.sin(t4 * (0.7 + i * 0.35) + i * 2.1f);
            float topX = w * (0.28f + i * 0.42f) + sweep * w * 0.16f - effX * w * 0.08f;
            float botX = topX + w * (i == 0 ? 0.34f : -0.26f);
            float halfW = w * (0.14f + i * 0.04f);

            rayPath.reset();
            rayPath.moveTo(topX - halfW * 0.5f, -h * 0.05f);
            rayPath.lineTo(topX + halfW * 0.5f, -h * 0.05f);
            rayPath.lineTo(botX + halfW * 1.3f, h * 0.85f);
            rayPath.lineTo(botX - halfW * 1.3f, h * 0.85f);
            rayPath.close();

            paint.setShader(new LinearGradient(topX, 0, botX, h * 0.72f,
                    new int[]{rayCol, isLight ? 0x0AFFFFFF : 0x05FFFFFF, 0x00000000},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(rayPath, paint);
            paint.setShader(null);
        }
    }

    private void drawBackAtmosphereLayer(Canvas canvas, int w, int h, float horizonY,
                                         int wpMode, float ox, float oy) {
        backPath.reset();
        float startY = horizonY + h * 0.02f + oy;
        float ext = w * 0.22f;
        backPath.moveTo(-ext, h);
        backPath.lineTo(-ext, startY);
        backPath.cubicTo(w * 0.18f + ox, startY - h * 0.085f,
                w * 0.34f + ox, startY - h * 0.13f,
                w * 0.52f + ox, startY - h * 0.032f);
        backPath.cubicTo(w * 0.72f + ox, startY - h * 0.135f,
                w * 0.88f + ox, startY - h * 0.065f,
                w + ext, startY - h * 0.02f);
        backPath.lineTo(w + ext, h);
        backPath.close();

        int cTop, cBot;
        switch (wpMode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA: cTop = 0x5512648C; cBot = 0x10041428; break;
            case LauncherPrefs.WP_ROSE_AURA: cTop = 0x5EE6B8DC; cBot = 0x10B482AC; break;
            case LauncherPrefs.WP_EMERALD_MIST: cTop = 0x521F6A66; cBot = 0x0C0F2E2F; break;
            case LauncherPrefs.WP_OBSIDIAN_PRISM: cTop = 0x4A303E6E; cBot = 0x080A0C16; break;
            case LauncherPrefs.WP_SYSTEM_TRANSPARENT: cTop = 0x20FFFFFF; cBot = 0x04FFFFFF; break;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default: cTop = 0x6EC6DAEE; cBot = 0x10EBF2FA; break;
        }
        paint.setShader(new LinearGradient(0, startY - h * 0.13f, 0, startY + h * 0.25f,
                cTop, cBot, Shader.TileMode.CLAMP));
        canvas.drawPath(backPath, paint);
        paint.setShader(null);
    }

    private void drawDepthClock3D(Canvas canvas, int w, int h, float horizonY,
                                  float clockVis, float ox, float oy,
                                  float yawDeg, float pitchDeg,
                                  int wpMode, boolean isLight, float t4) {
        int style = prefs.getClockStyle();
        Date now = new Date();
        String timeStr = (prefs.isClock24Hour() ? fmt24 : fmt12).format(now);
        if (prefs.isShowSeconds()) timeStr += fmtSec.format(now);
        String dateStr = fmtDate.format(now).toUpperCase(Locale.getDefault());

        float sizeScale = prefs.getClockSizePercent() / 100f;
        float baseAlpha = prefs.getClockOpacityPercent() / 100f * clockVis;
        float textSize = Math.min(w * 0.305f, DisplayUtil.sp(getContext(), 118f)) * sizeScale;
        if (prefs.isShowSeconds()) textSize *= 0.72f;

        Typeface tf;
        float scaleX = 1f;
        float strokeW = DisplayUtil.dp(getContext(), 1.9f);
        switch (style) {
            case LauncherPrefs.CLOCK_GLASS_SERIF:
                tf = Typeface.create(Typeface.SERIF, Typeface.BOLD); scaleX = 0.94f; break;
            case LauncherPrefs.CLOCK_TALL_CRYSTAL:
                tf = Typeface.create("sans-serif-condensed", Typeface.BOLD); scaleX = 0.86f; textSize *= 1.12f; break;
            case LauncherPrefs.CLOCK_MINIMAL_BOLD:
                tf = Typeface.create("sans-serif", Typeface.BOLD); scaleX = 1.0f; break;
            case LauncherPrefs.CLOCK_NEON_FROST:
                tf = Typeface.create("sans-serif-light", Typeface.NORMAL); scaleX = 0.98f; strokeW = DisplayUtil.dp(getContext(), 2.3f); break;
            case LauncherPrefs.CLOCK_MODERN_ROUNDED:
            default:
                tf = Typeface.create("sans-serif-medium", Typeface.NORMAL); scaleX = 0.98f; break;
        }

        float clockBaseline = horizonY - h * 0.008f + oy;
        float cx = w * 0.5f + ox;
        float pivotY = clockBaseline - textSize * 0.32f;

        canvas.save();
        float recedeScale = 0.86f + 0.14f * clockVis;
        canvas.scale(recedeScale, recedeScale, w * 0.5f, pivotY);

        // True 3D perspective camera tilt on the Depth Clock!
        cam3d.save();
        cam3d.setLocation(0f, 0f, -20f);
        cam3d.rotateY(yawDeg);
        cam3d.rotateX(-pitchDeg);
        cam3d.getMatrix(mat3d);
        cam3d.restore();
        mat3d.preTranslate(-cx, -pivotY);
        mat3d.postTranslate(cx, pivotY);
        canvas.concat(mat3d);

        // Floating liquid-glass Date Pill
        if (prefs.isShowDatePill()) {
            datePaint.setTextSize(DisplayUtil.sp(getContext(), 12.5f));
            datePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            datePaint.setLetterSpacing(0.14f);
            float tw = datePaint.measureText(dateStr);
            float pillW = tw + DisplayUtil.dp(getContext(), 28f);
            float pillH = DisplayUtil.dp(getContext(), 28f);
            float pillY = Math.max(topInsetPx + DisplayUtil.dp(getContext(), 12f),
                    clockBaseline - textSize * 0.96f - pillH * 0.5f);
            tmpRect.set(cx - pillW * 0.5f, pillY - pillH * 0.5f, cx + pillW * 0.5f, pillY + pillH * 0.5f);

            int save = canvas.saveLayerAlpha(tmpRect.left - 8, tmpRect.top - 8,
                    tmpRect.right + 8, tmpRect.bottom + 8, Math.round(255 * clockVis));
            GlassStyleHelper.drawLiquidGlassPanel(canvas, tmpRect, pillH * 0.5f, prefs, false);
            datePaint.setColor(isLight ? 0xDD1A2540 : 0xF0F5FAFF);
            Paint.FontMetrics dfm = datePaint.getFontMetrics();
            canvas.drawText(dateStr, cx, pillY - (dfm.ascent + dfm.descent) * 0.5f, datePaint);
            canvas.restoreToCount(save);
        }

        // Deep 3D parallax cast shadow shifting opposite camera yaw/pitch
        clockShadowPaint.setTypeface(tf);
        clockShadowPaint.setTextSize(textSize);
        clockShadowPaint.setTextScaleX(scaleX);
        clockShadowPaint.setColor(DisplayUtil.withAlpha(isLight ? 0xFF1A3058 : 0xFF000612,
                Math.round((isLight ? 56 : 128) * baseAlpha)));
        canvas.drawText(timeStr, cx + DisplayUtil.dp(getContext(), 3f) - yawDeg * 0.7f,
                clockBaseline + DisplayUtil.dp(getContext(), 7f) + pitchDeg * 0.6f, clockShadowPaint);

        // Translucent frosted liquid-glass / colourful / wallpaper-matched fill!
        clockFillPaint.setTypeface(tf);
        clockFillPaint.setTextSize(textSize);
        clockFillPaint.setTextScaleX(scaleX);
        int colorMode = prefs.getClockColorMode();
        float sheenShift = (float) Math.sin(t4 * 1.15) * textSize * 0.55f + yawDeg * 12f;
        int alphaHi = Math.round(238 * baseAlpha);
        int alphaMid = Math.round(198 * baseAlpha);
        int alphaLo = Math.round(138 * baseAlpha);
        int strokeCol1 = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((isLight ? 225 : 240) * baseAlpha));
        int strokeCol2 = DisplayUtil.withAlpha(0xFF8BE2FF, Math.round(150 * baseAlpha));

        if (colorMode == LauncherPrefs.CLOCK_COLOR_GLASS) {
            // === PURE TRANSPARENT LIQUID GLASS CLOCK (multi-pass see-through water-glass numerals!) ===
            // Pass 1: Faint diffused depth shadow so glass digits hover cleanly in 3D space
            clockShadowPaint.setColor(DisplayUtil.withAlpha(isLight ? 0xFF14284E : 0xFF00040E,
                    Math.round((isLight ? 42 : 95) * baseAlpha)));
            canvas.drawText(timeStr, cx + DisplayUtil.dp(getContext(), 4f) - yawDeg * 0.7f,
                    clockBaseline + DisplayUtil.dp(getContext(), 8f) + pitchDeg * 0.6f, clockShadowPaint);

            // Pass 2: Ultra-clear see-through glass body (wallpaper visibly shines right THROUGH digits!)
            int gTop = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((isLight ? 62 : 52) * baseAlpha));
            int gMid = DisplayUtil.withAlpha(isLight ? 0xFFDCEAFF : 0xFFB8E2FF, Math.round(14 * baseAlpha));
            int gBot = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((isLight ? 50 : 44) * baseAlpha));
            clockFillPaint.setShader(new LinearGradient(cx - textSize * 0.5f + sheenShift * 0.45f, clockBaseline - textSize * 0.88f,
                    cx + textSize * 0.5f + sheenShift * 0.45f, clockBaseline + textSize * 0.10f,
                    new int[]{gTop, gMid, gBot}, new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawText(timeStr, cx, clockBaseline, clockFillPaint);
            clockFillPaint.setShader(null);

            // Pass 3: Thick soft inner glass meniscus wall (simulates curved clear glass tube thickness!)
            clockStrokePaint.setTypeface(tf);
            clockStrokePaint.setTextSize(textSize);
            clockStrokePaint.setTextScaleX(scaleX);
            clockStrokePaint.setStrokeJoin(Paint.Join.ROUND);
            clockStrokePaint.setStrokeWidth(strokeW * 2.5f);
            clockStrokePaint.setShader(null);
            clockStrokePaint.setColor(DisplayUtil.withAlpha(isLight ? 0xFF6B92C4 : 0xFF9EE0FF,
                    Math.round((isLight ? 46 : 42) * baseAlpha)));
            canvas.drawText(timeStr, cx, clockBaseline, clockStrokePaint);

            // Pass 4: Delicate dark refractive edge lip offset slightly down-right (makes clear glass crisp on bright sky!)
            clockStrokePaint.setStrokeWidth(strokeW * 1.15f);
            clockStrokePaint.setColor(DisplayUtil.withAlpha(isLight ? 0xFF1A2D54 : 0xFF06162E,
                    Math.round((isLight ? 86 : 112) * baseAlpha)));
            canvas.drawText(timeStr, cx + DisplayUtil.dp(getContext(), 0.9f),
                    clockBaseline + DisplayUtil.dp(getContext(), 1.2f), clockStrokePaint);

            // Pass 5: Faint prismatic cyan/magenta dispersion offset slightly up-left
            clockStrokePaint.setStrokeWidth(strokeW * 0.95f);
            clockStrokePaint.setShader(new LinearGradient(cx - textSize, clockBaseline - textSize * 0.8f,
                    cx + textSize, clockBaseline,
                    new int[]{
                            DisplayUtil.withAlpha(0xFF70F4FF, Math.round(78 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFFFFA8F0, Math.round(62 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFF70F4FF, Math.round(78 * baseAlpha))
                    }, null, Shader.TileMode.CLAMP));
            canvas.drawText(timeStr, cx - DisplayUtil.dp(getContext(), 0.7f),
                    clockBaseline - DisplayUtil.dp(getContext(), 0.7f), clockStrokePaint);

            // Pass 6: Razor-sharp bright pure-white specular liquid-glass outer rim sweeping with 4D sway!
            clockStrokePaint.setStrokeWidth(strokeW * 1.05f);
            clockStrokePaint.setShader(new LinearGradient(cx - textSize + sheenShift, clockBaseline - textSize * 0.85f,
                    cx + textSize + sheenShift, clockBaseline + textSize * 0.10f,
                    new int[]{
                            DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(252 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFFD6F4FF, Math.round(122 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(244 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFFB8E2FF, Math.round(112 * baseAlpha)),
                            DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(248 * baseAlpha))
                    }, null, Shader.TileMode.CLAMP));
            canvas.drawText(timeStr, cx, clockBaseline, clockStrokePaint);
            clockStrokePaint.setShader(null);
        } else {
            if (colorMode == LauncherPrefs.CLOCK_COLOR_RAINBOW) {
                clockFillPaint.setShader(new LinearGradient(cx - textSize * 1.15f + sheenShift * 0.6f, clockBaseline - textSize * 0.78f,
                        cx + textSize * 1.15f + sheenShift * 0.6f, clockBaseline + textSize * 0.06f,
                        new int[]{
                                DisplayUtil.withAlpha(0xFF2CF5FF, alphaHi),
                                DisplayUtil.withAlpha(0xFF5386FF, alphaMid),
                                DisplayUtil.withAlpha(0xFFCC4DFF, alphaHi),
                                DisplayUtil.withAlpha(0xFFFF4D9B, alphaMid),
                                DisplayUtil.withAlpha(0xFFFFC13B, alphaHi)
                        }, null, Shader.TileMode.CLAMP));
                strokeCol1 = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(235 * baseAlpha));
                strokeCol2 = DisplayUtil.withAlpha(0xFFFFA8E2, Math.round(185 * baseAlpha));
            } else if (colorMode == LauncherPrefs.CLOCK_COLOR_SUNSET) {
                clockFillPaint.setShader(new LinearGradient(cx - textSize * 0.4f, clockBaseline - textSize * 0.86f,
                        cx + textSize * 0.4f, clockBaseline + textSize * 0.08f,
                        new int[]{
                                DisplayUtil.withAlpha(0xFFFFDA78, alphaHi),
                                DisplayUtil.withAlpha(0xFFFF6E7F, alphaMid),
                                DisplayUtil.withAlpha(0xFFB339FF, alphaLo + 45)
                        }, null, Shader.TileMode.CLAMP));
                strokeCol2 = DisplayUtil.withAlpha(0xFFFFC09A, Math.round(190 * baseAlpha));
            } else if (colorMode == LauncherPrefs.CLOCK_COLOR_AURORA) {
                clockFillPaint.setShader(new LinearGradient(cx - textSize * 0.5f, clockBaseline - textSize * 0.86f,
                        cx + textSize * 0.5f, clockBaseline + textSize * 0.08f,
                        new int[]{
                                DisplayUtil.withAlpha(0xFF8CFFDF, alphaHi),
                                DisplayUtil.withAlpha(0xFF29D5FF, alphaMid),
                                DisplayUtil.withAlpha(0xFF3A5BFF, alphaLo + 50)
                        }, null, Shader.TileMode.CLAMP));
                strokeCol2 = DisplayUtil.withAlpha(0xFF8CF7FF, Math.round(195 * baseAlpha));
            } else if (colorMode == LauncherPrefs.CLOCK_COLOR_GOLD) {
                clockFillPaint.setShader(new LinearGradient(cx - textSize * 0.3f, clockBaseline - textSize * 0.86f,
                        cx + textSize * 0.3f, clockBaseline + textSize * 0.08f,
                        new int[]{
                                DisplayUtil.withAlpha(0xFFFFF4CC, alphaHi),
                                DisplayUtil.withAlpha(0xFFFFC44D, alphaMid),
                                DisplayUtil.withAlpha(0xFFC47A16, alphaLo + 35)
                        }, null, Shader.TileMode.CLAMP));
                strokeCol2 = DisplayUtil.withAlpha(0xFFFFE49E, Math.round(195 * baseAlpha));
            } else {
                int c1, c2, c3;
                switch (wpMode) {
                    case LauncherPrefs.WP_MIDNIGHT_AQUA:
                        c1 = 0xFFFFFFFF; c2 = 0xFF7CF4FF; c3 = 0xFF1A9FC2; strokeCol2 = DisplayUtil.withAlpha(0xFF6EF5FF, Math.round(195 * baseAlpha)); break;
                    case LauncherPrefs.WP_ROSE_AURA:
                        c1 = 0xFF5A2E6E; c2 = 0xFFC75B9E; c3 = 0xFFF39988; strokeCol2 = DisplayUtil.withAlpha(0xFFFFD8EE, Math.round(210 * baseAlpha)); break;
                    case LauncherPrefs.WP_EMERALD_MIST:
                        c1 = 0xFFF4FFE8; c2 = 0xFF88F5CE; c3 = 0xFF238A7B; strokeCol2 = DisplayUtil.withAlpha(0xFFD0FFE8, Math.round(195 * baseAlpha)); break;
                    case LauncherPrefs.WP_OBSIDIAN_PRISM:
                        c1 = 0xFFFFFFFF; c2 = 0xFFB394FF; c3 = 0xFF4CE8FF; strokeCol2 = DisplayUtil.withAlpha(0xFFFF79D0, Math.round(185 * baseAlpha)); break;
                    case LauncherPrefs.WP_CUSTOM_GALLERY:
                        c1 = wpAccentTop; c2 = wpAccentMid; c3 = wpAccentBot; strokeCol2 = DisplayUtil.withAlpha(wpAccentBot, Math.round(195 * baseAlpha)); break;
                    case LauncherPrefs.WP_CRYSTAL_ALPINE:
                    default:
                        c1 = 0xFF1D3566; c2 = 0xFF4A86E8; c3 = 0xFF9E7BFF; strokeCol2 = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(235 * baseAlpha)); break;
                }
                clockFillPaint.setShader(new LinearGradient(cx - textSize * 0.45f, clockBaseline - textSize * 0.86f,
                        cx + textSize * 0.45f, clockBaseline + textSize * 0.08f,
                        new int[]{
                                DisplayUtil.withAlpha(c1, Math.round(235 * baseAlpha)),
                                DisplayUtil.withAlpha(c2, Math.round(188 * baseAlpha)),
                                DisplayUtil.withAlpha(c3, Math.round(150 * baseAlpha))
                        }, new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
            }
            canvas.drawText(timeStr, cx, clockBaseline, clockFillPaint);
            clockFillPaint.setShader(null);

            clockStrokePaint.setTypeface(tf);
            clockStrokePaint.setTextSize(textSize);
            clockStrokePaint.setTextScaleX(scaleX);
            clockStrokePaint.setStrokeWidth(strokeW);
            clockStrokePaint.setShader(new LinearGradient(cx - textSize + sheenShift, clockBaseline - textSize * 0.8f,
                    cx + textSize + sheenShift, clockBaseline,
                    new int[]{strokeCol1, strokeCol2, strokeCol1},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawText(timeStr, cx, clockBaseline, clockStrokePaint);
            clockStrokePaint.setShader(null);
        }

        canvas.restore();
    }

    private void drawForegroundDepthSubject(Canvas canvas, int w, int h, float horizonY,
                                            float vis, float ox, float oy, int wpMode, float t4) {
        float ext = w * 0.24f;
        float baseLine = horizonY + h * 0.014f + oy;

        fgPath.reset();
        crestPath.reset();

        if (wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE || wpMode == LauncherPrefs.WP_EMERALD_MIST) {
            float x0 = -ext, y0 = baseLine + h * 0.04f;
            float x1 = w * 0.16f + ox, y1 = baseLine - h * 0.038f;
            float x2 = w * 0.31f + ox, y2 = baseLine - h * 0.004f;
            float x3 = w * 0.50f + ox, y3 = baseLine - h * 0.068f;
            float x4 = w * 0.67f + ox, y4 = baseLine - h * 0.010f;
            float x5 = w * 0.85f + ox, y5 = baseLine - h * 0.046f;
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
            float waveBob = (float) Math.sin(t4 * 1.4) * h * 0.008f;
            float yStart = baseLine + h * 0.012f;
            fgPath.moveTo(-ext, h);
            fgPath.lineTo(-ext, yStart);
            fgPath.cubicTo(w * 0.16f + ox, baseLine - h * 0.058f + waveBob,
                    w * 0.34f + ox, baseLine - h * 0.050f - waveBob,
                    w * 0.50f + ox, baseLine - h * 0.012f + waveBob);
            fgPath.cubicTo(w * 0.68f + ox, baseLine - h * 0.062f - waveBob,
                    w * 0.86f + ox, baseLine - h * 0.046f + waveBob,
                    w + ext, baseLine + h * 0.015f);
            fgPath.lineTo(w + ext, h);
            fgPath.close();

            crestPath.moveTo(-ext, yStart);
            crestPath.cubicTo(w * 0.16f + ox, baseLine - h * 0.058f + waveBob,
                    w * 0.34f + ox, baseLine - h * 0.050f - waveBob,
                    w * 0.50f + ox, baseLine - h * 0.012f + waveBob);
            crestPath.cubicTo(w * 0.68f + ox, baseLine - h * 0.062f - waveBob,
                    w * 0.86f + ox, baseLine - h * 0.046f + waveBob,
                    w + ext, baseLine + h * 0.015f);
        }

        int a = Math.round(255 * vis);
        int topFill, midFill, botFill, rimCol;
        switch (wpMode) {
            case LauncherPrefs.WP_MIDNIGHT_AQUA:
                topFill = DisplayUtil.withAlpha(0xFF0E6884, Math.round(174 * vis));
                midFill = DisplayUtil.withAlpha(0xFF082C46, Math.round(128 * vis));
                botFill = 0x00041424;
                rimCol = DisplayUtil.withAlpha(0xFF7AF4FF, Math.round(215 * vis));
                break;
            case LauncherPrefs.WP_ROSE_AURA:
                topFill = DisplayUtil.withAlpha(0xFFF6D9EB, Math.round(202 * vis));
                midFill = DisplayUtil.withAlpha(0xFFE0B4D8, Math.round(132 * vis));
                botFill = 0x00D8A6D0;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(238 * vis));
                break;
            case LauncherPrefs.WP_EMERALD_MIST:
                topFill = DisplayUtil.withAlpha(0xFF28736E, Math.round(188 * vis));
                midFill = DisplayUtil.withAlpha(0xFF144244, Math.round(118 * vis));
                botFill = 0x000C282B;
                rimCol = DisplayUtil.withAlpha(0xFFD6FFE8, Math.round(185 * vis));
                break;
            case LauncherPrefs.WP_OBSIDIAN_PRISM:
                topFill = DisplayUtil.withAlpha(0xFF1C2438, Math.round(196 * vis));
                midFill = DisplayUtil.withAlpha(0xFF0E111C, Math.round(128 * vis));
                botFill = 0x0006070B;
                rimCol = DisplayUtil.withAlpha(0xFFBA9BFF, Math.round(205 * vis));
                break;
            case LauncherPrefs.WP_SYSTEM_TRANSPARENT:
                topFill = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(66 * vis));
                midFill = DisplayUtil.withAlpha(0xFFDDEEFF, Math.round(26 * vis));
                botFill = 0x00FFFFFF;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(155 * vis));
                break;
            case LauncherPrefs.WP_CRYSTAL_ALPINE:
            default:
                topFill = DisplayUtil.withAlpha(0xFFD8E6F5, Math.round(220 * vis));
                midFill = DisplayUtil.withAlpha(0xFFE8EFF9, Math.round(138 * vis));
                botFill = 0x00EAF0F8;
                rimCol = DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(248 * vis));
                break;
        }

        paint.setShader(new LinearGradient(0, baseLine - h * 0.068f, 0, baseLine + h * 0.16f,
                new int[]{topFill, midFill, botFill},
                new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(fgPath, paint);
        paint.setShader(null);

        if (wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE || wpMode == LauncherPrefs.WP_OBSIDIAN_PRISM) {
            Path facet = new Path();
            facet.moveTo(w * 0.50f + ox, baseLine - h * 0.068f);
            facet.lineTo(w * 0.43f + ox, baseLine + h * 0.042f);
            facet.lineTo(w * 0.51f + ox, baseLine + h * 0.056f);
            facet.close();
            paint.setShader(new LinearGradient(w * 0.50f + ox, baseLine - h * 0.068f,
                    w * 0.44f + ox, baseLine + h * 0.056f,
                    DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((wpMode == LauncherPrefs.WP_CRYSTAL_ALPINE ? 155 : 75) * vis)),
                    0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawPath(facet, paint);
            paint.setShader(null);
        }

        // Shimmering translucent crystal crest rim
        strokePaint.setStrokeWidth(DisplayUtil.dp(getContext(), 2.4f));
        if (wpMode == LauncherPrefs.WP_OBSIDIAN_PRISM) {
            float shX = (float) Math.sin(t4) * w * 0.25f;
            strokePaint.setShader(new LinearGradient(shX, 0, w + shX, 0,
                    new int[]{0x4442E2FF, DisplayUtil.withAlpha(0xFFA078FF, a), DisplayUtil.withAlpha(0xFFFF68B8, a), 0x4442E2FF},
                    null, Shader.TileMode.CLAMP));
        } else {
            strokePaint.setColor(rimCol);
        }
        canvas.drawPath(crestPath, strokePaint);
        strokePaint.setShader(null);
    }

    private void drawFloatingBubbles(Canvas canvas, int w, int h, int wpMode, boolean isLight,
                                     float effX, float effY, float maxPx) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastTickMs) / 1000f));
        lastTickMs = now;
        float speedMult = prefs.getAnimSpeedPercent() / 100f;

        for (Bubble b : bubbles) {
            if (isResumed) {
                b.y -= b.speed * dt * speedMult;
                if (b.y < -0.08f) {
                    b.y = 1.08f;
                    b.x = (b.x + 0.37f) % 1.0f;
                }
            }
            float px = b.x * w + (float) Math.sin(now * 0.0011 + b.phase) * DisplayUtil.dp(getContext(), 13f)
                    + effX * maxPx * 1.75f * b.depth;
            float py = b.y * h + effY * maxPx * 1.40f * b.depth;
            float rad = DisplayUtil.dp(getContext(), b.r) * (0.78f + 0.36f * b.depth);

            int rimAlpha = b.crispDrop ? (isLight ? 95 : 72) : (isLight ? 60 : 44);
            int coreAlpha = isLight ? 42 : 28;
            paint.setShader(new RadialGradient(px - rad * 0.32f, py - rad * 0.34f, rad * 1.1f,
                    new int[]{
                            DisplayUtil.withAlpha(0xFFFFFFFF, coreAlpha + (b.crispDrop ? 58 : 30)),
                            DisplayUtil.withAlpha(wpMode == LauncherPrefs.WP_MIDNIGHT_AQUA ? 0xFF7AF4FF : 0xFFFFFFFF, coreAlpha),
                            DisplayUtil.withAlpha(0xFFFFFFFF, 0)
                    },
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(px, py, rad, paint);
            paint.setShader(null);

            strokePaint.setStrokeWidth(DisplayUtil.dp(getContext(), b.crispDrop ? 1.25f : 0.85f));
            strokePaint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF, rimAlpha));
            canvas.drawCircle(px, py, rad, strokePaint);

            // Crisp miniature specular glint on foreground 4D droplets
            if (b.crispDrop) {
                paint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF, isLight ? 165 : 135));
                canvas.drawCircle(px - rad * 0.34f, py - rad * 0.34f, rad * 0.16f, paint);
            }
        }
    }
}
