package com.liquidglass.launcher.engine;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads ALL launchable system apps AND downloaded/user apps across all user profiles.
 * Zero app drawer: every single app is placed onto the paginated home screen or dock!
 */
public class AppRepository {
    public interface Listener {
        void onAppsLoaded(List<AppItem> allApps);
    }

    private final Context appContext;
    private final LauncherPrefs prefs;
    private final LauncherApps launcherApps;
    private final UserManager userManager;
    private final PackageManager pm;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<AppItem> currentApps = new ArrayList<>();
    private Listener listener;
    private boolean registered = false;

    private final LauncherApps.Callback laCallback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String pkg, UserHandle user) { reloadAsync(false); }
        @Override public void onPackageAdded(String pkg, UserHandle user) { reloadAsync(false); }
        @Override public void onPackageChanged(String pkg, UserHandle user) { reloadAsync(false); }
        @Override public void onPackagesAvailable(String[] pkgs, UserHandle user, boolean rep) { reloadAsync(false); }
        @Override public void onPackagesUnavailable(String[] pkgs, UserHandle user, boolean rep) { reloadAsync(false); }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reloadAsync(false);
        }
    };

    public AppRepository(Context ctx, LauncherPrefs prefs) {
        this.appContext = ctx.getApplicationContext();
        this.prefs = prefs;
        this.launcherApps = (LauncherApps) appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        this.userManager = (UserManager) appContext.getSystemService(Context.USER_SERVICE);
        this.pm = appContext.getPackageManager();
    }

    public void start(Listener listener) {
        this.listener = listener;
        if (!registered) {
            registered = true;
            try {
                if (launcherApps != null) launcherApps.registerCallback(laCallback, mainHandler);
            } catch (Throwable ignored) {}
            try {
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_PACKAGE_ADDED);
                f.addAction(Intent.ACTION_PACKAGE_REMOVED);
                f.addAction(Intent.ACTION_PACKAGE_CHANGED);
                f.addDataScheme("package");
                if (Build.VERSION.SDK_INT >= 33) {
                    appContext.registerReceiver(pkgReceiver, f, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    appContext.registerReceiver(pkgReceiver, f);
                }
            } catch (Throwable ignored) {}
        }
        reloadAsync(false);
    }

    public void stop() {
        if (registered) {
            registered = false;
            try {
                if (launcherApps != null) launcherApps.unregisterCallback(laCallback);
            } catch (Throwable ignored) {}
            try {
                appContext.unregisterReceiver(pkgReceiver);
            } catch (Throwable ignored) {}
        }
    }

    public List<AppItem> getApps() {
        return currentApps;
    }

    public void saveCurrentLayout() {
        final List<AppItem> snapshot = new ArrayList<>(currentApps);
        executor.execute(() -> prefs.saveLayout(snapshot));
    }

    public void reloadAsync(final boolean forceAlphabeticalReset) {
        executor.execute(() -> {
            List<AppItem> loaded = queryAllLaunchableApps();
            assignLayout(loaded, forceAlphabeticalReset);
            prefs.saveLayout(loaded);
            mainHandler.post(() -> {
                currentApps.clear();
                currentApps.addAll(loaded);
                if (listener != null) listener.onAppsLoaded(new ArrayList<>(currentApps));
            });
        });
    }

    public void reflowForGridChange() {
        final List<AppItem> snapshot = new ArrayList<>(currentApps);
        executor.execute(() -> {
            assignLayout(snapshot, false);
            prefs.saveLayout(snapshot);
            mainHandler.post(() -> {
                currentApps.clear();
                currentApps.addAll(snapshot);
                if (listener != null) listener.onAppsLoaded(new ArrayList<>(currentApps));
            });
        });
    }

    private List<AppItem> queryAllLaunchableApps() {
        List<AppItem> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String selfPkg = appContext.getPackageName();

        // Always include internal Liquid Glass Settings crystal icon so user can customize anytime
        AppItem settingsShortcut = new AppItem(selfPkg, "SettingsShortcut", "Glass Settings",
                Process.myUserHandle(), false, true);
        list.add(settingsShortcut);

        boolean queriedViaLauncherApps = false;
        if (launcherApps != null && userManager != null) {
            try {
                List<UserHandle> profiles = userManager.getUserProfiles();
                if (profiles != null) {
                    for (UserHandle uh : profiles) {
                        List<LauncherActivityInfo> infos = launcherApps.getActivityList(null, uh);
                        if (infos == null) continue;
                        queriedViaLauncherApps = true;
                        for (LauncherActivityInfo info : infos) {
                            String pkg = info.getApplicationInfo().packageName;
                            if (selfPkg.equals(pkg)) continue;
                            String cls = info.getComponentName().getClassName();
                            String label = String.valueOf(info.getLabel());
                            boolean isSys = (info.getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                            AppItem item = new AppItem(pkg, cls, label, uh, isSys, false);
                            if (seen.add(item.componentKey)) list.add(item);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // Fallback via PackageManager if LauncherApps returned nothing
        if (!queriedViaLauncherApps || list.size() <= 1) {
            try {
                Intent main = new Intent(Intent.ACTION_MAIN);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(main, 0);
                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (selfPkg.equals(pkg)) continue;
                    String cls = ri.activityInfo.name;
                    String label = String.valueOf(ri.loadLabel(pm));
                    boolean isSys = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    AppItem item = new AppItem(pkg, cls, label, Process.myUserHandle(), isSys, false);
                    if (seen.add(item.componentKey)) list.add(item);
                }
            } catch (Throwable ignored) {
            }
        }

        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);
        Collections.sort(list, (a, b) -> {
            if (a.isInternalShortcut != b.isInternalShortcut) return a.isInternalShortcut ? -1 : 1;
            return collator.compare(a.defaultLabel, b.defaultLabel);
        });
        return list;
    }

    public int getCapacityForPage(int page) {
        int cols = prefs.getGridCols();
        int rows = prefs.getGridRows();
        if (page == 0 && prefs.getClockStyle() != LauncherPrefs.CLOCK_HIDDEN) {
            // Reserve upper space on Page 1 for the grand Depth Clock & Depth Wallpaper hero!
            int heroRows = Math.max(2, Math.min(3, rows - 2));
            return cols * heroRows;
        }
        return cols * rows;
    }

    private void assignLayout(List<AppItem> apps, boolean forceAlphaReset) {
        LauncherPrefs.SavedLayout saved = forceAlphaReset ? new LauncherPrefs.SavedLayout() : prefs.loadLayout();
        Map<String, AppItem> byKey = new HashMap<>();
        for (AppItem a : apps) {
            a.isDock = false;
            a.dockIndex = -1;
            a.page = -1;
            a.cellIndex = -1;
            String custom = saved.customLabels.get(a.componentKey);
            if (custom != null && !custom.trim().isEmpty()) a.customLabel = custom.trim();
            byKey.put(a.componentKey, a);
        }

        int dockCap = prefs.isShowDock() ? prefs.getDockSize() : 0;

        // 1) Restore dock items
        int dIdx = 0;
        for (String key : saved.dockKeys) {
            if (dIdx >= dockCap) break;
            AppItem item = byKey.get(key);
            if (item != null && !item.isDock) {
                item.isDock = true;
                item.dockIndex = dIdx++;
            }
        }

        // If fresh install or empty dock, auto-pin popular everyday essentials
        if (dIdx == 0 && dockCap > 0) {
            String[] preferred = {
                    "dialer", "phone", "telecom", "incallui",
                    "messaging", "mms", "messages",
                    "chrome", "browser",
                    "camera",
                    "whatsapp"
            };
            for (String kw : preferred) {
                if (dIdx >= dockCap) break;
                for (AppItem item : apps) {
                    if (item.isDock || item.isInternalShortcut) continue;
                    String pLower = item.packageName.toLowerCase();
                    String lLower = item.defaultLabel.toLowerCase();
                    if (pLower.contains(kw) || lLower.equals(kw)) {
                        item.isDock = true;
                        item.dockIndex = dIdx++;
                        break;
                    }
                }
            }
            // Top off dock with first non-shortcut apps if needed
            for (AppItem item : apps) {
                if (dIdx >= dockCap) break;
                if (!item.isDock && !item.isInternalShortcut) {
                    item.isDock = true;
                    item.dockIndex = dIdx++;
                }
            }
        }

        // 2) Track occupied slots on home pages
        Map<Integer, Set<Integer>> occupied = new HashMap<>();
        List<AppItem> unplaced = new ArrayList<>();

        for (AppItem item : apps) {
            if (item.isDock) continue;
            int[] pos = saved.positions.get(item.componentKey);
            if (pos != null && !forceAlphaReset) {
                int pg = Math.max(0, pos[0]);
                int cap = getCapacityForPage(pg);
                int cell = pos[1];
                if (cell >= 0 && cell < cap && occupy(occupied, pg, cell)) {
                    item.page = pg;
                    item.cellIndex = cell;
                    continue;
                }
            }
            unplaced.add(item);
        }

        // If fresh layout, place favorite hero apps + Glass Settings nicely on Page 1!
        if (saved.positions.isEmpty() || forceAlphaReset) {
            List<AppItem> ordered = new ArrayList<>(unplaced);
            if (!forceAlphaReset) {
                String[] heroOrder = {
                        "__settings__",
                        "whatsapp", "instagram", "youtube", "facebook",
                        "spotify", "music", "photos", "gallery",
                        "maps", "play", "vending", "settings", "clock", "calculator", "gmail"
                };
                ordered.sort((a, b) -> {
                    int ra = rankHero(a, heroOrder);
                    int rb = rankHero(b, heroOrder);
                    if (ra != rb) return Integer.compare(ra, rb);
                    return a.getDisplayLabel().compareToIgnoreCase(b.getDisplayLabel());
                });
            }
            unplaced = ordered;
        }

        // 3) Place all unplaced apps into first free cells across pages (NO app drawer, zero hidden!)
        int curPage = 0;
        int curCell = 0;
        for (AppItem item : unplaced) {
            while (true) {
                int cap = getCapacityForPage(curPage);
                if (curCell >= cap) {
                    curPage++;
                    curCell = 0;
                    continue;
                }
                if (occupy(occupied, curPage, curCell)) {
                    item.page = curPage;
                    item.cellIndex = curCell;
                    curCell++;
                    break;
                }
                curCell++;
            }
        }
    }

    private int rankHero(AppItem a, String[] heroOrder) {
        if (a.isInternalShortcut) return 0;
        String pl = a.packageName.toLowerCase();
        String ll = a.defaultLabel.toLowerCase();
        for (int i = 1; i < heroOrder.length; i++) {
            String kw = heroOrder[i];
            if (pl.contains(kw) || ll.contains(kw)) return i;
        }
        return 100;
    }

    private boolean occupy(Map<Integer, Set<Integer>> map, int page, int cell) {
        Set<Integer> s = map.get(page);
        if (s == null) {
            s = new HashSet<>();
            map.put(page, s);
        }
        return s.add(cell);
    }
}
