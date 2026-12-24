# Changelog

All notable changes to **Bindas Cam** are documented here.

## [1.0.0] - 2026-12-25
### Added
- Clean MVVM architecture (`camera/core`, `domain`, `data`, `ui`) with Hilt DI, Jetpack Compose Material 3, and DataStore.
- `CameraEngine` (CameraX 1.4.0 + Camera2 Interop) and `DeviceCapabilityProber` with thermal guard.
- Complete `CaptureMode` hierarchy: Standard Photo, Portrait (f/1.4–f/16 bokeh + depth PNG + Studio Relighting), Optical Lens Styles (Leica, Hasselblad, Sony), Pro Manual, Night, Astro (500-Rule + star stacking), Panorama, Macro Focus Stacking, HDR+, Long Exposure, Tilt-Shift, Burst, Standard Video, Slow-Mo, Time-Lapse, and Cinema 24fps.
- Studio Color Grading engine (`ComputationalPhotoPipeline` + OpenGL ES 3.0 `GlColorGradeRenderer`) and `.cube` 3D LUT parser/exporter (`CubeLutParser`).
- Live viewfinder scopes (`LiveScopeAnalyzer`): Histogram, Focus Peaking sharpness meter, Zebra overexposure alert, Horizon level.
- Shareable JSON presets, Dark Pro / Light theme, onboarding permission flow, unit tests, and GitHub Actions CI + Release AAB/APK workflows.
