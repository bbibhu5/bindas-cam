package com.bindascam.ui.screens

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import androidx.camera.view.PreviewView
import com.bindascam.domain.model.ColorGradeConfig
import kotlin.math.abs
import kotlin.math.pow

/**
 * Applies Bindas Cam's active [ColorGradeConfig] (LUT / Leica / Hasselblad / Sony / AGC looks
 * and Studio Color Grading sliders) LIVE onto the CameraX [PreviewView] at 60fps via GPU
 * [RenderEffect] (Android 12+ / API 31+), so every look and slider change is immediately visible
 * in the viewfinder before tapping the shutter.
 */
object LiveViewfinderEffect {

    fun isNeutral(grade: ColorGradeConfig): Boolean {
        return abs(grade.exposureEv) < 0.01f &&
            abs(grade.contrast) < 0.01f &&
            abs(grade.temperature) < 0.01f &&
            abs(grade.tint) < 0.01f &&
            abs(grade.saturation) < 0.01f &&
            abs(grade.vibrance) < 0.01f &&
            abs(grade.highlights) < 0.01f &&
            abs(grade.shadows) < 0.01f &&
            abs(grade.splitHighlightSat) < 0.01f &&
            abs(grade.splitShadowSat) < 0.01f
    }

    fun applyToPreviewView(previewView: PreviewView, grade: ColorGradeConfig) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (isNeutral(grade)) {
            previewView.setRenderEffect(null)
            return
        }
        val matrix = buildColorMatrix(grade)
        val filter = ColorMatrixColorFilter(matrix)
        previewView.setRenderEffect(RenderEffect.createColorFilterEffect(filter))
    }

    fun buildColorMatrix(grade: ColorGradeConfig): ColorMatrix {
        val combined = ColorMatrix()

        // 1. Saturation + Vibrance (including full -1.0 B&W monochrome like Leica Q3 B&W!)
        val sat = (1f + grade.saturation + grade.vibrance * 0.45f).coerceIn(0f, 2.2f)
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        combined.postConcat(satMatrix)

        // 2. Exposure + Contrast + Temperature + Tint + Highlights/Shadows lift
        val expScale = 2.0.pow((grade.exposureEv * 0.65).toDouble()).toFloat().coerceIn(0.35f, 2.4f)
        val contrastScale = (1f + grade.contrast * 0.65f).coerceIn(0.45f, 1.85f)
        val baseScale = expScale * contrastScale
        val contrastOffset = 128f * (1f - contrastScale) + (grade.shadows * 18f) + (grade.blacks * 14f) + (grade.highlights * 8f)

        val rGain = (1f + grade.temperature * 0.22f + grade.tint * 0.10f + grade.splitHighlightSat * 0.12f).coerceIn(0.5f, 1.6f)
        val gGain = (1f - grade.tint * 0.14f).coerceIn(0.5f, 1.6f)
        val bGain = (1f - grade.temperature * 0.22f + grade.tint * 0.10f + grade.splitShadowSat * 0.10f).coerceIn(0.5f, 1.6f)

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                baseScale * rGain, 0f, 0f, 0f, contrastOffset,
                0f, baseScale * gGain, 0f, 0f, contrastOffset,
                0f, 0f, baseScale * bGain, 0f, contrastOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        combined.postConcat(toneMatrix)
        return combined
    }
}
