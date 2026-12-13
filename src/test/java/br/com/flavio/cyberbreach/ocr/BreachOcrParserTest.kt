package br.com.flavio.cyberbreach.ocr

import br.com.flavio.cyberbreach.model.OcrTokenBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreachOcrParserTest {

    @Test
    fun reconstructs5x5MatrixAnd3DaemonsFromSyntheticBoxes() {
        val expectedMatrix = listOf(
            listOf("55", "1C", "BD", "E9", "7A"),
            listOf("7A", "55", "FF", "1C", "BD"),
            listOf("BD", "E9", "1C", "55", "E9"),
            listOf("1C", "7A", "55", "BD", "FF"),
            listOf("E9", "BD", "7A", "FF", "55")
        )

        val boxes = mutableListOf<OcrTokenBox>()
        // Titulos de UI simulados
        boxes.add(OcrTokenBox("CODE", 80f, 40f, 150f, 65f))
        boxes.add(OcrTokenBox("MATRIX", 160f, 40f, 260f, 65f))
        boxes.add(OcrTokenBox("SEQUENCE", 650f, 40f, 780f, 65f))

        // Matriz 5x5 a esquerda (x = 100..420)
        for (r in 0 until 5) {
            for (c in 0 until 5) {
                val x = 100f + c * 75f
                val y = 140f + r * 65f
                boxes.add(OcrTokenBox(expectedMatrix[r][c], x, y, x + 36f, y + 26f))
            }
        }

        // 3 daemons a direita (x = 640..840) + texto de descricao bem a direita
        val expectedDaemons = listOf(
            listOf("1C", "55"),
            listOf("55", "E9", "BD"),
            listOf("7A", "FF", "1C", "55")
        )
        expectedDaemons.forEachIndexed { dIdx, seq ->
            val y = 150f + dIdx * 95f
            seq.forEachIndexed { tIdx, code ->
                val x = 640f + tIdx * 54f
                boxes.add(OcrTokenBox(code, x, y, x + 34f, y + 24f))
            }
            boxes.add(OcrTokenBox("DATAMINE", 960f, y, 1080f, y + 24f))
            boxes.add(OcrTokenBox("V${dIdx + 1}", 1090f, y, 1130f, y + 24f))
        }

        val parsed = BreachOcrParser.parse(boxes, imageWidth = 1280, imageHeight = 720)

        assertEquals(5, parsed.matrix.size)
        assertEquals(0, parsed.missingMatrixCells)
        for (r in 0 until 5) {
            assertEquals(expectedMatrix[r], parsed.matrix[r].map { it.code })
        }
        assertEquals(expectedDaemons, parsed.daemons)
        assertTrue(parsed.qualityScore > 0.85f)
    }

    @Test
    fun marksMissingCellIn6x6Matrix() {
        val codes = listOf("1C", "55", "7A", "BD", "E9", "FF")
        val boxes = mutableListOf<OcrTokenBox>()

        for (r in 0 until 6) {
            for (c in 0 until 6) {
                if (r == 2 && c == 3) continue // Celula ausente
                val x = 80f + c * 68f
                val y = 120f + r * 60f
                boxes.add(OcrTokenBox(codes[(r + c) % codes.size], x, y, x + 32f, y + 22f))
            }
        }

        // 2 daemons a direita
        boxes.add(OcrTokenBox("1C", 680f, 150f, 712f, 172f))
        boxes.add(OcrTokenBox("55", 730f, 150f, 762f, 172f))
        boxes.add(OcrTokenBox("BD", 680f, 230f, 712f, 252f))
        boxes.add(OcrTokenBox("E9", 730f, 230f, 762f, 252f))

        val parsed = BreachOcrParser.parse(boxes, imageWidth = 1200, imageHeight = 720)

        assertEquals(6, parsed.matrix.size)
        assertEquals(1, parsed.missingMatrixCells)
        assertEquals("", parsed.matrix[2][3].code)
    }

    @Test
    fun ignoresSmallBackgroundDecorHexAndHandlesTiltedMatrix() {
        val expected = listOf(
            listOf("55", "BD", "7A", "7A", "7A", "1C"),
            listOf("E9", "1C", "7A", "E9", "1C", "BD"),
            listOf("1C", "BD", "55", "7A", "7A", "BD"),
            listOf("55", "E9", "1C", "BD", "7A", "1C"),
            listOf("55", "E9", "7A", "E9", "BD", "1C"),
            listOf("55", "E9", "7A", "E9", "E9", "E9")
        )
        val boxes = mutableListOf<OcrTokenBox>()
        val slope = -0.06f // ~3.5 graus de inclinacao da foto de TV

        for (r in 0 until 6) {
            for (c in 0 until 6) {
                val x = 120f + c * 70f
                val y = 200f + r * 58f + slope * (x - 120f)
                boxes.add(OcrTokenBox(expected[r][c], x, y, x + 34f, y + 26f))
            }
        }

        // Daemons a direita com mesma inclinacao
        val daemons = listOf(
            listOf("7A", "E9"),
            listOf("E9", "BD", "1C"),
            listOf("55", "55", "E9")
        )
        daemons.forEachIndexed { dIdx, seq ->
            seq.forEachIndexed { tIdx, code ->
                val x = 700f + tIdx * 52f
                val y = 220f + dIdx * 64f + slope * (x - 120f)
                boxes.add(OcrTokenBox(code, x, y, x + 34f, y + 26f))
            }
        }

        // Bloco decorativo pequeno no papel de parede abaixo da matriz (altura 11px vs 26px)
        for (r in 0 until 4) {
            for (c in 0 until 5) {
                val x = 350f + c * 28f
                val y = 620f + r * 16f
                boxes.add(OcrTokenBox("1C", x, y, x + 16f, y + 11f))
            }
        }

        val parsed = BreachOcrParser.parse(boxes, imageWidth = 1200, imageHeight = 900)

        assertEquals(6, parsed.matrix.size)
        assertEquals(0, parsed.missingMatrixCells)
        for (r in 0 until 6) {
            assertEquals(expected[r], parsed.matrix[r].map { it.code })
        }
        assertEquals(daemons, parsed.daemons)
    }
}
