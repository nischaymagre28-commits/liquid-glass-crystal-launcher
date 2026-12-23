package com.liquidglass.launcher.settings;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.liquidglass.launcher.LiquidGlassApp;
import com.liquidglass.launcher.engine.GlassStyleHelper;
import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Full-screen Liquid Glass Customization Studio with live preview icons,
 * depth wallpaper picker (built-in themes, system transparent live wallpaper,
 * or gallery photo), depth clock styling, glass tint/opacity, grid controls,
 * water-drop scroll transitions, gestures, and performance presets.
 */
public class SettingsActivity extends Activity {
    private static final int REQ_PICK_WALLPAPER = 2001;

    private LauncherPrefs prefs;
    private LiquidGlassIconEngine iconEngine;
    private LinearLayout content;
    private ImageView[] previewIcons = new ImageView[4];
    private LinearLayout previewBar;
    private View backdropView;
    private com.liquidglass.launcher.engine.WaterRippleOverlayView settingsRipples;
    private long lastTrailMs = 0L;
    private float lastTrailX = -999f, lastTrailY = -999f;
    private int topInset = 0, botInset = 0;
    private final java.util.concurrent.atomic.AtomicInteger previewSeq = new java.util.concurrent.atomic.AtomicInteger(0);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = LiquidGlassApp.get().getPrefs();
        iconEngine = LiquidGlassApp.get().getIconEngine();

        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false);
        }

        buildUI();
    }

    private void buildUI() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);

        // Sleek frosted atmospheric backdrop matching selected wallpaper tone
        backdropView = new View(this) {
            @Override
            protected void onDraw(Canvas c) {
                boolean isLight = prefs.isWallpaperLight();
                Paint p = new Paint();
                p.setShader(new LinearGradient(0, 0, getWidth(), getHeight(),
                        isLight ? new int[]{0xF2EEF3FA, 0xF2DCE6F4, 0xF2E8ECF7}
                                : new int[]{0xF2081326, 0xF20B2638, 0xF20A1222},
                        null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, getWidth(), getHeight(), p);
            }
        };
        root.addView(backdropView, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = DisplayUtil.dpInt(this, 16f);
        content.setPadding(padH, DisplayUtil.dpInt(this, 18f) + topInset,
                padH, DisplayUtil.dpInt(this, 42f) + botInset);
        scroll.addView(content);
        root.addView(scroll);

        settingsRipples = new com.liquidglass.launcher.engine.WaterRippleOverlayView(this);
        root.addView(settingsRipples, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                topInset = sys.top;
                botInset = sys.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                botInset = insets.getSystemWindowInsetBottom();
            }
            content.setPadding(padH, DisplayUtil.dpInt(this, 16f) + topInset,
                    padH, DisplayUtil.dpInt(this, 40f) + botInset);
            return insets;
        });

        setContentView(root);
        populateSections();
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (settingsRipples != null && prefs != null && prefs.isTouchWaterRipples()) {
            int action = ev.getActionMasked();
            float rx = ev.getRawX(), ry = ev.getRawY();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                lastTrailX = rx; lastTrailY = ry;
                lastTrailMs = android.os.SystemClock.uptimeMillis();
                settingsRipples.spawnTapRipple(rx, ry, prefs.isWallpaperLight() ? 0xFF2EA0FF : 0xFF7CEEFF);
            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastTrailMs >= 50L && Math.hypot(rx - lastTrailX, ry - lastTrailY) >= DisplayUtil.dp(this, 16f)) {
                    lastTrailX = rx; lastTrailY = ry; lastTrailMs = now;
                    settingsRipples.spawnTrailDrop(rx, ry, prefs.isWallpaperLight() ? 0xFF56BDFF : 0xFF9DF2FF);
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void rebuildKeepPosition() {
        backdropView.invalidate();
        populateSections();
    }

    private void populateSections() {
        content.removeAllViews();
        boolean isLight = prefs.isWallpaperLight() && prefs.getGlassTintMode() != LauncherPrefs.TINT_OBSIDIAN_SMOKE;
        int tc = isLight ? 0xFF101A2E : 0xFFF6FAFF;
        int subTc = isLight ? 0xAA253554 : 0xB8CFE2FF;

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("‹  Home");
        back.setTextSize(15f);
        back.setTextColor(isLight ? 0xFF1F66FF : 0xFF7AD8FF);
        back.setPadding(0, DisplayUtil.dpInt(this, 8f), DisplayUtil.dpInt(this, 12f), DisplayUtil.dpInt(this, 8f));
        back.setOnClickListener(v -> finish());
        topBar.addView(back);

        TextView title = new TextView(this);
        title.setText("Liquid Glass Studio");
        title.setTextSize(20f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(tc);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(topBar);

        // Live Preview Card (4 real-time rendered crystal icons!)
        previewBar = new LinearLayout(this) {
            private final RectF r = new RectF();
            @Override
            protected void onDraw(Canvas canvas) {
                r.set(1.5f, 1.5f, getWidth() - 1.5f, getHeight() - 1.5f);
                GlassStyleHelper.drawLiquidGlassPanel(canvas, r, DisplayUtil.dp(SettingsActivity.this, 24f), prefs, true);
            }
        };
        previewBar.setWillNotDraw(false);
        previewBar.setOrientation(LinearLayout.HORIZONTAL);
        previewBar.setGravity(Gravity.CENTER);
        int pPad = DisplayUtil.dpInt(this, 14f);
        previewBar.setPadding(pPad, pPad, pPad, pPad);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, DisplayUtil.dpInt(this, 96f));
        pvLp.topMargin = DisplayUtil.dpInt(this, 10f);
        pvLp.bottomMargin = DisplayUtil.dpInt(this, 14f);
        for (int i = 0; i < 4; i++) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewIcons[i] = iv;
            previewBar.addView(iv, new LinearLayout.LayoutParams(0, DisplayUtil.dpInt(this, 68f), 1f));
        }
        content.addView(previewBar, pvLp);
        refreshPreviewIcons();

        // ===== 1. LIQUID GLASS ICONS =====
        LinearLayout iconCard = addSectionCard("Liquid Glass Icons (3D Glossy)", tc);
        addChipRow(iconCard, "Bevel Style", new String[]{"Wavy Molten", "Crystal Bubble", "Faceted", "Soft Liquid"},
                prefs.getGlassBevelStyle(), subTc, isLight, idx -> {
                    prefs.setGlassBevelStyle(idx);
                    refreshPreviewIcons();
                });
        addSlider(iconCard, "Transparent Layer Size (Outer Ring)", 10, 100, prefs.getGlassBevelSize(), "%", tc, subTc, v -> {
            prefs.setGlassBevelSize(v);
            refreshPreviewIcons();
        });
        addSlider(iconCard, "App-Color Border Match", 0, 100, prefs.getBorderColorMatch(), "%", tc, subTc, v -> {
            prefs.setBorderColorMatch(v);
            refreshPreviewIcons();
        });
        addSlider(iconCard, "Glass Rim Sharpness", 20, 100, prefs.getGlassRimIntensity(), "%", tc, subTc, v -> {
            prefs.setGlassRimIntensity(v);
            refreshPreviewIcons();
        });
        addSlider(iconCard, "Caustic Color Glow", 0, 100, prefs.getCausticGlowStrength(), "%", tc, subTc, v -> {
            prefs.setCausticGlowStrength(v);
            refreshPreviewIcons();
        });
        addSlider(iconCard, "Inner 3D Dome Gloss", 0, 100, prefs.getDomeGlossStrength(), "%", tc, subTc, v -> {
            prefs.setDomeGlossStrength(v);
            refreshPreviewIcons();
        });
        addSlider(iconCard, "Icon Size", 78, 122, prefs.getIconSizePercent(), "%", tc, subTc,
                v -> prefs.setIconSizePercent(v));
        addChipRow(iconCard, "Icon Animation Mode", new String[]{"Full 3D Wobble", "Shimmer", "Touch Only", "Off"},
                prefs.getIconAnimMode(), subTc, isLight, idx -> prefs.setIconAnimMode(idx));
        addChipRow(iconCard, "Per-App Animation Style",
                new String[]{"Mixed (Alag-Alag)", "3D Sway", "Jelly Wobble", "Orbit Float", "Shimmer Pulse", "Gyro Rock"},
                prefs.getIconAnimStyle(), subTc, isLight, idx -> prefs.setIconAnimStyle(idx));
        addSlider(iconCard, "Wobble / Tilt Strength", 0, 120, prefs.getIconWobbleStrength(), "%", tc, subTc,
                v -> prefs.setIconWobbleStrength(v));
        addSlider(iconCard, "Animation Speed", 50, 170, prefs.getAnimSpeedPercent(), "%", tc, subTc,
                v -> prefs.setAnimSpeedPercent(v));
        addToggle(iconCard, "Show App Labels", prefs.isShowLabels(), tc, v -> prefs.setShowLabels(v));
        addSlider(iconCard, "Label Size", 9, 14, prefs.getLabelSizeSp(), "sp", tc, subTc,
                v -> prefs.setLabelSizeSp(v));
        addChipRow(iconCard, "Label Color", new String[]{"Auto", "White", "Dark"},
                prefs.getLabelColorMode(), subTc, isLight, idx -> prefs.setLabelColorMode(idx));

        // ===== 2. DEPTH WALLPAPER & CLOCK =====
        LinearLayout depthCard = addSectionCard("4D Parallax Depth Wallpaper & Clock", tc);
        addWallpaperSwatches(depthCard, subTc, isLight);
        addActionButton(depthCard, "Pick Custom Photo from Gallery", isLight, () -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            try {
                startActivityForResult(pick, REQ_PICK_WALLPAPER);
            } catch (Throwable t) {
                Intent alt = new Intent(Intent.ACTION_GET_CONTENT);
                alt.setType("image/*");
                startActivityForResult(alt, REQ_PICK_WALLPAPER);
            }
        });
        addSlider(depthCard, "3D / 4D Parallax Strength", 0, 120, prefs.getParallaxStrength(), "%", tc, subTc,
                v -> prefs.setParallaxStrength(v));
        addToggle(depthCard, "4D Living Sway Motion (Auto-Animate)", prefs.isLivingParallax4D(), tc,
                v -> prefs.setLivingParallax4D(v));
        addToggle(depthCard, "Foreground Depth Cutout (Clock Behind Peaks)", prefs.isShowDepthForeground(), tc,
                v -> prefs.setShowDepthForeground(v));
        addToggle(depthCard, "Floating 4D Glass Droplets & Orbs", prefs.isShowFloatingBubbles(), tc,
                v -> prefs.setShowFloatingBubbles(v));

        addChipRow(depthCard, "Depth Clock Style",
                new String[]{"Glass Serif", "Modern", "Tall Crystal", "Bold", "Neon Frost", "Hidden"},
                prefs.getClockStyle(), subTc, isLight, idx -> prefs.setClockStyle(idx));
        addChipRow(depthCard, "Clock Color / Texture",
                new String[]{"Wallpaper Match", "Pure Liquid Glass", "Rainbow Prism", "Sunset", "Aurora", "Gold"},
                prefs.getClockColorMode(), subTc, isLight, idx -> prefs.setClockColorMode(idx));
        addSlider(depthCard, "Clock Size", 70, 130, prefs.getClockSizePercent(), "%", tc, subTc,
                v -> prefs.setClockSizePercent(v));
        addSlider(depthCard, "Clock Opacity", 45, 100, prefs.getClockOpacityPercent(), "%", tc, subTc,
                v -> prefs.setClockOpacityPercent(v));
        addSlider(depthCard, "Clock Depth Vertical Offset", 0, 100, prefs.getClockDepthOffset(), "%", tc, subTc,
                v -> prefs.setClockDepthOffset(v));
        addToggle(depthCard, "24-Hour Clock", prefs.isClock24Hour(), tc, v -> prefs.setClock24Hour(v));
        addToggle(depthCard, "Show Live Seconds", prefs.isShowSeconds(), tc, v -> prefs.setShowSeconds(v));
        addToggle(depthCard, "Show Glass Date Pill", prefs.isShowDatePill(), tc, v -> prefs.setShowDatePill(v));

        // ===== 3. GLASS TRANSPARENCY & HOME GRID =====
        LinearLayout glassCard = addSectionCard("Glass Style & Home Screen Grid (No App Drawer)", tc);
        addChipRow(glassCard, "Glass Tint",
                new String[]{"Crystal Clear", "Ice Blue", "Warm Rose", "Obsidian Smoke", "Emerald"},
                prefs.getGlassTintMode(), subTc, isLight, idx -> {
                    prefs.setGlassTintMode(idx);
                    rebuildKeepPosition();
                });
        addSlider(glassCard, "Glass Opacity", 15, 88, prefs.getGlassOpacityPercent(), "%", tc, subTc, v -> {
            prefs.setGlassOpacityPercent(v);
            previewBar.invalidate();
        });
        addChipRow(glassCard, "Grid Columns", new String[]{"4 Cols", "5 Cols"},
                prefs.getGridCols() == 5 ? 1 : 0, subTc, isLight, idx -> prefs.setGridCols(idx == 1 ? 5 : 4));
        addChipRow(glassCard, "Grid Rows", new String[]{"4 Rows", "5 Rows", "6 Rows"},
                prefs.getGridRows() - 4, subTc, isLight, idx -> prefs.setGridRows(idx + 4));
        addToggle(glassCard, "Show Floating Glass Dock", prefs.isShowDock(), tc, v -> prefs.setShowDock(v));
        addChipRow(glassCard, "Dock Icon Count", new String[]{"3 Apps", "4 Apps", "5 Apps"},
                prefs.getDockSize() - 3, subTc, isLight, idx -> prefs.setDockSize(idx + 3));
        addToggle(glassCard, "Show Quick Search Pill", prefs.isShowSearchPill(), tc, v -> prefs.setShowSearchPill(v));

        // ===== 4. WATER-DROP TRANSITIONS & GESTURES =====
        LinearLayout fxCard = addSectionCard("Water-Drop Transitions & Gestures", tc);
        addChipRow(fxCard, "Page Scroll Effect",
                new String[]{"Water Drop", "Liquid Wave", "Crystal Depth", "Ripple Cascade", "Elastic"},
                prefs.getScrollEffect(), subTc, isLight, idx -> prefs.setScrollEffect(idx));
        addToggle(fxCard, "Touch Water-Drop Ripples", prefs.isTouchWaterRipples(), tc,
                v -> prefs.setTouchWaterRipples(v));
        addToggle(fxCard, "Liquid Metaball Page Indicator", prefs.isLiquidPageIndicator(), tc,
                v -> prefs.setLiquidPageIndicator(v));
        addToggle(fxCard, "Haptic Feedback", prefs.isHapticFeedback(), tc, v -> prefs.setHapticFeedback(v));
        addChipRow(fxCard, "Swipe Down Action", new String[]{"None", "Notifications", "Quick Search"},
                prefs.getSwipeDownAction(), subTc, isLight, idx -> prefs.setSwipeDownAction(idx));
        addChipRow(fxCard, "Swipe Up Action (No Drawer)", new String[]{"None", "Quick Search"},
                prefs.getSwipeUpAction() == LauncherPrefs.GESTURE_SEARCH ? 1 : 0, subTc, isLight,
                idx -> prefs.setSwipeUpAction(idx == 1 ? LauncherPrefs.GESTURE_SEARCH : LauncherPrefs.GESTURE_NONE));
        addChipRow(fxCard, "Refresh / Battery Mode", new String[]{"Auto", "Ultra 120/144Hz", "Battery Saver"},
                prefs.getPerfMode(), subTc, isLight, idx -> prefs.setPerfMode(idx));

        // ===== 5. SYSTEM & MANAGEMENT =====
        LinearLayout sysCard = addSectionCard("Launcher Setup & Maintenance", tc);
        addActionButton(sysCard, "Set as Default Home Launcher", isLight, this::requestDefaultLauncher);
        addActionButton(sysCard, "Rebuild All Liquid Glass Icons Cache", isLight, () -> {
            prefs.requestCacheRebuild();
            Toast.makeText(this, "Rebuilding liquid glass icon cache…", Toast.LENGTH_SHORT).show();
        });
        addActionButton(sysCard, "Sort All Apps Alphabetically (A–Z)", isLight, () -> {
            prefs.requestSortAlpha();
            Toast.makeText(this, "Home screen sorted A–Z!", Toast.LENGTH_SHORT).show();
        });
        addActionButton(sysCard, "Reset Home Layout to Default", isLight, () -> {
            prefs.requestLayoutReset();
            Toast.makeText(this, "Layout reset to default!", Toast.LENGTH_SHORT).show();
        });

        TextView footer = new TextView(this);
        footer.setText("Liquid Glass Crystal v4.0  •  Optimized for Pixel 10a (120Hz), Realme C83 (144Hz) & Android 8–17\n"
                + "Round Crystal-Glass Icons  •  Pure Liquid Glass Clock  •  Water-Drop Touch FX");
        footer.setTextSize(11.5f);
        footer.setTextColor(subTc);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, DisplayUtil.dpInt(this, 10f), 0, DisplayUtil.dpInt(this, 14f));
        content.addView(footer);
    }

    private void refreshPreviewIcons() {
        iconEngine.ensureSignatureFresh();
        final int mySeq = previewSeq.incrementAndGet();
        int px = DisplayUtil.dpInt(this, 68f);
        px = Math.max(128, Math.min(180, px));
        final int finalPx = px;
        new Thread(() -> {
            final Bitmap[] bmps = new Bitmap[4];
            for (int i = 0; i < 4; i++) {
                if (previewSeq.get() != mySeq) return;
                bmps[i] = iconEngine.renderPreviewIcon(i, finalPx);
            }
            if (previewSeq.get() != mySeq) return;
            runOnUiThread(() -> {
                if (previewSeq.get() != mySeq) return;
                for (int i = 0; i < 4; i++) {
                    if (previewIcons[i] != null) previewIcons[i].setImageBitmap(bmps[i]);
                }
            });
        }).start();
    }

    private LinearLayout addSectionCard(String heading, int titleColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(GlassStyleHelper.makeGlassCardDrawable(this, prefs, 22f));
        int p = DisplayUtil.dpInt(this, 16f);
        card.setPadding(p, p, p, p);

        TextView tv = new TextView(this);
        tv.setText(heading);
        tv.setTextSize(15.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(titleColor);
        tv.setPadding(0, 0, 0, DisplayUtil.dpInt(this, 10f));
        card.addView(tv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = DisplayUtil.dpInt(this, 14f);
        content.addView(card, lp);
        return card;
    }

    private interface IntCb { void onPick(int v); }
    private interface BoolCb { void onPick(boolean v); }

    private void addChipRow(LinearLayout parent, String label, String[] options,
                            int selectedIdx, int subTc, boolean isLight, IntCb cb) {
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(12.5f);
        lbl.setTextColor(subTc);
        lbl.setPadding(0, DisplayUtil.dpInt(this, 6f), 0, DisplayUtil.dpInt(this, 5f));
        parent.addView(lbl);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] chips = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(options[i]);
            chip.setTextSize(12.5f);
            boolean sel = (i == selectedIdx);
            chip.setTextColor(sel ? 0xFFFFFFFF : (isLight ? 0xFF152038 : 0xFFE8F1FF));
            chip.setBackground(GlassStyleHelper.makeGlassChipDrawable(this, sel, isLight));
            chip.setPadding(DisplayUtil.dpInt(this, 13f), DisplayUtil.dpInt(this, 7f),
                    DisplayUtil.dpInt(this, 13f), DisplayUtil.dpInt(this, 7f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = DisplayUtil.dpInt(this, 8f);
            chips[i] = chip;
            chip.setOnClickListener(v -> {
                for (int j = 0; j < chips.length; j++) {
                    boolean s = (j == idx);
                    chips[j].setBackground(GlassStyleHelper.makeGlassChipDrawable(this, s, isLight));
                    chips[j].setTextColor(s ? 0xFFFFFFFF : (isLight ? 0xFF152038 : 0xFFE8F1FF));
                }
                cb.onPick(idx);
            });
            row.addView(chip, lp);
        }
        hsv.addView(row);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = DisplayUtil.dpInt(this, 6f);
        parent.addView(hsv, hlp);
    }

    private void addWallpaperSwatches(LinearLayout parent, int subTc, boolean isLight) {
        TextView lbl = new TextView(this);
        lbl.setText("Wallpaper Theme");
        lbl.setTextSize(12.5f);
        lbl.setTextColor(subTc);
        lbl.setPadding(0, 0, 0, DisplayUtil.dpInt(this, 6f));
        parent.addView(lbl);

        String[] names = {"Crystal\nAlpine", "Midnight\nAqua", "Rose\nAura", "Emerald\nMist", "Obsidian\nPrism", "System\nLive"};
        int[][] grads = {
                {0xFFEBF2FC, 0xFFB8CFE8},
                {0xFF0A2440, 0xFF1A849A},
                {0xFFEBC8E0, 0xFFF8D0BA},
                {0xFF1C5A58, 0xFFA2C4A8},
                {0xFF10131E, 0xFF563E8A},
                {0x88FFFFFF, 0x5588CCFF}
        };
        int cur = prefs.getWallpaperMode();

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            View swatch = new View(this);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, grads[i]);
            gd.setCornerRadius(DisplayUtil.dp(this, 14f));
            gd.setStroke(DisplayUtil.dpInt(this, mode == cur ? 2.5f : 1f),
                    mode == cur ? 0xFF3B98FF : 0xAAFFFFFF);
            swatch.setBackground(gd);
            col.addView(swatch, new LinearLayout.LayoutParams(
                    DisplayUtil.dpInt(this, 62f), DisplayUtil.dpInt(this, 84f)));

            TextView tv = new TextView(this);
            tv.setText(names[i]);
            tv.setTextSize(10.5f);
            tv.setTextColor(subTc);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, DisplayUtil.dpInt(this, 4f), 0, 0);
            col.addView(tv);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = DisplayUtil.dpInt(this, 10f);
            col.setOnClickListener(v -> {
                prefs.setWallpaperMode(mode);
                rebuildKeepPosition();
            });
            row.addView(col, clp);
        }
        hsv.addView(row);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = DisplayUtil.dpInt(this, 10f);
        parent.addView(hsv, hlp);
    }

    private void addSlider(LinearLayout parent, String label, int min, int max, int value,
                           String suffix, int tc, int subTc, IntCb cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(13f);
        lbl.setTextColor(tc);
        row.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView valTv = new TextView(this);
        valTv.setText(value + suffix);
        valTv.setTextSize(12.5f);
        valTv.setTextColor(subTc);
        row.addView(valTv);
        row.setPadding(0, DisplayUtil.dpInt(this, 8f), 0, 0);
        parent.addView(row);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int real = min + p;
                valTv.setText(real + suffix);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                cb.onPick(min + seekBar.getProgress());
            }
        });
        parent.addView(sb);
    }

    private void addToggle(LinearLayout parent, String label, boolean checked, int tc, BoolCb cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, DisplayUtil.dpInt(this, 6f), 0, DisplayUtil.dpInt(this, 6f));

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(13.5f);
        lbl.setTextColor(tc);
        row.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, isChecked) -> cb.onPick(isChecked));
        row.addView(sw);
        parent.addView(row);
    }

    private void addActionButton(LinearLayout parent, String text, boolean isLight, Runnable action) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(13.5f);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(isLight ? 0xFF1546C8 : 0xFFEAF7FF);
        btn.setBackground(GlassStyleHelper.makeGlassChipDrawable(this, false, isLight));
        int pv = DisplayUtil.dpInt(this, 11f);
        btn.setPadding(pv, pv, pv, pv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = DisplayUtil.dpInt(this, 8f);
        btn.setOnClickListener(v -> action.run());
        parent.addView(btn, lp);
    }

    private void requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 3001);
                    return;
                }
            }
        } catch (Throwable ignored) {}
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Throwable t) {
            Toast.makeText(this, "Open Settings → Apps → Default apps → Home app", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_WALLPAPER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                Bitmap b = BitmapFactory.decodeStream(is);
                if (b != null) {
                    int maxDim = 1440;
                    if (Math.max(b.getWidth(), b.getHeight()) > maxDim) {
                        float sc = maxDim / (float) Math.max(b.getWidth(), b.getHeight());
                        Bitmap scaled = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * sc),
                                Math.round(b.getHeight() * sc), true);
                        if (scaled != b) b.recycle();
                        b = scaled;
                    }
                    try (FileOutputStream fos = new FileOutputStream(prefs.getCustomWallpaperFile())) {
                        b.compress(Bitmap.CompressFormat.JPEG, 90, fos);
                    }
                    b.recycle();
                    prefs.setWallpaperMode(LauncherPrefs.WP_CUSTOM_GALLERY);
                    Toast.makeText(this, "Custom depth wallpaper applied!", Toast.LENGTH_SHORT).show();
                    rebuildKeepPosition();
                }
            } catch (Throwable t) {
                Toast.makeText(this, "Could not load image", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
