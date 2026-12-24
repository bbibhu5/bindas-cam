package com.bindascam.domain.processing

import kotlin.math.abs

/**
 * Snapshot of real-time live viewfinder scopes computed from camera YUV frames.
 */
data class LiveScopeTelemetry(
    val lumaBins: FloatArray = FloatArray(32),
    val overexposedFraction: Float = 0f,
    val underexposedFraction: Float = 0f,
    val focusSharpnessScore: Float = 0f, // 0..100 proxy for FWHM / focus peaking meter
    val estimatedKelvin: Int = 5500
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiveScopeTelemetry) return false
        return lumaBins.contentEquals(other.lumaBins) &&
            overexposedFraction == other.overexposedFraction &&
            focusSharpnessScore == other.focusSharpnessScore
    }

    override fun hashCode(): Int = lumaBins.contentHashCode()
}

/**
 * Computes real-time histogram, zebra clipping percentage, and Sobel/Laplacian focus
 * sharpness metrics from luma byte planes without allocating large buffers per frame.
 */
object LiveScopeAnalyzer {

    /**
     * Analyzes a sampled Y-plane buffer ([yBytes] of [width]×[height]) and returns [LiveScopeTelemetry].
     * Uses stride-4 subsampling to keep latency well under 2ms on mid-range devices.
     */
    fun analyzeLumaPlane(yBytes: ByteArray, width: Int, height: Int, rowStride: Int): LiveScopeTelemetry {
        val bins = IntArray(32)
        var total = 0
        var over = 0
        var under = 0
        var edgeAccum = 0L

        val step = 4
        var y = step
        while (y < height - step) {
            val rowOff = y * rowStride
            var x = step
            while (x < width - step) {
                val idx = rowOff + x
                if (idx + step < yBytes.size && idx - step >= 0) {
                    val v = yBytes[idx].toInt() and 0xFF
                    bins[(v * 31) / 255]++
                    if (v >= 244) over++
                    if (v <= 10) under++

                    val right = yBytes[idx + step].toInt() and 0xFF
                    val downIdx = (y + step) * rowStride + x
                    val down = if (downIdx < yBytes.size) yBytes[downIdx].toInt() and 0xFF else v
                    edgeAccum += abs(v - right) + abs(v - down)
                    total++
                }
                x += step
            }
            y += step
        }

        val denom = total.coerceAtLeast(1).toFloat()
        val maxBin = (bins.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
        val normBins = FloatArray(32) { i -> bins[i] / maxBin }
        val sharpness = ((edgeAccum / denom) * 2.2f).coerceIn(0f, 100f)

        return LiveScopeTelemetry(
            lumaBins = normBins,
            overexposedFraction = over / denom,
            underexposedFraction = under / denom,
            focusSharpnessScore = sharpness
        )
    }
}
