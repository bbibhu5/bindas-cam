# Bindas Cam — OnePlus 11R (Android 17 AOSP) Device Support

## Target Hardware Profile
- **Device**: OnePlus 11R 5G (`CPH2487` / `CPH2449` / `CPH2447`)
- **SoC / GPU**: Qualcomm Snapdragon 8+ Gen 1 (`SM8475`) / Adreno 730
- **OS**: Android 17 (API 37) on custom AOSP ROM
- **Sensors**: Sony IMX890 50MP f/1.8 OIS main, IMX688 ultra-wide, 2x telephoto, IMX471 16MP front
- **Capabilities**: All hardware capabilities (RAW16, OIS, zoom range, high-speed FPS, 10-bit HLG) are probed dynamically via `CameraCharacteristics` with graceful fallback when stripped by custom AOSP HALs.

## Optional AOSP `/product/priv-app` Installation
`android:sharedUserId` is NOT used (deprecated on targetSdk 35+). To install Bindas Cam as a privileged system app on Android 13–17 AOSP:

```bash
adb root
adb remount
adb shell mkdir -p /product/priv-app/BindasCam
adb push BindasCam-v2.3.0.apk /product/priv-app/BindasCam/BindasCam.apk
adb push app/src/main/res/xml/privapp-permissions-bindascam.xml /product/etc/permissions/privapp-permissions-bindascam.xml
adb shell chown -R 0:0 /product/priv-app/BindasCam /product/etc/permissions/privapp-permissions-bindascam.xml
adb shell chmod 755 /product/priv-app/BindasCam
adb shell chmod 644 /product/priv-app/BindasCam/BindasCam.apk /product/etc/permissions/privapp-permissions-bindascam.xml
adb shell restorecon -Rv /product/priv-app/BindasCam /product/etc/permissions/privapp-permissions-bindascam.xml
adb reboot
```
