package br.com.flavio.cyberbreach.ocr

import br.com.flavio.cyberbreach.model.OcrTokenBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HexTokenNormalizerTest {

    @Test
    fun normalizesExactAndFuzzyTokens() {
        assertEquals("1C", HexTokenNormalizer.normalizePair("1C")?.first)
        assertEquals("1C", HexTokenNormalizer.normalizePair("IC")?.first)
        assertEquals("1C", HexTokenNormalizer.normalizePair("lC")?.first)
        assertEquals("55", HexTokenNormalizer.normalizePair("SS")?.first)
        assertEquals("7A", HexTokenNormalizer.normalizePair("74")?.first)
        assertEquals("BD", HexTokenNormalizer.normalizePair("8D")?.first)
        assertEquals("E9", HexTokenNormalizer.normalizePair("E8")?.first)
        assertEquals("FF", HexTokenNormalizer.normalizePair("EF")?.first)
    }

    @Test
    fun rejectsUiStopWordsAndNoise() {
        assertNull(HexTokenNormalizer.normalizePair("DE"))
        assertNull(HexTokenNormalizer.normalizePair("TO"))
        assertNull(HexTokenNormalizer.normalizePair("V1"))
        val tokens = HexTokenNormalizer.extractTokens(
            listOf(
                OcrTokenBox("CODE", 0f, 0f, 50f, 20f),
                OcrTokenBox("MATRIX", 60f, 0f, 120f, 20f),
                OcrTokenBox("DATAMINE", 130f, 0f, 220f, 20f),
                OcrTokenBox("1C", 10f, 50f, 40f, 70f)
            )
        )
        assertEquals(listOf("1C"), tokens.map { it.code })
    }

    @Test
    fun splitsConcatenatedHexStringsWithProportionalBoxes() {
        val tokens = HexTokenNormalizer.extractTokens(
            listOf(OcrTokenBox("1C55BD", 100f, 100f, 220f, 130f))
        )
        assertEquals(listOf("1C", "55", "BD"), tokens.map { it.code })
        assertEquals(100f, tokens[0].box.left, 0.1f)
        assertEquals(140f, tokens[0].box.right, 0.1f)
        assertEquals(180f, tokens[2].box.left, 0.1f)
        assertEquals(220f, tokens[2].box.right, 0.1f)
    }

    @Test
    fun mergesAdjacentSingleCharBoxes() {
        val tokens = HexTokenNormalizer.extractTokens(
            listOf(
                OcrTokenBox("1", 50f, 100f, 65f, 125f),
                OcrTokenBox("C", 68f, 101f, 84f, 126f),
                OcrTokenBox("55", 130f, 100f, 165f, 125f)
            )
        )
        assertEquals(listOf("1C", "55"), tokens.map { it.code })
    }

    @Test
    fun normalizesTvBloomVariantsAndRejectsTimerDigits() {
        assertEquals("55", HexTokenNormalizer.normalizePair("66")?.first)
        assertEquals("55", HexTokenNormalizer.normalizePair("65")?.first)
        assertEquals("55", HexTokenNormalizer.normalizePair("56")?.first)
        assertEquals("BD", HexTokenNormalizer.normalizePair("80")?.first)
        assertEquals("BD", HexTokenNormalizer.normalizePair("B0")?.first)
        assertEquals("BD", HexTokenNormalizer.normalizePair("BO")?.first)
        assertEquals("7A", HexTokenNormalizer.normalizePair("2A")?.first)
        assertEquals("E9", HexTokenNormalizer.normalizePair("ED")?.first)

        // Digitos de cronometro (ex: 30.00) e stop-words PT-BR nao podem virar tokens
        assertNull(HexTokenNormalizer.normalizePair("30"))
        assertNull(HexTokenNormalizer.normalizePair("00"))

        val tokens = HexTokenNormalizer.extractTokens(
            listOf(
                OcrTokenBox("BRECHA", 0f, 0f, 80f, 20f),
                OcrTokenBox("NAVEGACAO", 100f, 0f, 220f, 20f),
                OcrTokenBox("30", 240f, 0f, 270f, 20f),
                OcrTokenBox("00", 275f, 0f, 305f, 20f),
                OcrTokenBox("22.56", 310f, 0f, 360f, 20f),
                OcrTokenBox("30.00", 365f, 0f, 415f, 20f),
                OcrTokenBox("22:56", 420f, 0f, 470f, 20f),
                OcrTokenBox("10C", 10f, 60f, 40f, 82f),
                OcrTokenBox("7A", 50f, 60f, 80f, 82f)
            )
        )
        assertEquals(listOf("1C", "7A"), tokens.map { it.code })
    }
}
