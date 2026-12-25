package com.bindascam.camera.core

import android.hardware.camera2.CameraAccessException
import android.os.Build

/**
 * AGC Camera-inspired device market name resolver and Snapdragon 8+ Gen 1 / AOSP HAL
 * quirk profile (tuned for OnePlus 11R 5G CPH2487 / CPH2449 / CPH2447 on Android 17 AOSP).
 */
object DeviceMarketNames {

    private val knownModels: Map<String, String> = mapOf(
        "CPH2487" to "OnePlus 11R 5G",
        "CPH2449" to "OnePlus 11 5G",
        "CPH2447" to "OnePlus 11 5G",
        "CPH2451" to "OnePlus 11 5G",
        "CPH2581" to "OnePlus 12",
        "CPH2585" to "OnePlus 12R",
        "CPH2609" to "OnePlus 12R",
        "CPH2491" to "OnePlus Nord 3 5G",
        "PHK110" to "OnePlus Ace 2"
    )

    /** Returns a clean marketing name (e.g. "OnePlus 11R 5G") for watermarks and EXIF tags. */
    fun resolveMarketName(): String {
        val rawModel = Build.MODEL.trim().uppercase()
        knownModels[rawModel]?.let { return it }
        val manufacturer = Build.MANUFACTURER.trim()
        val model = Build.MODEL.trim()
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
    }

    /** True on OnePlus 11R / Snapdragon 8+ Gen 1 (`taro` / `SM8475`). */
    fun isOnePlus11R(): Boolean {
        val m = Build.MODEL.uppercase()
        return m.contains("CPH2487") || m.contains("CPH2449") || m.contains("CPH2447") || m.contains("PHK110")
    }

    /** Translates Camera2 [CameraAccessException] into an actionable AOSP / SELinux message. */
    fun describeHalError(e: CameraAccessException): String = when (e.reason) {
        CameraAccessException.CAMERA_DISABLED ->
            "Camera disabled by system privacy toggle. Enable Camera Access in Quick Settings."
        CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE ->
            "Camera sensor busy in another app. Retrying session..."
        CameraAccessException.CAMERA_DISCONNECTED ->
            "Camera HAL disconnected during lens handover. Re-binding session..."
        CameraAccessException.CAMERA_ERROR ->
            "AOSP Camera HAL / SELinux error (${e.message ?: "CAMERA_ERROR"}). Verify camera permissions or priv-app context."
        else -> "Camera error (${e.reason}): ${e.message ?: "unknown"}"
    }
}
