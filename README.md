# Liquid Glass Crystal Launcher (v2.0)

A lightweight (`1.1 MB`), zero-bloat Android Home Launcher featuring **ultra 3D glossy molten crystal icons** with **larger transparent wavy outer layers & app-color-matched jewel border lines**, **distinct per-app wobbling/3D animations**, **no app drawer**, **6-plane 3D/4D living parallax depth wallpaper & depth clock**, and **instant water-drop touch/trail ripples everywhere on screen**.

Built for broad Android compatibility (`minSdk 26` / Android 8.0 → `targetSdk 35` / Android 16–17), tuned specifically for smooth high-refresh performance on **Google Pixel 10a (120Hz pOLED)** and **Realme C83 5G (144Hz HD+ LCD)** as well as all other Android phones.

## Download APK

Tap to download the ready-to-install signed APK (`v2` + `v3` signed, `1.1 MB` — installs cleanly right over v1.0!):

- **[Download LiquidGlassLauncher-v2.0.apk](https://github.com/nischaymagre28-commits/liquid-glass-crystal-launcher/raw/main/dist/LiquidGlassLauncher-v2.0.apk)**
- **Package**: `com.liquidglass.launcher`
- **Version**: `2.0.0` (`versionCode 2`)
- **SHA-256**: `3ebd95a8b04d640d9f330cc9072f516a79266ce22f1310f019a1c3d01d586fb9`
- **Permissions**: `QUERY_ALL_PACKAGES` (to list all system + installed apps), `VIBRATE`, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES` — **100% offline, zero internet permission, zero ads**.

## Optical Liquid Glass Shader Preview (v2.0)

Larger sculptural crystal outer layer with app-color-matched jewel border lines (including multi-color rainbow refraction for Google!) rendered automatically on-device for every app:

![Liquid Glass v2.0 Icon Preview](docs/preview_icons.png)

## What's New in v2.0.0

- **Larger Transparent Outer Layer + App-Color Border**: Outer wavy molten crystal ring increased ~44% with jewel-like colored border lines matching each app's exact brand colors (plus sliders in Settings for **Transparent Layer Size** and **App-Color Border Match**).
- **6 Distinct Per-App 3D Animations (*Mixed / Alag-Alag*)**: Every app gets its own unique live motion personality — *3D Pendulum Tilt*, *Water-Drop Jelly Wobble*, *Orbital Figure-8 Float*, *Crystal Shimmer Pulse*, *3D Gyro Rock*, and *Rippling Wave Bob* — plus live gyroscope 3D perspective tilt!
- **6-Plane 3D / 4D Living Parallax Depth Wallpaper**: Continuous subtle living figure-8 camera sway + real gyroscope tilt across 6 Z-depth planes: 3D-warped wallpaper, volumetric sweeping aurora light rays, far atmospheric ridge, 3D tilted Depth Clock with moving rim reflection, sculptural foreground cutout, and foreground refractive glass droplets.
- **Instant Screen-Wide Water-Drop Touch Effect**: Touching *anywhere* on screen (`ACTION_DOWN`) instantly pops a 3D glossy water-drop impact bubble + triple concentric refractive ripples + flying micro-droplets, leaving silky trailing water wakes as you swipe (`ACTION_MOVE`)!
- **No App Drawer — Home Screen Only**: All system & downloaded apps stay directly across Home Screen pages and the floating liquid-glass Dock.

## Installation & Setup

1. Download `LiquidGlassLauncher-v2.0.apk` above and install it on your phone (upgrades cleanly over v1.0).
2. Open **Liquid Glass** and tap **Set Default** on the top frosted glass banner.
   - **Google Pixel 10a**: Accept the Android default Home app prompt.
   - **Realme C83 5G (Realme UI 7.0)**: If needed, go to **Settings → Apps → Default apps → Home app → Liquid Glass**.
3. Long-press empty wallpaper or tap the **Glass Settings** icon to tune bezel size, border color match, per-app animations, 4D parallax, and water-drop effects.

## Building from Source

Requires JDK 11+, Android SDK Platform 35, and Build-Tools 35.0.0:

```bash
export LG_KS_PASS="your-keystore-password"
bash build.sh
```

Output: `build/LiquidGlassLauncher-v2.0.apk`

## License

MIT
