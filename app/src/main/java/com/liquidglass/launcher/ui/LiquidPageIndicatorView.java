package com.liquidglass.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Gooey liquid-glass metaball page indicator: active droplet stretches and splits
 * like water when swiping between home screen pages!
 */
public class LiquidPageIndicatorView extends View {
    private final LauncherPrefs prefs;
    private int pageCount = 1;
    private float scrollPos = 0f; // continuous 0 .. pageCount-1
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path gooPath = new Path();

    public LiquidPageIndicatorView(Context context, LauncherPrefs prefs) {
        super(context);
        this.prefs = prefs;
        setWillNotDraw(false);
        rimPaint.setStyle(Paint.Style.STROKE);
    }

    public void setState(int pageCount, float scrollPos) {
        this.pageCount = Math.max(1, pageCount);
        this.scrollPos = DisplayUtil.clampf(scrollPos, 0f, Math.max(0, this.pageCount - 1));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (pageCount <= 1 || !prefs.isLiquidPageIndicator()) return;
        int w = getWidth(), h = getHeight();
        float dotR = DisplayUtil.dp(getContext(), 3.6f);
        float spacing = DisplayUtil.dp(getContext(), 16f);
        float totalW = (pageCount - 1) * spacing;
        float startX = (w - totalW) * 0.5f;
        float cy = h * 0.5f;
        boolean isLight = prefs.isWallpaperLight();

        // Inactive crystal ring droplets
        for (int i = 0; i < pageCount; i++) {
            float x = startX + i * spacing;
            dotPaint.setColor(isLight ? 0x441B2945 : 0x44FFFFFF);
            canvas.drawCircle(x, cy, dotR, dotPaint);
            rimPaint.setStrokeWidth(DisplayUtil.dp(getContext(), 0.9f));
            rimPaint.setColor(isLight ? 0x99FFFFFF : 0x66FFFFFF);
            canvas.drawCircle(x, cy, dotR, rimPaint);
        }

        // Gooey stretched liquid-drop active indicator
        int fromIdx = (int) Math.floor(scrollPos);
        int toIdx = Math.min(pageCount - 1, fromIdx + 1);
        float frac = scrollPos - fromIdx; // 0..1

        // Head leads, tail lags behind -> creates authentic water droplet stretching!
        float leadFrac = DisplayUtil.clampf(frac * 1.45f, 0f, 1f);
        float lagFrac = DisplayUtil.clampf((frac - 0.30f) / 0.70f, 0f, 1f);
        // Smooth ease
        leadFrac = leadFrac * leadFrac * (3f - 2f * leadFrac);
        lagFrac = lagFrac * lagFrac * (3f - 2f * lagFrac);

        float xA = startX + (fromIdx + lagFrac) * spacing;
        float xB = startX + (fromIdx + leadFrac) * spacing;
        if (fromIdx == toIdx) {
            xA = xB = startX + fromIdx * spacing;
        }
        float leftX = Math.min(xA, xB);
        float rightX = Math.max(xA, xB);
        float stretch = (rightX - leftX) / spacing; // 0..1
        float activeR = dotR * (1.36f - 0.14f * stretch);
        float neckHalf = activeR * (0.68f - 0.32f * stretch);

        activePaint.setColor(isLight ? 0xFF1F66FF : 0xFFFFFFFF);
        activePaint.setShadowLayer(DisplayUtil.dp(getContext(), 4f), 0f, 0f,
                isLight ? 0x553B82FF : 0x887AE8FF);

        if (rightX - leftX < 1.5f) {
            canvas.drawCircle(leftX, cy, activeR, activePaint);
        } else {
            gooPath.reset();
            float midX = (leftX + rightX) * 0.5f;
            gooPath.moveTo(leftX, cy - activeR);
            gooPath.quadTo(midX, cy - neckHalf, rightX, cy - activeR);
            gooPath.arcTo(rightX - activeR, cy - activeR, rightX + activeR, cy + activeR, -90, 180, false);
            gooPath.quadTo(midX, cy + neckHalf, leftX, cy + activeR);
            gooPath.arcTo(leftX - activeR, cy - activeR, leftX + activeR, cy + activeR, 90, 180, false);
            gooPath.close();
            canvas.drawPath(gooPath, activePaint);
        }

        // Tiny glossy specular glint on active water drop
        activePaint.clearShadowLayer();
        activePaint.setColor(0xBBFFFFFF);
        canvas.drawCircle(rightX - activeR * 0.25f, cy - activeR * 0.30f, activeR * 0.28f, activePaint);
    }
}
