# Changelog

All notable changes to **Bindas Cam** are documented here.

## [2.3.1] - 2026-12-26
### Build Fix
- Moved `privapp-permissions-bindascam.xml` out of `res/xml/` into `docs/` so AAPT2 resource compilation passes cleanly.

## [2.3.0] - 2026-12-26
### AGC Camera 2.2.0 Experience + OnePlus 11R (Android 17 AOSP) Tuning
- **OnePlus 11R 5G (`CPH2487`) Profile & AOSP HAL Diagnostics (`DeviceMarketNames`)**: Resolves `CPH2487` -> `OnePlus 11R 5G` and maps AOSP SELinux `CameraAccessException` errors into actionable messages.
- **AGC / Leica-Style Pro Gallery Watermark Frame**: Renders a crisp white matte gallery border below the photo displaying `OnePlus 11R 5G`, red optical badge, active LUT name, `24mm f/1.8 • OIS`, and timestamp.
- **One-Tap `AI 8× SR` Viewfinder Toggle**: Tap the emerald `AI 8× SR` pill directly on the viewfinder to cycle `8× / Off / 2× / 4×` anytime.
- **AOSP Privileged Install Ready**: Bundled `privapp-permissions-bindascam.xml` + `docs/DEVICE_SUPPORT.md` with exact `/product/priv-app/BindasCam/` `adb` script.

## [2.2.0] - 2026-12-25
### On-Device AI 8× Photo & Video Super-Resolution
- **On-Device AI 8× Photo Upscaler (`OnDeviceAiUpscaler`)**: Progressive 3-stage (`2× → 4× → 8×`) neural-inspired residual detail synthesis with bilateral pre-denoise, anti-ringing edge clamping, and adaptive heap-safe output budgeting.
- **Hardware-Accelerated AI Video Super-Resolution (`VideoAiUpscaler`)**: GPU OpenGL ES RCAS Super-Resolution fragment shader piped between hardware `MediaCodec` decoder & encoder up to the device's max supported UHD/8K resolution with lossless AAC audio passthrough.
- **Live `AI 8× SR` HUD Badge & Quick Controls Toggle**: Cycle `Off / 2× / 4× / 8×` directly from the viewfinder Quick Controls drawer (default `8×`).

## [2.1.1] - 2026-12-25
### Portrait Edge & Bokeh Quality Fix
- Eliminated square box artifacts around hair/earphone edges by replacing single-pass luminance guided filter with a **trimap-constrained 3-channel RGB 2-pass Gaussian Guided Filter** (`eps = 0.012f`, `radius = 6` at 1080px working res + 1px optical anti-aliasing).
- Eliminated dark background smudge halos around cheeks/hair by strictly excluding subject pixels (`bgWeight = 0`) before running a **3-pass Gaussian optical bokeh** blur.

## [2.1.0] - 2026-12-25
### Live Effects, Hair-Precision Portrait Matting & 4:3 Photo Framing
- **Real-Time Live Viewfinder Effects (`LiveViewfinderEffect`)**: Applies active LUTs (`Leica Q3 B&W`, `Vivid`, `Pale Teal-Orange`, `Warm Portrait`, `Leica Summilux`, `Hasselblad`, `Sony Cinema`) and Studio Color Grading sliders live on the `PreviewView` at 60fps via GPU `RenderEffect` + live vignette preview.
- **Single-Hair Precision Portrait Matting (`PortraitMattingEngine`)**: Bundled offline Google ML Kit Selfie Segmentation (`enableRawSizeMask()`) + He et al. Guided Image Filter edge refinement + hair-zone foreground color decontamination + optical specular-bloom bokeh.
- **Native 4:3 Photo Aspect Ratio**: Enforced `RATIO_4_3_FALLBACK_AUTO_STRATEGY` on both `Preview` and `ImageCapture` with matching 4:3 viewfinder framing in photo modes.

## [2.0.1] - 2026-12-25
### Critical Bug Fix
- Fixed `NullPointerException` on `CaptureMode.getId()` caused by Kotlin `sealed class` + `companion object` static initialization order (`carouselModes` referencing `data object StandardPhoto` during `<clinit>`). Switched `CaptureMode.carouselModes` to `by lazy` and added a regression unit test.

## [2.0.0] - 2026-12-25
### Architecture & Stability (Zero-Crash Overhaul)
- **Removed Hilt & KSP completely**: Replaced with a zero-codegen `AppContainer` + `CameraViewModelFactory` (inspired by AGC Camera's clean `CameraApp` architecture), eliminating Hilt/KSP/R8 runtime crashes across Android 12–18 release APKs.
- **Added AGC-Inspired Failsafe `CrashActivity`**: Runs in an isolated `:crash` process so any unexpected OEM/ROM exception displays a clean diagnostic screen with **Copy Log** and **Restart Camera** instead of silently closing.
- **Switched Viewfinder to `PreviewView.ImplementationMode.COMPATIBLE` (`TextureView`)**: Prevents SurfaceView Compose lifecycle crashes on OxygenOS/ColorOS/OneUI Android 12–18.
- **Updated `LocalLifecycleOwner`** to `androidx.lifecycle.compose.LocalLifecycleOwner` and moved heavy bitmap processing strictly onto `Dispatchers.Default` / `Dispatchers.IO`.

### AGC Camera-Inspired Pro Features
- **Quick LUT Selector Strip**: One-tap viewfinder LUT bar with `Natural`, `Vivid`, `Leica Q3 B&W`, `Pale Teal-Orange`, `Warm Portrait`, `Leica Summilux`, `Hasselblad`, and `Sony Cinema`.
- **Adobe Lightroom `.xmp` Preset Import**: Built-in `XmpPresetParser` reads `crs:*` attributes from `.xmp` files alongside `.cube` 3D LUTs and JSON recipes.
- **Quick Controls Drawer**: Instant viewfinder overlay for Flash, Timer, Grid, Live Histogram, Horizon Level Coach, Watermark, Focus Peaking, and Zebra.
- **Live Accelerometer Horizon Level Coach**: Real-time tilt bar that snaps emerald green within `±1.5°`.
- **Countdown Overlay (`3 · 2 · 1`) & Dynamic Lens Zoom Pills** (`0.6x / 1x / 2x / 5x` clamped to real sensor hardware).

## [1.0.2] - 2026-12-24
- Disabled R8 minification/shrinking on release builds to prevent Hilt/CameraX stripping.
- Added `CameraEngine` `hasCamera` + 3-stream-to-2-stream fallback.

## [1.0.1] - 2026-12-24
- Implemented `CameraXConfig.Provider`, background `probeCameras()`, Android 12–18 manifest & 16 KB alignment fixes.

## [1.0.0] - 2026-12-24
- Initial open-source release of Bindas Cam.
