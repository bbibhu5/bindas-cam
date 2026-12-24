package com.bindascam

import com.bindascam.domain.lut.CubeLutParser
import com.bindascam.domain.lut.XmpPresetParser
import com.bindascam.domain.model.CaptureMode
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.processing.ComputationalPhotoPipeline
import com.bindascam.domain.processing.LiveScopeAnalyzer
import com.bindascam.domain.processing.OnDeviceAiUpscaler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Bindas Cam's core LUT, Adobe XMP preset parser, color grading JSON,
 * Astro 500-rule, and real-time scope math.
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
    fun xmpPresetParser_parsesAdobeLightroomXmp() {
        val sampleXmp = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
                crs:PresetName="Warm Portrait"
                crs:Exposure2012="+0.30"
                crs:Contrast2012="+15"
                crs:Highlights2012="-25"
                crs:Shadows2012="+30"
                crs:Temperature="7200"
                crs:Tint="+8"
                crs:Vibrance="+20"
                crs:Saturation="+5"
                crs:PostCropVignetteAmount="-25"
                crs:GrainAmount="10" />
             </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val parsed = XmpPresetParser.parse(sampleXmp).getOrThrow()
        assertEquals("Warm Portrait", parsed.name)
        assertEquals(0.30f, parsed.exposureEv, 0.001f)
        assertEquals(0.15f, parsed.contrast, 0.001f)
        assertEquals(-0.25f, parsed.highlights, 0.001f)
        assertEquals(0.30f, parsed.shadows, 0.001f)
        assertEquals(0.25f, parsed.vignetteAmount, 0.001f)
        assertEquals(0.10f, parsed.grainAmount, 0.001f)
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

    @Test
    fun captureMode_carouselModesHasNoNulls() {
        val initial: CaptureMode = CaptureMode.StandardPhoto
        assertEquals("photo", initial.id)
        val modes = CaptureMode.carouselModes
        assertTrue(modes.isNotEmpty())
        modes.forEach { mode ->
            assertTrue("Mode id should not be blank", mode.id.isNotBlank())
            assertTrue("Mode label should not be blank", mode.label.isNotBlank())
        }
    }

    @Test
    fun onDeviceAiUpscaler_preservesAspectAndRespectsSafeCap() {
        val (w8, h8) = OnDeviceAiUpscaler.computeSafeTargetDimensions(600, 800, factor = 8, maxOutputEdge = 6400)
        assertEquals(4800, w8)
        assertEquals(6400, h8)

        val (cappedW, cappedH) = OnDeviceAiUpscaler.computeSafeTargetDimensions(3000, 4000, factor = 8, maxOutputEdge = 6400)
        assertEquals(4800, cappedW)
        assertEquals(6400, cappedH)
    }
}
