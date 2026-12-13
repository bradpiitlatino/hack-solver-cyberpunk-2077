package br.com.flavio.cyberbreach.model

object CanonicalHexCodes {
    val ALL: List<String> = listOf("1C", "55", "7A", "BD", "E9", "FF")
    val SET: Set<String> = ALL.toSet()
}

data class CellPos(
    val row: Int,
    val col: Int
)

data class DaemonTarget(
    val id: Int,
    val name: String,
    val sequence: List<String>,
    val enabled: Boolean = true,
    val priority: Int = 1
)

data class BreachProblem(
    val matrix: List<List<String>>,
    val daemons: List<DaemonTarget>,
    val bufferSize: Int
)

data class BreachSolution(
    val path: List<CellPos>,
    val tokens: List<String>,
    val solvedDaemonIds: Set<Int>,
    val totalEnabledDaemons: Int,
    val priorityScore: Int,
    val nodesExplored: Int,
    val elapsedMs: Long,
    val truncatedByTimeout: Boolean = false
)

data class OcrTokenBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

data class NormalizedToken(
    val code: String,
    val box: OcrTokenBox,
    val confidence: Float,
    val rawText: String
)

data class ParsedCell(
    val code: String,
    val confidence: Float
)

data class ParsedBreachPuzzle(
    val matrix: List<List<ParsedCell>>,
    val daemons: List<List<String>>,
    val qualityScore: Float,
    val missingMatrixCells: Int,
    val passUsed: String,
    val warnings: List<String>
)
