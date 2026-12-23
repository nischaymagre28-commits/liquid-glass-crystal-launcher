# Liquid Glass Crystal Launcher (v3.0)

A lightweight (`1.1 MB`), zero-bloat Android Home Launcher featuring **plump 3D glossy squircle inner icons with embossed porcelain glyph relief** tucked inside **wide transparent wavy crystal rings with app-color-matched jewel border lines**, **distinct per-app wobbling/3D animations**, **no app drawer**, **wallpaper-matching / glass / colourful Depth Clock**, **4D living parallax depth wallpaper** (floating bubbles **OFF** by default), and **high-contrast instant water-drop touch ripples everywhere**.

Built for broad Android compatibility (`minSdk 26` / Android 8.0 → `targetSdk 35` / Android 16–17), tuned for smooth high-refresh performance on **Google Pixel 10a (120Hz pOLED)** and **Realme C83 5G (144Hz HD+ LCD)** as well as all other Android phones.

## Download APK

Tap to download the ready-to-install signed APK (`v2` + `v3` signed, `1.1 MB` — installs cleanly right over v1.0 / v2.0!):

- **[Download LiquidGlassLauncher-v3.0.apk](https://github.com/nischaymagre28-commits/liquid-glass-crystal-launcher/raw/main/dist/LiquidGlassLauncher-v3.0.apk)**
- **Package**: `com.liquidglass.launcher`
- **Version**: `3.0.0` (`versionCode 3`)
- **SHA-256**: `c287780250910aaae79fef52a640476c3c600fcc9364d5faacb15f6f206c07d1`
- **Permissions**: `QUERY_ALL_PACKAGES` (to list all system + installed apps), `VIBRATE`, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES` — **100% offline, zero internet permission, zero ads**.

## Optical Liquid Glass Shader Preview (v3.0)

Plump 3D glossy squircle ceramic pillows with embossed 3D foreground logos inside chunky app-colored crystal borders:

![Liquid Glass v3.0 Icon Preview](docs/preview_icons.png)

## What's New in v3.0.0

- **3D Puffy Glossy Squircle Inner Icons**: Inner icon upgraded from flat circle to an inflated superellipse ceramic pillow with wet-lacquer shoulder reflections, cast shadow, and **3D embossed foreground glyph relief** catching colored ambient bounce light (inside the same big wavy app-colored crystal ring!).
- **6 Clock Color Themes**: New **Clock Color Theme** picker in Settings — **Wallpaper Match** (default! auto-harmonized gradients per theme + auto-extracts palette from Custom Gallery photos!), **Clear Glass**, **Rainbow Prism**, **Sunset**, **Aurora**, and **Gold**.
- **Bubble Animation Turned OFF by Default**: Floating bokeh bubble animation is now disabled by default (including automatic migration for users updating from v2.0; optional toggle remains in Settings).
- **High-Contrast Instant Water-Drop Touch Ripples**: Added refractive dark-aqua meniscus rim so water-drop ripples & droplet trails pop crisply on **both bright light and dark wallpapers** — works instantly on every touch across Home screen **and** Settings!
- Everything else preserved from v2.0: 6 distinct per-app 3D wobbling animations, 4D parallax depth wallpaper, wide app-colored outer glass borders, and zero app drawer.

## Installation & Setup

1. Download `LiquidGlassLauncher-v3.0.apk` above and install it on your phone (upgrades cleanly over v1.0 / v2.0).
2. Open **Liquid Glass** and tap **Set Default** on the top frosted glass banner.
   - **Google Pixel 10a**: Accept the Android default Home app prompt.
   - **Realme C83 5G (Realme UI 7.0)**: If needed, go to **Settings → Apps → Default apps → Home app → Liquid Glass**.
3. Long-press empty wallpaper or tap the **Glass Settings** icon to pick Clock Color Theme, tune bezel size, animations, and 4D parallax.

## Building from Source

Requires JDK 11+, Android SDK Platform 35, and Build-Tools 35.0.0:

```bash
export LG_KS_PASS="your-keystore-password"
bash build.sh
```

Output: `build/LiquidGlassLauncher-v3.0.apk`

## License

MIT
