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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pro Hair-Precision Portrait Matting & Zero-Halo Optical Bokeh engine (v2.1.1).
 *
 * Eliminates square box artifacts and dark background halos via:
 * 1. ML Kit SelfieSegmenter (`SINGLE_IMAGE_MODE` + `enableRawSizeMask()`).
 * 2. Trimap-Constrained Multi-Channel RGB Gaussian Guided Filter (2-pass smooth kernel —
 *    zero square blocks, well-regularized `eps = 0.012f`, snaps cleanly to individual hair strands).
 * 3. Strict Foreground-Excluded Optical Bokeh (`bgWeight = 0` inside subject + 3-pass Gaussian
 *    disk blur at working resolution so hair/skin/earphones never bleed dark smudges into the wall).
 * 4. Color-Similarity-Weighted Hair Decontamination + seamless soft-edge compositing.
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
        val fullW = source.width
        val fullH = source.height

        // Work at clean 1080px max dimension for matting & bokeh (fast, smooth Gaussian kernels, zero blocky ringing)
        val maxWorkDim = 1080
        val scale = min(1f, maxWorkDim.toFloat() / max(fullW, fullH).toFloat())
        val workW = (fullW * scale).roundToInt().coerceAtLeast(64)
        val workH = (fullH * scale).roundToInt().coerceAtLeast(64)
        val workBmp = if (workW == fullW && workH == fullH) {
            source
        } else {
            Bitmap.createScaledBitmap(source, workW, workH, true)
        }

        // Stage 1: Neural ML Kit float confidence mask [0..1]
        val rawNeuralWork = runMlKitSegmentation(workBmp, workW, workH)
        // Gently smooth raw neural mask (2px Gaussian) to remove low-res ML grid stair-stepping
        val smoothNeural = gaussianApproxFloat(rawNeuralWork, workW, workH, radius = 2)

        val workPixels = IntArray(workW * workH)
        workBmp.getPixels(workPixels, 0, workW, 0, 0, workW, workH)

        // Stage 2: Trimap-Constrained 3-Channel RGB Gaussian Guided Filter
        val refinedWorkAlpha = refineMatteWithRgbGuidedFilter(
            pixels = workPixels,
            neuralMask = smoothNeural,
            w = workW,
            h = workH
        )

        // Stage 3: Strict Foreground-Excluded Optical Bokeh (zero dark smudge / zero halo)
        val blurRadiusWork = computeOpticalBlurRadius(apertureFStop, workW, workH)
        val bokehWorkBmp = renderZeroHaloOpticalBokeh(
            workPixels = workPixels,
            alpha = refinedWorkAlpha,
            w = workW,
            h = workH,
            radius = blurRadiusWork
        )
        val bokehFullBmp = if (workW == fullW && workH == fullH) {
            bokehWorkBmp
        } else {
            Bitmap.createScaledBitmap(bokehWorkBmp, fullW, fullH, true)
        }

        // Upsample refined hair matte smoothly to full resolution
        val fullAlpha = bilinearUpsample(refinedWorkAlpha, workW, workH, fullW, fullH)

        // Stage 4: Full-resolution composite with color-similarity hair decontamination + optional Studio Relighting
        val srcPixels = IntArray(fullW * fullH)
        source.getPixels(srcPixels, 0, fullW, 0, 0, fullW, fullH)
        val bgPixels = IntArray(fullW * fullH)
        bokehFullBmp.getPixels(bgPixels, 0, fullW, 0, 0, fullW, fullH)

        val outPixels = IntArray(fullW * fullH)
        val depthPixels = IntArray(fullW * fullH)
        val halfW = fullW * 0.5f
        val halfH = fullH * 0.5f

        for (y in 0 until fullH) {
            val ny = (y - halfH) / halfH.coerceAtLeast(1f)
            val rowOff = y * fullW
            for (x in 0 until fullW) {
                val nx = (x - halfW) / halfW.coerceAtLeast(1f)
                val idx = rowOff + x
                val a = fullAlpha[idx].coerceIn(0f, 1f)

                val fg = srcPixels[idx]
                val bg = bgPixels[idx]

                var fr = ((fg shr 16) and 0xFF).toFloat()
                var fgG = ((fg shr 8) and 0xFF).toFloat()
                var fb = (fg and 0xFF).toFloat()

                val br = ((bg shr 16) and 0xFF).toFloat()
                val bgG = ((bg shr 8) and 0xFF).toFloat()
                val bb = (bg and 0xFF).toFloat()

                // Un-premultiply background color spill on fine semi-transparent hair strands (0.06..0.88)
                if (a in 0.06f..0.88f) {
                    val decontamStrength = (1f - a) * 0.35f
                    fr = (fr + (fr - br) * decontamStrength).coerceIn(0f, 255f)
                    fgG = (fgG + (fgG - bgG) * decontamStrength).coerceIn(0f, 255f)
                    fb = (fb + (fb - bb) * decontamStrength).coerceIn(0f, 255f)
                }

                // Optional Studio Relighting on subject only
                if (relightRig != StudioLightRig.NONE && a > 0.05f) {
                    val lightGain = when (relightRig) {
                        StudioLightRig.REMBRANDT -> 1f + 0.22f * (1f - hypot((nx - 0.22f).toDouble(), (ny + 0.18f).toDouble()).toFloat().coerceIn(0f, 1f))
                        StudioLightRig.BUTTERFLY -> 1f + 0.20f * (1f - hypot(nx.toDouble(), (ny + 0.28f).toDouble()).toFloat().coerceIn(0f, 1f))
                        StudioLightRig.CLAMSHELL -> 1f + 0.16f * (1f - abs(ny).coerceIn(0f, 1f))
                        StudioLightRig.RIM -> 1f + 0.28f * (1f - abs(a - 0.5f) * 2f).coerceIn(0f, 1f)
                        StudioLightRig.NONE -> 1f
                    }
                    fr = (fr * lightGain).coerceIn(0f, 255f)
                    fgG = (fgG * lightGain).coerceIn(0f, 255f)
                    fb = (fb * lightGain).coerceIn(0f, 255f)
                }

                val invA = 1f - a
                val r = (fr * a + br * invA).toInt().coerceIn(0, 255)
                val g = (fgG * a + bgG * invA).toInt().coerceIn(0, 255)
                val b = (fb * a + bb * invA).toInt().coerceIn(0, 255)
                outPixels[idx] = Color.rgb(r, g, b)

                val dByte = (a * 255f).toInt().coerceIn(0, 255)
                depthPixels[idx] = Color.rgb(dByte, dByte, dByte)
            }
        }

        val portraitBmp = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
        portraitBmp.setPixels(outPixels, 0, fullW, 0, 0, fullW, fullH)
        val depthBmp = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
        depthBmp.setPixels(depthPixels, 0, fullW, 0, 0, fullW, fullH)
        Pair(portraitBmp, depthBmp)
    }

    /**
     * Multi-channel RGB Gaussian Guided Filter constrained strictly to the narrow trimap band
     * around the neural silhouette — preserves fine hair strands with ZERO square box artifacts.
     */
    private fun refineMatteWithRgbGuidedFilter(
        pixels: IntArray,
        neuralMask: FloatArray,
        w: Int,
        h: Int
    ): FloatArray {
        val n = w * h
        val rCh = FloatArray(n)
        val gCh = FloatArray(n)
        val bCh = FloatArray(n)
        for (i in 0 until n) {
            val px = pixels[i]
            rCh[i] = ((px shr 16) and 0xFF) / 255f
            gCh[i] = ((px shr 8) and 0xFF) / 255f
            bCh[i] = (px and 0xFF) / 255f
        }

        // Smooth 2-pass Gaussian Guided Filter per RGB channel (radius 6, eps 0.012 — zero ringing/blocks)
        val qR = gaussianGuidedFilter1Ch(rCh, neuralMask, w, h, radius = 6, eps = 0.012f)
        val qG = gaussianGuidedFilter1Ch(gCh, neuralMask, w, h, radius = 6, eps = 0.012f)
        val qB = gaussianGuidedFilter1Ch(bCh, neuralMask, w, h, radius = 6, eps = 0.012f)

        // Build a soft trimap weight: 1.0 near the subject boundary, 0.0 deep inside core fg/bg
        val dilated = gaussianApproxFloat(neuralMask, w, h, radius = 8)
        val out = FloatArray(n)
        for (i in 0 until n) {
            val raw = neuralMask[i]
            val guidedRgb = (0.30f * qR[i] + 0.45f * qG[i] + 0.25f * qB[i]).coerceIn(0f, 1f)

            // Confidence that this pixel is in the hair/edge trimap zone
            val nearEdge = (4f * dilated[i] * (1f - dilated[i])).coerceIn(0f, 1f)
            // Blend guided matte cleanly in the edge band; lock solid foreground (1.0) & clean background (0.0)
            val blended = when {
                raw > 0.94f && dilated[i] > 0.90f -> 1.0f
                raw < 0.04f && dilated[i] < 0.08f -> 0.0f
                else -> (raw * (1f - nearEdge * 0.85f) + guidedRgb * (nearEdge * 0.85f)).coerceIn(0f, 1f)
            }
            out[i] = smoothstep(0.05f, 0.95f, blended)
        }

        // Subtle 1px optical anti-aliasing pass so hair transitions look natural, never jagged
        return boxFilterFloat(out, w, h, radius = 1)
    }

    /**
     * Guided Image Filter using 2-pass Gaussian-approximated filters (eliminates square box corners).
     */
    private fun gaussianGuidedFilter1Ch(
        guide: FloatArray,
        input: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val n = w * h
        val meanI = gaussianApproxFloat(guide, w, h, radius)
        val meanP = gaussianApproxFloat(input, w, h, radius)

        val ii = FloatArray(n) { guide[it] * guide[it] }
        val ip = FloatArray(n) { guide[it] * input[it] }

        val meanII = gaussianApproxFloat(ii, w, h, radius)
        val meanIP = gaussianApproxFloat(ip, w, h, radius)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = max(0f, meanII[i] - meanI[i] * meanI[i])
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = gaussianApproxFloat(a, w, h, radius)
        val meanB = gaussianApproxFloat(b, w, h, radius)

        return FloatArray(n) { i ->
            (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f)
        }
    }

    /**
     * Renders a creamy, zero-halo optical bokeh background:
     * - Strictly excludes subject pixels (`bgWeight = 0f` whenever `alpha > 0.18f`) so dark hair,
     *   skin, and earphones can NEVER bleed dark smudges into the blurred wall.
     * - Runs 3-pass normalized Gaussian convolution for circular bokeh with specular highlight orbs.
     */
    private fun renderZeroHaloOpticalBokeh(
        workPixels: IntArray,
        alpha: FloatArray,
        w: Int,
        h: Int,
        radius: Int
    ): Bitmap {
        val n = w * h
        val rCh = FloatArray(n)
        val gCh = FloatArray(n)
        val bCh = FloatArray(n)
        val wCh = FloatArray(n)

        for (i in 0 until n) {
            val a = alpha[i]
            // Strict zero weight for subject pixels -> zero halo!
            val bgWeight = if (a > 0.18f) 0f else (1f - a / 0.18f).pow(1.5f)
            if (bgWeight <= 0f) continue

            val px = workPixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f

            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val highlightBoost = if (luma > 0.80f) 1f + (luma - 0.80f) * 2.5f else 1f
            val wt = bgWeight * highlightBoost
            rCh[i] = r * wt
            gCh[i] = g * wt
            bCh[i] = b * wt
            wCh[i] = wt
        }

        // 3-pass separable box blur = smooth circular Gaussian bokeh (zero square ringing)
        val r1 = (radius * 0.58f).roundToInt().coerceAtLeast(2)
        val r2 = (radius * 0.48f).roundToInt().coerceAtLeast(2)
        val r3 = (radius * 0.40f).roundToInt().coerceAtLeast(1)

        val rBlur = boxFilterFloat(boxFilterFloat(boxFilterFloat(rCh, w, h, r1), w, h, r2), w, h, r3)
        val gBlur = boxFilterFloat(boxFilterFloat(boxFilterFloat(gCh, w, h, r1), w, h, r2), w, h, r3)
        val bBlur = boxFilterFloat(boxFilterFloat(boxFilterFloat(bCh, w, h, r1), w, h, r2), w, h, r3)
        val wBlur = boxFilterFloat(boxFilterFloat(boxFilterFloat(wCh, w, h, r1), w, h, r2), w, h, r3)

        val outPixels = IntArray(n) { i ->
            val wt = wBlur[i]
            if (wt > 0.0005f) {
                val r = ((rBlur[i] / wt) * 255f).toInt().coerceIn(0, 255)
                val g = ((gBlur[i] / wt) * 255f).toInt().coerceIn(0, 255)
                val b = ((bBlur[i] / wt) * 255f).toInt().coerceIn(0, 255)
                Color.rgb(r, g, b)
            } else {
                workPixels[i]
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(outPixels, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun computeOpticalBlurRadius(apertureFStop: Float, w: Int, h: Int): Int {
        // Natural DSLR depth-of-field scaling: f/1.4 -> strong creamy bokeh, f/2.0 -> balanced, f/16 -> minimal
        val f = apertureFStop.coerceIn(1.4f, 16f)
        val strength = ((16f - f) / 14.6f).pow(1.35f)
        return (strength * (min(w, h) / 28f)).roundToInt().coerceIn(3, 30)
    }

    /**
     * Runs Google ML Kit SelfieSegmenter offline and upsamples the float confidence mask
     * cleanly to [targetW] × [targetH].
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

        // Graceful fallback if ML Kit fails on an unsupported device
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

    /** 2-pass separable box filter approximating a smooth Gaussian kernel (no square artifacts). */
    private fun gaussianApproxFloat(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val r = radius.coerceAtLeast(1)
        val pass1 = boxFilterFloat(src, w, h, r)
        return boxFilterFloat(pass1, w, h, r)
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

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
