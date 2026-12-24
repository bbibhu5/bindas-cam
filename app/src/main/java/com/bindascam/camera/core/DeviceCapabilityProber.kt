package com.bindascam.camera.core

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware capability profile for a single camera sensor or logical multi-camera.
 */
data class DeviceCameraCapabilities(
    val cameraId: String = "0",
    val isFrontFacing: Boolean = false,
    val supportsRaw16: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val supports10BitHdr: Boolean = false,
    val supportsOis: Boolean = false,
    val supportsFlash: Boolean = false,
    val isLogicalMultiCamera: Boolean = false,
    val minZoomRatio: Float = 1.0f,
    val maxZoomRatio: Float = 8.0f,
    val isoRange: IntRange = 100..3200,
    val exposureNsRange: LongRange = 125_000L..1_000_000_000L,
    val minFocusDistance: Float = 10f,
    val maxHighSpeedFps: Int = 60,
    val focalLength35mmEq: Float = 24f
)

/**
 * Probes [CameraCharacteristics] and [PowerManager] thermal headroom so every Bindas Cam
 * feature degrades gracefully without crashing on unsupported hardware.
 */
@Singleton
class DeviceCapabilityProber @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Probes back and front primary cameras and returns their hardware capabilities. */
    fun probeCameras(): List<DeviceCameraCapabilities> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.cameraIdList.mapNotNull { id ->
            runCatching {
                val chars = cm.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)

                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val supportsManual = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val isMulti = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
                val supports10Bit = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT)

                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
                val supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)
                val supportsFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

                val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                } else null
                val minZoom = zoomRange?.lower ?: 1.0f
                val maxZoom = zoomRange?.upper
                    ?: (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f)

                val isoRangeObj = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val isoRange = if (isoRangeObj != null) isoRangeObj.lower..isoRangeObj.upper else 100..3200

                val expRangeObj = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                val expRange = if (expRangeObj != null) expRangeObj.lower..expRangeObj.upper else 125_000L..1_000_000_000L

                val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val hsFps = runCatching {
                    map?.highSpeedVideoFpsRanges?.maxOfOrNull { it.upper } ?: 60
                }.getOrDefault(60)

                DeviceCameraCapabilities(
                    cameraId = id,
                    isFrontFacing = isFront,
                    supportsRaw16 = supportsRaw,
                    supportsManualSensor = supportsManual,
                    supports10BitHdr = supports10Bit,
                    supportsOis = supportsOis,
                    supportsFlash = supportsFlash,
                    isLogicalMultiCamera = isMulti,
                    minZoomRatio = minZoom,
                    maxZoomRatio = maxZoom,
                    isoRange = isoRange,
                    exposureNsRange = expRange,
                    minFocusDistance = minFocus,
                    maxHighSpeedFps = hsFps.coerceAtLeast(30)
                )
            }.getOrNull()
        }
    }.getOrDefault(listOf(DeviceCameraCapabilities()))

    /**
     * Checks device thermal status (API 29+) to throttle 4K60/120fps before thermal shutdown.
     * Returns true when thermal status is SEVERE or higher.
     */
    fun isThermallyThrottled(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }
}
