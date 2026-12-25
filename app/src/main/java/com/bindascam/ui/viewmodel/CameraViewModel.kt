package com.bindascam.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bindascam.BindasCamApp
import com.bindascam.camera.core.CameraEngine
import com.bindascam.camera.core.DeviceCameraCapabilities
import com.bindascam.camera.core.DeviceCapabilityProber
import com.bindascam.camera.core.DeviceMarketNames
import com.bindascam.data.CameraAppSettings
import com.bindascam.data.MediaStoreRepository
import com.bindascam.data.SettingsRepository
import com.bindascam.domain.lut.CubeLut3D
import com.bindascam.domain.lut.CubeLutParser
import com.bindascam.domain.lut.XmpPresetParser
import com.bindascam.domain.model.AstroStackMode
import com.bindascam.domain.model.CaptureMode
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.model.FlashMode
import com.bindascam.domain.model.OpticalLensStyle
import com.bindascam.domain.processing.ComputationalPhotoPipeline
import com.bindascam.domain.processing.OnDeviceAiUpscaler
import com.bindascam.domain.processing.PortraitMattingEngine
import com.bindascam.domain.processing.VideoAiUpscaler
import com.bindascam.domain.processing.LiveScopeTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Immutable UI state backing Bindas Cam's AGC-inspired viewfinder, pro controls,
 * quick LUT strip, studio color grading, countdown overlay, and hardware HUDs.
 */
data class CameraUiState(
    val activeMode: CaptureMode = CaptureMode.StandardPhoto,
    val useFrontCamera: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val timerSeconds: Int = 0, // 0, 3, 10
    val countdownRemaining: Int = 0,
    val zoomRatio: Float = 1.0f,
    val exposureEv: Float = 0f,
    val aeAfLocked: Boolean = false,
    val activeStyle: OpticalLensStyle = OpticalLensStyle.NONE,
    val colorGrade: ColorGradeConfig = ColorGradeConfig(),
    val activeLutName: String = "",
    val showLutStrip: Boolean = false,
    val splitPreviewEnabled: Boolean = false,
    val isCapturing: Boolean = false,
    val captureProgressLabel: String? = null,
    val lastCapturedUri: Uri? = null,
    val statusMessage: String? = null,
    val thermalWarning: Boolean = false,
    val cameras: List<DeviceCameraCapabilities> = emptyList()
)

/**
 * Zero-Hilt ViewModelProvider.Factory so release builds never suffer DI reflection crashes.
 */
class CameraViewModelFactory(private val app: BindasCamApp) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val c = app.container
        return CameraViewModel(
            context = app.applicationContext,
            cameraEngine = c.cameraEngine,
            capabilityProber = c.capabilityProber,
            settingsRepository = c.settingsRepository,
            mediaStoreRepository = c.mediaStoreRepository
        ) as T
    }
}

/**
 * Main MVVM [ViewModel] coordinating [CameraEngine], [ComputationalPhotoPipeline],
 * [SettingsRepository], and [MediaStoreRepository].
 */
class CameraViewModel(
    private val context: Context,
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
                runCatching {
                    capabilityProber.probeCameras() to capabilityProber.isThermallyThrottled()
                }.getOrDefault(listOf(DeviceCameraCapabilities()) to false)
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
                thermalWarning = runCatching { capabilityProber.isThermallyThrottled() }.getOrDefault(false)
            )
        }
    }

    fun selectOpticalStyle(style: OpticalLensStyle) {
        val grade = ColorGradeConfig.forOpticalStyle(style)
        _uiState.update {
            it.copy(
                activeStyle = style,
                activeLutName = if (style == OpticalLensStyle.NONE) "" else style.label,
                colorGrade = grade.copy(
                    watermarkEnabled = settings.value.watermarkEnabled,
                    dateStampEnabled = settings.value.dateStampEnabled
                )
            )
        }
    }

    fun toggleLutStrip() {
        _uiState.update { it.copy(showLutStrip = !it.showLutStrip) }
    }

    fun applyQuickLook(look: ColorGradeConfig) {
        activeCubeLut = null
        _uiState.update {
            it.copy(
                colorGrade = look.copy(
                    watermarkEnabled = settings.value.watermarkEnabled,
                    dateStampEnabled = settings.value.dateStampEnabled
                ),
                activeLutName = if (look.name == "Natural") "" else look.name,
                statusMessage = "LUT: ${look.name}"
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
                activeLutName = preset.name,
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
        val trimmed = rawJson.trim()
        val parsed = if (trimmed.startsWith("<")) {
            XmpPresetParser.parse(trimmed)
        } else {
            ColorGradeConfig.fromJson(trimmed)
        }
        parsed
            .onSuccess { preset ->
                viewModelScope.launch {
                    settingsRepository.saveUserPreset(preset)
                    _uiState.update {
                        it.copy(
                            colorGrade = preset,
                            activeLutName = preset.name,
                            statusMessage = "Imported preset: ${preset.name}"
                        )
                    }
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Invalid preset: ${err.message}") }
            }
    }

    fun importCubeLutFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                        ?: error("Unable to read file")
                    if (text.contains("crs:") || text.trimStart().startsWith("<x:xmpmeta") || text.trimStart().startsWith("<rdf:")) {
                        val xmpPreset = XmpPresetParser.parse(text).getOrThrow()
                        Pair<CubeLut3D?, ColorGradeConfig?>(null, xmpPreset)
                    } else {
                        val lut = CubeLutParser.parse(text).getOrThrow()
                        Pair<CubeLut3D?, ColorGradeConfig?>(lut, null)
                    }
                }
            }
            result.onSuccess { (lut, xmpPreset) ->
                if (xmpPreset != null) {
                    activeCubeLut = null
                    settingsRepository.saveUserPreset(xmpPreset)
                    _uiState.update {
                        it.copy(
                            colorGrade = xmpPreset,
                            activeLutName = xmpPreset.name,
                            statusMessage = "Loaded XMP Preset: ${xmpPreset.name}"
                        )
                    }
                } else if (lut != null) {
                    activeCubeLut = lut
                    _uiState.update {
                        it.copy(
                            activeLutName = lut.title,
                            colorGrade = it.colorGrade.copy(lutName = lut.title, lutIntensity = 1f),
                            statusMessage = "Loaded ${lut.size}³ LUT: ${lut.title}"
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Import failed: ${err.message}") }
            }
        }
    }

    fun exportMasterLut() {
        viewModelScope.launch {
            val grade = _uiState.value.colorGrade
            val lut = withContext(Dispatchers.Default) {
                CubeLutParser.generateProcedural(title = grade.name, size = 17) { r, g, b ->
                    val expMult = Math.pow(2.0, grade.exposureEv.toDouble()).toFloat()
                    val nr = (r * expMult * (1f + grade.temperature * 0.18f)).coerceIn(0f, 1f)
                    val ng = (g * expMult * (1f - grade.tint * 0.10f)).coerceIn(0f, 1f)
                    val nb = (b * expMult * (1f - grade.temperature * 0.18f)).coerceIn(0f, 1f)
                    Triple(nr, ng, nb)
                }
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

    fun reportError(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    /**
     * Executes the active photo or video capture pipeline off the main thread.
     */
    fun triggerCapture(hasAudioPermission: Boolean) {
        val mode = _uiState.value.activeMode
        if (mode.isVideo) {
            if (settings.value.thermalGuardEnabled && runCatching { capabilityProber.isThermallyThrottled() }.getOrDefault(false)) {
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
                    val aiFactor = settings.value.aiUpscaleFactor
                    if (aiFactor > 1) {
                        viewModelScope.launch {
                            _uiState.update { it.copy(isCapturing = true, captureProgressLabel = "AI ${aiFactor}× Video Upscaling...") }
                            val res = VideoAiUpscaler.upscaleVideoUri(context, uri, aiFactor) { step ->
                                _uiState.update { it.copy(captureProgressLabel = step) }
                            }
                            _uiState.update {
                                it.copy(
                                    isCapturing = false,
                                    captureProgressLabel = null,
                                    lastCapturedUri = res.outputUri,
                                    statusMessage = if (res.upscaled) {
                                        "AI ${aiFactor}× Video saved (${res.outputWidth}×${res.outputHeight})"
                                    } else {
                                        "Video saved to DCIM/BindasCam"
                                    }
                                )
                            }
                        }
                    } else {
                        _uiState.update { it.copy(lastCapturedUri = uri, statusMessage = "Video saved to DCIM/BindasCam") }
                    }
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
                // AGC-style countdown overlay
                val timer = _uiState.value.timerSeconds
                if (timer > 0) {
                    for (sec in timer downTo 1) {
                        _uiState.update { it.copy(countdownRemaining = sec, captureProgressLabel = "Timer: ${sec}s") }
                        delay(1000)
                    }
                    _uiState.update { it.copy(countdownRemaining = 0) }
                }

                val activeSettings = settings.value
                val grade = _uiState.value.colorGrade.copy(
                    watermarkEnabled = activeSettings.watermarkEnabled,
                    dateStampEnabled = activeSettings.dateStampEnabled
                )

                val finalBitmap: Bitmap = when (mode) {
                    is CaptureMode.Portrait -> {
                        _uiState.update { it.copy(captureProgressLabel = "Refining hair matte & optical bokeh...") }
                        val raw = cameraEngine.captureBitmap()
                        withContext(Dispatchers.Default) {
                            val (portraitBmp, depthBmp) = PortraitMattingEngine.renderHairPrecisionPortrait(
                                source = raw,
                                apertureFStop = mode.apertureFStop,
                                relightRig = mode.relightRig
                            )
                            if (mode.saveDepthSidecar) {
                                mediaStoreRepository.saveDepthSidecarPng(depthBmp, "PORTRAIT")
                            }
                            ComputationalPhotoPipeline.applyColorGrade(portraitBmp, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.Night -> {
                        val frames = captureMultiFrames(mode.frameCount.coerceIn(2, 6), "Night frame")
                        _uiState.update { it.copy(captureProgressLabel = "Aligning & denoising...") }
                        withContext(Dispatchers.Default) {
                            val fused = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.MEDIAN, nightHighlightRolloff = true)
                            ComputationalPhotoPipeline.applyColorGrade(fused, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.Astro -> {
                        val frames = captureMultiFrames(mode.totalFrames.coerceIn(3, 8), "Astro star frame", delayMs = 350L)
                        _uiState.update { it.copy(captureProgressLabel = "Stacking starfield...") }
                        withContext(Dispatchers.Default) {
                            val stacked = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, mode.stackMode, nightHighlightRolloff = true)
                            ComputationalPhotoPipeline.applyColorGrade(stacked, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.Macro -> {
                        val frames = captureMultiFrames(mode.stackFrames.coerceIn(2, 5), "Macro focus slice", delayMs = 150L)
                        _uiState.update { it.copy(captureProgressLabel = "Focus stacking...") }
                        withContext(Dispatchers.Default) {
                            val sharp = ComputationalPhotoPipeline.focusStackFrames(frames)
                            ComputationalPhotoPipeline.applyColorGrade(sharp, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.Panorama -> {
                        val frames = captureMultiFrames(3, "Pano strip", delayMs = 450L)
                        _uiState.update { it.copy(captureProgressLabel = "Blending panorama...") }
                        withContext(Dispatchers.Default) {
                            val pano = ComputationalPhotoPipeline.stitchHorizontalPanorama(frames)
                            ComputationalPhotoPipeline.applyColorGrade(pano, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.TiltShift -> {
                        _uiState.update { it.copy(captureProgressLabel = "Rendering tilt-shift...") }
                        val raw = cameraEngine.captureBitmap()
                        withContext(Dispatchers.Default) {
                            val ts = ComputationalPhotoPipeline.applyTiltShift(raw, mode.planeCenterY, mode.planeWidth)
                            ComputationalPhotoPipeline.applyColorGrade(ts, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.HdrFusion -> {
                        val frames = captureMultiFrames(3, "HDR+ frame")
                        _uiState.update { it.copy(captureProgressLabel = "Merging HDR+...") }
                        withContext(Dispatchers.Default) {
                            val merged = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.MEDIAN, nightHighlightRolloff = true)
                            ComputationalPhotoPipeline.applyColorGrade(merged, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    is CaptureMode.LongExposure -> {
                        val frames = captureMultiFrames(4, "Light trail frame", delayMs = 300L)
                        withContext(Dispatchers.Default) {
                            val stacked = ComputationalPhotoPipeline.fuseMultiFrameStack(frames, AstroStackMode.LIGHTEN, nightHighlightRolloff = false)
                            ComputationalPhotoPipeline.applyColorGrade(stacked, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }

                    else -> {
                        _uiState.update { it.copy(captureProgressLabel = "Processing...") }
                        val raw = cameraEngine.captureBitmap()
                        withContext(Dispatchers.Default) {
                            ComputationalPhotoPipeline.applyColorGrade(raw, grade, activeCubeLut, DeviceMarketNames.resolveMarketName())
                        }
                    }
                }

                val aiFactor = activeSettings.aiUpscaleFactor
                val outputBitmap = if (aiFactor > 1) {
                    OnDeviceAiUpscaler.upscalePhoto(finalBitmap, aiFactor) { step ->
                        _uiState.update { it.copy(captureProgressLabel = step) }
                    }
                } else {
                    finalBitmap
                }
                val recipe = if (activeSettings.saveEditRecipeSidecar) grade else null
                val outDims = "${outputBitmap.width}×${outputBitmap.height}"
                withContext(Dispatchers.IO) {
                    mediaStoreRepository.saveJpegPhoto(outputBitmap, mode.id, recipe)
                }
                    .onSuccess { uri ->
                        _uiState.update {
                            it.copy(
                                lastCapturedUri = uri,
                                statusMessage = if (aiFactor > 1) "${mode.label} AI ${aiFactor}× saved ($outDims)" else "${mode.label} saved ($outDims)"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(statusMessage = "Save failed: ${err.message}") }
                    }
            } catch (t: Throwable) {
                _uiState.update { it.copy(statusMessage = "Capture failed: ${t.message}") }
            } finally {
                _uiState.update { it.copy(isCapturing = false, countdownRemaining = 0, captureProgressLabel = null) }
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
