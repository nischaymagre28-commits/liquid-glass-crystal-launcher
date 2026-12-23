package com.liquidglass.launcher.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Shared liquid-glass surface drawer for docks, pills, popup menus, and settings cards.
 */
public final class GlassStyleHelper {
    private GlassStyleHelper() {}

    public static void drawLiquidGlassPanel(Canvas canvas, RectF rect, float radius,
                                            LauncherPrefs prefs, boolean elevated) {
        boolean isLight = prefs.isWallpaperLight();
        int tint = prefs.getTintBaseColor();
        boolean darkSmoke = prefs.getGlassTintMode() == LauncherPrefs.TINT_OBSIDIAN_SMOKE;
        float op = prefs.getGlassOpacityPercent() / 100f;

        int shadowAlpha = elevated ? (isLight ? 44 : 88) : (isLight ? 28 : 58);
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(DisplayUtil.withAlpha(0xFF050A18, shadowAlpha));
        RectF sRect = new RectF(rect.left + 1f, rect.top + radius * 0.14f, rect.right - 1f, rect.bottom + radius * 0.18f);
        canvas.drawRoundRect(sRect, radius, radius, sh);

        // Translucent liquid glass body gradient
        int topAlpha = Math.round(DisplayUtil.clampf((isLight ? 145 : 74) * (0.55f + op * 0.9f), 42f, 225f));
        int botAlpha = Math.round(DisplayUtil.clampf((isLight ? 95 : 42) * (0.55f + op * 0.9f), 26f, 185f));
        int topCol = darkSmoke
                ? DisplayUtil.withAlpha(0xFF162238, Math.min(220, topAlpha + 55))
                : DisplayUtil.withAlpha(DisplayUtil.lerpColor(0xFFFFFFFF, tint, 0.45f), topAlpha);
        int botCol = darkSmoke
                ? DisplayUtil.withAlpha(0xFF0E1728, Math.min(210, botAlpha + 50))
                : DisplayUtil.withAlpha(DisplayUtil.lerpColor(0xFFEAF2FF, tint, 0.55f), botAlpha);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                topCol, botCol, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, fill);

        // Soft upper internal sheen
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF topSheen = new RectF(rect.left + 2f, rect.top + 1.5f, rect.right - 2f, rect.top + rect.height() * 0.48f);
        sheen.setShader(new LinearGradient(rect.left, rect.top, rect.left, topSheen.bottom,
                DisplayUtil.withAlpha(0xFFFFFFFF, darkSmoke ? 38 : (isLight ? 120 : 62)),
                0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(topSheen, radius * 0.92f, radius * 0.92f, sheen);

        // Crisp refractive outer rim (dark lip on light wall for pop, bright silver on dark wall)
        Paint outerLip = new Paint(Paint.ANTI_ALIAS_FLAG);
        outerLip.setStyle(Paint.Style.STROKE);
        outerLip.setStrokeWidth(Math.max(1.5f, radius * 0.045f));
        outerLip.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                new int[]{
                        DisplayUtil.withAlpha(0xFFFFFFFF, darkSmoke ? 120 : (isLight ? 235 : 175)),
                        DisplayUtil.withAlpha(tint, isLight ? 115 : 88),
                        DisplayUtil.withAlpha(0xFFFFFFFF, darkSmoke ? 80 : (isLight ? 190 : 125))
                }, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, outerLip);

        // Hairline inner specular shadow ring
        Paint innerRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        innerRing.setStyle(Paint.Style.STROKE);
        innerRing.setStrokeWidth(1f);
        innerRing.setColor(DisplayUtil.withAlpha(isLight ? 0xFF1A2540 : 0xFF000000, isLight ? 30 : 65));
        RectF inRect = new RectF(rect.left + 1.5f, rect.top + 1.5f, rect.right - 1.5f, rect.bottom - 1.5f);
        canvas.drawRoundRect(inRect, Math.max(0f, radius - 1.5f), Math.max(0f, radius - 1.5f), innerRing);
    }

    public static LayerDrawable makeGlassCardDrawable(Context ctx, LauncherPrefs prefs, float radiusDp) {
        float r = DisplayUtil.dp(ctx, radiusDp);
        boolean isLight = prefs.isWallpaperLight();
        boolean darkSmoke = prefs.getGlassTintMode() == LauncherPrefs.TINT_OBSIDIAN_SMOKE;
        int tint = prefs.getTintBaseColor();
        float op = prefs.getGlassOpacityPercent() / 100f;

        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.RECTANGLE);
        base.setCornerRadius(r);
        int a1 = Math.round(DisplayUtil.clampf((darkSmoke ? 190 : (isLight ? 175 : 88)) * (0.65f + op * 0.65f), 55f, 232f));
        int a2 = Math.round(DisplayUtil.clampf((darkSmoke ? 160 : (isLight ? 130 : 60)) * (0.65f + op * 0.65f), 42f, 210f));
        int c1 = darkSmoke ? DisplayUtil.withAlpha(0xFF19243A, a1)
                : DisplayUtil.withAlpha(DisplayUtil.lerpColor(0xFFFFFFFF, tint, 0.4f), a1);
        int c2 = darkSmoke ? DisplayUtil.withAlpha(0xFF0E1626, a2)
                : DisplayUtil.withAlpha(DisplayUtil.lerpColor(0xFFE9F2FF, tint, 0.5f), a2);
        base.setColors(new int[]{c1, c2});
        base.setOrientation(GradientDrawable.Orientation.TL_BR);
        base.setStroke(DisplayUtil.dpInt(ctx, 1.2f),
                DisplayUtil.withAlpha(0xFFFFFFFF, darkSmoke ? 85 : (isLight ? 215 : 130)));

        return new LayerDrawable(new android.graphics.drawable.Drawable[]{base});
    }

    public static GradientDrawable makeGlassChipDrawable(Context ctx, boolean selected, boolean isLightBg) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(DisplayUtil.dp(ctx, 16));
        if (selected) {
            d.setColors(new int[]{0xEE3BA5FF, 0xEE5B6EFF});
            d.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            d.setStroke(DisplayUtil.dpInt(ctx, 1.2f), 0xCCFFFFFF);
        } else {
            d.setColor(isLightBg ? 0x66FFFFFF : 0x2EFFFFFF);
            d.setStroke(DisplayUtil.dpInt(ctx, 1f), isLightBg ? 0xAAFFFFFF : 0x55FFFFFF);
        }
        return d;
    }
}
