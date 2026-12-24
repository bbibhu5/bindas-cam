package com.bindascam

import com.bindascam.domain.lut.CubeLutParser
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.processing.ComputationalPhotoPipeline
import com.bindascam.domain.processing.LiveScopeAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Bindas Cam's core LUT, color grading JSON, Astro 500-rule,
 * and real-time scope math.
 */
class BindasCamCoreTest {

    @Test
    fun cubeLut_identityParseAndTrilinearRoundTrip() {
        val identity = CubeLutParser.generateProcedural("IdentityTest", size = 5) { r, g, b ->
            Triple(r, g, b)
        }
        val cubeStr = CubeLutParser.exportToCubeString(identity)
        val parsed = CubeLutParser.parse(cubeStr).getOrThrow()

        assertEquals("IdentityTest", parsed.title)
        assertEquals(5, parsed.size)

        val out = FloatArray(3)
        parsed.sampleTrilinear(0.37f, 0.62f, 0.85f, out)
        assertEquals(0.37f, out[0], 0.01f)
        assertEquals(0.62f, out[1], 0.01f)
        assertEquals(0.85f, out[2], 0.01f)
    }

    @Test
    fun colorGradeConfig_jsonSerializationRoundTrip() {
        val original = ColorGradeConfig.LEICA_SUMMILUX
        val json = original.toJson()
        val restored = ColorGradeConfig.fromJson(json).getOrThrow()

        assertEquals(original.name, restored.name)
        assertEquals(original.contrast, restored.contrast, 0.0001f)
        assertEquals(original.grainAmount, restored.grainAmount, 0.0001f)
        assertEquals(original.splitShadowHue, restored.splitShadowHue, 0.0001f)
    }

    @Test
    fun astro500Rule_computesSafeExposureSeconds() {
        val main24mm = ComputationalPhotoPipeline.calculateAstro500RuleSeconds(24f)
        assertEquals(20.83f, main24mm, 0.1f)

        val tele100mm = ComputationalPhotoPipeline.calculateAstro500RuleSeconds(100f)
        assertEquals(5.0f, tele100mm, 0.01f)
    }

    @Test
    fun liveScopeAnalyzer_detectsOverexposureAndHistogram() {
        val w = 64
        val h = 64
        val brightPlane = ByteArray(w * h) { 250.toByte() }
        val telemetry = LiveScopeAnalyzer.analyzeLumaPlane(brightPlane, w, h, w)

        assertTrue("Expected >90% overexposed", telemetry.overexposedFraction > 0.9f)
        assertEquals(32, telemetry.lumaBins.size)
    }
}
