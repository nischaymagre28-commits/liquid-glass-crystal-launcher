# Liquid Glass Launcher

A lightweight (`1.1 MB`), zero-bloat Android Home Launcher featuring **photorealistic 3D molten wavy liquid-glass icons** for *every* installed app (system + user-downloaded), **no app drawer** (all apps directly on Home Screen), **layered depth wallpaper & depth clock with gyroscope parallax**, and **water-drop scroll/touch transitions**.

Built for broad Android compatibility (`minSdk 26` / Android 8.0 → `targetSdk 35` / Android 16–17), tuned specifically for smooth high-refresh performance on **Google Pixel 10a (120Hz pOLED)** and **Realme C83 5G (144Hz HD+ LCD)** as well as all other Android phones.

## Download APK

Tap to download the ready-to-install signed APK (`v2` + `v3` signed, `1.1 MB`):

- **[Download LiquidGlassLauncher-v1.0.apk](https://github.com/nischaymagre28-commits/liquid-glass-crystal-launcher/raw/main/dist/LiquidGlassLauncher-v1.0.apk)**
- **Package**: `com.liquidglass.launcher`
- **Version**: `1.0.0`
- **SHA-256**: `cbd842f4a3eaa7eede6b973ce488c4a0df2e9c37fd33570fe8a37090336371a8`
- **Permissions**: `QUERY_ALL_PACKAGES` (to list all system + installed apps), `VIBRATE`, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES` — **100% offline, zero internet permission, zero ads**.

## Optical Liquid Glass Shader Preview

Every launchable app is transformed automatically on-device by `LiquidGlassKernel` (pure Java 3D heightfield + Fresnel + Snell's-law chromatic RGB refraction + Blinn-Phong dual-light specular ribbons + colored caustic glow shadow) and permanently cached to disk:

![Liquid Glass Icon Preview](docs/preview_icons.png)

## Features

- **Universal Wavy Liquid Glass Icons**: Every system app (Phone, Messages, Camera, Settings, etc.) and downloaded app (WhatsApp, Facebook, Instagram, YouTube, games, music players) gets a unique organic wavy crystal bezel matching its own brand colors.
- **No App Drawer — Home Screen Only**: All apps live directly across paginated Home Screen pages and the floating liquid-glass Dock. Newly installed/removed apps sync automatically in real time.
- **Depth Wallpaper & Depth Clock**: 5 built-in 1080×1920 depth themes (*Crystal Alpine, Midnight Aqua, Rose Aura, Emerald Mist, Obsidian Prism*), *System/Live Wallpaper (Transparent)* mode, and *Gallery Photo Picker*. Sculptural translucent glass peaks/waves overlap the bottom of the Depth Clock for true 3D depth with gyroscope tilt parallax and floating bokeh bubbles.
- **Animated Icons**: Subtle floating breath, periodic crystal shimmer glint, gyro tilt highlight, touch water-drop squash-and-stretch spring, and expanding splash launch burst.
- **Water-Drop Transitions & Effects**: 5 scroll styles (*Water Drop, Liquid Wave, Crystal Depth, Ripple Cascade, Elastic*), curved meniscus swipe wave, overscroll surface-tension bounce, touch water-drop ripples, and gooey metaball page indicator.
- **Liquid Glass Studio (Settings)**: Live icon preview header with full controls for bevel style, rim sharpness, caustic glow, dome gloss, icon size, labels, animation speed, clock style/position/24h/seconds, glass tint/opacity, grid size, dock count, swipe gestures, and refresh/battery presets (*Auto / Ultra 120–144Hz / Battery Saver*).
- **Drag & Drop + Long-Press Menu**: Rearrange icons across pages, drag directly onto any Dock slot, pin/unpin dock, rename apps, open App Info, or uninstall.

## Installation & Setup

1. Download `LiquidGlassLauncher-v1.0.apk` from **Releases** and install it on your phone.
2. Open **Liquid Glass** and tap **Set Default** on the top frosted glass banner.
   - **Google Pixel 10a**: Accept the Android default Home app prompt.
   - **Realme C83 5G (Realme UI 7.0)**: If needed, go to **Settings → Apps → Default apps → Home app → Liquid Glass**.
3. Long-press empty wallpaper or tap the **Glass Settings** icon to customize icons, depth wallpaper, clock, and transitions.

## Building from Source

Requires JDK 11+, Android SDK Platform 35, and Build-Tools 35.0.0:

```bash
export LG_KS_PASS="your-keystore-password"
bash build.sh
```

Output: `build/LiquidGlassLauncher-v1.0.apk`

## License

MIT
