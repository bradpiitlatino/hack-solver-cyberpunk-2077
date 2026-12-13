package br.com.flavio.cyberbreach.solver

import br.com.flavio.cyberbreach.model.ParsedBreachPuzzle
import br.com.flavio.cyberbreach.model.ParsedCell

data class SamplePuzzle(
    val title: String,
    val subtitle: String,
    val bufferSize: Int,
    val puzzle: ParsedBreachPuzzle
)

object SamplePuzzles {

    fun all(): List<SamplePuzzle> = listOf(
        simple5x5(),
        overlapFiller5x5(),
        triple6x6()
    )

    fun emptyGrid(size: Int = 5): ParsedBreachPuzzle {
        val safeSize = size.coerceIn(4, 7)
        val matrix = List(safeSize) {
            List(safeSize) { ParsedCell("", 0f) }
        }
        return ParsedBreachPuzzle(
            matrix = matrix,
            daemons = listOf(listOf("1C", "55"), listOf("55", "BD", "E9")),
            qualityScore = 1f,
            missingMatrixCells = safeSize * safeSize,
            passUsed = "MANUAL",
            warnings = emptyList()
        )
    }

    private fun simple5x5(): SamplePuzzle {
        val raw = listOf(
            listOf("55", "1C", "BD", "E9", "7A"),
            listOf("7A", "55", "FF", "1C", "BD"),
            listOf("BD", "E9", "1C", "55", "E9"),
            listOf("1C", "7A", "55", "BD", "FF"),
            listOf("E9", "BD", "7A", "FF", "55")
        )
        return SamplePuzzle(
            title = "Datamine 5x5 Básico",
            subtitle = "2 daemons • buffer 5",
            bufferSize = 5,
            puzzle = toParsed(
                raw,
                listOf(
                    listOf("1C", "55"),
                    listOf("55", "E9", "BD")
                ),
                "DEMO_5X5"
            )
        )
    }

    private fun overlapFiller5x5(): SamplePuzzle {
        val raw = listOf(
            listOf("7A", "1C", "BD", "55", "E9"),
            listOf("FF", "55", "E9", "1C", "7A"),
            listOf("1C", "BD", "7A", "FF", "55"),
            listOf("E9", "7A", "55", "BD", "1C"),
            listOf("BD", "FF", "1C", "7A", "E9")
        )
        return SamplePuzzle(
            title = "Overlap + Filler 5x5",
            subtitle = "3 daemons com sobreposição • buffer 7",
            bufferSize = 7,
            puzzle = toParsed(
                raw,
                listOf(
                    listOf("1C", "55"),
                    listOf("55", "7A", "BD"),
                    listOf("BD", "E9")
                ),
                "DEMO_OVERLAP"
            )
        )
    }

    private fun triple6x6(): SamplePuzzle {
        val raw = listOf(
            listOf("E9", "1C", "55", "BD", "7A", "FF"),
            listOf("55", "BD", "7A", "E9", "1C", "55"),
            listOf("7A", "E9", "1C", "55", "FF", "BD"),
            listOf("BD", "7A", "FF", "1C", "55", "E9"),
            listOf("1C", "FF", "BD", "7A", "E9", "1C"),
            listOf("FF", "55", "E9", "1C", "BD", "7A")
        )
        return SamplePuzzle(
            title = "Rede Corporativa 6x6",
            subtitle = "3 daemons • buffer 8",
            bufferSize = 8,
            puzzle = toParsed(
                raw,
                listOf(
                    listOf("1C", "BD", "7A"),
                    listOf("7A", "55", "E9"),
                    listOf("E9", "FF", "1C")
                ),
                "DEMO_6X6"
            )
        )
    }

    private fun toParsed(
        raw: List<List<String>>,
        daemons: List<List<String>>,
        pass: String
    ): ParsedBreachPuzzle {
        return ParsedBreachPuzzle(
            matrix = raw.map { row -> row.map { ParsedCell(it, 1f) } },
            daemons = daemons,
            qualityScore = 1f,
            missingMatrixCells = 0,
            passUsed = pass,
            warnings = emptyList()
        )
    }
}
