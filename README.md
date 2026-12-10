# GlimmerDesk (微光桌面)

**English** | [简体中文](README.zh-CN.md)

<img src="docs/images/app-icon.png" alt="GlimmerDesk App Icon" width="92" height="92">

Turn any Android phone or tablet on your desk or nightstand into **GlimmerDesk** — a modular ambient desk companion featuring **dynamic backgrounds, freely draggable widgets, local front-camera presence sensing, dual-source weather, Pomodoro focus, and occasion countdowns**. Supports portrait and landscape on **Android 8.0 (API 26)+**.

---

## Highlights

- **Dynamic Ambient Desk, Shaders & Online Open-Source Wallpapers**:
  - 9 built-in backdrops: 3 looping video scenes (**Dynamic Portrait**, **Starlight Tunnel**, **Cyber Shimmer**), 5 zero-video-decode procedural/shader scenes (**Midnight Aurora**, **Starfield**, **Flowing Waves**, **Pixel Rain**, and Android 13+ **AGSL Nebula Shader** with API 26–32 Canvas fallback), plus **OLED Ink**.
  - **Online / Custom Wallpaper Hub**: curated **NASA Public Domain** gallery with offline caching and gentle Ken Burns motion, plus safe HTTPS image/MP4 URL import and local document picker (no external storage permissions). See [Wallpaper Sources Audit](docs/architecture/wallpaper-sources-audit.md).
  - Tap blank space → **Edit Desk** to drag widgets freely with independent portrait/landscape coordinates and rotation-safe drafts.
  - **4 Reserved Extension Slots** pre-wired into the desk schema and editor: **Desk Pet (`pet`)**, **Music (`music`)**, **AI Balance (`ai_balance`)**, and **Xiaozhi Voice (`voice`)**. Users can pre-arrange and save their positions today; future updates activate them in place.
- **8 Curated Clock Styles & Flip Sound**: Mechanical Flip (3 finishes + 3-level click sound), Minimal Digital, Classic Analog, Night Earth, Fluid Glow, Retro Neon, Nixie Tube, and Minimal.
- **Local Presence Sensing (`PresenceDetector`)**:
  - Foreground-only front-camera Y-plane sampling (≤ 2 fps) downsampled to a 16×12 luma grid — **no preview, no recording, no disk write, no upload**.
  - Illumination-compensated dual-channel motion + frozen-baseline occupancy detection with low-light guard and hysteresis timeout (30s / 1m / 3m / 5m).
  - Automatically dims the window when absent and wakes smoothly when someone returns or taps the screen.
  - See [Desk Architecture & Presence Sensing](docs/architecture/desk-and-presence.md) for algorithm details.
- **Dual-Source Weather, Focus & Occasions**: Open-Meteo by default + optional Caiyun Weather token, Pomodoro timer, solar/lunar occasion countdowns, night dim/warm tint, charge keep-awake, and burn-in protection.

## Single-APK In-Place Upgrades

Starting from `0.1.0`, GlimmerDesk uses one permanent `applicationId` (**`app.glimmerdesk`**) across builds. Keeping the same signing keystore and incrementing `versionCode` ensures every update installs directly over the previous release while preserving all saved settings, desk layouts, Caiyun tokens, and occasions on older devices.

See [Release & Delivery Guide](docs/releases/README.md) for signing and packaging instructions.

## Build & Verify

Requires **JDK 17**, Android SDK Platform `android-37.0`, and Build-Tools `36.0.0`. Configure `local.properties` with `sdk.dir=...`, then run:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## License

Released under the [MIT License](LICENSE). Early clock foundation derived from ScreenClock.
