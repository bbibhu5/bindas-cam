package com.bindascam.domain.lut

import java.util.Locale
import kotlin.math.floor

/**
 * Immutable 3D Lookup Table (LUT) conforming to Adobe/Iridas `.cube` format.
 * Stores flattened RGB triplets ordered with Red varying fastest, then Green, then Blue.
 */
data class CubeLut3D(
    val title: String,
    val size: Int,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val data: FloatArray // length == size * size * size * 3
) {
    /**
     * Applies trilinear interpolation in 3D RGB cube space to map an input [r],[g],[b] in [0, 1]
     * to a graded RGB triplet written into [out].
     */
    fun sampleTrilinear(r: Float, g: Float, b: Float, out: FloatArray) {
        val maxIdx = size - 1
        val nr = normalize(r, domainMin[0], domainMax[0]) * maxIdx
        val ng = normalize(g, domainMin[1], domainMax[1]) * maxIdx
        val nb = normalize(b, domainMin[2], domainMax[2]) * maxIdx

        val r0 = floor(nr).toInt().coerceIn(0, maxIdx)
        val g0 = floor(ng).toInt().coerceIn(0, maxIdx)
        val b0 = floor(nb).toInt().coerceIn(0, maxIdx)
        val r1 = (r0 + 1).coerceAtMost(maxIdx)
        val g1 = (g0 + 1).coerceAtMost(maxIdx)
        val b1 = (b0 + 1).coerceAtMost(maxIdx)

        val dr = nr - r0
        val dg = ng - g0
        val db = nb - b0

        // Trilinear blend across the 8 surrounding lattice corners.
        for (ch in 0..2) {
            val c000 = at(r0, g0, b0, ch)
            val c100 = at(r1, g0, b0, ch)
            val c010 = at(r0, g1, b0, ch)
            val c110 = at(r1, g1, b0, ch)
            val c001 = at(r0, g0, b1, ch)
            val c101 = at(r1, g0, b1, ch)
            val c011 = at(r0, g1, b1, ch)
            val c111 = at(r1, g1, b1, ch)

            val c00 = c000 + (c100 - c000) * dr
            val c10 = c010 + (c110 - c010) * dr
            val c01 = c001 + (c101 - c001) * dr
            val c11 = c011 + (c111 - c011) * dr

            val c0 = c00 + (c10 - c00) * dg
            val c1 = c01 + (c11 - c01) * dg

            out[ch] = (c0 + (c1 - c0) * db).coerceIn(0f, 1f)
        }
    }

    private fun at(r: Int, g: Int, b: Int, ch: Int): Float {
        val idx = ((b * size + g) * size + r) * 3 + ch
        return data[idx]
    }

    private fun normalize(v: Float, min: Float, max: Float): Float {
        val span = (max - min).takeIf { it > 1e-6f } ?: 1f
        return ((v - min) / span).coerceIn(0f, 1f)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CubeLut3D) return false
        return title == other.title && size == other.size && data.contentEquals(other.data)
    }

    override fun hashCode(): Int = 31 * (31 * title.hashCode() + size) + data.contentHashCode()
}

/**
 * Parser, procedural generator, and exporter for `.cube` 3D LUT files.
 */
object CubeLutParser {

    /**
     * Parses `.cube` text into a [CubeLut3D]. Supports `TITLE`, `LUT_3D_SIZE`, `DOMAIN_MIN`,
     * `DOMAIN_MAX`, and ignores comments (`#`).
     */
    fun parse(cubeText: String, fallbackTitle: String = "Custom LUT"): Result<CubeLut3D> = runCatching {
        var title = fallbackTitle
        var size = 0
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>(33 * 33 * 33 * 3)

        cubeText.lineSequence().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isNotEmpty()) {
                when {
                    line.startsWith("TITLE", ignoreCase = true) -> {
                        title = line.substringAfter(' ').trim().trim('"')
                    }
                    line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                        size = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull()
                            ?: error("Invalid LUT_3D_SIZE")
                    }
                    line.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMin[0] = parts[1].toFloat()
                            domainMin[1] = parts[2].toFloat()
                            domainMin[2] = parts[3].toFloat()
                        }
                    }
                    line.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMax[0] = parts[1].toFloat()
                            domainMax[1] = parts[2].toFloat()
                            domainMax[2] = parts[3].toFloat()
                        }
                    }
                    line[0].isDigit() || line[0] == '-' || line[0] == '.' -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            values.add(parts[0].toFloat())
                            values.add(parts[1].toFloat())
                            values.add(parts[2].toFloat())
                        }
                    }
                }
            }
        }

        require(size in 2..65) { "Unsupported or missing LUT_3D_SIZE: $size" }
        val expected = size * size * size * 3
        require(values.size == expected) { "Expected $expected float values for ${size}³ LUT, got ${values.size}" }

        CubeLut3D(
            title = title,
            size = size,
            domainMin = domainMin,
            domainMax = domainMax,
            data = values.toFloatArray()
        )
    }

    /**
     * Generates a portable `.cube` file string from any [CubeLut3D] for master LUT export.
     */
    fun exportToCubeString(lut: CubeLut3D): String {
        val sb = StringBuilder(lut.data.size * 10)
        sb.append("# Generated by Bindas Cam\n")
        sb.append("TITLE \"${lut.title}\"\n")
        sb.append("LUT_3D_SIZE ${lut.size}\n")
        sb.append(
            String.format(
                Locale.US,
                "DOMAIN_MIN %.6f %.6f %.6f\n",
                lut.domainMin[0], lut.domainMin[1], lut.domainMin[2]
            )
        )
        sb.append(
            String.format(
                Locale.US,
                "DOMAIN_MAX %.6f %.6f %.6f\n",
                lut.domainMax[0], lut.domainMax[1], lut.domainMax[2]
            )
        )
        var i = 0
        while (i < lut.data.size) {
            sb.append(
                String.format(
                    Locale.US,
                    "%.6f %.6f %.6f\n",
                    lut.data[i], lut.data[i + 1], lut.data[i + 2]
                )
            )
            i += 3
        }
        return sb.toString()
    }

    /**
     * Builds a procedural 17³ 3D LUT by evaluating a custom color transfer lambda on every lattice node.
     */
    fun generateProcedural(
        title: String,
        size: Int = 17,
        transform: (r: Float, g: Float, b: Float) -> Triple<Float, Float, Float>
    ): CubeLut3D {
        val data = FloatArray(size * size * size * 3)
        val denom = (size - 1).toFloat()
        var idx = 0
        for (bi in 0 until size) {
            val b = bi / denom
            for (gi in 0 until size) {
                val g = gi / denom
                for (ri in 0 until size) {
                    val r = ri / denom
                    val (nr, ng, nb) = transform(r, g, b)
                    data[idx++] = nr.coerceIn(0f, 1f)
                    data[idx++] = ng.coerceIn(0f, 1f)
                    data[idx++] = nb.coerceIn(0f, 1f)
                }
            }
        }
        return CubeLut3D(title = title, size = size, data = data)
    }
}
