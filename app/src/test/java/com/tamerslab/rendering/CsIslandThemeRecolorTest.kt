package com.tamerslab.rendering

import com.tamerslab.ui.theme.AppTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Unit tests for the temporary debug-only CS island theme recolor (owner round 4, recipe v5:
 * dominant-hue band shift that keeps authored decoration colours and texture detail).
 *
 * The recolor core and the GLB texture parser are deliberately Android-free, so both are exercised
 * here on the JVM. The Filament/upload half of [CsIslandThemeRecolor] is main-thread GPU work and is
 * not unit-testable without an Engine.
 */
class CsIslandThemeRecolorTest {

    private val redPalette = CsIslandPalette(primary = 0xFFFF0000.toInt())
    private val greenPalette = CsIslandPalette(primary = 0xFF00FF00.toInt())
    private val bluePalette = CsIslandPalette(primary = 0xFF0000FF.toInt())

    // ---- pure recolor core (recipe v5) ----

    @Test
    fun nearDominantHueMovesToTheThemeHue() {
        // A vivid red image has dominant hue 0; the dominant family follows the theme hue while the
        // authored saturation/value shading is kept.
        val image = IntArray(64) { argb(255, 0, 0) } +
            IntArray(8) { argb(128, 128, 128) } +
            IntArray(4) { argb(255, 0, 0, alpha = 0) }
        val onRed = recolorIslandPixels(image, redPalette)
        val onBlue = recolorIslandPixels(image, bluePalette)
        assertEquals(0f, hueOf(onRed[0]), 0.02f)
        assertEquals(2f / 3f, hueOf(onBlue[0]), 0.02f)
        assertEquals(0.97f, saturationOf(onBlue[0]), 0.02f)
        assertEquals(0.97f, valueOf(onBlue[0]), 0.02f)
    }

    @Test
    fun pixelsFarFromTheDominantHueKeepTheirAuthoredHue() {
        // Red is the dominant (turf) hue and the single green pixel is 1/3 turn away, far outside the
        // 0.22-turn band: it must keep its authored green, while the red family turns blue.
        val green = argb(0, 255, 0)
        val image = IntArray(64) { argb(255, 0, 0) } + intArrayOf(green)
        val output = recolorIslandPixels(image, bluePalette)
        assertEquals(2f / 3f, hueOf(output[0]), 0.02f)
        assertEquals(1f / 3f, hueOf(output[64]), 0.02f)
    }

    @Test
    fun pixelsInsideTheFadeBandBlendPartiallyTowardTheTheme() {
        // Hue 0.15 is 0.148 turn from the dominant red hue: band weight ~0.51, so the output hue is
        // roughly halfway between the authored 0.15 and the shifted green-theme value ~0.37.
        val target = argb(255, 230, 0)
        val image = IntArray(64) { argb(255, 0, 0) } + intArrayOf(target)
        val output = recolorIslandPixels(image, greenPalette)
        val fadedHue = hueOf(output[64])
        assertTrue("band pixel $fadedHue did not blend partially", fadedHue in 0.24f..0.29f)
    }

    @Test
    fun dominantHueIsACircularMeanNotALinearAverage() {
        // Hues 0.05 and 0.95 average to 0.5 linearly, but to 0.0 on the colour wheel. Shifting from
        // a green theme (hue 1/3) must keep both near 1/3; a linear average would split them to
        // ~0.22/0.45.
        val image = IntArray(32) { argb(255, 77, 0) } + IntArray(32) { argb(255, 0, 77) }
        val output = recolorIslandPixels(image, greenPalette)
        for (pixel in output) assertEquals(1f / 3f, hueOf(pixel), 0.03f)
    }

    @Test
    fun hueShiftWrapsCorrectlyAroundTheWheel() {
        // Dominant hue ~0.95 (magenta-red) and a near-band pixel at hue 0.96: shifting onto a red
        // theme (hue 0) must wrap across 1.0 and land near 0, not stay near 0.96.
        val image = IntArray(40) { argb(255, 0, 77) } + intArrayOf(argb(255, 0, 61))
        val output = recolorIslandPixels(image, redPalette)
        val wrappedHue = hueOf(output[40])
        assertTrue("wrapped hue $wrappedHue stayed near the authored hue", wrappedHue < 0.03f || wrappedHue > 0.97f)
        for (index in 0 until 40) {
            val hue = hueOf(output[index])
            assertTrue("dominant pixel $hue did not wrap onto the theme hue", hue < 0.03f || hue > 0.97f)
        }
    }

    @Test
    fun whiteAndGreyPixelsKeepTheirNeutralColour() {
        // White/grey stone has no saturation, so it must not be tinted by the theme (only dimmed by
        // the detail-preserving value scale).
        val white = argb(255, 255, 255)
        val grey = argb(128, 128, 128)
        val image = IntArray(32) { argb(255, 0, 0) } + intArrayOf(white, grey)
        val output = recolorIslandPixels(image, bluePalette)
        val recoloredWhite = output[32]
        val recoloredGrey = output[33]
        assertEquals(0f, saturationOf(recoloredWhite), 0.01f)
        assertEquals(247, recoloredWhite shr 16 and 0xFF)
        assertEquals(247, recoloredWhite shr 8 and 0xFF)
        assertEquals(247, recoloredWhite and 0xFF)
        assertEquals(0f, saturationOf(recoloredGrey), 0.01f)
        assertEquals(124, recoloredGrey shr 16 and 0xFF)
        assertEquals(124, recoloredGrey shr 8 and 0xFF)
        assertEquals(124, recoloredGrey and 0xFF)
        assertEquals(255, recoloredGrey ushr 24 and 0xFF)
    }

    @Test
    fun authoredDetailVarianceIsPreserved() {
        val sourceValues = intArrayOf(255, 204, 153, 102, 51)
        val image = IntArray(sourceValues.size) { argb(sourceValues[it], 0, 0) }
        val output = recolorIslandPixels(image, bluePalette)
        val recoloredValues = FloatArray(output.size) { valueOf(output[it]) }
        for (index in output.indices) {
            assertEquals(2f / 3f, hueOf(output[index]), 0.02f)
            assertEquals(
                "detail value changed too much at $index",
                sourceValues[index] / 255f * 0.97f,
                recoloredValues[index],
                0.03f,
            )
        }
        // The authored light/dark ramp must remain strictly ordered (not flattened).
        for (index in 1 until recoloredValues.size) {
            assertTrue("detail variance was flattened at $index", recoloredValues[index] < recoloredValues[index - 1])
        }
    }

    @Test
    fun flatGreyscaleImageDoesNotCrashAndStaysNeutral() {
        val grey = argb(128, 128, 128)
        val output = recolorIslandPixels(IntArray(16) { grey }, bluePalette)
        for (pixel in output) {
            assertEquals(0f, saturationOf(pixel), 0.01f)
            assertEquals(124, pixel shr 16 and 0xFF)
            assertEquals(124, pixel shr 8 and 0xFF)
            assertEquals(124, pixel and 0xFF)
            assertEquals(255, pixel ushr 24 and 0xFF)
        }
    }

    @Test
    fun alphaIsPreservedByteExactly() {
        val alphas = intArrayOf(0, 1, 16, 17, 128, 254, 255)
        val image = IntArray(alphas.size) { argb(255, 0, 0, alpha = alphas[it]) }
        val output = recolorIslandPixels(image, bluePalette)
        for (index in alphas.indices) {
            assertEquals("alpha changed at $index", alphas[index], output[index] ushr 24 and 0xFF)
        }
    }

    @Test
    fun transparentPixelsStayTransparent() {
        val image = intArrayOf(argb(255, 0, 0, alpha = 0), argb(255, 255, 255, alpha = 0))
        val output = recolorIslandPixels(image, bluePalette)
        for (pixel in output) assertEquals(0, pixel ushr 24 and 0xFF)
    }

    @Test
    fun emptyInputProducesEmptyOutput() {
        assertArrayEquals(IntArray(0), recolorIslandPixels(IntArray(0), bluePalette))
    }

    @Test
    fun recolorIsPureAndDoesNotMutateItsInput() {
        val input = intArrayOf(argb(255, 0, 0), argb(0, 255, 0), argb(20, 60, 200))
        val copy = input.copyOf()
        val first = recolorIslandPixels(input, bluePalette)
        val second = recolorIslandPixels(input, bluePalette)
        assertArrayEquals("recolor mutated the source pixels", copy, input)
        assertArrayEquals("recolor is not deterministic", first, second)
    }

    // ---- fade overlay materials (never hue-recolored, tinted with the theme background) ----

    @Test
    fun fadeOverlayMaterialsAreClassifiedSeparately() {
        assertTrue(isFadeMaterial("cs_island_01_tex1_fade"))
        assertTrue(isFadeMaterial("cs_island_05_obj1_fade"))
        assertFalse(isFadeMaterial("cs_island_01_tex1_opaque"))
        assertFalse(isFadeMaterial("cs_island_01_tex1_mask"))
        assertFalse(isFadeMaterial("cs_island_02_obj1_opaque"))
        assertFalse(isFadeMaterial("island_glow_overlay_baked"))
    }

    @Test
    fun fadeOverlayTintFollowsTheThemeBackgroundColour() {
        // The fade overlay's emissiveFactor must be the LINEARIZED app background colour (Filament
        // emissiveFactor is linear; the rebuilt assets bake the linear default), so the island
        // bottom blends into the backdrop in every theme.
        val helper = backgroundEmissiveFactor(AppTheme.VB_HELPER)
        assertEquals(0.0086f, helper[0], 0.002f)
        assertEquals(0.0065f, helper[1], 0.002f)
        assertEquals(0.0203f, helper[2], 0.002f)
        val arena = backgroundEmissiveFactor(AppTheme.VB_ARENA)
        assertEquals(0.8796f, arena[0], 0.01f)
        assertEquals(0.9047f, arena[1], 0.01f)
        assertEquals(0.8879f, arena[2], 0.01f)
    }

    // ---- embedded GLB texture parser ----

    @Test
    fun parsesCsIslandMaterialsAndTheirEmbeddedPngSlices() {
        val pngA = byteArrayOf(1, 2, 3, 4, 5)
        val pngB = byteArrayOf(9, 8, 7)
        val parsed = parseCsIslandGlb(
            buildGlb(
                json = """
                    {
                      "materials": [
                        {"name": "cs_island_01_tex1_opaque", "emissiveTexture": {"index": 1}},
                        {"name": "cs_island_01_obj1_opaque", "emissiveTexture": {"index": 0}},
                        {"name": "shipped_island_material", "emissiveTexture": {"index": 0}}
                      ],
                      "textures": [
                        {"sampler": 0, "source": 0},
                        {"sampler": 0, "source": 1}
                      ],
                      "images": [
                        {"mimeType": "image/png", "bufferView": 0},
                        {"mimeType": "image/png", "bufferView": 1}
                      ],
                      "bufferViews": [
                        {"buffer": 0, "byteOffset": 0, "byteLength": ${pngA.size}},
                        {"buffer": 0, "byteOffset": ${pngA.size}, "byteLength": ${pngB.size}}
                      ],
                      "samplers": [
                        {"magFilter": 9729, "minFilter": 9987, "wrapS": 33071, "wrapT": 33071}
                      ]
                    }
                """.trimIndent(),
                bin = pngA + pngB,
            ),
        )
        assertEquals(
            setOf("cs_island_01_tex1_opaque", "cs_island_01_obj1_opaque"),
            parsed.materialImages.keys,
        )
        assertEquals("image1", parsed.materialImages.getValue("cs_island_01_tex1_opaque"))
        assertEquals("image0", parsed.materialImages.getValue("cs_island_01_obj1_opaque"))
        assertArrayEquals(pngA, parsed.images.getValue("image0"))
        assertArrayEquals(pngB, parsed.images.getValue("image1"))
        assertEquals(
            CsIslandSamplerSpec(minFilter = 9987, magFilter = 9729, wrapS = 33071, wrapT = 33071),
            parsed.samplers.getValue("cs_island_01_tex1_opaque"),
        )
    }

    @Test
    fun rejectsGlbWithoutPlaceholderMaterials() {
        val error = assertThrows(IllegalStateException::class.java) {
            parseCsIslandGlb(
                buildGlb(
                    json = """
                        {
                          "materials": [
                            {"name": "shipped_island_top_baked", "emissiveTexture": {"index": 0}}
                          ],
                          "textures": [{"sampler": 0, "source": 0}],
                          "images": [{"mimeType": "image/png", "bufferView": 0}],
                          "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 3}]
                        }
                    """.trimIndent(),
                    bin = byteArrayOf(1, 2, 3),
                ),
            )
        }
        // The parser must never invent a recolor for shipped materials; the controller turns the
        // throw into "keep the authored look" (fail-safe).
        assertTrue(error.message.orEmpty().contains("cs_island_"))
    }

    @Test
    fun rejectsPlaceholderMaterialWithoutEmissiveTexture() {
        val error = assertThrows(IllegalStateException::class.java) {
            parseCsIslandGlb(
                buildGlb(
                    json = """
                        {
                          "materials": [{"name": "cs_island_01_tex1_opaque"}],
                          "textures": [],
                          "images": [],
                          "bufferViews": []
                        }
                    """.trimIndent(),
                    bin = byteArrayOf(1, 2, 3),
                ),
            )
        }
        assertTrue(error.message.orEmpty().contains("emissiveTexture"))
    }

    @Test
    fun rejectsNonGlbBytes() {
        assertThrows(IllegalArgumentException::class.java) {
            parseCsIslandGlb(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12))
        }
    }

    // ---- helpers ----

    private fun argb(r: Int, g: Int, b: Int, alpha: Int = 255): Int =
        (alpha shl 24) or (r shl 16) or (g shl 8) or b

    /** Hue in turns [0, 1), so the tests assert against the recipe's own colour wheel. */
    private fun hueOf(color: Int): Float {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val delta = max - minOf(r, g, b)
        if (delta <= 1e-6f) return 0f
        return when (max) {
            r -> {
                val hue = (g - b) / delta / 6f
                if (hue < 0f) hue + 1f else hue
            }
            g -> ((b - r) / delta + 2f) / 6f
            else -> ((r - g) / delta + 4f) / 6f
        }
    }

    private fun saturationOf(color: Int): Float {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        return if (max <= 0f) 0f else (max - minOf(r, g, b)) / max
    }

    private fun valueOf(color: Int): Float =
        maxOf((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF) / 255f

    /** Minimal binary glTF writer so the parser can be tested without shipping a real asset. */
    private fun buildGlb(json: String, bin: ByteArray): ByteArray {
        val jsonBytes = json.toByteArray(Charsets.UTF_8)
        val paddedJson = jsonBytes + ByteArray((4 - jsonBytes.size % 4) % 4) { ' '.code.toByte() }
        val paddedBin = bin + ByteArray((4 - bin.size % 4) % 4)
        val total = 12 + 8 + paddedJson.size + 8 + paddedBin.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(GLB_MAGIC)
            putInt(2)
            putInt(total)
            putInt(paddedJson.size)
            putInt(GLB_JSON_CHUNK)
            put(paddedJson)
            putInt(paddedBin.size)
            putInt(GLB_BIN_CHUNK)
            put(paddedBin)
        }.array()
    }

    private companion object {
        const val GLB_MAGIC = 0x46546C67
        const val GLB_JSON_CHUNK = 0x4E4F534A
        const val GLB_BIN_CHUNK = 0x004E4942
    }
}
