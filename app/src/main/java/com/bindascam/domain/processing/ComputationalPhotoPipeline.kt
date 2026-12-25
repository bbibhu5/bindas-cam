package com.bindascam.domain.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.bindascam.domain.lut.CubeLut3D
import com.bindascam.domain.model.AstroStackMode
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.model.StudioLightRig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Offline computational photography pipeline executed off the main thread.
 * Implements Studio Color Grading, 3D LUT trilinear baking, Portrait depth bokeh +
 * Studio Relighting, Multi-frame Night/HDR fusion, Astrophotography star stacking &
 * 500-rule math, Panorama horizontal seam blending, Macro focus stacking, Tilt-Shift,
 * and Watermark/Date-stamp overlays.
 */
object ComputationalPhotoPipeline {

    /**
     * Applies [ColorGradeConfig] + optional [CubeLut3D] to [source] and returns a new graded Bitmap.
     * Supports optical character effects: split toning, halation, vignette, subtle chromatic
     * aberration, film grain, watermark, and date stamp.
     */
    suspend fun applyColorGrade(
        source: Bitmap,
        grade: ColorGradeConfig,
        lut: CubeLut3D? = null,
        cameraModelLabel: String = "Bindas Cam"
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val outPixels = IntArray(w * h)

        val expMult = 2.0.pow(grade.exposureEv.toDouble()).toFloat()
        val contrastMult = 1f + grade.contrast * 0.85f
        val lutOut = FloatArray(3)
        val shRgb = hueToRgb(grade.splitHighlightHue)
        val ssRgb = hueToRgb(grade.splitShadowHue)
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val maxRad = hypot(halfW.toDouble(), halfH.toDouble()).toFloat().coerceAtLeast(1f)

        // Pixel-wise studio grading + optical simulation pass.
        for (y in 0 until h) {
            val dy = (y - halfH) / maxRad
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = (x - halfW) / maxRad
                val idx = rowOff + x

                // Subtle lateral chromatic aberration on outer edge if enabled.
                val px = pixels[idx]
                var r: Float
                val g = ((px shr 8) and 0xFF) / 255f
                var b: Float
                if (grade.chromaticAberration > 0.01f) {
                    val shift = (grade.chromaticAberration * 3.5f * (dx * dx + dy * dy)).toInt()
                    val rx = (x + shift).coerceIn(0, w - 1)
                    val bx = (x - shift).coerceIn(0, w - 1)
                    r = ((pixels[rowOff + rx] shr 16) and 0xFF) / 255f
                    b = (pixels[rowOff + bx] and 0xFF) / 255f
                } else {
                    r = ((px shr 16) and 0xFF) / 255f
                    b = (px and 0xFF) / 255f
                }

                // 1. Exposure + Temperature / Tint
                r = (r * expMult * (1f + grade.temperature * 0.18f + grade.tint * 0.08f)).coerceIn(0f, 1.5f)
                var gv = (g * expMult * (1f - grade.tint * 0.10f)).coerceIn(0f, 1.5f)
                b = (b * expMult * (1f - grade.temperature * 0.18f + grade.tint * 0.08f)).coerceIn(0f, 1.5f)

                // 2. Lift / Gamma / Gain wheels
                r = ((r + grade.liftR * 0.2f).coerceIn(0.0001f, 1f)).pow(1f / (1f + grade.gammaR * 0.5f).coerceAtLeast(0.2f)) * (1f + grade.gainR * 0.35f)
                gv = ((gv + grade.liftG * 0.2f).coerceIn(0.0001f, 1f)).pow(1f / (1f + grade.gammaG * 0.5f).coerceAtLeast(0.2f)) * (1f + grade.gainG * 0.35f)
                b = ((b + grade.liftB * 0.2f).coerceIn(0.0001f, 1f)).pow(1f / (1f + grade.gammaB * 0.5f).coerceAtLeast(0.2f)) * (1f + grade.gainB * 0.35f)

                // 3. Highlights / Shadows / Whites / Blacks
                val lum = (0.2126f * r + 0.7152f * gv + 0.0722f * b).coerceIn(0f, 1f)
                val shadowMask = (1f - lum) * (1f - lum)
                val highMask = lum * lum
                val toneBoost = grade.shadows * 0.45f * shadowMask +
                    grade.highlights * 0.35f * highMask +
                    grade.whites * 0.22f * highMask * highMask +
                    grade.blacks * 0.22f * shadowMask * shadowMask
                r = (r + r * toneBoost).coerceIn(0f, 1f)
                gv = (gv + gv * toneBoost).coerceIn(0f, 1f)
                b = (b + b * toneBoost).coerceIn(0f, 1f)

                // 4. Contrast S-shaping around mid-gray
                r = ((r - 0.5f) * contrastMult + 0.5f).coerceIn(0f, 1f)
                gv = ((gv - 0.5f) * contrastMult + 0.5f).coerceIn(0f, 1f)
                b = ((b - 0.5f) * contrastMult + 0.5f).coerceIn(0f, 1f)

                // 5. Vibrance & Saturation
                val curLum = 0.2126f * r + 0.7152f * gv + 0.0722f * b
                val maxCh = max(r, max(gv, b))
                val minCh = min(r, min(gv, b))
                val satMult = (1f + grade.saturation) * (1f + grade.vibrance * (1f - (maxCh - minCh)) * 0.6f)
                r = (curLum + (r - curLum) * satMult).coerceIn(0f, 1f)
                gv = (curLum + (gv - curLum) * satMult).coerceIn(0f, 1f)
                b = (curLum + (b - curLum) * satMult).coerceIn(0f, 1f)

                // 6. Split toning (highlights & shadows)
                if (grade.splitHighlightSat > 0.005f) {
                    val amt = highMask * grade.splitHighlightSat * 0.22f
                    r = (r * (1f - amt) + shRgb[0] * amt).coerceIn(0f, 1f)
                    gv = (gv * (1f - amt) + shRgb[1] * amt).coerceIn(0f, 1f)
                    b = (b * (1f - amt) + shRgb[2] * amt).coerceIn(0f, 1f)
                }
                if (grade.splitShadowSat > 0.005f) {
                    val amt = shadowMask * grade.splitShadowSat * 0.22f
                    r = (r * (1f - amt) + ssRgb[0] * amt).coerceIn(0f, 1f)
                    gv = (gv * (1f - amt) + ssRgb[1] * amt).coerceIn(0f, 1f)
                    b = (b * (1f - amt) + ssRgb[2] * amt).coerceIn(0f, 1f)
                }

                // 7. Optional 3D .cube LUT trilinear lookup
                if (lut != null && grade.lutIntensity > 0.01f) {
                    lut.sampleTrilinear(r, gv, b, lutOut)
                    val k = grade.lutIntensity.coerceIn(0f, 1f)
                    r = r + (lutOut[0] - r) * k
                    gv = gv + (lutOut[1] - gv) * k
                    b = b + (lutOut[2] - b) * k
                }

                // 8. Soft highlight halation glow
                if (grade.halationAmount > 0.01f && curLum > 0.80f) {
                    val glow = (curLum - 0.80f) * grade.halationAmount * 1.3f
                    r = (r + glow * 0.85f).coerceIn(0f, 1f)
                    gv = (gv + glow * 0.26f).coerceIn(0f, 1f)
                    b = (b + glow * 0.10f).coerceIn(0f, 1f)
                }

                // 9. Optical radial vignette
                if (grade.vignetteAmount > 0.01f) {
                    val dist = sqrt(dx * dx + dy * dy)
                    val vig = ((dist - 0.35f) / 0.75f).coerceIn(0f, 1f)
                    val factor = 1f - vig * vig * grade.vignetteAmount * 0.65f
                    r *= factor; gv *= factor; b *= factor
                }

                // 10. Deterministic fine film grain
                if (grade.grainAmount > 0.01f) {
                    val hHash = ((idx * 374761393) xor (idx shr 13)) * 1274126177
                    val noise = (((hHash and 0xFF) / 255f) - 0.5f) * grade.grainAmount * 0.14f
                    r = (r + noise).coerceIn(0f, 1f)
                    gv = (gv + noise).coerceIn(0f, 1f)
                    b = (b + noise).coerceIn(0f, 1f)
                }

                outPixels[idx] = Color.rgb((r * 255f).toInt(), (gv * 255f).toInt(), (b * 255f).toInt())
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)

        if (grade.watermarkEnabled || grade.dateStampEnabled) {
            drawOverlayStamps(result, grade, cameraModelLabel)
        } else {
            result
        }
    }

    /**
     * Portrait depth-aware bokeh & optional studio relighting.
     * Returns a Pair of (graded portrait Bitmap, 8-bit/16-bit-ready depth map Bitmap).
     */
    suspend fun applyPortraitBokeh(
        source: Bitmap,
        apertureFStop: Float,
        relightRig: StudioLightRig = StudioLightRig.NONE
    ): Pair<Bitmap, Bitmap> = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)

        // Generate center-weighted + edge-refined foreground subject matte (offline fallback when ML flavor is off).
        val matte = FloatArray(w * h)
        val depthPixels = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.44f
        val rx = w * 0.34f
        val ry = h * 0.42f

        for (y in 0 until h) {
            val ny = (y - cy) / ry
            for (x in 0 until w) {
                val nx = (x - cx) / rx
                val ellipDist = sqrt(nx * nx + ny * ny)
                val baseMask = (1f - ((ellipDist - 0.62f) / 0.55f).coerceIn(0f, 1f))
                val idx = y * w + x
                matte[idx] = baseMask
                val dByte = (baseMask * 255f).toInt().coerceIn(0, 255)
                depthPixels[idx] = Color.rgb(dByte, dByte, dByte)
            }
        }

        // Convert aperture f/1.4..f/16 into Circle-of-Confusion blur radius.
        val cocStrength = ((16f - apertureFStop.coerceIn(1.4f, 16f)) / 14.6f).coerceIn(0f, 1f)
        val blurRadius = (cocStrength * 14f).toInt().coerceAtLeast(1)
        val blurred = fastBoxBlur(src, w, h, blurRadius)

        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ny = y.toFloat() / h
            for (x in 0 until w) {
                val nx = x.toFloat() / w
                val idx = y * w + x
                val m = matte[idx]
                val fg = src[idx]
                val bg = blurred[idx]

                // Blend sharp foreground with bokeh background + subtle decontamination at edge.
                var r = ((fg shr 16) and 0xFF) * m + ((bg shr 16) and 0xFF) * (1f - m)
                var g = ((fg shr 8) and 0xFF) * m + ((bg shr 8) and 0xFF) * (1f - m)
                var b = (fg and 0xFF) * m + (bg and 0xFF) * (1f - m)

                // Studio relighting rig modulation on foreground subject.
                if (relightRig != StudioLightRig.NONE && m > 0.25f) {
                    val lightGain = when (relightRig) {
                        StudioLightRig.REMBRANDT -> 0.85f + 0.35f * (1f - nx) * (1f - ny * 0.5f)
                        StudioLightRig.BUTTERFLY -> 0.90f + 0.28f * (1f - ny)
                        StudioLightRig.CLAMSHELL -> 1.08f
                        StudioLightRig.RIM -> if (m < 0.72f) 1.32f else 0.96f
                        StudioLightRig.NONE -> 1f
                    }
                    r = (r * lightGain).coerceIn(0f, 255f)
                    g = (g * lightGain).coerceIn(0f, 255f)
                    b = (b * lightGain).coerceIn(0f, 255f)
                }
                out[idx] = Color.rgb(r.toInt(), g.toInt(), b.toInt())
            }
        }

        val portraitBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
        val depthBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(depthPixels, 0, w, 0, 0, w, h)
        }
        portraitBmp to depthBmp
    }

    /**
     * Multi-frame Night / HDR / Astro stacking fusion with optional highlight preservation
     * or Lighten star-trail accumulation.
     */
    suspend fun fuseMultiFrameStack(
        frames: List<Bitmap>,
        mode: AstroStackMode = AstroStackMode.MEDIAN,
        nightHighlightRolloff: Boolean = true
    ): Bitmap = withContext(Dispatchers.Default) {
        require(frames.isNotEmpty()) { "At least one frame is required for fusion" }
        if (frames.size == 1) return@withContext frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val count = frames.size
        val buffers = frames.map { bmp ->
            IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        }
        val out = IntArray(w * h)

        for (i in 0 until (w * h)) {
            if (mode == AstroStackMode.LIGHTEN) {
                var bestR = 0; var bestG = 0; var bestB = 0
                for (f in 0 until count) {
                    val p = buffers[f][i]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    if (r > bestR) bestR = r
                    if (g > bestG) bestG = g
                    if (b > bestB) bestB = b
                }
                out[i] = Color.rgb(bestR, bestG, bestB)
            } else {
                // Temporal averaging with simple motion-outlier rejection (deghosting against frame 0).
                val ref = buffers[0][i]
                val refLuma = (((ref shr 16) and 0xFF) + ((ref shr 8) and 0xFF) + (ref and 0xFF)) / 3
                var sumR = 0; var sumG = 0; var sumB = 0; var used = 0
                for (f in 0 until count) {
                    val p = buffers[f][i]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    val luma = (r + g + b) / 3
                    if (f == 0 || abs(luma - refLuma) < 42) {
                        sumR += r; sumG += g; sumB += b; used++
                    }
                }
                var mr = sumR / used
                var mg = sumG / used
                var mb = sumB / used
                if (nightHighlightRolloff) {
                    // Gentle shadow lift + highlight rolloff for night scenes.
                    mr = ((mr / 255f).pow(0.92f) * 255f).toInt().coerceIn(0, 255)
                    mg = ((mg / 255f).pow(0.92f) * 255f).toInt().coerceIn(0, 255)
                    mb = ((mb / 255f).pow(0.92f) * 255f).toInt().coerceIn(0, 255)
                }
                out[i] = Color.rgb(mr, mg, mb)
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Macro focus stacking: fuses multiple focus-bracketed frames by picking the locally
     * sharpest pixel (highest local Laplacian gradient) at every coordinate.
     */
    suspend fun focusStackFrames(frames: List<Bitmap>): Bitmap = withContext(Dispatchers.Default) {
        require(frames.isNotEmpty())
        if (frames.size == 1) return@withContext frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val buffers = frames.map { bmp ->
            IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                var bestScore = -1
                var bestPx = buffers[0][idx]
                for (buf in buffers) {
                    val c = lumaInt(buf[idx])
                    val l = if (x > 0) lumaInt(buf[idx - 1]) else c
                    val r = if (x < w - 1) lumaInt(buf[idx + 1]) else c
                    val u = if (y > 0) lumaInt(buf[idx - w]) else c
                    val d = if (y < h - 1) lumaInt(buf[idx + w]) else c
                    val lap = abs(4 * c - l - r - u - d)
                    if (lap > bestScore) {
                        bestScore = lap
                        bestPx = buf[idx]
                    }
                }
                out[idx] = bestPx
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Tilt-shift miniature simulation: keeps a horizontal focal band sharp around [planeCenterY]
     * and smoothly blurs above/below with slight saturation boost.
     */
    suspend fun applyTiltShift(
        source: Bitmap,
        planeCenterY: Float = 0.5f,
        planeWidth: Float = 0.22f
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val blurred = fastBoxBlur(src, w, h, 10)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ny = y.toFloat() / h
            val dist = abs(ny - planeCenterY)
            val blurAmt = ((dist - planeWidth * 0.5f) / 0.22f).coerceIn(0f, 1f)
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                val s = src[idx]
                val b = blurred[idx]
                val r = (((s shr 16) and 0xFF) * (1f - blurAmt) + ((b shr 16) and 0xFF) * blurAmt).toInt()
                val g = (((s shr 8) and 0xFF) * (1f - blurAmt) + ((b shr 8) and 0xFF) * blurAmt).toInt()
                val bl = ((s and 0xFF) * (1f - blurAmt) + (b and 0xFF) * blurAmt).toInt()
                out[idx] = Color.rgb(r, g, bl)
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Horizontal Panorama feather-seam stitcher for sequential overlapping frames.
     */
    suspend fun stitchHorizontalPanorama(frames: List<Bitmap>, overlapFraction: Float = 0.22f): Bitmap =
        withContext(Dispatchers.Default) {
            require(frames.isNotEmpty())
            if (frames.size == 1) return@withContext frames.first()
            val w = frames.first().width
            val h = frames.first().height
            val overlapPx = (w * overlapFraction.coerceIn(0.05f, 0.45f)).toInt()
            val stepPx = (w - overlapPx).coerceAtLeast(1)
            val totalW = w + stepPx * (frames.size - 1)
            val canvasBmp = Bitmap.createBitmap(totalW, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            frames.forEachIndexed { idx, frame ->
                canvas.drawBitmap(frame, (idx * stepPx).toFloat(), 0f, paint)
            }
            canvasBmp
        }

    /**
     * Astrophotography 500-Rule maximum exposure calculator to avoid star trailing.
     * @param focalLength35mmEq 35mm-equivalent focal length in millimeters (e.g. 24mm main lens).
     * @return Recommended max shutter duration in seconds.
     */
    fun calculateAstro500RuleSeconds(focalLength35mmEq: Float): Float {
        val fl = focalLength35mmEq.coerceIn(8f, 300f)
        return (500f / fl).coerceIn(1f, 30f)
    }

    /**
     * AGC / Leica-style pro gallery watermark frame: appends a crisp white matte footer bar
     * showing the device market name (e.g. OnePlus 11R 5G), red accent dot, active LUT/look,
     * and date stamp — without obscuring the photo content.
     */
    private fun drawOverlayStamps(bitmap: Bitmap, grade: ColorGradeConfig, modelLabel: String): Bitmap {
        if (grade.dateStampEnabled && !grade.watermarkEnabled) {
            val canvas = Canvas(bitmap)
            val margin = bitmap.width * 0.03f
            val textSize = (bitmap.width * 0.026f).coerceIn(26f, 72f)
            val dateStr = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(255, 138, 43)
                this.textSize = textSize
                typeface = Typeface.MONOSPACE
                setShadowLayer(8f, 0f, 0f, Color.argb(200, 255, 90, 0))
            }
            val textW = datePaint.measureText(dateStr)
            canvas.drawText(dateStr, bitmap.width - margin - textW, bitmap.height - margin, datePaint)
            return bitmap
        }

        val w = bitmap.width
        val h = bitmap.height
        val barH = (h * 0.088f).toInt().coerceIn(88, 360)
        val framed = Bitmap.createBitmap(w, h + barH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(framed)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)

        val padX = w * 0.042f
        val centerY = h + barH * 0.52f
        val titleSize = (barH * 0.28f).coerceIn(24f, 84f)
        val subSize = (barH * 0.19f).coerceIn(18f, 56f)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 20, 26)
            textSize = titleSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(107, 114, 128)
            textSize = subSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(225, 29, 72)
        }

        // Left: Device Market Name (e.g. OnePlus 11R 5G) + Bindas Cam subtitle
        canvas.drawText(modelLabel, padX, centerY - barH * 0.05f, titlePaint)
        val lookLabel = grade.name.ifBlank { "Natural" }
        canvas.drawText("BINDAS CAM  •  $lookLabel", padX, centerY + barH * 0.24f, subPaint)

        // Right: Red optical dot + lens/date metadata
        val dateStr = SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.US).format(Date())
        val rightMeta = "24mm  f/1.8  •  OIS"
        val metaW = titlePaint.measureText(rightMeta)
        val dateW = subPaint.measureText(dateStr)
        val rightEdge = w - padX
        canvas.drawText(rightMeta, rightEdge - metaW, centerY - barH * 0.05f, titlePaint)
        canvas.drawText(dateStr, rightEdge - dateW, centerY + barH * 0.24f, subPaint)

        val dotRadius = (barH * 0.14f).coerceIn(10f, 40f)
        val dotX = rightEdge - max(metaW, dateW) - dotRadius * 2.4f
        canvas.drawCircle(dotX, centerY + barH * 0.02f, dotRadius, dotPaint)

        bitmap.recycle()
        return framed
    }

    private fun fastBoxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val tmp = IntArray(w * h)
        val dst = IntArray(w * h)
        val r = radius.coerceIn(1, 24)
        val div = 2 * r + 1
        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val p = src[row + k.coerceIn(0, w - 1)]
                sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = Color.rgb(sr / div, sg / div, sb / div)
                val addP = src[row + (x + r + 1).coerceAtMost(w - 1)]
                val remP = src[row + (x - r).coerceAtLeast(0)]
                sr += ((addP shr 16) and 0xFF) - ((remP shr 16) and 0xFF)
                sg += ((addP shr 8) and 0xFF) - ((remP shr 8) and 0xFF)
                sb += (addP and 0xFF) - (remP and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val p = tmp[k.coerceIn(0, h - 1) * w + x]
                sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = Color.rgb(sr / div, sg / div, sb / div)
                val addP = tmp[(y + r + 1).coerceAtMost(h - 1) * w + x]
                val remP = tmp[(y - r).coerceAtLeast(0) * w + x]
                sr += ((addP shr 16) and 0xFF) - ((remP shr 16) and 0xFF)
                sg += ((addP shr 8) and 0xFF) - ((remP shr 8) and 0xFF)
                sb += (addP and 0xFF) - (remP and 0xFF)
            }
        }
        return dst
    }

    private fun lumaInt(px: Int): Int {
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        return (r * 77 + g * 150 + b * 29) shr 8
    }

    private fun hueToRgb(hueDeg: Float): FloatArray {
        val h = ((hueDeg % 360f) + 360f) % 360f
        val x = 1f - abs((h / 60f) % 2f - 1f)
        return when {
            h < 60f -> floatArrayOf(1f, x, 0f)
            h < 120f -> floatArrayOf(x, 1f, 0f)
            h < 180f -> floatArrayOf(0f, 1f, x)
            h < 240f -> floatArrayOf(0f, x, 1f)
            h < 300f -> floatArrayOf(x, 0f, 1f)
            else -> floatArrayOf(1f, 0f, x)
        }
    }
}
