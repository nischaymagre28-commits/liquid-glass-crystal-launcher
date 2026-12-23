# Liquid Glass Crystal Launcher (v4.0)

A lightweight (`1.1 MB`), zero-bloat Android Home Launcher featuring **ROUND translucent liquid-glass icons with molded crystal glyph relief & diamond star sparkles (`✦`)** inside **wide transparent wavy crystal rings with app-color-matched jewel borders**, a **6-pass pure transparent liquid-glass Depth Clock**, **distinct per-app 3D wobbling animations**, **4D living parallax depth wallpaper** (bubbles **OFF** by default), **no app drawer**, and **high-contrast instant water-drop touch ripples**.

Built for broad Android compatibility (`minSdk 26` / Android 8.0 → `targetSdk 35` / Android 16–17), tuned for smooth high-refresh performance on **Google Pixel 10a (120Hz pOLED)** and **Realme C83 5G (144Hz HD+ LCD)** as well as all other Android phones.

## Download APK

Tap to download the ready-to-install signed APK (`v2` + `v3` signed, `1.1 MB` — installs cleanly right over v1.0 / v2.0 / v3.0!):

- **[Download LiquidGlassLauncher-v4.0.apk](https://github.com/nischaymagre28-commits/liquid-glass-crystal-launcher/raw/main/dist/LiquidGlassLauncher-v4.0.apk)**
- **Package**: `com.liquidglass.launcher`
- **Version**: `4.0.0` (`versionCode 4`)
- **SHA-256**: `412906e6e8294fa8fa4576cd6fe68f50644261352f6d760b1e303265b33c2e61`
- **Permissions**: `QUERY_ALL_PACKAGES` (to list all system + installed apps), `VIBRATE`, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES` — **100% offline, zero internet permission, zero ads**.

## Optical Liquid Glass Shader Preview (v4.0)

Round translucent liquid-glass inner domes with swirling meniscus sheen, molded crystal logo relief, and 4-point diamond star sparkles (`✦`) inside wide app-color-bordered wavy crystal rings:

![Liquid Glass v4.0 Icon Preview](docs/preview_icons.png)

## What's New in v4.0.0

- **Round Translucent Liquid-Glass Icons (Restored Circular Shape!)**: Inner icons switched back to **round circular domes** (no longer squircle!) with translucent swirling glass meniscus depth, **molded glass-beveled foreground logos**, and **crisp 4-point diamond star sparkles (`✦`)** — while keeping the exact same **wide transparent wavy crystal outer ring & app-color-matched jewel border**!
- **Pure Transparent Liquid Glass Clock (Default!)**: Default clock switched to **Pure Liquid Glass** + **Modern Rounded** bold strokes rendered in **6 optical passes**: faint depth shadow, ultra-clear see-through glass fill (wallpaper shines straight through!), thick inner meniscus curve, delicate dark refraction lip, faint cyan/magenta prism edge dispersion, and dynamic sweeping pure-white specular rim! (Wallpaper Match, Rainbow Prism, Sunset, Aurora, and Gold remain available in Settings.)
- Everything else preserved exactly as v3.0: floating bubbles **OFF** by default, 6 distinct per-app 3D wobbling animations, 4D living parallax depth wallpaper, high-contrast instant water-drop touch ripples (Home & Settings), and zero app drawer.

## Installation & Setup

1. Download `LiquidGlassLauncher-v4.0.apk` above and install it on your phone (upgrades cleanly over v1.0 / v2.0 / v3.0).
2. Open **Liquid Glass** and tap **Set Default** on the top frosted glass banner.
   - **Google Pixel 10a**: Accept the Android default Home app prompt.
   - **Realme C83 5G (Realme UI 7.0)**: If needed, go to **Settings → Apps → Default apps → Home app → Liquid Glass**.
3. Long-press empty wallpaper or tap the **Glass Settings** icon to customize icon bezel size, animations, clock texture, and 4D parallax.

## Building from Source

Requires JDK 11+, Android SDK Platform 35, and Build-Tools 35.0.0:

```bash
export LG_KS_PASS="your-keystore-password"
bash build.sh
```

Output: `build/LiquidGlassLauncher-v4.0.apk`

## License

MIT
