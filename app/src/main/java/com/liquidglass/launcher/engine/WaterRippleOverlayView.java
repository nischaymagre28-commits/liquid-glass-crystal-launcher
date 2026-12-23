package com.liquidglass.launcher.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.liquidglass.launcher.util.DisplayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen non-intercepting liquid water-drop ripple overlay!
 * Renders expanding glossy crystal wave rings, chromatic caustic edge shimmer,
 * and micro splash droplets on taps and app launches.
 */
public class WaterRippleOverlayView extends View {
    private static final class Ripple {
        float x, y;
        long startMs;
        long durationMs;
        float maxRadius;
        int color;
        boolean isSplash;
        int seed;
    }

    private final List<Ripple> ripples = new ArrayList<>();
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean enabledEffect = true;

    public WaterRippleOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
        ringPaint.setStyle(Paint.Style.STROKE);
        setClickable(false);
        setFocusable(false);
    }

    public void setEffectEnabled(boolean enabled) {
        this.enabledEffect = enabled;
        if (!enabled) {
            ripples.clear();
            invalidate();
        }
    }

    public void spawnTapRipple(float x, float y, int tintColor) {
        if (!enabledEffect) return;
        Ripple r = new Ripple();
        r.x = x;
        r.y = y;
        r.startMs = SystemClock.uptimeMillis();
        r.durationMs = 560L;
        r.maxRadius = DisplayUtil.dp(getContext(), 92f);
        r.color = tintColor == 0 ? 0xFFFFFFFF : tintColor;
        r.isSplash = false;
        r.seed = (int) (r.startMs & 0xFFFF);
        if (ripples.size() > 8) ripples.remove(0);
        ripples.add(r);
        postInvalidateOnAnimation();
    }

    public void spawnLaunchSplash(float x, float y, int tintColor) {
        if (!enabledEffect) return;
        Ripple r = new Ripple();
        r.x = x;
        r.y = y;
        r.startMs = SystemClock.uptimeMillis();
        r.durationMs = 640L;
        r.maxRadius = DisplayUtil.dp(getContext(), 195f);
        r.color = tintColor == 0 ? 0xFF66E2FF : tintColor;
        r.isSplash = true;
        r.seed = (int) (r.startMs & 0xFFFF);
        if (ripples.size() > 10) ripples.remove(0);
        ripples.add(r);
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (ripples.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        boolean anyAlive = false;

        for (int i = ripples.size() - 1; i >= 0; i--) {
            Ripple r = ripples.get(i);
            float t = (now - r.startMs) / (float) r.durationMs;
            if (t >= 1f) {
                ripples.remove(i);
                continue;
            }
            anyAlive = true;
            // Water surface ease-out expansion curve
            float ease = 1f - (1f - t) * (1f - t) * (1f - t);
            float rad = DisplayUtil.dp(getContext(), 8f) + r.maxRadius * ease;
            float fade = (1f - t) * (1f - t * 0.4f);

            // Inner glowing caustic sheen
            fillPaint.setShader(new RadialGradient(r.x, r.y, rad,
                    new int[]{
                            0x00FFFFFF,
                            DisplayUtil.withAlpha(r.color, Math.round((r.isSplash ? 58 : 34) * fade)),
                            DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((r.isSplash ? 66 : 42) * fade)),
                            0x00FFFFFF
                    },
                    new float[]{0.35f, 0.78f, 0.94f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(r.x, r.y, rad, fillPaint);
            fillPaint.setShader(null);

            // Outer primary crisp white specular water wave ring
            ringPaint.setStrokeWidth(DisplayUtil.dp(getContext(), r.isSplash ? 3.2f : 2.1f) * (1f - t * 0.55f));
            ringPaint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((r.isSplash ? 215 : 175) * fade)));
            canvas.drawCircle(r.x, r.y, rad, ringPaint);

            // Secondary lagging concentric water ring
            if (t > 0.14f) {
                float t2 = (t - 0.14f) / 0.86f;
                float rad2 = DisplayUtil.dp(getContext(), 4f) + r.maxRadius * 0.72f * (1f - (1f - t2) * (1f - t2));
                ringPaint.setStrokeWidth(DisplayUtil.dp(getContext(), 1.4f) * (1f - t2 * 0.5f));
                ringPaint.setColor(DisplayUtil.withAlpha(r.color, Math.round(140 * (1f - t2))));
                canvas.drawCircle(r.x, r.y, rad2, ringPaint);
            }

            // Tiny sparkling splash micro-droplets on app launch burst
            if (r.isSplash) {
                int drops = 10;
                for (int d = 0; d < drops; d++) {
                    double ang = (d / (double) drops) * Math.PI * 2.0 + (r.seed * 0.01);
                    float dist = rad * (0.85f + 0.30f * ((d % 3) * 0.5f));
                    float dx = r.x + (float) Math.cos(ang) * dist;
                    float dy = r.y + (float) Math.sin(ang) * dist;
                    float dr = DisplayUtil.dp(getContext(), 2.2f + (d % 3) * 1.4f) * (1f - t * 0.65f);
                    dotPaint.setColor(DisplayUtil.withAlpha(d % 2 == 0 ? 0xFFFFFFFF : r.color,
                            Math.round(210 * fade)));
                    canvas.drawCircle(dx, dy, dr, dotPaint);
                }
            }
        }

        if (anyAlive) {
            postInvalidateOnAnimation();
        }
    }
}
