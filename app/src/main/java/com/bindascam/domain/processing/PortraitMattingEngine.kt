package com.bindascam.domain.processing

import android.graphics.Bitmap
import android.graphics.Color
import com.bindascam.domain.model.StudioLightRig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Hair-precision Portrait Matting & Optical Bokeh engine.
 *
 * 4-stage pipeline:
 * 1. Neural Confidence Mask: Google ML Kit SelfieSegmenter (SINGLE_IMAGE_MODE + raw size mask).
 * 2. Guided Image Filter (He et al., O(N)): Uses the full-resolution RGB photo as guidance to snap
 *    the neural matte onto individual hair strands, glasses, ears, and fine clothing edges.
 * 3. Foreground Color Decontamination: Removes background color bleed on semi-transparent hair pixels.
 * 4. Optical Aperture Bokeh + Highlight Bloom + Studio Relighting composite.
 */
object PortraitMattingEngine {

    private val segmenter by lazy {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
        Segmentation.getClient(options)
    }

    /**
     * Generates a hair-refined Portrait photo and matching grayscale alpha/depth sidecar.
     */
    suspend fun renderHairPrecisionPortrait(
        source: Bitmap,
        apertureFStop: Float,
        relightRig: StudioLightRig
    ): Pair<Bitmap, Bitmap> = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height

        // Stage 1: Neural ML Kit float confidence mask [0..1]
        val rawNeuralMask = runMlKitSegmentation(source, w, h)

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        // Extract normalized luminance guidance image I from the full-res RGB photo
        val guideLuma = FloatArray(w * h)
        for (i in srcPixels.indices) {
            val px = srcPixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            guideLuma[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        // Stage 2: Edge-aware Guided Filter refinement (snaps mask to single hair strands & crisp edges)
        val guideRadius = (min(w, h) / 90).coerceIn(6, 22)
        val refinedAlpha = guidedFilter(
            guide = guideLuma,
            input = rawNeuralMask,
            w = w,
            h = h,
            radius = guideRadius,
            eps = 0.0008f
        )

        // Contrast-preserve hair zone while keeping core foreground solid 1.0 and clean background 0.0
        for (i in refinedAlpha.indices) {
            val raw = rawNeuralMask[i]
            val gVal = refinedAlpha[i]
            refinedAlpha[i] = when {
                raw > 0.96f && gVal > 0.85f -> 1.0f
                raw < 0.03f && gVal < 0.12f -> 0.0f
                else -> smoothstep(0.06f, 0.94f, gVal)
            }
        }

        // Stage 3: Foreground color decontamination for semi-transparent hair strands (0.04..0.92)
        val cleanFgPixels = decontaminateHairEdges(srcPixels, refinedAlpha, w, h)

        // Stage 4: Optical Bokeh background (radius scaled by f/1.4..f/16) with specular highlight bloom
        val blurRadius = ((16f - apertureFStop.coerceIn(1.4f, 16f)) / 14.6f * (min(w, h) / 42f))
            .toInt()
            .coerceIn(2, 42)
        val bokehBg = renderOpticalBokehBackground(srcPixels, refinedAlpha, w, h, blurRadius)

        // Composite clean hair-refined foreground over optical bokeh background + Studio Relighting
        val outPixels = IntArray(w * h)
        val depthPixels = IntArray(w * h)
        val halfW = w * 0.5f
        val halfH = h * 0.5f

        for (y in 0 until h) {
            val ny = (y - halfH) / halfH.coerceAtLeast(1f)
            val rowOff = y * w
            for (x in 0 until w) {
                val nx = (x - halfW) / halfW.coerceAtLeast(1f)
                val idx = rowOff + x
                val alpha = refinedAlpha[idx].coerceIn(0f, 1f)

                val fg = cleanFgPixels[idx]
                val bg = bokehBg[idx]

                var fr = ((fg shr 16) and 0xFF).toFloat()
                var fgG = ((fg shr 8) and 0xFF).toFloat()
                var fb = (fg and 0xFF).toFloat()

                // Optional Studio Relighting applied cleanly to the segmented subject only
                if (relightRig != StudioLightRig.NONE && alpha > 0.05f) {
                    val lightGain = when (relightRig) {
                        StudioLightRig.REMBRANDT -> 1f + 0.24f * (1f - hypot((nx - 0.22f).toDouble(), (ny + 0.18f).toDouble()).toFloat().coerceIn(0f, 1f))
                        StudioLightRig.BUTTERFLY -> 1f + 0.22f * (1f - hypot(nx.toDouble(), (ny + 0.28f).toDouble()).toFloat().coerceIn(0f, 1f))
                        StudioLightRig.CLAMSHELL -> 1f + 0.18f * (1f - abs(ny).coerceIn(0f, 1f))
                        StudioLightRig.RIM -> 1f + 0.32f * (1f - abs(alpha - 0.5f) * 2f).coerceIn(0f, 1f)
                        StudioLightRig.NONE -> 1f
                    }
                    fr = (fr * lightGain).coerceIn(0f, 255f)
                    fgG = (fgG * lightGain).coerceIn(0f, 255f)
                    fb = (fb * lightGain).coerceIn(0f, 255f)
                }

                val br = ((bg shr 16) and 0xFF).toFloat()
                val bgG = ((bg shr 8) and 0xFF).toFloat()
                val bb = (bg and 0xFF).toFloat()

                val invA = 1f - alpha
                val r = (fr * alpha + br * invA).toInt().coerceIn(0, 255)
                val g = (fgG * alpha + bgG * invA).toInt().coerceIn(0, 255)
                val b = (fb * alpha + bb * invA).toInt().coerceIn(0, 255)
                outPixels[idx] = Color.rgb(r, g, b)

                val dByte = (alpha * 255f).toInt().coerceIn(0, 255)
                depthPixels[idx] = Color.rgb(dByte, dByte, dByte)
            }
        }

        val portraitBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        portraitBmp.setPixels(outPixels, 0, w, 0, 0, w, h)
        val depthBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        depthBmp.setPixels(depthPixels, 0, w, 0, 0, w, h)
        Pair(portraitBmp, depthBmp)
    }

    /**
     * Runs Google ML Kit SelfieSegmenter offline and bilinearly upsamples the float confidence mask
     * to match the exact [targetW] × [targetH] photo resolution.
     */
    private suspend fun runMlKitSegmentation(source: Bitmap, targetW: Int, targetH: Int): FloatArray {
        val mlResult = runCatching {
            suspendCancellableCoroutine<FloatArray?> { cont ->
                val inputImage = InputImage.fromBitmap(source, 0)
                segmenter.process(inputImage)
                    .addOnSuccessListener { mask ->
                        val mw = mask.width
                        val mh = mask.height
                        val buf: ByteBuffer = mask.buffer
                        buf.rewind()
                        val raw = FloatArray(mw * mh)
                        for (i in raw.indices) {
                            raw[i] = buf.float.coerceIn(0f, 1f)
                        }
                        val upsampled = bilinearUpsample(raw, mw, mh, targetW, targetH)
                        if (cont.isActive) cont.resume(upsampled)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }.getOrNull()

        if (mlResult != null) return mlResult

        // Fallback if ML Kit fails on an exotic device: center-weighted soft portrait prior
        val fallback = FloatArray(targetW * targetH)
        val cx = targetW * 0.5f
        val cy = targetH * 0.44f
        val rx = targetW * 0.34f
        val ry = targetH * 0.44f
        for (y in 0 until targetH) {
            val dy = (y - cy) / ry
            val row = y * targetW
            for (x in 0 until targetW) {
                val dx = (x - cx) / rx
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                fallback[row + x] = (1f - smoothstep(0.68f, 1.15f, dist))
            }
        }
        return fallback
    }

    private fun bilinearUpsample(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
        if (sw == dw && sh == dh) return src
        val dst = FloatArray(dw * dh)
        val xScale = (sw - 1).toFloat() / (dw - 1).coerceAtLeast(1)
        val yScale = (sh - 1).toFloat() / (dh - 1).coerceAtLeast(1)
        for (y in 0 until dh) {
            val fy = y * yScale
            val y0 = fy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceIn(0, sh - 1)
            val wy = fy - y0
            val row0 = y0 * sw
            val row1 = y1 * sw
            val dRow = y * dw
            for (x in 0 until dw) {
                val fx = x * xScale
                val x0 = fx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceIn(0, sw - 1)
                val wx = fx - x0
                val v00 = src[row0 + x0]
                val v10 = src[row0 + x1]
                val v01 = src[row1 + x0]
                val v11 = src[row1 + x1]
                val top = v00 + (v10 - v00) * wx
                val bot = v01 + (v11 - v01) * wx
                dst[dRow + x] = (top + (bot - top) * wy).coerceIn(0f, 1f)
            }
        }
        return dst
    }

    /**
     * He et al. Guided Image Filter in O(N) time using separable box filters.
     * Transfers high-frequency hair and edge detail from [guide] (full-res luminance)
     * onto the low-frequency neural alpha mask [input].
     */
    private fun guidedFilter(
        guide: FloatArray,
        input: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val n = w * h
        val meanI = boxFilterFloat(guide, w, h, radius)
        val meanP = boxFilterFloat(input, w, h, radius)

        val ii = FloatArray(n) { guide[it] * guide[it] }
        val ip = FloatArray(n) { guide[it] * input[it] }

        val meanII = boxFilterFloat(ii, w, h, radius)
        val meanIP = boxFilterFloat(ip, w, h, radius)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = max(0f, meanII[i] - meanI[i] * meanI[i])
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = boxFilterFloat(a, w, h, radius)
        val meanB = boxFilterFloat(b, w, h, radius)

        return FloatArray(n) { i ->
            (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f)
        }
    }

    /** Separable O(N) sliding-window box filter for float arrays. */
    private fun boxFilterFloat(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val r = radius.coerceAtLeast(1)
        val tmp = FloatArray(w * h)
        val dst = FloatArray(w * h)
        val win = (2 * r + 1).toFloat()

        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -r..r) {
                sum += src[row + k.coerceIn(0, w - 1)]
            }
            tmp[row] = sum / win
            for (x in 1 until w) {
                val addIdx = (x + r).coerceAtMost(w - 1)
                val subIdx = (x - r - 1).coerceAtLeast(0)
                sum += src[row + addIdx] - src[row + subIdx]
                tmp[row + x] = sum / win
            }
        }

        // Vertical pass
        for (x in 0 until w) {
            var sum = 0f
            for (k in -r..r) {
                sum += tmp[k.coerceIn(0, h - 1) * w + x]
            }
            dst[x] = sum / win
            for (y in 1 until h) {
                val addRow = (y + r).coerceAtMost(h - 1) * w
                val subRow = (y - r - 1).coerceAtLeast(0) * w
                sum += tmp[addRow + x] - tmp[subRow + x]
                dst[y * w + x] = sum / win
            }
        }
        return dst
    }

    /**
     * Foreground color decontamination on semi-transparent hair strands (0.04 < alpha < 0.92).
     * Pulls clean foreground color from nearby confident subject pixels so hair doesn't carry
     * bright or dark background haloing when composited over the blurred bokeh.
     */
    private fun decontaminateHairEdges(
        srcPixels: IntArray,
        alpha: FloatArray,
        w: Int,
        h: Int
    ): IntArray {
        val out = srcPixels.copyOf()
        val searchR = 4
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val a = alpha[idx]
                if (a <= 0.04f || a >= 0.92f) continue

                var sumR = 0f
                var sumG = 0f
                var sumB = 0f
                var sumW = 0f
                val yMin = (y - searchR).coerceAtLeast(0)
                val yMax = (y + searchR).coerceAtMost(h - 1)
                val xMin = (x - searchR).coerceAtLeast(0)
                val xMax = (x + searchR).coerceAtMost(w - 1)

                var ny = yMin
                while (ny <= yMax) {
                    val nRow = ny * w
                    var nx = xMin
                    while (nx <= xMax) {
                        val nIdx = nRow + nx
                        val na = alpha[nIdx]
                        if (na > 0.90f) {
                            val px = srcPixels[nIdx]
                            sumR += ((px shr 16) and 0xFF) * na
                            sumG += ((px shr 8) and 0xFF) * na
                            sumB += (px and 0xFF) * na
                            sumW += na
                        }
                        nx += 2
                    }
                    ny += 2
                }

                if (sumW > 0.1f) {
                    val px = srcPixels[idx]
                    val origR = ((px shr 16) and 0xFF).toFloat()
                    val origG = ((px shr 8) and 0xFF).toFloat()
                    val origB = (px and 0xFF).toFloat()
                    val blend = (1f - a) * 0.65f
                    val r = (origR * (1f - blend) + (sumR / sumW) * blend).toInt().coerceIn(0, 255)
                    val g = (origG * (1f - blend) + (sumG / sumW) * blend).toInt().coerceIn(0, 255)
                    val b = (origB * (1f - blend) + (sumB / sumW) * blend).toInt().coerceIn(0, 255)
                    out[idx] = Color.rgb(r, g, b)
                }
            }
        }
        return out
    }

    /**
     * Renders an optical bokeh background with foreground-bleed suppression (background-weighted
     * blur so the subject doesn't bleed into the bokeh halo) plus specular highlight bloom.
     */
    private fun renderOpticalBokehBackground(
        srcPixels: IntArray,
        alpha: FloatArray,
        w: Int,
        h: Int,
        radius: Int
    ): IntArray {
        val n = w * h
        val rCh = FloatArray(n)
        val gCh = FloatArray(n)
        val bCh = FloatArray(n)
        val wCh = FloatArray(n)

        // Weight background pixels strongly and boost bright specular highlights (bokeh orbs)
        for (i in 0 until n) {
            val px = srcPixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            val bgWeight = (1f - alpha[i]).coerceIn(0.02f, 1f)
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val highlightBoost = if (luma > 0.82f) 1f + (luma - 0.82f) * 3.2f else 1f
            val wt = bgWeight * highlightBoost
            rCh[i] = r * wt
            gCh[i] = g * wt
            bCh[i] = b * wt
            wCh[i] = wt
        }

        // 2-pass separable box blur approximates creamy Gaussian/optical disk bokeh cleanly
        val rBlur = boxFilterFloat(boxFilterFloat(rCh, w, h, radius), w, h, (radius * 0.7f).toInt().coerceAtLeast(1))
        val gBlur = boxFilterFloat(boxFilterFloat(gCh, w, h, radius), w, h, (radius * 0.7f).toInt().coerceAtLeast(1))
        val bBlur = boxFilterFloat(boxFilterFloat(bCh, w, h, radius), w, h, (radius * 0.7f).toInt().coerceAtLeast(1))
        val wBlur = boxFilterFloat(boxFilterFloat(wCh, w, h, radius), w, h, (radius * 0.7f).toInt().coerceAtLeast(1))

        return IntArray(n) { i ->
            val denom = wBlur[i].coerceAtLeast(0.0001f)
            val r = ((rBlur[i] / denom) * 255f).toInt().coerceIn(0, 255)
            val g = ((gBlur[i] / denom) * 255f).toInt().coerceIn(0, 255)
            val b = ((bBlur[i] / denom) * 255f).toInt().coerceIn(0, 255)
            Color.rgb(r, g, b)
        }
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
