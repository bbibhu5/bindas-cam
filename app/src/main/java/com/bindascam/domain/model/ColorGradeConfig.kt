package com.bindascam.domain.model

import org.json.JSONObject
import java.util.UUID

/**
 * Studio-grade non-destructive color grading & optical character recipe.
 * Serializable to/from JSON so presets can be saved, shared, and re-rendered offline.
 */
data class ColorGradeConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Natural",
    val exposureEv: Float = 0f,         // -3.0 .. +3.0
    val contrast: Float = 0f,           // -1.0 .. +1.0
    val highlights: Float = 0f,         // -1.0 .. +1.0
    val shadows: Float = 0f,            // -1.0 .. +1.0
    val whites: Float = 0f,             // -1.0 .. +1.0
    val blacks: Float = 0f,             // -1.0 .. +1.0
    val temperature: Float = 0f,        // -1.0 (cool) .. +1.0 (warm)
    val tint: Float = 0f,               // -1.0 (green) .. +1.0 (magenta)
    val vibrance: Float = 0f,           // -1.0 .. +1.0
    val saturation: Float = 0f,         // -1.0 .. +1.0
    val liftR: Float = 0f,
    val liftG: Float = 0f,
    val liftB: Float = 0f,
    val gammaR: Float = 0f,
    val gammaG: Float = 0f,
    val gammaB: Float = 0f,
    val gainR: Float = 0f,
    val gainG: Float = 0f,
    val gainB: Float = 0f,
    val splitHighlightHue: Float = 40f, // 0..360 deg
    val splitHighlightSat: Float = 0f,  // 0..1
    val splitShadowHue: Float = 200f,   // 0..360 deg
    val splitShadowSat: Float = 0f,     // 0..1
    val grainAmount: Float = 0f,        // 0..1
    val vignetteAmount: Float = 0f,     // 0..1
    val halationAmount: Float = 0f,     // 0..1
    val chromaticAberration: Float = 0f,// 0..1
    val lutName: String = "",
    val lutIntensity: Float = 1f,
    val watermarkEnabled: Boolean = false,
    val dateStampEnabled: Boolean = false
) {
    /** Serializes this grading recipe to portable JSON for preset sharing or sidecar export. */
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("exposureEv", exposureEv.toDouble())
        put("contrast", contrast.toDouble())
        put("highlights", highlights.toDouble())
        put("shadows", shadows.toDouble())
        put("whites", whites.toDouble())
        put("blacks", blacks.toDouble())
        put("temperature", temperature.toDouble())
        put("tint", tint.toDouble())
        put("vibrance", vibrance.toDouble())
        put("saturation", saturation.toDouble())
        put("liftR", liftR.toDouble())
        put("liftG", liftG.toDouble())
        put("liftB", liftB.toDouble())
        put("gammaR", gammaR.toDouble())
        put("gammaG", gammaG.toDouble())
        put("gammaB", gammaB.toDouble())
        put("gainR", gainR.toDouble())
        put("gainG", gainG.toDouble())
        put("gainB", gainB.toDouble())
        put("splitHighlightHue", splitHighlightHue.toDouble())
        put("splitHighlightSat", splitHighlightSat.toDouble())
        put("splitShadowHue", splitShadowHue.toDouble())
        put("splitShadowSat", splitShadowSat.toDouble())
        put("grainAmount", grainAmount.toDouble())
        put("vignetteAmount", vignetteAmount.toDouble())
        put("halationAmount", halationAmount.toDouble())
        put("chromaticAberration", chromaticAberration.toDouble())
        put("lutName", lutName)
        put("lutIntensity", lutIntensity.toDouble())
        put("watermarkEnabled", watermarkEnabled)
        put("dateStampEnabled", dateStampEnabled)
    }.toString(2)

    companion object {
        /** Parses a JSON preset string into a [ColorGradeConfig]. */
        fun fromJson(raw: String): Result<ColorGradeConfig> = runCatching {
            val o = JSONObject(raw)
            ColorGradeConfig(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", "Imported Preset"),
                exposureEv = o.optDouble("exposureEv", 0.0).toFloat(),
                contrast = o.optDouble("contrast", 0.0).toFloat(),
                highlights = o.optDouble("highlights", 0.0).toFloat(),
                shadows = o.optDouble("shadows", 0.0).toFloat(),
                whites = o.optDouble("whites", 0.0).toFloat(),
                blacks = o.optDouble("blacks", 0.0).toFloat(),
                temperature = o.optDouble("temperature", 0.0).toFloat(),
                tint = o.optDouble("tint", 0.0).toFloat(),
                vibrance = o.optDouble("vibrance", 0.0).toFloat(),
                saturation = o.optDouble("saturation", 0.0).toFloat(),
                liftR = o.optDouble("liftR", 0.0).toFloat(),
                liftG = o.optDouble("liftG", 0.0).toFloat(),
                liftB = o.optDouble("liftB", 0.0).toFloat(),
                gammaR = o.optDouble("gammaR", 0.0).toFloat(),
                gammaG = o.optDouble("gammaG", 0.0).toFloat(),
                gammaB = o.optDouble("gammaB", 0.0).toFloat(),
                gainR = o.optDouble("gainR", 0.0).toFloat(),
                gainG = o.optDouble("gainG", 0.0).toFloat(),
                gainB = o.optDouble("gainB", 0.0).toFloat(),
                splitHighlightHue = o.optDouble("splitHighlightHue", 40.0).toFloat(),
                splitHighlightSat = o.optDouble("splitHighlightSat", 0.0).toFloat(),
                splitShadowHue = o.optDouble("splitShadowHue", 200.0).toFloat(),
                splitShadowSat = o.optDouble("splitShadowSat", 0.0).toFloat(),
                grainAmount = o.optDouble("grainAmount", 0.0).toFloat(),
                vignetteAmount = o.optDouble("vignetteAmount", 0.0).toFloat(),
                halationAmount = o.optDouble("halationAmount", 0.0).toFloat(),
                chromaticAberration = o.optDouble("chromaticAberration", 0.0).toFloat(),
                lutName = o.optString("lutName", ""),
                lutIntensity = o.optDouble("lutIntensity", 1.0).toFloat(),
                watermarkEnabled = o.optBoolean("watermarkEnabled", false),
                dateStampEnabled = o.optBoolean("dateStampEnabled", false)
            )
        }

        /** Classic Leica Summilux character: warm highlights, deep shadows, cyan split-tone, soft halation. */
        val LEICA_SUMMILUX = ColorGradeConfig(
            id = "builtin_leica",
            name = "Leica Summilux",
            contrast = 0.22f,
            highlights = -0.10f,
            shadows = -0.18f,
            blacks = -0.12f,
            temperature = 0.14f,
            vibrance = 0.10f,
            splitHighlightHue = 42f,
            splitHighlightSat = 0.18f,
            splitShadowHue = 195f,
            splitShadowSat = 0.16f,
            grainAmount = 0.16f,
            vignetteAmount = 0.26f,
            halationAmount = 0.20f,
            chromaticAberration = 0.06f,
            lutName = "Leica Summilux"
        )

        /** Hasselblad medium-format look: gentle S-curve, rich greens & blues, natural skin, wide latitude. */
        val HASSELBLAD_NATURAL = ColorGradeConfig(
            id = "builtin_hasselblad",
            name = "Hasselblad Natural",
            contrast = 0.06f,
            highlights = -0.18f,
            shadows = 0.16f,
            whites = 0.08f,
            temperature = -0.02f,
            tint = -0.04f,
            vibrance = 0.22f,
            saturation = 0.05f,
            gammaG = 0.03f,
            gainB = 0.04f,
            grainAmount = 0.06f,
            vignetteAmount = 0.10f,
            lutName = "Hasselblad Natural"
        )

        /** Sony modern computational look: punchy contrast, subtle teal-orange, crisp detail. */
        val SONY_COMPUTATIONAL = ColorGradeConfig(
            id = "builtin_sony",
            name = "Sony Cinema",
            contrast = 0.26f,
            highlights = -0.05f,
            shadows = 0.08f,
            whites = 0.14f,
            temperature = 0.05f,
            vibrance = 0.20f,
            saturation = 0.12f,
            splitHighlightHue = 32f,
            splitHighlightSat = 0.22f,
            splitShadowHue = 205f,
            splitShadowSat = 0.22f,
            vignetteAmount = 0.14f,
            lutName = "Sony Cinema"
        )

        val KODAK_PORTRA_400 = ColorGradeConfig(
            id = "builtin_portra",
            name = "Portra 400",
            exposureEv = 0.15f,
            contrast = -0.05f,
            highlights = -0.15f,
            shadows = 0.18f,
            temperature = 0.18f,
            tint = 0.06f,
            vibrance = 0.12f,
            grainAmount = 0.22f,
            vignetteAmount = 0.12f,
            halationAmount = 0.14f
        )

        val MONOCHROME_TRIX = ColorGradeConfig(
            id = "builtin_trix",
            name = "Monochrome 400",
            contrast = 0.34f,
            highlights = 0.10f,
            shadows = -0.22f,
            blacks = -0.18f,
            saturation = -1.0f,
            grainAmount = 0.32f,
            vignetteAmount = 0.28f
        )

        val builtinPresets: List<ColorGradeConfig> = listOf(
            ColorGradeConfig(id = "builtin_natural", name = "Natural"),
            LEICA_SUMMILUX,
            HASSELBLAD_NATURAL,
            SONY_COMPUTATIONAL,
            KODAK_PORTRA_400,
            MONOCHROME_TRIX
        )

        fun forOpticalStyle(style: OpticalLensStyle): ColorGradeConfig = when (style) {
            OpticalLensStyle.NONE -> ColorGradeConfig(id = "builtin_natural", name = "Natural")
            OpticalLensStyle.LEICA_SUMMILUX -> LEICA_SUMMILUX
            OpticalLensStyle.HASSELBLAD_NATURAL -> HASSELBLAD_NATURAL
            OpticalLensStyle.SONY_COMPUTATIONAL -> SONY_COMPUTATIONAL
        }
    }
}
