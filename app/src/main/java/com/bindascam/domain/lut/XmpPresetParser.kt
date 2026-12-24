package com.bindascam.domain.lut

import com.bindascam.domain.model.ColorGradeConfig

/**
 * AGC Camera-inspired Adobe Lightroom / Camera Raw (.xmp) preset parser.
 * Parses `crs:*` attributes (Exposure2012, Contrast2012, Highlights2012, Shadows2012,
 * Whites2012, Blacks2012, Temperature, Tint, Vibrance, Saturation, PostCropVignetteAmount,
 * GrainAmount, PresetName) into Bindas Cam's non-destructive [ColorGradeConfig].
 */
object XmpPresetParser {

    fun parse(xmpText: String, fallbackName: String = "Imported XMP"): Result<ColorGradeConfig> = runCatching {
        fun attr(key: String): String? {
            val regex = Regex("""crs:$key\s*=\s*"([^"]*)"""")
            return regex.find(xmpText)?.groupValues?.getOrNull(1)
        }
        fun num(key: String, default: Float = 0f): Float =
            attr(key)?.trim()?.removePrefix("+")?.toFloatOrNull() ?: default

        val name = attr("PresetName")?.takeIf { it.isNotBlank() } ?: fallbackName
        val exposure = num("Exposure2012", 0f).coerceIn(-3f, 3f)
        val contrast = (num("Contrast2012", 0f) / 100f).coerceIn(-1f, 1f)
        val highlights = (num("Highlights2012", 0f) / 100f).coerceIn(-1f, 1f)
        val shadows = (num("Shadows2012", 0f) / 100f).coerceIn(-1f, 1f)
        val whites = (num("Whites2012", 0f) / 100f).coerceIn(-1f, 1f)
        val blacks = (num("Blacks2012", 0f) / 100f).coerceIn(-1f, 1f)
        val tempRaw = attr("Temperature")?.toFloatOrNull()
        val temperature = if (tempRaw != null) {
            if (tempRaw > 100f) ((tempRaw - 5500f) / 3500f).coerceIn(-1f, 1f)
            else (tempRaw / 100f).coerceIn(-1f, 1f)
        } else 0f
        val tint = (num("Tint", 0f) / 100f).coerceIn(-1f, 1f)
        val vibrance = (num("Vibrance", 0f) / 100f).coerceIn(-1f, 1f)
        val saturation = (num("Saturation", 0f) / 100f).coerceIn(-1f, 1f)
        val vignette = (kotlin.math.abs(num("PostCropVignetteAmount", 0f)) / 100f).coerceIn(0f, 1f)
        val grain = (num("GrainAmount", 0f) / 100f).coerceIn(0f, 1f)

        ColorGradeConfig(
            name = name,
            exposureEv = exposure,
            contrast = contrast,
            highlights = highlights,
            shadows = shadows,
            whites = whites,
            blacks = blacks,
            temperature = temperature,
            tint = tint,
            vibrance = vibrance,
            saturation = saturation,
            vignetteAmount = vignette,
            grainAmount = grain,
            lutName = name
        )
    }

    /** Built-in AGC Camera-inspired quick LUT profiles. */
    val agcQuickLooks: List<ColorGradeConfig> = listOf(
        ColorGradeConfig(id = "agc_natural", name = "Natural"),
        ColorGradeConfig(
            id = "agc_vivid",
            name = "Vivid",
            contrast = 0.18f,
            vibrance = 0.30f,
            saturation = 0.16f,
            highlights = -0.10f,
            shadows = 0.12f,
            lutName = "AGC Vivid"
        ),
        ColorGradeConfig(
            id = "agc_leica_q3_bw",
            name = "Leica Q3 B&W",
            contrast = 0.34f,
            highlights = -0.12f,
            shadows = -0.16f,
            whites = 0.15f,
            blacks = -0.18f,
            saturation = -1.0f,
            grainAmount = 0.22f,
            vignetteAmount = 0.28f,
            lutName = "Leica Q3 B&W"
        ),
        ColorGradeConfig(
            id = "agc_pale_green_orange",
            name = "Pale Teal-Orange",
            contrast = 0.12f,
            highlights = -0.18f,
            shadows = 0.16f,
            temperature = 0.14f,
            tint = -0.12f,
            saturation = -0.12f,
            vibrance = 0.18f,
            splitHighlightHue = 32f,
            splitHighlightSat = 0.22f,
            splitShadowHue = 175f,
            splitShadowSat = 0.24f,
            grainAmount = 0.10f,
            lutName = "Pale Greenish Orange"
        ),
        ColorGradeConfig(
            id = "agc_warm_portrait",
            name = "Warm Portrait",
            exposureEv = 0.25f,
            contrast = 0.14f,
            highlights = -0.25f,
            shadows = 0.28f,
            whites = 0.10f,
            blacks = -0.05f,
            temperature = 0.32f,
            tint = 0.08f,
            vibrance = 0.20f,
            saturation = 0.05f,
            vignetteAmount = 0.22f,
            grainAmount = 0.10f,
            lutName = "Warm Portrait XMP"
        ),
        ColorGradeConfig(
            id = "agc_leica_summilux",
            name = "Leica Summilux",
            contrast = 0.22f,
            highlights = -0.15f,
            shadows = -0.08f,
            temperature = 0.14f,
            splitHighlightHue = 38f,
            splitHighlightSat = 0.14f,
            splitShadowHue = 195f,
            splitShadowSat = 0.18f,
            grainAmount = 0.14f,
            vignetteAmount = 0.26f,
            halationAmount = 0.18f,
            lutName = "Leica Summilux"
        ),
        ColorGradeConfig(
            id = "agc_hasselblad",
            name = "Hasselblad",
            contrast = -0.05f,
            highlights = -0.18f,
            shadows = 0.20f,
            vibrance = 0.18f,
            grainAmount = 0.06f,
            vignetteAmount = 0.10f,
            lutName = "Hasselblad Natural"
        ),
        ColorGradeConfig(
            id = "agc_sony_cinema",
            name = "Sony Cinema",
            contrast = 0.24f,
            highlights = -0.12f,
            shadows = 0.08f,
            vibrance = 0.22f,
            splitHighlightHue = 30f,
            splitHighlightSat = 0.18f,
            splitShadowHue = 205f,
            splitShadowSat = 0.20f,
            vignetteAmount = 0.16f,
            lutName = "Sony Cinema"
        )
    )
}
