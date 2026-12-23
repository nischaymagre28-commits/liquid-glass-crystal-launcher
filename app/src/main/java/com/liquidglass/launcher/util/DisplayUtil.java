package com.liquidglass.launcher.util;

import android.content.Context;
import android.graphics.Color;
import android.util.DisplayMetrics;
import android.util.TypedValue;

public final class DisplayUtil {
    private DisplayUtil() {}

    public static float dp(Context ctx, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics());
    }

    public static int dpInt(Context ctx, float value) {
        return Math.round(dp(ctx, value));
    }

    public static float sp(Context ctx, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                ctx.getResources().getDisplayMetrics());
    }

    public static int getOptimalIconPx(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        // Balance razor-sharp detail on Pixel 10a (422 dpi) with light RAM on Realme C83 (720p)
        int target = Math.round(dm.density * 72f);
        return Math.max(160, Math.min(224, target));
    }

    public static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    public static float clampf(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (clamp(alpha, 0, 255) << 24);
    }

    public static int lerpColor(int a, int b, float t) {
        t = clampf(t, 0f, 1f);
        int aa = Color.alpha(a), ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int ba = Color.alpha(b), br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.argb(
                Math.round(aa + (ba - aa) * t),
                Math.round(ar + (br - ar) * t),
                Math.round(ag + (bg - ag) * t),
                Math.round(ab + (bb - ab) * t)
        );
    }

    public static float luminance(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    public static int boostSaturation(int color, float factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = clampf(hsv[1] * factor, 0f, 1f);
        hsv[2] = clampf(hsv[2] * 1.08f, 0.30f, 1f);
        return Color.HSVToColor(hsv);
    }
}
