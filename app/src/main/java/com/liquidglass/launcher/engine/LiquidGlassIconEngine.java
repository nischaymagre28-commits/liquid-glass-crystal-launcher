package com.liquidglass.launcher.engine;

import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LiquidGlassIconEngine {
    public interface IconCallback {
        void onIconReady(String componentKey, Bitmap bitmap, int dominantColor, int accentColor);
    }

    private final Context appContext;
    private final LauncherPrefs prefs;
    private final LauncherApps launcherApps;
    private final PackageManager pm;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor;
    private final LruCache<String, CachedEntry> memCache;
    private final Set<String> inFlight = new HashSet<>();
    private final File diskCacheDir;
    private final int iconPx;
    private String currentSig;

    private static final class CachedEntry {
        final Bitmap bitmap;
        final int dominantColor;
        final int accentColor;
        CachedEntry(Bitmap b, int d, int a) { bitmap = b; dominantColor = d; accentColor = a; }
    }

    public LiquidGlassIconEngine(Context ctx, LauncherPrefs prefs) {
        this.appContext = ctx.getApplicationContext();
        this.prefs = prefs;
        this.launcherApps = (LauncherApps) appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        this.pm = appContext.getPackageManager();
        this.iconPx = DisplayUtil.getOptimalIconPx(appContext);
        this.currentSig = prefs.getIconCacheSignature();
        this.diskCacheDir = new File(appContext.getCacheDir(), "lg_icons_v4");
        if (!diskCacheDir.exists()) diskCacheDir.mkdirs();

        int cores = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        this.executor = Executors.newFixedThreadPool(cores);

        long maxMemKb = Runtime.getRuntime().maxMemory() / 1024;
        int cacheKb = (int) Math.min(48 * 1024, Math.max(12 * 1024, maxMemKb / 8));
        this.memCache = new LruCache<String, CachedEntry>(cacheKb) {
            @Override
            protected int sizeOf(String key, CachedEntry value) {
                return value.bitmap.getByteCount() / 1024;
            }
        };
    }

    public int getIconPx() {
        return iconPx;
    }

    public synchronized void ensureSignatureFresh() {
        String sig = prefs.getIconCacheSignature();
        if (!sig.equals(currentSig)) {
            currentSig = sig;
            memCache.evictAll();
            inFlight.clear();
        }
    }

    public void clearAllCaches() {
        memCache.evictAll();
        synchronized (inFlight) {
            inFlight.clear();
        }
        executor.execute(() -> {
            File[] files = diskCacheDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
        });
    }

    public void onTrimMemory(int level) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            memCache.trimToSize(memCache.maxSize() / 3);
        }
    }

    public Bitmap getCachedIfPresent(AppItem item) {
        ensureSignatureFresh();
        String cacheKey = buildCacheKey(item);
        CachedEntry entry = memCache.get(cacheKey);
        if (entry != null && !entry.bitmap.isRecycled()) {
            item.dominantColor = entry.dominantColor;
            item.accentColor = entry.accentColor;
            return entry.bitmap;
        }
        return null;
    }

    public void loadIcon(final AppItem item, final IconCallback callback) {
        ensureSignatureFresh();
        final String sig = currentSig;
        final String cacheKey = buildCacheKey(item);

        CachedEntry entry = memCache.get(cacheKey);
        if (entry != null && !entry.bitmap.isRecycled()) {
            item.dominantColor = entry.dominantColor;
            item.accentColor = entry.accentColor;
            callback.onIconReady(item.componentKey, entry.bitmap, entry.dominantColor, entry.accentColor);
            return;
        }

        synchronized (inFlight) {
            if (!inFlight.add(cacheKey)) return;
        }

        final LiquidGlassKernel.Params params = buildParams(item.seed);
        final File diskFile = new File(diskCacheDir, hashFileName(cacheKey) + ".png");

        executor.execute(() -> {
            try {
                // Fast path: disk cache hit
                if (diskFile.exists() && diskFile.length() > 100) {
                    Bitmap diskBmp = BitmapFactory.decodeFile(diskFile.getAbsolutePath());
                    if (diskBmp != null) {
                        int dom = estimateDominantQuick(diskBmp);
                        int acc = DisplayUtil.boostSaturation(dom, 1.25f);
                        storeAndDeliver(cacheKey, sig, item, diskBmp, dom, acc, callback);
                        return;
                    }
                }

                // Render raw app icon into centered square matching inner dome size
                Bitmap srcBmp = renderRawAppSource(item, iconPx);
                int[] srcPx = new int[iconPx * iconPx];
                srcBmp.getPixels(srcPx, 0, iconPx, 0, 0, iconPx, iconPx);
                srcBmp.recycle();

                // Run 3D optical liquid glass pixel shader kernel!
                LiquidGlassKernel.Output out = LiquidGlassKernel.render(srcPx, iconPx, params);
                Bitmap finalBmp = Bitmap.createBitmap(out.pixels, iconPx, iconPx, Bitmap.Config.ARGB_8888);

                // Persist to disk cache
                try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                    finalBmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                } catch (Throwable ignored) {
                }

                storeAndDeliver(cacheKey, sig, item, finalBmp, out.dominantColor, out.accentColor, callback);
            } catch (Throwable t) {
                // Safe fallback so no icon ever stays blank
                Bitmap fb = makeFallbackIcon(item, iconPx);
                storeAndDeliver(cacheKey, sig, item, fb, item.dominantColor, item.accentColor, callback);
            } finally {
                synchronized (inFlight) {
                    inFlight.remove(cacheKey);
                }
            }
        });
    }

    /**
     * Generates a synchronous miniature preview icon for Settings live preview header.
     */
    public Bitmap renderPreviewIcon(int presetIndex, int px) {
        Bitmap src = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(src);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cx = px * 0.5f, cy = px * 0.478f, r = px * 0.34f;
        int[][] cols = {
                {0xFFFFB72B, 0xFFEB2678, 0xFF7B2CF5}, // Sunset prism
                {0xFF42E66B, 0xFF15A847, 0xFF0E8F39}, // Emerald chat
                {0xFF3FA0FF, 0xFF1B5EF0, 0xFF1246CC}, // Sapphire social
                {0xFFFF463A, 0xFFD91616, 0xFFB00B10}  // Ruby media
        };
        int[] pal = cols[presetIndex % cols.length];
        p.setShader(new android.graphics.LinearGradient(
                cx - r, cy + r, cx + r, cy - r,
                pal, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, px, px, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(px * 0.03f, 0, px * 0.015f, 0x55000000);
        if (presetIndex == 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(px * 0.045f);
            c.drawRoundRect(cx - px * 0.14f, cy - px * 0.14f, cx + px * 0.14f, cy + px * 0.14f, px * 0.08f, px * 0.08f, p);
            c.drawCircle(cx, cy, px * 0.065f, p);
        } else if (presetIndex == 1) {
            p.setStyle(Paint.Style.FILL);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(cx, cy - px * 0.16f);
            path.cubicTo(cx + px * 0.13f, cy - px * 0.01f, cx + px * 0.14f, cy + px * 0.12f, cx, cy + px * 0.15f);
            path.cubicTo(cx - px * 0.14f, cy + px * 0.12f, cx - px * 0.13f, cy - px * 0.01f, cx, cy - px * 0.16f);
            c.drawPath(path, p);
        } else if (presetIndex == 2) {
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, px * 0.13f, p);
            p.setColor(pal[1]);
            c.drawCircle(cx, cy, px * 0.065f, p);
        } else {
            p.setStyle(Paint.Style.FILL);
            android.graphics.Path tri = new android.graphics.Path();
            tri.moveTo(cx - px * 0.07f, cy - px * 0.10f);
            tri.lineTo(cx + px * 0.11f, cy);
            tri.lineTo(cx - px * 0.07f, cy + px * 0.10f);
            tri.close();
            c.drawPath(tri, p);
        }

        int[] srcPx = new int[px * px];
        src.getPixels(srcPx, 0, px, 0, 0, px, px);
        src.recycle();

        LiquidGlassKernel.Params params = buildParams(101 + presetIndex * 137);
        LiquidGlassKernel.Output out = LiquidGlassKernel.render(srcPx, px, params);
        return Bitmap.createBitmap(out.pixels, px, px, Bitmap.Config.ARGB_8888);
    }

    private void storeAndDeliver(String cacheKey, String sig, AppItem item, Bitmap bmp,
                                 int dom, int acc, IconCallback cb) {
        if (!sig.equals(currentSig)) return;
        memCache.put(cacheKey, new CachedEntry(bmp, dom, acc));
        mainHandler.post(() -> {
            item.dominantColor = dom;
            item.accentColor = acc;
            cb.onIconReady(item.componentKey, bmp, dom, acc);
        });
    }

    private LiquidGlassKernel.Params buildParams(int seed) {
        LiquidGlassKernel.Params p = new LiquidGlassKernel.Params();
        p.bevelStyle = prefs.getGlassBevelStyle();
        p.bezelSize = prefs.getGlassBevelSize() / 100f;
        p.borderColorMatch = prefs.getBorderColorMatch() / 100f;
        p.rimIntensity = prefs.getGlassRimIntensity() / 100f;
        p.causticStrength = prefs.getCausticGlowStrength() / 100f;
        p.domeGloss = prefs.getDomeGlossStrength() / 100f;
        p.tintColor = prefs.getTintBaseColor();
        p.tintAmount = prefs.getGlassTintMode() == LauncherPrefs.TINT_CRYSTAL_CLEAR ? 0f : 0.24f;
        p.seed = seed;
        return p;
    }

    private String buildCacheKey(AppItem item) {
        return item.componentKey + "|" + currentSig;
    }

    private String hashFileName(String key) {
        long h = 1125899906842597L;
        for (int i = 0; i < key.length(); i++) h = 31 * h + key.charAt(i);
        return "ic_" + Long.toUnsignedString(h, 36);
    }

    private Bitmap renderRawAppSource(AppItem item, int sz) {
        Bitmap out = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float cx = sz * 0.5f;
        float cy = sz * 0.478f;
        float domeDia = sz * 0.625f; // slightly larger than kernel domeR*2 for crisp bleed

        if (item.isInternalShortcut) {
            drawSettingsShortcutSource(canvas, sz, cx, cy, domeDia);
            return out;
        }

        Drawable d = loadAppDrawable(item);
        if (d == null) {
            drawLetterSource(canvas, item.getDisplayLabel(), sz, cx, cy, domeDia);
            return out;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable aid = (AdaptiveIconDrawable) d;
            Drawable bg = aid.getBackground();
            Drawable fg = aid.getForeground();

            // Draw background layer slightly oversized so it fills entire circular dome cleanly
            int bgPad = Math.round(domeDia * 0.24f);
            int bgLeft = Math.round(cx - domeDia * 0.5f) - bgPad;
            int bgTop = Math.round(cy - domeDia * 0.5f) - bgPad;
            int bgRight = Math.round(cx + domeDia * 0.5f) + bgPad;
            int bgBottom = Math.round(cy + domeDia * 0.5f) + bgPad;

            if (bg != null) {
                bg.setBounds(bgLeft, bgTop, bgRight, bgBottom);
                bg.draw(canvas);
            } else {
                canvas.drawColor(0xFFFFFFFF);
            }

            if (fg != null) {
                // Render foreground separately and puff it into 3D glossy porcelain/ceramic relief!
                Bitmap fgBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
                Canvas fgCanvas = new Canvas(fgBmp);
                int fgSpan = Math.round(domeDia * 1.48f);
                int fL = Math.round(cx - fgSpan * 0.5f);
                int fT = Math.round(cy - fgSpan * 0.5f);
                fg.setBounds(fL, fT, fL + fgSpan, fT + fgSpan);
                fg.draw(fgCanvas);

                int bounceCol = sampleCenterColor(out, sz);
                int[] fgPixels = new int[sz * sz];
                fgBmp.getPixels(fgPixels, 0, sz, 0, 0, sz, sz);
                LiquidGlassKernel.embossForeground3D(fgPixels, sz, bounceCol);
                fgBmp.setPixels(fgPixels, 0, sz, 0, 0, sz, sz);

                // Soft multi-offset 3D cast drop shadow beneath embossed glyph
                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                shadowPaint.setColorFilter(new PorterDuffColorFilter(0x46000000, PorterDuff.Mode.SRC_IN));
                canvas.drawBitmap(fgBmp, sz * 0.010f, sz * 0.028f, shadowPaint);
                shadowPaint.setColorFilter(new PorterDuffColorFilter(0x2A000000, PorterDuff.Mode.SRC_IN));
                canvas.drawBitmap(fgBmp, -sz * 0.004f, sz * 0.016f, shadowPaint);

                canvas.drawBitmap(fgBmp, 0, 0, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                fgBmp.recycle();
            }
            return out;
        }

        // Legacy drawable (games, older apps, system utilities)
        Bitmap raw = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas rc = new Canvas(raw);
        int span = Math.round(domeDia * 1.02f);
        int l = Math.round(cx - span * 0.5f);
        int t = Math.round(cy - span * 0.5f);
        d.setBounds(l, t, l + span, t + span);
        d.draw(rc);

        // Measure edge transparency to decide whether to fill background nicely
        int transparentCount = 0;
        int sampleTotal = 0;
        int rad = Math.round(domeDia * 0.44f);
        int[] avg = new int[3];
        int avgCount = 0;
        for (int a = 0; a < 36; a++) {
            double th = a * (Math.PI * 2.0 / 36.0);
            int sx = DisplayUtil.clamp(Math.round(cx + (float) Math.cos(th) * rad), 0, sz - 1);
            int sy = DisplayUtil.clamp(Math.round(cy + (float) Math.sin(th) * rad), 0, sz - 1);
            int px = raw.getPixel(sx, sy);
            sampleTotal++;
            if (Color.alpha(px) < 180) {
                transparentCount++;
            } else {
                avg[0] += Color.red(px);
                avg[1] += Color.green(px);
                avg[2] += Color.blue(px);
                avgCount++;
            }
        }

        if (transparentCount > sampleTotal / 6) {
            // Transparent or shaped legacy logo -> mount cleanly inside glossy tinted 3D squircle pillow!
            int bgCol;
            if (avgCount > 0) {
                bgCol = Color.rgb(avg[0] / avgCount, avg[1] / avgCount, avg[2] / avgCount);
                if (DisplayUtil.luminance(bgCol) > 0.85f) bgCol = 0xFFEAF0FA;
            } else {
                bgCol = 0xFFF2F5FC;
            }
            int topCol = DisplayUtil.lerpColor(bgCol, 0xFFFFFFFF, 0.25f);
            int botCol = DisplayUtil.lerpColor(bgCol, 0xFF101828, 0.14f);
            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bgPaint.setShader(new RadialGradient(cx - sz * 0.08f, cy - sz * 0.10f, domeDia * 0.65f,
                    topCol, botCol, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, sz, sz, bgPaint);

            // Also puff transparent legacy logo into glossy 3D relief!
            int[] rawPx = new int[sz * sz];
            raw.getPixels(rawPx, 0, sz, 0, 0, sz, sz);
            LiquidGlassKernel.embossForeground3D(rawPx, sz, bgCol);
            raw.setPixels(rawPx, 0, sz, 0, 0, sz, sz);

            canvas.save();
            canvas.scale(0.86f, 0.86f, cx, cy);
            Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            shadowPaint.setColorFilter(new PorterDuffColorFilter(0x46000000, PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(raw, sz * 0.010f, sz * 0.026f, shadowPaint);
            canvas.drawBitmap(raw, 0, 0, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            canvas.restore();
        } else {
            // Full bleed square icon -> scale slightly so corners blend cleanly into 3D squircle pillow
            canvas.save();
            canvas.scale(1.06f, 1.06f, cx, cy);
            canvas.drawBitmap(raw, 0, 0, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            canvas.restore();
        }
        raw.recycle();
        return out;
    }

    private int sampleCenterColor(Bitmap bmp, int sz) {
        int r = 0, g = 0, b = 0, c = 0;
        int[] xs = {sz / 4, sz / 2, (sz * 3) / 4};
        int[] ys = {sz / 4, (sz * 3) / 4};
        for (int x : xs) {
            for (int y : ys) {
                int p = bmp.getPixel(x, y);
                if (Color.alpha(p) > 120) {
                    r += Color.red(p); g += Color.green(p); b += Color.blue(p); c++;
                }
            }
        }
        if (c == 0) return 0xFF3A98FF;
        return Color.rgb(r / c, g / c, b / c);
    }

    private void drawSettingsShortcutSource(Canvas c, int sz, float cx, float cy, float domeDia) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(
                cx - domeDia * 0.5f, cy - domeDia * 0.5f, cx + domeDia * 0.5f, cy + domeDia * 0.5f,
                new int[]{0xFF39C8FF, 0xFF4C7BFF, 0xFF8C4DFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, sz, sz, p);
        p.setShader(null);

        // Stylized liquid droplet + gear sparkles
        p.setColor(0x55000000);
        drawGearShape(c, cx + sz * 0.006f, cy + sz * 0.018f, sz * 0.145f, p);
        p.setColor(0xFFFFFFFF);
        drawGearShape(c, cx, cy, sz * 0.145f, p);
        p.setColor(0xFF4284FF);
        c.drawCircle(cx, cy, sz * 0.058f, p);
        p.setColor(0xFFD8F6FF);
        c.drawCircle(cx - sz * 0.014f, cy - sz * 0.014f, sz * 0.025f, p);
    }

    private void drawGearShape(Canvas c, float cx, float cy, float r, Paint p) {
        android.graphics.Path path = new android.graphics.Path();
        int teeth = 8;
        int steps = teeth * 4;
        for (int i = 0; i <= steps; i++) {
            double ang = (i / (double) steps) * Math.PI * 2.0;
            int phase = i % 4;
            float rr = (phase == 1 || phase == 2) ? r * 1.15f : r * 0.84f;
            float x = cx + (float) Math.cos(ang) * rr;
            float y = cy + (float) Math.sin(ang) * rr;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, p);
    }

    private void drawLetterSource(Canvas c, String label, int sz, float cx, float cy, float domeDia) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF408CFF);
        c.drawRect(0, 0, sz, sz, p);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(domeDia * 0.45f);
        p.setFakeBoldText(true);
        String ch = (label != null && !label.isEmpty()) ? label.substring(0, 1).toUpperCase() : "A";
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(ch, cx, cy - (fm.ascent + fm.descent) * 0.5f, p);
    }

    private Drawable loadAppDrawable(AppItem item) {
        try {
            if (launcherApps != null && item.userHandle != null) {
                for (LauncherActivityInfo info : launcherApps.getActivityList(item.packageName, item.userHandle)) {
                    if (info.getComponentName().getClassName().equals(item.className)) {
                        return info.getIcon(0);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            return pm.getActivityIcon(item.getComponentName());
        } catch (Throwable ignored) {
        }
        try {
            return pm.getApplicationIcon(item.packageName);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Bitmap makeFallbackIcon(AppItem item, int sz) {
        Bitmap b = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        drawLetterSource(c, item.getDisplayLabel(), sz, sz * 0.5f, sz * 0.48f, sz * 0.6f);
        return b;
    }

    private int estimateDominantQuick(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int r = 0, g = 0, b = 0, cnt = 0;
        int step = Math.max(4, w / 16);
        int cx = w / 2, cy = (int) (h * 0.48f), maxR = (int) (w * 0.28f);
        for (int y = cy - maxR; y <= cy + maxR; y += step) {
            for (int x = cx - maxR; x <= cx + maxR; x += step) {
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                int px = bmp.getPixel(x, y);
                if (Color.alpha(px) > 200) {
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px); cnt++;
                }
            }
        }
        if (cnt == 0) return 0xFF3A98FF;
        return Color.rgb(r / cnt, g / cnt, b / cnt);
    }
}
