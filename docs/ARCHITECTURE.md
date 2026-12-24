# Bindas Cam Architecture

Bindas Cam follows **MVVM + Clean Architecture** split into four focused packages under `com.bindascam`:

## 1. `camera/core`
- **`DeviceCapabilityProber`**: Queries `CameraManager` / `CameraCharacteristics` for RAW16, manual sensor, 10-bit HDR, OIS, flash, logical multi-camera, zoom ratios, high-speed FPS, and `PowerManager` thermal status.
- **`CameraEngine`**: Wraps CameraX (`Preview`, `ImageCapture`, `ImageAnalysis`, `VideoCapture<Recorder>`) with `Camera2CameraControl` interop for manual ISO, shutter time, and manual focus distance.

## 2. `domain`
- **`model/CaptureMode.kt`**: Sealed class unifying all photo and video capture modes.
- **`model/ColorGradeConfig.kt`**: Non-destructive studio color grading recipe with JSON import/export and built-in Leica/Hasselblad/Sony/Portra/Monochrome looks.
- **`lut/CubeLutParser.kt`**: Parses, trilinearly samples, procedurally generates, and exports Iridas/Adobe `.cube` 3D LUTs.
- **`processing/ComputationalPhotoPipeline.kt`**: Off-main-thread (`Dispatchers.Default`) engine for color grading, depth bokeh & studio relighting, multi-frame Night/HDR/Astro stacking, Macro Laplacian focus stacking, Panorama blending, and Tilt-Shift.
- **`processing/LiveScopeAnalyzer.kt`**: Sub-2ms Y-plane subsampler for live histogram, zebra clipping percentage, and focus sharpness score.
- **`shader/GlColorGradeRenderer.kt`**: OpenGL ES 3.0 GLSL shader suite for real-time 60fps viewfinder grading, focus peaking, zebra, false color, and split-view.

## 3. `data`
- **`SettingsRepository`**: Jetpack DataStore Preferences for app settings and user JSON presets.
- **`MediaStoreRepository`**: Scoped-storage MediaStore writer for JPEGs (`DCIM/BindasCam`), Portrait depth PNGs, `.bindas.json` edit recipes, and `.cube` LUT exports.

## 4. `ui`
- **`CameraViewModel`**: Hilt `@HiltViewModel` exposing `CameraUiState`, `settings`, `userPresets`, `scopeTelemetry`, and `isRecording`.
- **`CameraScreen`, `ColorGradingSheet`, `PresetsScreen`, `SettingsScreen`, `OnboardingScreen`**: Edge-to-edge Material 3 Jetpack Compose UI.
