package com.bindascam.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bindascam.camera.core.CameraEngine
import com.bindascam.camera.core.DeviceCameraCapabilities
import com.bindascam.camera.core.DeviceCapabilityProber
import com.bindascam.data.CameraAppSettings
import com.bindascam.data.MediaStoreRepository
import com.bindascam.data.SettingsRepository
import com.bindascam.domain.lut.CubeLut3D
import com.bindascam.domain.lut.CubeLutParser
import com.bindascam.domain.model.AstroStackMode
import com.bindascam.domain.model.CaptureMode
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.model.FlashMode
import com.bindascam.domain.model.OpticalLensStyle
import com.bindascam.domain.model.StudioLightRig
import com.bindascam.domain.processing.ComputationalPhotoPipeline
import com.bindascam.domain.processing.LiveScopeTelemetry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Immutable UI state backing the Bindas Cam viewfinder, pro controls, color grading, and HUDs.
 */
data class CameraUiState(
    val activeMode: CaptureMode = CaptureMode.StandardPhoto,
    val useFrontCamera: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val timerSeconds: Int = 0, // 0, 3, 10
    val zoomRatio: Float = 1.0f,
    val exposureEv: Float = 0f,
    val aeAfLocked: Boolean = false,
    val activeStyle: OpticalLensStyle = OpticalLensStyle.NONE,
    val colorGrade: ColorGradeConfig = ColorGradeConfig(),
    val activeLutName: String = "",
    val splitPreviewEnabled: Boolean = false,
    val isCapturing: Boolean = false,
    val captureProgressLabel: String? = null,
    val lastCapturedUri: Uri? = null,
    val statusMessage: String? = null,
    val thermalWarning: Boolean = false,
    val cameras: List<DeviceCameraCapabilities> = emptyList()
)

/**
 * Main MVVM [ViewModel] coordinating [CameraEngine], [ComputationalPhotoPipeline],
 * [SettingsRepository], and [MediaStoreRepository].
 */
@HiltViewModel
class CameraViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val cameraEngine: CameraEngine,
    private val capabilityProber: DeviceCapabilityProber,
    private val settingsRepository: SettingsRepository,
    private val mediaStoreRepository: MediaStoreRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    val settings: StateFlow<CameraAppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CameraAppSettings())

    val userPresets: StateFlow<List<ColorGradeConfig>> = settingsRepository.userPresetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scopeTelemetry: StateFlow<LiveScopeTelemetry> = cameraEngine.scopeTelemetry
    val isRecording: StateFlow<Boolean> = cameraEngine.isRecording

    private var activeCubeLut: CubeLut3D? = null

    init {
        viewModelScope.launch {
            val (probed, thermal) = withContext(Dispatchers.IO) {
                capabilityProber.probeCameras() to capabilityProber.isThermallyThrottled()
            }
            _uiState.update {
                it.copy(
                    cameras = probed,
                    thermalWarning = thermal
                )
            }
        }
    }

    fun selectMode(mode: CaptureMode) {
        val nextGrade = if (mode is CaptureMode.LensStyle) {
            ColorGradeConfig.forOpticalStyle(mode.style)
        } else {
            _uiState.value.colorGrade
        }
        _uiState.update {
            it.copy(
                activeMode = mode,
                activeStyle = if (mode is CaptureMode.LensStyle) mode.style else it.activeStyle,
                colorGrade = nextGrade,
                thermalWarning = capabilityProber.isThermallyThrottled()
            )
        }
    }

    fun selectOpticalStyle(style: OpticalLensStyle) {
        val grade = ColorGradeConfig.forOpticalStyle(style)
        _uiState.update {
            it.copy(
                activeStyle = style,
                colorGrade = grade.copy(
                    watermarkEnabled = settings.value.watermarkEnabled,
                    dateStampEnabled = settings.value.dateStampEnabled
                )
            )
        }
    }

    fun updateColorGrade(transform: (ColorGradeConfig) -> ColorGradeConfig) {
        _uiState.update { it.copy(colorGrade = transform(it.colorGrade)) }
    }

    fun applyPreset(preset: ColorGradeConfig) {
        _uiState.update {
            it.copy(
                colorGrade = preset,
                statusMessage = "Applied preset: ${preset.name}"
            )
        }
    }

    fun saveCurrentAsPreset(name: String) {
        val clean = name.trim().ifBlank { "Custom Look" }
        val preset = _uiState.value.colorGrade.copy(name = clean)
        viewModelScope.launch {
            settingsRepository.saveUserPreset(preset)
            _uiState.update { it.copy(statusMessage = "Saved preset \"$clean\"") }
        }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch {
            settingsRepository.deleteUserPreset(id)
        }
    }

    fun importPresetJson(rawJson: String) {
        ColorGradeConfig.fromJson(rawJson)
            .onSuccess { preset ->
                viewModelScope.launch {
                    settingsRepository.saveUserPreset(preset)
                    _uiState.update { it.copy(colorGrade = preset, statusMessage = "Imported preset: ${preset.name}") }
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Invalid preset JSON: ${err.message}") }
            }
    }

    fun importCubeLutFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                    ?: error("Unable to read .cube file")
                CubeLutParser.parse(text).getOrThrow()
            }.onSuccess { lut ->
                activeCubeLut = lut
                _uiState.update {
                    it.copy(
                        activeLutName = lut.title,
                        colorGrade = it.colorGrade.copy(lutName = lut.title, lutIntensity = 1f),
                        statusMessage = "Loaded ${lut.size}³ LUT: ${lut.title}"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "LUT import failed: ${err.message}") }
            }
        }
    }

    fun exportMasterLut() {
        viewModelScope.launch {
            val grade = _uiState.value.colorGrade
            val lut = CubeLutParser.generateProcedural(title = grade.name, size = 17) { r, g, b ->
                val expMult = Math.pow(2.0, grade.exposureEv.toDouble()).toFloat()
                val nr = (r * expMult * (1f + grade.temperature * 0.18f)).coerceIn(0f, 1f)
                val ng = (g * expMult * (1f - grade.tint * 0.10f)).coerceIn(0f, 1f)
                val nb = (b * expMult * (1f - grade.temperature * 0.18f)).coerceIn(0f, 1f)
                Triple(nr, ng, nb)
            }
            val cubeText = CubeLutParser.exportToCubeString(lut)
            mediaStoreRepository.exportCubeLutFile(grade.name, cubeText)
                .onSuccess { f -> _uiState.update { it.copy(statusMessage = "Exported LUT: ${f.name}") } }
                .onFailure { e -> _uiState.update { it.copy(statusMessage = "Export failed: ${e.message}") } }
        }
    }

    fun flipCamera() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera, zoomRatio = 1.0f) }
    }

    fun cycleFlash() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        cameraEngine.setFlashMode(next)
        _uiState.update { it.copy(flashMode = next) }
    }

    fun cycleTimer() {
        val next = when (_uiState.value.timerSeconds) {
            0 -> 3
            3 -> 10
            else -> 0
        }
        _uiState.update { it.copy(timerSeconds = next) }
    }

    fun setZoom(ratio: Float) {
        cameraEngine.setZoomRatio(ratio)
        _uiState.update { it.copy(zoomRatio = ratio) }
    }

    fun setExposureEv(ev: Float) {
        val clamped = ev.coerceIn(-3f, 3f)
        cameraEngine.setExposureEv(clamped)
        _uiState.update { it.copy(exposureEv = clamped) }
    }

    fun toggleAeAfLock() {
        _uiState.update { it.copy(aeAfLocked = !it.aeAfLocked) }
    }

    fun toggleSplitPreview() {
        _uiState.update { it.copy(splitPreviewEnabled = !it.splitPreviewEnabled) }
    }

    fun updateProManual(transform: (CaptureMode.ProManual) -> CaptureMode.ProManual) {
        val cur = _uiState.value.activeMode as? CaptureMode.ProManual ?: return
        val next = transform(cur)
        _uiState.update { it.copy(activeMode = next) }
        cameraEngine.applyManualCamera2Controls(
            autoExposure = next.autoExposure,
            iso = next.iso,
            shutterNs = next.shutterNs,
            autoFocus = next.autoFocus,
            focusDistance = next.manualFocusDistance
        )
    }

    fun updatePortrait(transform: (CaptureMode.Portrait) -> CaptureMode.Portrait) {
        val cur = _uiState.value.activeMode as? CaptureMode.Portrait ?: return
        _uiState.update { it.copy(activeMode = transform(cur)) }
    }

    fun updateSettings(transform: (CameraAppSettings) -> CameraAppSettings) {
        viewModelScope.launch { settingsRepository.updateSettings(transform) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    /**
     * Executes the active photo or video capture pipeline off the main thread.
     */
    fun triggerCapture(hasAudioPermission: Boolean) {
        val mode = _uiState.value.activeMode
        if (mode.isVideo) {
            if (settings.value.thermalGuardEnabled && capabilityProber.isThermallyThrottled()) {
                _uiState.update {
                    it.copy(
                        thermalWarning = true,
                        statusMessage = "Device warm — pausing high-bitrate capture for safety."
                    )
                }
                return
            }
            cameraEngine.toggleVideoRecording(
                enableAudio = hasAudioPermission,
                onSaved = { uri ->
                    _uiState.update { it.copy(lastCapturedUri = uri, statusMessage = "Video saved to DCIM/BindasCam") }
                },
                onError = { err ->
                    _uiState.update { it.copy(statusMessage = err) }
                }
            )
            return
        }

        if (_uiState.value.isCapturing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCapturing = true) }
            try {
                // Optional countdown timer
                val timer = _uiState.value.timerSeconds
                if (timer > 0) {
                    for (sec in timer downTo 1) {
                        _uiState.update { it.copy(captureProgressLabel = "Timer: ${sec}s") }
                        delay(1000)
                    }
                }

                val activeSettings = settings.value
                val grade = _uiState.value.colorGrade.copy(
                    watermarkEnabled = activeSettings.watermarkEnabled,
                    dateStampEnabled = activeSettings.dateStampEnabled
                )

                val finalBitmap: Bitmap = when (mode) {
                    is CaptureMode.Portrait -> {
                        _uiState.update { it.copy(captureProgressLabel = "Estimating depth & bokeh...") }
                        val raw = cameraEngine.captureBitmap()
                        val (portraitBmp, depthBmp) = ComputationalPhotoPipeline.applyPortraitBokeh(
                            source = raw,
                            apertureFStop = mode.apertureFStop,
                            relightRig = mode.relightRig
                        )
                        if (mode.saveDepthSidecar) {
                            mediaStoreRepository.saveDepthSidecarPng(depthBmp, "PORTRAIT")
                        }
                        ComputationalPhotoPipeline.applyColorGrade(portraitBmp, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.Night -> {
                        val frames = captureMultiFrames(mode.frameCount.coerceIn(2, 6), "Night frame")
                        _uiState.update { it.copy(captureProgressLabel = "Aligning & denoising...") }
                        val fused = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.MEDIAN, nightHighlightRolloff = true)
                        ComputationalPhotoPipeline.applyColorGrade(fused, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.Astro -> {
                        val frames = captureMultiFrames(mode.totalFrames.coerceIn(3, 8), "Astro star frame", delayMs = 350L)
                        _uiState.update { it.copy(captureProgressLabel = "Stacking starfield...") }
                        val stacked = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, mode.stackMode, nightHighlightRolloff = false)
                        ComputationalPhotoPipeline.applyColorGrade(stacked, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.Macro -> {
                        val frames = captureMultiFrames(mode.stackFrames.coerceIn(2, 5), "Focus bracket")
                        _uiState.update { it.copy(captureProgressLabel = "Focus stacking...") }
                        val stacked = ComputationalPhotoPipeline.focusStackFrames(frames)
                        ComputationalPhotoPipeline.applyColorGrade(stacked, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.Panorama -> {
                        val frames = captureMultiFrames(3, "Pano strip", delayMs = 450L)
                        _uiState.update { it.copy(captureProgressLabel = "Blending panorama...") }
                        val pano = ComputationalPhotoPipeline.stitchHorizontalPanorama(frames)
                        ComputationalPhotoPipeline.applyColorGrade(pano, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.TiltShift -> {
                        _uiState.update { it.copy(captureProgressLabel = "Rendering tilt-shift...") }
                        val raw = cameraEngine.captureBitmap()
                        val ts = ComputationalPhotoPipeline.applyTiltShift(raw, mode.planeCenterY, mode.planeWidth)
                        ComputationalPhotoPipeline.applyColorGrade(ts, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.HdrFusion -> {
                        val frames = captureMultiFrames(3, "HDR bracket")
                        _uiState.update { it.copy(captureProgressLabel = "Merging HDR fusion...") }
                        val merged = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.MEDIAN, nightHighlightRolloff = true)
                        ComputationalPhotoPipeline.applyColorGrade(merged, grade, activeCubeLut, Build.MODEL)
                    }

                    is CaptureMode.LongExposure -> {
                        val frames = captureMultiFrames(4, "Light trail frame", delayMs = 300L)
                        val stacked = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.LIGHTEN, nightHighlightRolloff = false)
                        ComputationalPhotoPipeline.applyColorGrade(stacked, grade, activeCubeLut, Build.MODEL)
                    }

                    else -> {
                        _uiState.update { it.copy(captureProgressLabel = "Processing...") }
                        val raw = cameraEngine.captureBitmap()
                        ComputationalPhotoPipeline.applyColorGrade(raw, grade, activeCubeLut, Build.MODEL)
                    }
                }

                val recipe = if (activeSettings.saveEditRecipeSidecar) grade else null
                mediaStoreRepository.saveJpegPhoto(finalBitmap, mode.id, recipe)
                    .onSuccess { uri ->
                        _uiState.update {
                            it.copy(
                                lastCapturedUri = uri,
                                statusMessage = "${mode.label} saved to DCIM/BindasCam"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(statusMessage = "Save failed: ${err.message}") }
                    }
            } catch (t: Throwable) {
                _uiState.update { it.copy(statusMessage = "Capture failed: ${t.message}") }
            } finally {
                _uiState.update { it.copy(isCapturing = false, captureProgressLabel = null) }
            }
        }
    }

    private suspend fun captureMultiFrames(count: Int, label: String, delayMs: Long = 120L): List<Bitmap> {
        val frames = mutableListOf<Bitmap>()
        for (i in 1..count) {
            _uiState.update { it.copy(captureProgressLabel = "$label $i / $count") }
            frames.add(cameraEngine.captureBitmap())
            if (i < count) delay(delayMs)
        }
        return frames
    }
}
