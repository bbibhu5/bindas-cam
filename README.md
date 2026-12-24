<div align="center">

# Bindas Cam

**Open-Source Computational & Studio Pro Camera for Android**

[![Version](https://img.shields.io/badge/Version-v1.0.1-E11D48?style=for-the-badge)](https://github.com/bbibhu5/bindas-cam/releases)
[![License](https://img.shields.io/badge/License-Apache_2.0-38BDF8?style=for-the-badge)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B_(Android_12–18_Ready)-10B981?style=for-the-badge)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0_+_Compose-7F52FF?style=for-the-badge)](https://kotlinlang.org)

*Leica, Hasselblad & Sony optical character simulation · Studio `.cube` 3D LUT grading · Multi-frame Night, Astro & Portrait depth bokeh · 100% Offline, Zero Telemetry*

[Download Latest APK](https://github.com/bbibhu5/bindas-cam/releases) · [Architecture](docs/ARCHITECTURE.md) · [LUT Format](docs/LUT_FORMAT.md) · [Presets Guide](docs/PRESETS.md)

</div>

## Overview

**Bindas Cam** is a production-grade, open-source Android camera engineered by **Bhupati Sahu (Bindas B)** using **CameraX + Camera2 Interop**, **Jetpack Compose (Material 3)**, **Hilt**, **Coroutines/Flow**, and **OpenGL ES 3.0**. Every computational mode and grading tool runs locally on-device with graceful hardware capability probing.

## Key Features

### Photo Modes
- **Standard Photo**: High-quality JPEG capture with live color grading, timer (3s/10s), grid overlays (3×3 / Golden Ratio), watermark, and analog date stamp.
- **Portrait Mode**: Depth-aware Circle-of-Confusion bokeh (`f/1.4–f/16`), optional PNG depth sidecar export, and **Studio Relighting** rigs (*Rembrandt, Butterfly, Clamshell, Rim Light*).
- **Optical Lens Styles**: Built-in simulated character pipelines for **Leica Summilux** (warm highlights, cyan shadows, halation, fine grain), **Hasselblad Natural** (wide latitude, rich greens/blues), and **Sony Cinema** (punchy teal-orange).
- **Pro / Manual Mode**: Camera2 manual ISO, shutter speed, EV compensation, tap-to-focus + long-press AE/AF lock, manual focus distance, and RAW+JPEG toggle.
- **Night & HDR+ Fusion**: Multi-frame capture with motion-outlier deghosting, temporal noise reduction, and highlight rolloff.
- **Astrophotography**: Built-in **500-Rule** max shutter calculator, multi-frame starfield stacking (Median noise reduction / Lighten star trails).
- **Macro Focus Stacking**: Laplacian local-sharpness pixel fusion across focus-bracketed frames.
- **Panorama & Tilt-Shift**: Horizontal strip seam blending and selective-plane miniature tilt-shift blur.

### Studio Color Grading & `.cube` 3D LUTs
- Real-time OpenGL ES 3.0 shader pipeline (`GlColorGradeRenderer`) + high-quality offline renderer (`ComputationalPhotoPipeline`).
- Full grading suite: Exposure EV, Contrast, Highlights, Shadows, Whites, Blacks, Temperature, Tint, Vibrance, Saturation, Lift/Gamma/Gain color wheels, Split Toning, Film Grain, Vignette, Halation, and Chromatic Aberration.
- **`.cube` 3D LUT Import & Export**: Load any standard Iridas/Adobe `.cube` file via Android's document picker or export your current grade as a master `.cube` LUT.
- **Shareable JSON Presets**: Non-destructive `.bindas.json` recipe sidecars + built-in presets (*Leica Summilux, Hasselblad Natural, Sony Cinema, Portra 400, Monochrome 400*).

### Video & Cinema Modes
- **Standard Video**: 1080p / 4K MediaStore MP4 recording with zoom while recording, audio toggle, and thermal guard protection.
- **Slow-Motion, Time-Lapse & Cinema 24fps**: 2.39:1 letterbox guide, Log LUT profiles (*Rec.709, S-Log3, V-Log, D-Log*), plus experimental Dual Cam, Green Screen, and Webcam modes.

### Live Viewfinder Scopes
- Real-time **Luma Histogram**, **Focus Peaking Sharpness Meter**, **Zebra Overexposure Alert (>95% IRE)**, **Horizon Level**, and **Thermal Guard**.

## Product Flavors
- `standard` *(default)*: 100% offline, zero ML bloat, fast builds.
- `ml` *(optional)*: Adds ML Kit Selfie Segmentation for enhanced portrait mattes.

## Building Locally

```bash
# Run unit tests
./gradlew testStandardDebugUnitTest

# Build debug APK
./gradlew assembleStandardDebug

# Build release APK / AAB
./gradlew assembleStandardRelease bundleStandardRelease
```

## License

Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
