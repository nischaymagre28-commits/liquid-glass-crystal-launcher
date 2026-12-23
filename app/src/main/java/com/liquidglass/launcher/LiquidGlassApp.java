package com.liquidglass.launcher;

import android.app.Application;

import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.LauncherPrefs;

public class LiquidGlassApp extends Application {
    private static LiquidGlassApp instance;
    private LauncherPrefs prefs;
    private LiquidGlassIconEngine iconEngine;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new LauncherPrefs(this);
        iconEngine = new LiquidGlassIconEngine(this, prefs);
    }

    public static LiquidGlassApp get() {
        return instance;
    }

    public LauncherPrefs getPrefs() {
        return prefs;
    }

    public LiquidGlassIconEngine getIconEngine() {
        return iconEngine;
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (iconEngine != null) {
            iconEngine.onTrimMemory(level);
        }
    }
}
