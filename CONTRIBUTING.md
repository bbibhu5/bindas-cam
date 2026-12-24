# Contributing to Bindas Cam

Contributions are welcome! Please follow these guidelines:

1. **Fork & Branch**: Create a feature branch from `main` (`feat/my-feature` or `fix/my-bug`).
2. **Offline-First & Zero Telemetry**: Never add analytics, tracking SDKs, or unrequested network calls.
3. **Graceful Hardware Degradation**: Always probe capabilities via `DeviceCapabilityProber` before using Camera2/RAW/10-bit/high-speed features.
4. **Tests & Lint**: Ensure `gradle testStandardDebugUnitTest lintStandardDebug assembleStandardDebug` passes before opening a pull request.
5. **KDoc**: Document public APIs and add brief inline comments above non-obvious shaders or computational algorithms.
