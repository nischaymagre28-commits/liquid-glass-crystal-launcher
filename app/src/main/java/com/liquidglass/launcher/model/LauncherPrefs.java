package com.liquidglass.launcher.model;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class LauncherPrefs {
    private static final String PREF_NAME = "liquid_glass_prefs_v1";
    private static final String LAYOUT_FILE = "layout_v1.json";

    // Glass bevel styles
    public static final int BEVEL_WAVY_MOLTEN = 0;      // Matches attached reference photo!
    public static final int BEVEL_CRYSTAL_BUBBLE = 1;
    public static final int BEVEL_FACETED_DEWDROP = 2;
    public static final int BEVEL_SOFT_LIQUID = 3;

    // Icon animation modes
    public static final int ANIM_FULL = 0;       // Mixed distinct 3D animations per app!
    public static final int ANIM_SHIMMER = 1;
    public static final int ANIM_TOUCH_ONLY = 2;
    public static final int ANIM_OFF = 3;

    // Distinct per-app 3D wobbling animation personalities
    public static final int ANIM_STYLE_MIXED = 0;      // Alag-alag animation for every app!
    public static final int ANIM_STYLE_3D_SWAY = 1;    // 3D pendulum tilt
    public static final int ANIM_STYLE_JELLY = 2;      // Water-drop jelly wobble
    public static final int ANIM_STYLE_ORBIT = 3;      // Smooth figure-8 float
    public static final int ANIM_STYLE_PULSE = 4;      // Glossy crystal shimmer pulse
    public static final int ANIM_STYLE_ROCK = 5;       // Lively gyro swing / rock

    // Wallpaper modes
    public static final int WP_CRYSTAL_ALPINE = 0;
    public static final int WP_MIDNIGHT_AQUA = 1;
    public static final int WP_ROSE_AURA = 2;
    public static final int WP_EMERALD_MIST = 3;
    public static final int WP_OBSIDIAN_PRISM = 4;
    public static final int WP_SYSTEM_TRANSPARENT = 5;
    public static final int WP_CUSTOM_GALLERY = 6;

    // Clock styles
    public static final int CLOCK_GLASS_SERIF = 0;
    public static final int CLOCK_MODERN_ROUNDED = 1;
    public static final int CLOCK_TALL_CRYSTAL = 2;
    public static final int CLOCK_MINIMAL_BOLD = 3;
    public static final int CLOCK_NEON_FROST = 4;
    public static final int CLOCK_HIDDEN = 5;

    // Clock color modes (v3.0!)
    public static final int CLOCK_COLOR_WALLPAPER = 0;  // Auto-matches active wallpaper (even gallery photo!)
    public static final int CLOCK_COLOR_GLASS = 1;      // Ultra-clear frosted liquid glass
    public static final int CLOCK_COLOR_RAINBOW = 2;    // Colourful liquid prism gradient
    public static final int CLOCK_COLOR_SUNSET = 3;     // Coral peach -> hot pink -> violet
    public static final int CLOCK_COLOR_AURORA = 4;     // Aqua -> emerald -> sapphire
    public static final int CLOCK_COLOR_GOLD = 5;       // Champagne -> molten gold

    // Glass tints
    public static final int TINT_CRYSTAL_CLEAR = 0;
    public static final int TINT_ICE_BLUE = 1;
    public static final int TINT_WARM_ROSE = 2;
    public static final int TINT_OBSIDIAN_SMOKE = 3;
    public static final int TINT_EMERALD_GLASS = 4;

    // Scroll effects
    public static final int SCROLL_WATER_DROP = 0;
    public static final int SCROLL_LIQUID_WAVE = 1;
    public static final int SCROLL_CRYSTAL_DEPTH = 2;
    public static final int SCROLL_RIPPLE_CASCADE = 3;
    public static final int SCROLL_ELASTIC_SLIDE = 4;

    // Gesture actions (NO app drawer!)
    public static final int GESTURE_NONE = 0;
    public static final int GESTURE_NOTIFICATIONS = 1;
    public static final int GESTURE_SEARCH = 2;

    // Performance mode
    public static final int PERF_AUTO = 0;
    public static final int PERF_ULTRA = 1;
    public static final int PERF_BATTERY = 2;

    // Label color modes
    public static final int LABEL_AUTO = 0;
    public static final int LABEL_LIGHT = 1;
    public static final int LABEL_DARK = 2;

    private final Context appContext;
    private final SharedPreferences sp;
    private final List<Listener> listeners = new ArrayList<>();

    public interface Listener {
        void onPrefsChanged(String key);
    }

    public LauncherPrefs(Context ctx) {
        this.appContext = ctx.getApplicationContext();
        this.sp = this.appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged(String key) {
        for (int i = 0; i < listeners.size(); i++) {
            listeners.get(i).onPrefsChanged(key);
        }
    }

    public long getChangeStamp() { return sp.getLong("change_stamp", 0L); }
    private void bumpStamp() { sp.edit().putLong("change_stamp", System.currentTimeMillis()).apply(); }

    // Icon glass settings (v2.0 defaults match Instagram/Pinterest close-ups!)
    public int getGlassBevelStyle() { return sp.getInt("glass_bevel_style", BEVEL_WAVY_MOLTEN); }
    public void setGlassBevelStyle(int v) { putInt("glass_bevel_style", v); }

    public int getGlassBevelSize() { return sp.getInt("glass_bevel_size", 74); }
    public void setGlassBevelSize(int v) { putInt("glass_bevel_size", v); }

    public int getBorderColorMatch() { return sp.getInt("border_color_match", 92); }
    public void setBorderColorMatch(int v) { putInt("border_color_match", v); }

    public int getGlassRimIntensity() { return sp.getInt("glass_rim_intensity", 92); }
    public void setGlassRimIntensity(int v) { putInt("glass_rim_intensity", v); }

    public int getCausticGlowStrength() { return sp.getInt("caustic_glow_strength", 92); }
    public void setCausticGlowStrength(int v) { putInt("caustic_glow_strength", v); }

    public int getDomeGlossStrength() { return sp.getInt("dome_gloss_strength", 90); }
    public void setDomeGlossStrength(int v) { putInt("dome_gloss_strength", v); }

    public int getIconSizePercent() { return sp.getInt("icon_size_percent", 106); }
    public void setIconSizePercent(int v) { putInt("icon_size_percent", v); }

    public boolean isShowLabels() { return sp.getBoolean("show_labels", true); }
    public void setShowLabels(boolean v) { putBool("show_labels", v); }

    public int getLabelSizeSp() { return sp.getInt("label_size_sp", 11); }
    public void setLabelSizeSp(int v) { putInt("label_size_sp", v); }

    public int getLabelColorMode() { return sp.getInt("label_color_mode", LABEL_AUTO); }
    public void setLabelColorMode(int v) { putInt("label_color_mode", v); }

    public int getIconAnimMode() { return sp.getInt("icon_anim_mode", ANIM_FULL); }
    public void setIconAnimMode(int v) { putInt("icon_anim_mode", v); }

    public int getIconAnimStyle() { return sp.getInt("icon_anim_style", ANIM_STYLE_MIXED); }
    public void setIconAnimStyle(int v) { putInt("icon_anim_style", v); }

    public int getIconWobbleStrength() { return sp.getInt("icon_wobble_strength", 80); }
    public void setIconWobbleStrength(int v) { putInt("icon_wobble_strength", v); }

    public int getAnimSpeedPercent() { return sp.getInt("anim_speed_percent", 108); }
    public void setAnimSpeedPercent(int v) { putInt("anim_speed_percent", v); }

    // Grid
    public int getGridCols() { return sp.getInt("grid_cols", 4); }
    public void setGridCols(int v) { putInt("grid_cols", Math.max(3, Math.min(6, v))); }

    public int getGridRows() { return sp.getInt("grid_rows", 5); }
    public void setGridRows(int v) { putInt("grid_rows", Math.max(4, Math.min(7, v))); }

    // Wallpaper & Depth
    public int getWallpaperMode() { return sp.getInt("wallpaper_mode", WP_CRYSTAL_ALPINE); }
    public void setWallpaperMode(int v) { putInt("wallpaper_mode", v); }

    public File getCustomWallpaperFile() {
        return new File(appContext.getFilesDir(), "custom_depth_wp.jpg");
    }

    public int getParallaxStrength() { return sp.getInt("parallax_strength", 88); }
    public void setParallaxStrength(int v) { putInt("parallax_strength", v); }

    public boolean isLivingParallax4D() { return sp.getBoolean("living_parallax_4d", true); }
    public void setLivingParallax4D(boolean v) { putBool("living_parallax_4d", v); }

    public boolean isShowDepthForeground() { return sp.getBoolean("show_depth_foreground", true); }
    public void setShowDepthForeground(boolean v) { putBool("show_depth_foreground", v); }

    // v3 key ensures upgrading users immediately get bubble animation turned OFF as requested!
    public boolean isShowFloatingBubbles() { return sp.getBoolean("show_floating_bubbles_v3", false); }
    public void setShowFloatingBubbles(boolean v) { putBool("show_floating_bubbles_v3", v); }

    // v4 keys automatically switch updating users to pure transparent liquid-glass clock!
    public int getClockStyle() { return sp.getInt("clock_style_v4", CLOCK_MODERN_ROUNDED); }
    public void setClockStyle(int v) { putInt("clock_style_v4", v); }

    public int getClockColorMode() { return sp.getInt("clock_color_mode_v4", CLOCK_COLOR_GLASS); }
    public void setClockColorMode(int v) { putInt("clock_color_mode_v4", v); }

    public int getClockSizePercent() { return sp.getInt("clock_size_percent", 104); }
    public void setClockSizePercent(int v) { putInt("clock_size_percent", v); }

    public int getClockOpacityPercent() { return sp.getInt("clock_opacity_percent", 94); }
    public void setClockOpacityPercent(int v) { putInt("clock_opacity_percent", v); }

    public int getClockDepthOffset() { return sp.getInt("clock_depth_offset", 42); }
    public void setClockDepthOffset(int v) { putInt("clock_depth_offset", v); }

    public boolean isClock24Hour() { return sp.getBoolean("clock_24_hour", false); }
    public void setClock24Hour(boolean v) { putBool("clock_24_hour", v); }

    public boolean isShowSeconds() { return sp.getBoolean("show_seconds", false); }
    public void setShowSeconds(boolean v) { putBool("show_seconds", v); }

    public boolean isShowDatePill() { return sp.getBoolean("show_date_pill", true); }
    public void setShowDatePill(boolean v) { putBool("show_date_pill", v); }

    // Glass theme & Dock
    public int getGlassTintMode() { return sp.getInt("glass_tint_mode", TINT_CRYSTAL_CLEAR); }
    public void setGlassTintMode(int v) { putInt("glass_tint_mode", v); }

    public int getGlassOpacityPercent() { return sp.getInt("glass_opacity_percent", 38); }
    public void setGlassOpacityPercent(int v) { putInt("glass_opacity_percent", v); }

    public boolean isGlassBlurEnabled() { return sp.getBoolean("glass_blur_enabled", true); }
    public void setGlassBlurEnabled(boolean v) { putBool("glass_blur_enabled", v); }

    public boolean isShowDock() { return sp.getBoolean("show_dock", true); }
    public void setShowDock(boolean v) { putBool("show_dock", v); }

    public int getDockSize() { return sp.getInt("dock_size", 4); }
    public void setDockSize(int v) { putInt("dock_size", Math.max(3, Math.min(5, v))); }

    public boolean isShowSearchPill() { return sp.getBoolean("show_search_pill", true); }
    public void setShowSearchPill(boolean v) { putBool("show_search_pill", v); }

    // Transitions & gestures
    public int getScrollEffect() { return sp.getInt("scroll_effect", SCROLL_WATER_DROP); }
    public void setScrollEffect(int v) { putInt("scroll_effect", v); }

    public boolean isTouchWaterRipples() { return sp.getBoolean("touch_water_ripples", true); }
    public void setTouchWaterRipples(boolean v) { putBool("touch_water_ripples", v); }

    public boolean isLiquidPageIndicator() { return sp.getBoolean("liquid_page_indicator", true); }
    public void setLiquidPageIndicator(boolean v) { putBool("liquid_page_indicator", v); }

    public boolean isHapticFeedback() { return sp.getBoolean("haptic_feedback", true); }
    public void setHapticFeedback(boolean v) { putBool("haptic_feedback", v); }

    public int getSwipeDownAction() { return sp.getInt("swipe_down_action", GESTURE_NOTIFICATIONS); }
    public void setSwipeDownAction(int v) { putInt("swipe_down_action", v); }

    public int getSwipeUpAction() { return sp.getInt("swipe_up_action", GESTURE_SEARCH); }
    public void setSwipeUpAction(int v) { putInt("swipe_up_action", v); }

    public int getPerfMode() { return sp.getInt("perf_mode", PERF_AUTO); }
    public void setPerfMode(int v) { putInt("perf_mode", v); }

    public boolean isWelcomeDismissed() { return sp.getBoolean("welcome_dismissed", false); }
    public void setWelcomeDismissed(boolean v) { putBool("welcome_dismissed", v); }

    public String getIconCacheSignature() {
        return "v4_b" + getGlassBevelStyle()
                + "_bs" + getGlassBevelSize()
                + "_bm" + getBorderColorMatch()
                + "_r" + getGlassRimIntensity()
                + "_c" + getCausticGlowStrength()
                + "_d" + getDomeGlossStrength()
                + "_t" + getGlassTintMode();
    }

    public boolean isWallpaperLight() {
        int m = getWallpaperMode();
        return m == WP_CRYSTAL_ALPINE || m == WP_ROSE_AURA;
    }

    public int getResolvedLabelColor() {
        int mode = getLabelColorMode();
        if (mode == LABEL_LIGHT) return 0xFFF8FAFF;
        if (mode == LABEL_DARK) return 0xFF131B2E;
        return isWallpaperLight() ? 0xFF141D30 : 0xFFF7FAFF;
    }

    public int getTintBaseColor() {
        switch (getGlassTintMode()) {
            case TINT_ICE_BLUE: return 0xFFBDE6FF;
            case TINT_WARM_ROSE: return 0xFFFFD5EA;
            case TINT_OBSIDIAN_SMOKE: return 0xFF182235;
            case TINT_EMERALD_GLASS: return 0xFFB2F5E5;
            case TINT_CRYSTAL_CLEAR:
            default: return 0xFFFFFFFF;
        }
    }

    public void requestLayoutReset() {
        File f = new File(appContext.getFilesDir(), LAYOUT_FILE);
        if (f.exists()) f.delete();
        sp.edit().putLong("layout_reset_stamp", System.currentTimeMillis()).apply();
        bumpStamp();
        notifyChanged("layout_reset");
    }

    public void requestSortAlpha() {
        sp.edit().putLong("sort_alpha_stamp", System.currentTimeMillis()).apply();
        bumpStamp();
        notifyChanged("sort_alpha");
    }

    public void requestCacheRebuild() {
        sp.edit().putLong("cache_rebuild_stamp", System.currentTimeMillis()).apply();
        bumpStamp();
        notifyChanged("cache_rebuild");
    }

    public long getLayoutResetStamp() { return sp.getLong("layout_reset_stamp", 0L); }
    public long getSortAlphaStamp() { return sp.getLong("sort_alpha_stamp", 0L); }
    public long getCacheRebuildStamp() { return sp.getLong("cache_rebuild_stamp", 0L); }

    private void putInt(String key, int v) {
        sp.edit().putInt(key, v).putLong("change_stamp", System.currentTimeMillis()).apply();
        notifyChanged(key);
    }

    private void putBool(String key, boolean v) {
        sp.edit().putBoolean(key, v).putLong("change_stamp", System.currentTimeMillis()).apply();
        notifyChanged(key);
    }

    // Persistent layout JSON (positions, dock, custom labels)
    public static class SavedLayout {
        public final Map<String, int[]> positions = new HashMap<>(); // key -> [page, cellIndex]
        public final List<String> dockKeys = new ArrayList<>();
        public final Map<String, String> customLabels = new HashMap<>();
    }

    public void saveLayout(List<AppItem> items) {
        try {
            JSONObject root = new JSONObject();
            JSONObject posObj = new JSONObject();
            JSONObject labelsObj = new JSONObject();
            JSONArray dockArr = new JSONArray();

            List<AppItem> dockItems = new ArrayList<>();
            for (AppItem item : items) {
                if (item.isDock) {
                    dockItems.add(item);
                } else {
                    JSONArray arr = new JSONArray();
                    arr.put(item.page);
                    arr.put(item.cellIndex);
                    posObj.put(item.componentKey, arr);
                }
                if (item.customLabel != null && !item.customLabel.trim().isEmpty()) {
                    labelsObj.put(item.componentKey, item.customLabel.trim());
                }
            }
            dockItems.sort((a, b) -> Integer.compare(a.dockIndex, b.dockIndex));
            for (AppItem d : dockItems) {
                dockArr.put(d.componentKey);
            }
            root.put("positions", posObj);
            root.put("dock", dockArr);
            root.put("labels", labelsObj);

            File f = new File(appContext.getFilesDir(), LAYOUT_FILE);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }

    public SavedLayout loadLayout() {
        SavedLayout layout = new SavedLayout();
        File f = new File(appContext.getFilesDir(), LAYOUT_FILE);
        if (!f.exists()) return layout;
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            JSONObject root = new JSONObject(bos.toString(StandardCharsets.UTF_8.name()));
            JSONObject posObj = root.optJSONObject("positions");
            if (posObj != null) {
                Iterator<String> it = posObj.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    JSONArray arr = posObj.optJSONArray(k);
                    if (arr != null && arr.length() >= 2) {
                        layout.positions.put(k, new int[]{arr.optInt(0, 0), arr.optInt(1, 0)});
                    }
                }
            }
            JSONArray dockArr = root.optJSONArray("dock");
            if (dockArr != null) {
                for (int i = 0; i < dockArr.length(); i++) {
                    String k = dockArr.optString(i, null);
                    if (k != null) layout.dockKeys.add(k);
                }
            }
            JSONObject labelsObj = root.optJSONObject("labels");
            if (labelsObj != null) {
                Iterator<String> it = labelsObj.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    layout.customLabels.put(k, labelsObj.optString(k, ""));
                }
            }
        } catch (Throwable ignored) {
        }
        return layout;
    }
}
