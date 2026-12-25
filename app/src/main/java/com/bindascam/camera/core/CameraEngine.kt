package com.bindascam.camera.core

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.bindascam.domain.model.FlashMode
import com.bindascam.domain.model.VideoResolution
import com.bindascam.domain.processing.LiveScopeAnalyzer
import com.bindascam.domain.processing.LiveScopeTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Unified CameraX + Camera2 Interop capture engine.
 * Handles front/back camera binding, Preview, ImageCapture, ImageAnalysis (live scopes),
 * VideoCapture, manual Camera2 controls (ISO, shutter, focus distance), zoom, flash, and tap-to-focus.
 */
class CameraEngine(
    private val context: Context
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    private val _scopeTelemetry = MutableStateFlow(LiveScopeTelemetry())
    val scopeTelemetry: StateFlow<LiveScopeTelemetry> = _scopeTelemetry

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private val _zoomRatio = MutableStateFlow(1.0f)
    val zoomRatio: StateFlow<Float> = _zoomRatio

    private var lastScopeTsMs = 0L

    /**
     * Binds CameraX Preview, ImageCapture, ImageAnalysis (for live histogram/peaking), and
     * VideoCapture (when [enableVideo] is true) to [lifecycleOwner] and [previewView].
     */
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean,
        enableVideo: Boolean,
        videoResolution: VideoResolution = VideoResolution.UHD_4K,
        flashMode: FlashMode = FlashMode.OFF,
        onError: (String) -> Unit = {}
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider
                provider.unbindAll()

                val preferred = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val selector = when {
                    runCatching { provider.hasCamera(preferred) }.getOrDefault(false) -> preferred
                    runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) -> CameraSelector.DEFAULT_BACK_CAMERA
                    else -> CameraSelector.DEFAULT_FRONT_CAMERA
                }

                val ratioStrategy = if (enableVideo) {
                    AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                } else {
                    AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                }
                val resSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(ratioStrategy)
                    .build()

                val preview = Preview.Builder()
                    .setResolutionSelector(resSelector)
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                val imgCap = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setResolutionSelector(resSelector)
                    .setFlashMode(toCameraXFlash(flashMode))
                    .build()
                imageCapture = imgCap

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    analyzeFrame(proxy)
                }

                val boundCamera = if (enableVideo) {
                    val quality = if (videoResolution == VideoResolution.UHD_4K) Quality.UHD else Quality.FHD
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(quality))
                        .build()
                    val vidCap = VideoCapture.withOutput(recorder)
                    videoCapture = vidCap
                    // Bind Preview + VideoCapture (and Analysis if supported) gracefully
                    runCatching {
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap, analysis)
                    }.getOrElse {
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap)
                    }
                } else {
                    videoCapture = null
                    runCatching {
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap, analysis)
                    }.getOrElse {
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                    }
                }

                camera = boundCamera
                boundCamera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)
                _zoomRatio.value = boundCamera.cameraInfo.zoomState.value?.zoomRatio ?: 1.0f
            }.onFailure { err ->
                val cae = (err as? CameraAccessException) ?: (err.cause as? CameraAccessException)
                onError(if (cae != null) DeviceMarketNames.describeHalError(cae) else "Camera bind failed: ${err.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    /** Updates camera zoom ratio clamped safely to hardware min/max zoom. */
    fun setZoomRatio(ratio: Float) {
        val cam = camera ?: return
        val state = cam.cameraInfo.zoomState.value
        val clamped = ratio.coerceIn(state?.minZoomRatio ?: 1f, state?.maxZoomRatio ?: 10f)
        cam.cameraControl.setZoomRatio(clamped)
        _zoomRatio.value = clamped
    }

    /** Sets exposure compensation index scaled from EV (-3..+3). */
    fun setExposureEv(ev: Float) {
        val cam = camera ?: return
        val expState = cam.cameraInfo.exposureState
        if (!expState.isExposureCompensationSupported) return
        val step = expState.exposureCompensationStep.toFloat().takeIf { it > 0f } ?: 0.33f
        val idx = (ev / step).toInt().coerceIn(
            expState.exposureCompensationRange.lower,
            expState.exposureCompensationRange.upper
        )
        cam.cameraControl.setExposureCompensationIndex(idx)
    }

    /** Updates flash/torch state dynamically without rebinding the camera. */
    fun setFlashMode(mode: FlashMode) {
        imageCapture?.flashMode = toCameraXFlash(mode)
        camera?.cameraControl?.enableTorch(mode == FlashMode.TORCH)
    }

    /** Performs tap-to-focus & metering at normalized viewfinder coordinates, with optional AF/AE lock. */
    fun focusAt(previewView: PreviewView, x: Float, y: Float, lockAeAf: Boolean = false) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val builder = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
        if (lockAeAf) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(3, TimeUnit.SECONDS)
        }
        cam.cameraControl.startFocusAndMetering(builder.build())
    }

    /**
     * Applies manual Camera2 ISO, shutter speed, and focus distance via Camera2CameraControl.
     * Gracefully falls back to auto when [autoExposure] or [autoFocus] is enabled.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun applyManualCamera2Controls(
        autoExposure: Boolean,
        iso: Int,
        shutterNs: Long,
        autoFocus: Boolean,
        focusDistance: Float
    ) {
        val cam = camera ?: return
        runCatching {
            val c2 = Camera2CameraControl.from(cam.cameraControl)
            val opts = CaptureRequestOptions.Builder().apply {
                if (autoExposure) {
                    setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                } else {
                    setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                    setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.coerceIn(50, 12800))
                    setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs.coerceIn(125_000L, 30_000_000_000L))
                }
                if (autoFocus) {
                    setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                } else {
                    setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance.coerceAtLeast(0f))
                }
            }.build()
            c2.setCaptureRequestOptions(opts)
        }
    }

    /**
     * Captures a single full-resolution in-memory [Bitmap] from CameraX [ImageCapture],
     * automatically rotated to upright orientation so computational modes can grade/stack it.
     */
    suspend fun captureBitmap(): Bitmap = suspendCancellableCoroutine { cont ->
        val cap = imageCapture
        if (cap == null) {
            cont.resumeWithException(IllegalStateException("Camera not ready for photo capture"))
            return@suspendCancellableCoroutine
        }
        cap.takePicture(captureExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val bmp = imageProxyToBitmap(image)
                    image.close()
                    if (cont.isActive) cont.resume(bmp)
                } catch (t: Throwable) {
                    image.close()
                    if (cont.isActive) cont.resumeWithException(t)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                if (cont.isActive) cont.resumeWithException(exception)
            }
        })
    }

    /**
     * Starts or stops MP4 video recording via CameraX VideoCapture saved directly to MediaStore.
     */
    @SuppressLint("MissingPermission")
    fun toggleVideoRecording(
        enableAudio: Boolean,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val current = activeRecording
        if (current != null) {
            current.stop()
            activeRecording = null
            _isRecording.value = false
            return
        }

        val vidCap = videoCapture ?: run {
            onError("Switch to a Video mode to record")
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "BINDAS_VID_$stamp.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/BindasCam")
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending = vidCap.output.prepareRecording(context, outputOptions)
        if (enableAudio) {
            pending = pending.withAudioEnabled()
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> _isRecording.value = true
                is VideoRecordEvent.Finalize -> {
                    _isRecording.value = false
                    activeRecording = null
                    if (event.hasError()) {
                        onError("Video error (${event.error})")
                    } else {
                        onSaved(event.outputResults.outputUri)
                    }
                }
            }
        }
    }

    private fun analyzeFrame(proxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastScopeTsMs >= 160L) {
                lastScopeTsMs = now
                val plane = proxy.planes.firstOrNull()
                if (plane != null) {
                    val buf = plane.buffer
                    val bytes = ByteArray(buf.remaining())
                    buf.get(bytes)
                    _scopeTelemetry.value = LiveScopeAnalyzer.analyzeLumaPlane(
                        yBytes = bytes,
                        width = proxy.width,
                        height = proxy.height,
                        rowStride = plane.rowStride
                    )
                }
            }
        } finally {
            proxy.close()
        }
    }

    private fun imageProxyToBitmap(proxy: ImageProxy): Bitmap {
        val buffer = proxy.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("Failed to decode captured JPEG frame")
        val rot = proxy.imageInfo.rotationDegrees
        if (rot == 0) return raw
        val m = Matrix().apply { postRotate(rot.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    private fun toCameraXFlash(mode: FlashMode): Int = when (mode) {
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
        else -> ImageCapture.FLASH_MODE_OFF
    }
}
