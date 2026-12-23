package com.liquidglass.launcher.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.liquidglass.launcher.LiquidGlassApp;
import com.liquidglass.launcher.engine.AppRepository;
import com.liquidglass.launcher.engine.DepthWallpaperView;
import com.liquidglass.launcher.engine.GlassStyleHelper;
import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.engine.ParallaxSensorEngine;
import com.liquidglass.launcher.engine.WaterRippleOverlayView;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.settings.SettingsActivity;
import com.liquidglass.launcher.util.DisplayUtil;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Main HOME launcher activity.
 * Zero app drawer: ALL system and user-installed apps live directly on the Home Screen pages.
 * Full liquid glass transparency, depth wallpaper/clock parallax, and water-drop transitions.
 */
public class HomeActivity extends Activity {
    private static final int REQ_ROLE_HOME = 1001;

    private LauncherPrefs prefs;
    private LiquidGlassIconEngine iconEngine;
    private AppRepository appRepo;
    private ParallaxSensorEngine parallax;

    private FrameLayout root;
    private DepthWallpaperView depthWallpaper;
    private WaterDropPagerView pager;
    private LiquidPageIndicatorView pageIndicator;
    private TextView searchPill;
    private LiquidDockView dock;
    private WaterRippleOverlayView rippleOverlay;
    private GlassSearchOverlay searchOverlay;
    private GlassPopupMenu popupMenu;
    private LinearLayout welcomeBanner;

    private int topInset = 0;
    private int botInset = 0;

    private long lastPrefsStamp = -1L;
    private long lastResetStamp = -1L;
    private long lastSortStamp = -1L;
    private long lastRebuildStamp = -1L;
    private int lastGridCols = -1;
    private int lastGridRows = -1;
    private int lastDockSize = -1;
    private int lastClockStyle = -1;
    private String lastIconSig = "";
    private long lastTrailMs = 0L;
    private float lastTrailX = -999f, lastTrailY = -999f;

    private final List<AppItem> allAppsCache = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LiquidGlassApp app = LiquidGlassApp.get();
        prefs = app.getPrefs();
        iconEngine = app.getIconEngine();
        appRepo = new AppRepository(this, prefs);

        configureEdgeToEdgeWindow();
        buildViewHierarchy();
        snapshotPrefsState();

        parallax = new ParallaxSensorEngine(this, (tx, ty) -> {
            if (depthWallpaper != null) depthWallpaper.setTilt(tx, ty);
            if (pager != null) pager.setTilt(tx, ty);
            if (dock != null) dock.setTilt(tx, ty);
        });

        appRepo.start(apps -> {
            allAppsCache.clear();
            allAppsCache.addAll(apps);
            applyAppsToWorkspace(pager.getChildCount() == 0);
        });
    }

    private void configureEdgeToEdgeWindow() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        updateSystemBarIconAppearance();
    }

    private void updateSystemBarIconAppearance() {
        boolean lightWall = prefs.isWallpaperLight();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController ctrl = getWindow().getInsetsController();
            if (ctrl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(lightWall ? mask : 0, mask);
            }
        } else {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (lightWall) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void buildViewHierarchy() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Layer 0-4: Multi-layer Depth Wallpaper + Depth Clock + Foreground Occlusion + Floating Bubbles
        depthWallpaper = new DepthWallpaperView(this, prefs);
        root.addView(depthWallpaper, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Workspace container respects status & gesture navigation bar insets
        pager = new WaterDropPagerView(this, prefs, iconEngine, new WaterDropPagerView.Listener() {
            @Override
            public void onAppClick(AppItem item, LiquidIconView view, float rawX, float rawY) {
                rippleOverlay.spawnLaunchSplash(rawX, rawY, item.dominantColor);
                launchAppItem(item, view);
            }

            @Override
            public void onAppLongPress(AppItem item, LiquidIconView view, float rawX, float rawY) {
                rippleOverlay.spawnTapRipple(rawX, rawY, item.dominantColor);
                popupMenu.showForApp(item, rawX, rawY);
            }

            @Override
            public void onEmptyLongPress(float rawX, float rawY) {
                rippleOverlay.spawnTapRipple(rawX, rawY, 0xFFFFFFFF);
                openSettings();
            }

            @Override
            public void onTapWallpaper(float rawX, float rawY) {
                if (popupMenu.isShowing()) popupMenu.hide();
            }

            @Override
            public void onSwipeDown() {
                int act = prefs.getSwipeDownAction();
                if (act == LauncherPrefs.GESTURE_NOTIFICATIONS) expandNotifications();
                else if (act == LauncherPrefs.GESTURE_SEARCH) searchOverlay.show();
            }

            @Override
            public void onSwipeUp() {
                int act = prefs.getSwipeUpAction();
                if (act == LauncherPrefs.GESTURE_SEARCH) searchOverlay.show();
            }

            @Override
            public void onScrollChanged(float pageProgress, int totalPages) {
                depthWallpaper.setPageScroll(pageProgress, totalPages);
                pageIndicator.setState(totalPages, pageProgress);
            }

            @Override
            public void onDragStateChanged(boolean dragging, AppItem item, float rawX, float rawY) {
                if (dragging && popupMenu.isShowing()) popupMenu.hide();
                if (!dragging || !prefs.isShowDock()) {
                    dock.setHighlightSlot(-1);
                    return;
                }
                int[] dLoc = new int[2];
                dock.getLocationOnScreen(dLoc);
                if (rawY >= dLoc[1] - DisplayUtil.dp(HomeActivity.this, 16f)) {
                    dock.setHighlightSlot(dock.getSlotAtRawX(rawX));
                } else {
                    dock.setHighlightSlot(-1);
                }
            }

            @Override
            public void onItemDropped(AppItem dragged, int targetPage, int targetCell, float rawX, float rawY) {
                handleItemDrop(dragged, targetPage, targetCell, rawX, rawY);
            }
        });
        root.addView(pager, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Metaball water-drop page indicator
        pageIndicator = new LiquidPageIndicatorView(this, prefs);
        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, DisplayUtil.dpInt(this, 18f));
        indLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        root.addView(pageIndicator, indLp);

        // Optional translucent liquid-glass quick search pill
        searchPill = new TextView(this) {
            private final RectF r = new RectF();
            @Override
            protected void onDraw(Canvas canvas) {
                r.set(1.5f, 1.5f, getWidth() - 1.5f, getHeight() - 1.5f);
                GlassStyleHelper.drawLiquidGlassPanel(canvas, r, getHeight() * 0.5f, prefs, false);
                super.onDraw(canvas);
            }
        };
        searchPill.setWillNotDraw(false);
        searchPill.setText("Search");
        searchPill.setTextSize(12.5f);
        searchPill.setGravity(Gravity.CENTER);
        searchPill.setOnClickListener(v -> {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            rippleOverlay.spawnTapRipple(loc[0] + v.getWidth() * 0.5f, loc[1] + v.getHeight() * 0.5f, 0xFF8BE8FF);
            searchOverlay.show();
        });
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(
                DisplayUtil.dpInt(this, 96f), DisplayUtil.dpInt(this, 30f));
        spLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        root.addView(searchPill, spLp);

        // Floating liquid-glass dock (NO app drawer button!)
        dock = new LiquidDockView(this, prefs, iconEngine, new LiquidDockView.Listener() {
            @Override
            public void onDockItemClick(AppItem item, LiquidIconView view, float rawX, float rawY) {
                rippleOverlay.spawnLaunchSplash(rawX, rawY, item.dominantColor);
                launchAppItem(item, view);
            }

            @Override
            public void onDockItemLongPress(AppItem item, LiquidIconView view, float rawX, float rawY) {
                rippleOverlay.spawnTapRipple(rawX, rawY, item.dominantColor);
                popupMenu.showForApp(item, rawX, rawY);
            }
        });
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, DisplayUtil.dpInt(this, 78f));
        dockLp.gravity = Gravity.BOTTOM;
        dockLp.leftMargin = DisplayUtil.dpInt(this, 16f);
        dockLp.rightMargin = DisplayUtil.dpInt(this, 16f);
        root.addView(dock, dockLp);

        // First-launch subtle frosted glass welcome pill (Set Default Launcher + Customize)
        welcomeBanner = buildWelcomeBanner();
        FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        wbLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        wbLp.leftMargin = DisplayUtil.dpInt(this, 16f);
        wbLp.rightMargin = DisplayUtil.dpInt(this, 16f);
        root.addView(welcomeBanner, wbLp);

        // Long-press liquid glass popup menu
        popupMenu = new GlassPopupMenu(this, prefs, new GlassPopupMenu.Listener() {
            @Override
            public void onPinToggle(AppItem item) {
                togglePinToDock(item);
            }

            @Override
            public void onRename(AppItem item) {
                showRenameDialog(item);
            }

            @Override
            public void onAppInfo(AppItem item) {
                openAppInfo(item);
            }

            @Override
            public void onUninstall(AppItem item) {
                uninstallApp(item);
            }

            @Override
            public void onOpenSettings() {
                openSettings();
            }

            @Override
            public void onDismissed() {
                pager.cancelDrag();
            }
        });
        root.addView(popupMenu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Quick crystal search overlay
        searchOverlay = new GlassSearchOverlay(this, prefs, iconEngine, new GlassSearchOverlay.Listener() {
            @Override
            public void onAppSelected(AppItem item, LiquidIconView view, float rawX, float rawY) {
                rippleOverlay.spawnLaunchSplash(rawX, rawY, item.dominantColor);
                launchAppItem(item, view);
            }

            @Override
            public void onClosed() {}
        });
        root.addView(searchOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Top non-blocking water-drop ripple overlay
        rippleOverlay = new WaterRippleOverlayView(this);
        root.addView(rippleOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                topInset = sys.top;
                botInset = sys.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                botInset = insets.getSystemWindowInsetBottom();
            }
            applyChromeLayout();
            return insets;
        });

        setContentView(root);
        applyChromeLayout();
    }

    private LinearLayout buildWelcomeBanner() {
        LinearLayout bar = new LinearLayout(this) {
            private final RectF r = new RectF();
            @Override
            protected void onDraw(Canvas canvas) {
                r.set(1.5f, 1.5f, getWidth() - 1.5f, getHeight() - 1.5f);
                GlassStyleHelper.drawLiquidGlassPanel(canvas, r, DisplayUtil.dp(HomeActivity.this, 20f), prefs, true);
            }
        };
        bar.setWillNotDraw(false);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = DisplayUtil.dpInt(this, 10f);
        bar.setPadding(p + 6, p, p + 4, p);

        TextView msg = new TextView(this);
        msg.setText("Set Liquid Glass as Home?");
        msg.setTextSize(12.5f);
        bar.addView(msg, new LinearLayout.LayoutParams(0, LayoutParamsWrap(), 1f));

        TextView setBtn = new TextView(this);
        setBtn.setText("Set Default");
        setBtn.setTextSize(12f);
        setBtn.setTextColor(0xFFFFFFFF);
        setBtn.setBackground(GlassStyleHelper.makeGlassChipDrawable(this, true, false));
        setBtn.setPadding(DisplayUtil.dpInt(this, 12f), DisplayUtil.dpInt(this, 6f),
                DisplayUtil.dpInt(this, 12f), DisplayUtil.dpInt(this, 6f));
        setBtn.setOnClickListener(v -> requestDefaultLauncher());
        bar.addView(setBtn);

        TextView close = new TextView(this);
        close.setText("  ✕");
        close.setTextSize(14f);
        close.setPadding(DisplayUtil.dpInt(this, 6f), DisplayUtil.dpInt(this, 4f),
                DisplayUtil.dpInt(this, 6f), DisplayUtil.dpInt(this, 4f));
        close.setOnClickListener(v -> {
            prefs.setWelcomeDismissed(true);
            bar.setVisibility(View.GONE);
        });
        bar.addView(close);
        return bar;
    }

    private int LayoutParamsWrap() {
        return LinearLayout.LayoutParams.WRAP_CONTENT;
    }

    private void applyChromeLayout() {
        boolean showDock = prefs.isShowDock();
        boolean showSearch = prefs.isShowSearchPill();
        boolean isLight = prefs.isWallpaperLight();

        int dockH = DisplayUtil.dpInt(this, 78f);
        int dockBottomMargin = botInset + DisplayUtil.dpInt(this, 12f);

        FrameLayout.LayoutParams dockLp = (FrameLayout.LayoutParams) dock.getLayoutParams();
        dockLp.bottomMargin = dockBottomMargin;
        dock.setLayoutParams(dockLp);
        dock.setVisibility(showDock ? View.VISIBLE : View.GONE);

        int afterDockBottom = showDock ? (dockBottomMargin + dockH + DisplayUtil.dpInt(this, 10f))
                : (botInset + DisplayUtil.dpInt(this, 18f));

        FrameLayout.LayoutParams indLp = (FrameLayout.LayoutParams) pageIndicator.getLayoutParams();
        indLp.bottomMargin = afterDockBottom;
        pageIndicator.setLayoutParams(indLp);
        pageIndicator.setVisibility(prefs.isLiquidPageIndicator() ? View.VISIBLE : View.GONE);

        int pillBottom = afterDockBottom + (prefs.isLiquidPageIndicator() ? DisplayUtil.dpInt(this, 22f) : 0);
        FrameLayout.LayoutParams spLp = (FrameLayout.LayoutParams) searchPill.getLayoutParams();
        spLp.bottomMargin = pillBottom;
        searchPill.setLayoutParams(spLp);
        searchPill.setVisibility(showSearch ? View.VISIBLE : View.GONE);
        searchPill.setTextColor(isLight ? 0xDD141D30 : 0xF0F7FAFF);
        searchPill.invalidate();

        int pagerBottom = pillBottom + (showSearch ? DisplayUtil.dpInt(this, 36f) : DisplayUtil.dpInt(this, 8f));
        FrameLayout.LayoutParams pLp = (FrameLayout.LayoutParams) pager.getLayoutParams();
        pLp.topMargin = topInset;
        pLp.bottomMargin = pagerBottom;
        pager.setLayoutParams(pLp);

        depthWallpaper.setTopInset(topInset);
        rippleOverlay.setEffectEnabled(prefs.isTouchWaterRipples());

        // Welcome banner shown briefly until dismissed or already default home
        boolean showWelcome = !prefs.isWelcomeDismissed() && !isDefaultLauncher();
        welcomeBanner.setVisibility(showWelcome ? View.VISIBLE : View.GONE);
        if (showWelcome) {
            FrameLayout.LayoutParams wbLp = (FrameLayout.LayoutParams) welcomeBanner.getLayoutParams();
            wbLp.topMargin = topInset + DisplayUtil.dpInt(this, 8f);
            welcomeBanner.setLayoutParams(wbLp);
            int tc = isLight ? 0xFF131B2E : 0xFFF8FAFF;
            if (welcomeBanner.getChildCount() >= 3) {
                ((TextView) welcomeBanner.getChildAt(0)).setTextColor(tc);
                ((TextView) welcomeBanner.getChildAt(2)).setTextColor(tc);
            }
            welcomeBanner.invalidate();
        }
    }

    private void applyAppsToWorkspace(boolean animatePop) {
        List<AppItem> dockItems = new ArrayList<>();
        List<AppItem> homeItems = new ArrayList<>();
        for (AppItem a : allAppsCache) {
            if (a.isDock && prefs.isShowDock()) dockItems.add(a);
            else homeItems.add(a);
        }
        dockItems.sort((a, b) -> Integer.compare(a.dockIndex, b.dockIndex));
        dock.setDockItems(dockItems);
        pager.setApps(homeItems, animatePop);
        searchOverlay.setApps(allAppsCache);
        pageIndicator.setState(pager.getPageCount(), pager.getCurrentPage());
    }

    private void handleItemDrop(AppItem dragged, int targetPage, int targetCell, float rawX, float rawY) {
        int[] dLoc = new int[2];
        dock.getLocationOnScreen(dLoc);
        if (prefs.isShowDock() && rawY >= dLoc[1] - DisplayUtil.dp(this, 16f)) {
            int slot = dock.getSlotAtRawX(rawX);
            pinToDockSlot(dragged, slot);
            return;
        }

        // Swap cells if occupied on target page
        AppItem existing = null;
        for (AppItem a : allAppsCache) {
            if (!a.isDock && a != dragged && a.page == targetPage && a.cellIndex == targetCell) {
                existing = a;
                break;
            }
        }
        int oldPage = dragged.page;
        int oldCell = dragged.cellIndex;
        dragged.isDock = false;
        dragged.dockIndex = -1;
        dragged.page = targetPage;
        dragged.cellIndex = targetCell;
        if (existing != null) {
            existing.page = oldPage;
            existing.cellIndex = oldCell;
        }
        appRepo.saveCurrentLayout();
        applyAppsToWorkspace(false);
    }

    private void pinToDockSlot(AppItem item, int slot) {
        if (item.isDock) return;
        int cap = prefs.getDockSize();
        slot = DisplayUtil.clamp(slot, 0, cap - 1);
        AppItem occupant = null;
        for (AppItem a : allAppsCache) {
            if (a.isDock && a.dockIndex == slot) {
                occupant = a;
                break;
            }
        }
        if (occupant != null) {
            occupant.isDock = false;
            occupant.dockIndex = -1;
            occupant.page = Math.max(0, item.page);
            occupant.cellIndex = Math.max(0, item.cellIndex);
        }
        item.isDock = true;
        item.dockIndex = slot;
        appRepo.saveCurrentLayout();
        applyAppsToWorkspace(false);
    }

    private void togglePinToDock(AppItem item) {
        if (item.isDock) {
            item.isDock = false;
            item.dockIndex = -1;
            // Move onto first free cell of current page or last page
            int pg = pager.getCurrentPage();
            int cap = appRepo.getCapacityForPage(pg);
            int freeCell = findFreeCell(pg, cap);
            if (freeCell < 0) {
                pg = pager.getPageCount();
                freeCell = 0;
            }
            item.page = pg;
            item.cellIndex = freeCell;
        } else {
            List<AppItem> dockNow = new ArrayList<>();
            for (AppItem a : allAppsCache) if (a.isDock) dockNow.add(a);
            dockNow.sort((a, b) -> Integer.compare(a.dockIndex, b.dockIndex));
            int cap = prefs.getDockSize();
            if (dockNow.size() >= cap) {
                // Evict last dock icon onto dragged item's previous home slot
                AppItem evicted = dockNow.get(dockNow.size() - 1);
                evicted.isDock = false;
                evicted.dockIndex = -1;
                evicted.page = Math.max(0, item.page);
                evicted.cellIndex = Math.max(0, item.cellIndex);
                item.dockIndex = cap - 1;
            } else {
                item.dockIndex = dockNow.size();
            }
            item.isDock = true;
        }
        appRepo.saveCurrentLayout();
        applyAppsToWorkspace(false);
    }

    private int findFreeCell(int page, int cap) {
        for (int c = 0; c < cap; c++) {
            boolean used = false;
            for (AppItem a : allAppsCache) {
                if (!a.isDock && a.page == page && a.cellIndex == c) {
                    used = true;
                    break;
                }
            }
            if (!used) return c;
        }
        return -1;
    }

    private void showRenameDialog(AppItem item) {
        final EditText input = new EditText(this);
        input.setText(item.getDisplayLabel());
        input.setSelection(input.getText().length());
        int pad = DisplayUtil.dpInt(this, 18f);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Rename App")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    item.customLabel = input.getText().toString().trim();
                    appRepo.saveCurrentLayout();
                    applyAppsToWorkspace(false);
                })
                .setNeutralButton("Reset", (d, w) -> {
                    item.customLabel = null;
                    appRepo.saveCurrentLayout();
                    applyAppsToWorkspace(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchAppItem(AppItem item, View sourceView) {
        if (item.isInternalShortcut) {
            openSettings();
            return;
        }
        android.os.Bundle optsBundle = null;
        if (sourceView != null && sourceView.getWidth() > 0 && sourceView.getHeight() > 0) {
            try {
                optsBundle = android.app.ActivityOptions.makeScaleUpAnimation(
                        sourceView, 0, 0, sourceView.getWidth(), sourceView.getHeight()).toBundle();
            } catch (Throwable ignored) {}
        }
        try {
            LauncherApps la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (la != null && item.userHandle != null) {
                la.startMainActivity(item.getComponentName(), item.userHandle, null, optsBundle);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setComponent(item.getComponentName());
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent, optsBundle);
        } catch (Throwable t) {
            Toast.makeText(this, "Cannot open " + item.getDisplayLabel(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppInfo(AppItem item) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + item.packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private void uninstallApp(AppItem item) {
        try {
            Intent intent = new Intent(Intent.ACTION_DELETE);
            intent.setData(Uri.parse("package:" + item.packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private void openSettings() {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivity(intent);
    }

    private void expandNotifications() {
        try {
            @SuppressWarnings("WrongConstant")
            Object sb = getSystemService("statusbar");
            if (sb != null) {
                Class<?> cls = Class.forName("android.app.StatusBarManager");
                Method m = cls.getMethod("expandNotificationsPanel");
                m.invoke(sb);
            }
        } catch (Throwable ignored) {}
    }

    private boolean isDefaultLauncher() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(intent, 0);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private void requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE_HOME);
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

    private void snapshotPrefsState() {
        lastPrefsStamp = prefs.getChangeStamp();
        lastResetStamp = prefs.getLayoutResetStamp();
        lastSortStamp = prefs.getSortAlphaStamp();
        lastRebuildStamp = prefs.getCacheRebuildStamp();
        lastGridCols = prefs.getGridCols();
        lastGridRows = prefs.getGridRows();
        lastDockSize = prefs.getDockSize();
        lastClockStyle = prefs.getClockStyle();
        lastIconSig = prefs.getIconCacheSignature();
    }

    private void syncChangedPrefs() {
        if (prefs.getChangeStamp() == lastPrefsStamp) return;

        boolean needReset = prefs.getLayoutResetStamp() != lastResetStamp;
        boolean needSort = prefs.getSortAlphaStamp() != lastSortStamp;
        boolean needRebuild = prefs.getCacheRebuildStamp() != lastRebuildStamp;
        boolean needReflow = (prefs.getGridCols() != lastGridCols)
                || (prefs.getGridRows() != lastGridRows)
                || (prefs.getDockSize() != lastDockSize)
                || (prefs.getClockStyle() != lastClockStyle);
        boolean needIcons = !prefs.getIconCacheSignature().equals(lastIconSig) || needRebuild;

        snapshotPrefsState();
        updateSystemBarIconAppearance();
        depthWallpaper.forceReloadWallpaper();
        applyChromeLayout();

        if (needRebuild) {
            iconEngine.clearAllCaches();
        } else if (needIcons) {
            iconEngine.ensureSignatureFresh();
        }

        if (needReset || needSort) {
            appRepo.reloadAsync(true);
        } else if (needReflow) {
            appRepo.reflowForGridChange();
        } else {
            applyAppsToWorkspace(false);
            if (needIcons) pager.refreshAllIcons();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncChangedPrefs();
        depthWallpaper.onHostResume();
        pager.setHostActive(true);
        dock.setHostActive(true);
        if (prefs.getParallaxStrength() > 0 && prefs.getPerfMode() != LauncherPrefs.PERF_BATTERY) {
            parallax.start();
        }
        applyChromeLayout();
    }

    @Override
    protected void onPause() {
        super.onPause();
        parallax.stop();
        depthWallpaper.onHostPause();
        pager.setHostActive(false);
        dock.setHostActive(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        appRepo.stop();
        parallax.stop();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (popupMenu != null && popupMenu.isShowing()) popupMenu.hide();
            if (searchOverlay != null && searchOverlay.isShowing()) searchOverlay.hide();
            if (pager != null) pager.snapToPage(0);
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (rippleOverlay != null && prefs != null && prefs.isTouchWaterRipples()) {
            int action = ev.getActionMasked();
            float rx = ev.getRawX();
            float ry = ev.getRawY();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                lastTrailX = rx;
                lastTrailY = ry;
                lastTrailMs = android.os.SystemClock.uptimeMillis();
                rippleOverlay.spawnTapRipple(rx, ry, prefs.isWallpaperLight() ? 0xFF3FA8FF : 0xFF7BE8FF);
            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastTrailMs >= 42L && Math.hypot(rx - lastTrailX, ry - lastTrailY) >= DisplayUtil.dp(this, 14f)) {
                    lastTrailX = rx;
                    lastTrailY = ry;
                    lastTrailMs = now;
                    rippleOverlay.spawnTrailDrop(rx, ry, prefs.isWallpaperLight() ? 0xFF5FC0FF : 0xFF9FF2FF);
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onBackPressed() {
        if (searchOverlay != null && searchOverlay.isShowing()) {
            searchOverlay.hide();
        } else if (popupMenu != null && popupMenu.isShowing()) {
            popupMenu.hide();
        } else if (pager != null && pager.getCurrentPage() != 0) {
            pager.snapToPage(0);
        }
        // Stay on Home screen — never exit the launcher!
    }
}
