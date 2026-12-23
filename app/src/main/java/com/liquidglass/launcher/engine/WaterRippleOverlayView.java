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
 * Full-screen non-blocking Water-Drop Touch & Trail Ripple Engine (v2.0).
 * Triggers INSTANTLY on ANY screen touch (ACTION_DOWN), leaves silky liquid droplet
 * wakes while swiping/dragging (ACTION_MOVE), and bursts into vibrant app-colored
 * splash shockwaves when launching apps!
 */
public class WaterRippleOverlayView extends View {
    private static final int TYPE_TAP = 0;
    private static final int TYPE_TRAIL = 1;
    private static final int TYPE_SPLASH = 2;

    private static final class Ripple {
        float x, y;
        long startMs;
        long durationMs;
        float maxRadius;
        int color;
        int type;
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
        addRipple(x, y, 680L, DisplayUtil.dp(getContext(), 112f),
                tintColor == 0 ? 0xFF9BE8FF : tintColor, TYPE_TAP);
    }

    public void spawnTrailDrop(float x, float y, int tintColor) {
        if (!enabledEffect) return;
        addRipple(x, y, 420L, DisplayUtil.dp(getContext(), 48f),
                tintColor == 0 ? 0xFFB0EEFF : tintColor, TYPE_TRAIL);
    }

    public void spawnLaunchSplash(float x, float y, int tintColor) {
        if (!enabledEffect) return;
        addRipple(x, y, 720L, DisplayUtil.dp(getContext(), 215f),
                tintColor == 0 ? 0xFF66E2FF : tintColor, TYPE_SPLASH);
    }

    private void addRipple(float x, float y, long duration, float maxR, int color, int type) {
        Ripple r = new Ripple();
        r.x = x;
        r.y = y;
        r.startMs = SystemClock.uptimeMillis();
        r.durationMs = duration;
        r.maxRadius = maxR;
        r.color = color;
        r.type = type;
        r.seed = (int) ((r.startMs * 31L + (long) x * 7L + (long) y * 13L) & 0xFFFF);
        while (ripples.size() >= 22) ripples.remove(0);
        ripples.add(r);
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (ripples.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        boolean anyAlive = false;
        float dpUnit = DisplayUtil.dp(getContext(), 1f);

        for (int i = ripples.size() - 1; i >= 0; i--) {
            Ripple r = ripples.get(i);
            float t = (now - r.startMs) / (float) r.durationMs;
            if (t >= 1f) {
                ripples.remove(i);
                continue;
            }
            anyAlive = true;

            float inv = 1f - t;
            float ease = 1f - inv * inv * inv;
            float rad = dpUnit * (r.type == TYPE_TRAIL ? 5f : 9f) + r.maxRadius * ease;
            float fade = inv * (1f - t * 0.35f);

            // 1) Initial 3D glossy water droplet impact bubble (first ~32% of tap/splash!)
            if (r.type != TYPE_TRAIL && t < 0.36f) {
                float bt = t / 0.36f;
                float bFade = (1f - bt) * (1f - bt);
                float br = dpUnit * (14f + bt * 18f);
                fillPaint.setShader(new RadialGradient(r.x - br * 0.25f, r.y - br * 0.25f, br,
                        new int[]{
                                DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(165 * bFade)),
                                DisplayUtil.withAlpha(r.color, Math.round(78 * bFade)),
                                DisplayUtil.withAlpha(0xFF0A1D36, Math.round(45 * bFade)),
                                0x00FFFFFF
                        },
                        new float[]{0f, 0.45f, 0.85f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(r.x, r.y, br, fillPaint);
                fillPaint.setShader(null);
            }

            // 2) Luminous refractive caustic band trailing the outer wave crest
            int sheenAlpha = r.type == TYPE_SPLASH ? 68 : (r.type == TYPE_TAP ? 50 : 34);
            fillPaint.setShader(new RadialGradient(r.x, r.y, rad,
                    new int[]{
                            0x00FFFFFF,
                            DisplayUtil.withAlpha(r.color, Math.round(sheenAlpha * fade)),
                            DisplayUtil.withAlpha(0xFFFFFFFF, Math.round((sheenAlpha + 26) * fade)),
                            0x00FFFFFF
                    },
                    new float[]{0.32f, 0.78f, 0.94f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(r.x, r.y, rad, fillPaint);
            fillPaint.setShader(null);

            // 2.5) Subtle refractive outer meniscus lip (makes water drop pop clearly on bright pearl wallpapers!)
            float wOuter = r.type == TYPE_SPLASH ? 5.2f : (r.type == TYPE_TAP ? 4.0f : 2.6f);
            ringPaint.setStrokeWidth(dpUnit * wOuter * (1f - t * 0.45f));
            ringPaint.setColor(DisplayUtil.withAlpha(0xFF0E4A7A,
                    Math.round((r.type == TYPE_TRAIL ? 56 : 92) * fade)));
            canvas.drawCircle(r.x, r.y, rad + dpUnit * 1.4f, ringPaint);

            // 3) Primary razor-sharp white specular water wave ring
            float w1 = r.type == TYPE_SPLASH ? 3.8f : (r.type == TYPE_TAP ? 2.8f : 1.9f);
            ringPaint.setStrokeWidth(dpUnit * w1 * (1f - t * 0.50f));
            ringPaint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF,
                    Math.round((r.type == TYPE_TRAIL ? 185 : 245) * fade)));
            canvas.drawCircle(r.x, r.y, rad, ringPaint);

            // 4) Secondary chromatic aqua/app-color wave ring
            if (t > 0.10f) {
                float t2 = (t - 0.10f) / 0.90f;
                float inv2 = 1f - t2;
                float rad2 = dpUnit * 4f + r.maxRadius * 0.72f * (1f - inv2 * inv2);
                ringPaint.setStrokeWidth(dpUnit * (r.type == TYPE_TRAIL ? 1.0f : 1.8f) * (1f - t2 * 0.5f));
                ringPaint.setColor(DisplayUtil.withAlpha(r.color, Math.round(165 * inv2)));
                canvas.drawCircle(r.x, r.y, rad2, ringPaint);
            }

            // 5) Third inner fine ripple ring on taps & launches
            if (r.type != TYPE_TRAIL && t > 0.24f) {
                float t3 = (t - 0.24f) / 0.76f;
                float inv3 = 1f - t3;
                float rad3 = dpUnit * 3f + r.maxRadius * 0.45f * (1f - inv3 * inv3);
                ringPaint.setStrokeWidth(dpUnit * 1.3f * (1f - t3 * 0.5f));
                ringPaint.setColor(DisplayUtil.withAlpha(0xFFFFFFFF, Math.round(135 * inv3)));
                canvas.drawCircle(r.x, r.y, rad3, ringPaint);
            }

            // 6) Tiny sparkling flying water droplets fanning out from touch / launch!
            if (r.type != TYPE_TRAIL) {
                int drops = r.type == TYPE_SPLASH ? 12 : 6;
                for (int d = 0; d < drops; d++) {
                    double ang = (d / (double) drops) * Math.PI * 2.0 + (r.seed * 0.013);
                    float dist = rad * (0.72f + 0.34f * ((d % 3) * 0.5f));
                    float dx = r.x + (float) Math.cos(ang) * dist;
                    float dy = r.y + (float) Math.sin(ang) * dist;
                    float dr = dpUnit * ((r.type == TYPE_SPLASH ? 2.4f : 1.8f) + (d % 3) * 1.2f) * (1f - t * 0.65f);
                    dotPaint.setColor(DisplayUtil.withAlpha(d % 2 == 0 ? 0xFFFFFFFF : r.color,
                            Math.round(220 * fade)));
                    canvas.drawCircle(dx, dy, dr, dotPaint);
                }
            }
        }

        if (anyAlive) {
            postInvalidateOnAnimation();
        }
    }
}
