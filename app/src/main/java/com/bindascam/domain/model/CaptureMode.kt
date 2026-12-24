package com.bindascam.domain.model

/**
 * Sealed hierarchy representing all photo and video capture modes in Bindas Cam.
 * Every mode shares the unified [com.bindascam.camera.core.CameraEngine] pipeline
 * while specializing capture parameters and post-processing stages.
 */
sealed class CaptureMode(
    val id: String,
    val label: String,
    val isVideo: Boolean,
    val experimental: Boolean = false
) {
    /** Standard computational JPEG / RAW+JPEG photo capture. */
    data object StandardPhoto : CaptureMode("photo", "Photo", isVideo = false)

    /** Depth-aware Portrait mode with adjustable aperture (f/1.4–f/16) and optional studio relighting. */
    data class Portrait(
        val apertureFStop: Float = 2.0f,
        val focusDistanceNorm: Float = 0.35f,
        val relightRig: StudioLightRig = StudioLightRig.NONE,
        val saveDepthSidecar: Boolean = true
    ) : CaptureMode("portrait", "Portrait", isVideo = false)

    /** Optical character simulation (Leica Summilux, Hasselblad Medium Format, Sony Computational). */
    data class LensStyle(
        val style: OpticalLensStyle = OpticalLensStyle.LEICA_SUMMILUX
    ) : CaptureMode("styles", "Styles", isVideo = false)

    /** Full manual Pro mode with ISO, shutter speed, Kelvin WB, MF peaking, RAW+JPEG, and AEB. */
    data class ProManual(
        val iso: Int = 200,
        val shutterNs: Long = 10_000_000L, // 1/100s
        val autoExposure: Boolean = true,
        val whiteBalanceKelvin: Int = 5500,
        val autoWhiteBalance: Boolean = true,
        val manualFocusDistance: Float = 0f,
        val autoFocus: Boolean = true,
        val rawPlusJpeg: Boolean = false,
        val aebFrames: Int = 1 // 1 = off, 3/5/7 = bracket
    ) : CaptureMode("pro", "Pro", isVideo = false)

    /** Multi-frame Night mode with alignment, temporal noise reduction, and highlight rolloff. */
    data class Night(
        val frameCount: Int = 6,
        val tripodMode: Boolean = false
    ) : CaptureMode("night", "Night", isVideo = false)

    /** Astrophotography mode with 500-rule calculator, star stacking, dark-frame subtraction, and intervalometer. */
    data class Astro(
        val focalLengthMmEq: Float = 24f,
        val totalFrames: Int = 12,
        val intervalSeconds: Int = 4,
        val stackMode: AstroStackMode = AstroStackMode.MEDIAN,
        val subtractDarkFrame: Boolean = true
    ) : CaptureMode("astro", "Astro", isVideo = false)

    /** Gyro-assisted Panorama with overlap alignment and seam blending. */
    data class Panorama(
        val gridMode: PanoGridMode = PanoGridMode.FREEFORM,
        val hdrBlend: Boolean = true
    ) : CaptureMode("pano", "Pano", isVideo = false)

    /** Macro mode with multi-frame focus stacking (2–15 frames). */
    data class Macro(
        val stackFrames: Int = 5
    ) : CaptureMode("macro", "Macro", isVideo = false)

    /** Multi-exposure HDR fusion with motion deghosting. */
    data object HdrFusion : CaptureMode("hdr", "HDR+", isVideo = false)

    /** Long exposure / star & light trails accumulator. */
    data class LongExposure(
        val durationSeconds: Int = 4,
        val trailStyle: LongExposureStyle = LongExposureStyle.LIGHT_TRAILS
    ) : CaptureMode("long_exp", "Long Exp", isVideo = false)

    /** Tilt-shift miniature selective-plane blur simulation. */
    data class TiltShift(
        val planeCenterY: Float = 0.5f,
        val planeWidth: Float = 0.22f
    ) : CaptureMode("tilt_shift", "Tilt-Shift", isVideo = false)

    /** High-speed burst + 3s live motion clip. */
    data object BurstLive : CaptureMode("burst", "Burst", isVideo = false)

    /** Standard video (1080p/4K, 24/30/60fps, HDR/HLG, high-bitrate). */
    data class StandardVideo(
        val resolution: VideoResolution = VideoResolution.UHD_4K,
        val fps: Int = 30,
        val hdr10Bit: Boolean = false,
        val highBitrateProResLike: Boolean = false
    ) : CaptureMode("video", "Video", isVideo = true)

    /** High-speed Slow Motion (120/240fps) with speed ramp and bounce option. */
    data class SlowMotion(
        val targetFps: Int = 120,
        val bounceMode: Boolean = false
    ) : CaptureMode("slowmo", "Slow-Mo", isVideo = true)

    /** Time-lapse / Hyperlapse with configurable interval and day-to-night ramp. */
    data class TimeLapse(
        val intervalSeconds: Float = 2.0f,
        val gpsHyperlapseSmoothing: Boolean = false
    ) : CaptureMode("timelapse", "Time-Lapse", isVideo = true)

    /** Cinema 24fps mode with 2.39:1 letterbox, Log LUT profile, and manual lock. */
    data class Cinema(
        val logProfile: CinemaLogProfile = CinemaLogProfile.S_LOG3,
        val aspect239: Boolean = true,
        val fps: Int = 24
    ) : CaptureMode("cinema", "Cinema", isVideo = true)

    /** Experimental dual-cam PiP / chroma-key / webcam modes. */
    data class DualCam(val splitScreen: Boolean = true) : CaptureMode("dual_cam", "Dual Cam", isVideo = true, experimental = true)
    data object ChromaKey : CaptureMode("chroma_key", "Green Screen", isVideo = true, experimental = true)
    data object Webcam : CaptureMode("webcam", "Webcam", isVideo = true, experimental = true)

    companion object {
        /** Primary modes displayed in the bottom carousel (lazy to avoid JVM sealed-class <clinit> cycle). */
        val carouselModes: List<CaptureMode> by lazy {
            listOf(
                StandardPhoto,
                Portrait(),
                LensStyle(),
                Night(),
                Astro(),
                Panorama(),
                Macro(),
                ProManual(),
                StandardVideo(),
                SlowMotion(),
                TimeLapse(),
                Cinema(),
                HdrFusion,
                LongExposure(),
                TiltShift(),
                BurstLive,
                DualCam(),
                ChromaKey,
                Webcam
            )
        }
    }
}

enum class OpticalLensStyle(val label: String, val subtitle: String) {
    NONE("Natural", "Sensor default"),
    LEICA_SUMMILUX("Leica", "Summilux warm highlights & cyan shadows"),
    HASSELBLAD_NATURAL("Hasselblad", "Medium-format rich greens & wide latitude"),
    SONY_COMPUTATIONAL("Sony", "Punchy teal-orange crisp detail")
}

enum class StudioLightRig(val label: String) {
    NONE("Off"),
    REMBRANDT("Rembrandt"),
    BUTTERFLY("Butterfly"),
    CLAMSHELL("Clamshell"),
    RIM("Rim Light")
}

enum class AstroStackMode(val label: String) {
    MEDIAN("Median Noise Reduction"),
    LIGHTEN("Lighten Star Trails")
}

enum class PanoGridMode(val label: String) {
    FREEFORM("Freeform Strip"),
    GRID_3X3("3×3 Matrix"),
    GRID_4X4("4×4 Matrix")
}

enum class LongExposureStyle(val label: String) {
    LIGHT_TRAILS("Light / Traffic Trails"),
    SILKY_WATER("Silky Water / Motion"),
    STAR_TRAILS("Star Trails")
}

enum class VideoResolution(val label: String, val width: Int, val height: Int) {
    FHD_1080P("1080p", 1920, 1080),
    UHD_4K("4K", 3840, 2160)
}

enum class CinemaLogProfile(val label: String) {
    REC_709("Rec.709"),
    S_LOG3("S-Log3"),
    V_LOG("V-Log"),
    D_LOG("D-Log")
}

enum class FlashMode(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

enum class GridOverlayMode(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN_RATIO("Golden"),
    DIAGONAL("Diagonal")
}
