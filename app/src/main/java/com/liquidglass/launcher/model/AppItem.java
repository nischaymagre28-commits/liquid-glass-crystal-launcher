package com.liquidglass.launcher.model;

import android.content.ComponentName;
import android.os.UserHandle;

public class AppItem {
    public static final String SETTINGS_KEY = "__liquid_glass_settings__";

    public final String componentKey;
    public final String packageName;
    public final String className;
    public final UserHandle userHandle;
    public final boolean isSystemApp;
    public final boolean isInternalShortcut;
    public final int seed;

    public String defaultLabel;
    public String customLabel;

    public int page = 0;
    public int cellIndex = 0;
    public boolean isDock = false;
    public int dockIndex = -1;

    public int dominantColor = 0xFF3A98FF;
    public int accentColor = 0xFF66E2FF;

    public AppItem(String packageName, String className, String label, UserHandle userHandle,
                   boolean isSystemApp, boolean isInternalShortcut) {
        this.packageName = packageName;
        this.className = className;
        this.defaultLabel = label == null ? packageName : label;
        this.userHandle = userHandle;
        this.isSystemApp = isSystemApp;
        this.isInternalShortcut = isInternalShortcut;
        if (isInternalShortcut) {
            this.componentKey = SETTINGS_KEY;
        } else {
            long userHash = userHandle != null ? userHandle.hashCode() : 0L;
            this.componentKey = packageName + "/" + className + "#" + userHash;
        }
        this.seed = Math.abs(mixHash(this.componentKey.hashCode()));
    }

    public String getDisplayLabel() {
        return (customLabel != null && !customLabel.trim().isEmpty()) ? customLabel.trim() : defaultLabel;
    }

    public ComponentName getComponentName() {
        return new ComponentName(packageName, className);
    }

    private static int mixHash(int h) {
        h ^= (h >>> 16);
        h *= 0x7feb352d;
        h ^= (h >>> 15);
        h *= 0x846ca68b;
        h ^= (h >>> 16);
        return h;
    }
}
