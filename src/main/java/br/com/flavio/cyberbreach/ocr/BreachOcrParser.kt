package br.com.flavio.cyberbreach.ocr

import br.com.flavio.cyberbreach.model.NormalizedToken
import br.com.flavio.cyberbreach.model.OcrTokenBox
import br.com.flavio.cyberbreach.model.ParsedBreachPuzzle
import br.com.flavio.cyberbreach.model.ParsedCell
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reconstroi a matriz N x N (esquerda) e as sequencias alvo / daemons (direita)
 * a partir das caixas de texto retornadas pelo OCR.
 */
object BreachOcrParser {

    fun parse(
        rawBoxes: List<OcrTokenBox>,
        imageWidth: Int,
        imageHeight: Int,
        passName: String = "ORIGINAL"
    ): ParsedBreachPuzzle {
        val rawTokens = HexTokenNormalizer.extractTokens(rawBoxes)
        val tokens = filterMainScaleTokens(rawTokens)
        if (tokens.isEmpty()) {
            return ParsedBreachPuzzle(
                matrix = emptyList(),
                daemons = emptyList(),
                qualityScore = 0f,
                missingMatrixCells = 0,
                passUsed = passName,
                warnings = listOf("Nenhum código hexadecimal reconhecido na imagem.")
            )
        }

        val medH = median(tokens.map { it.box.height }).coerceAtLeast(10f)
        val medW = median(tokens.map { it.box.width }).coerceAtLeast(10f)

        val splitX = findMatrixDaemonSplitX(tokens, medW, imageWidth.toFloat())
        val leftTokens = tokens.filter { it.box.centerX < splitX }
        val rightTokens = tokens.filter { it.box.centerX >= splitX }

        val matrixResult = reconstructMatrix(leftTokens, medW, medH)
        val filteredRightTokens = if (matrixResult.matrix.isNotEmpty()) {
            val yMin = matrixResult.minY - medH * 1.6f
            val yMax = matrixResult.maxY + medH * 1.6f
            rightTokens.filter { it.box.centerY in yMin..yMax }
        } else {
            rightTokens
        }
        val daemons = reconstructDaemons(filteredRightTokens, medW, medH, matrixResult.slope)

        val warnings = mutableListOf<String>()
        if (matrixResult.matrix.isEmpty()) {
            warnings.add("Matriz não identificada com clareza.")
        } else if (matrixResult.missingCells > 0) {
            warnings.add("${matrixResult.missingCells} célula(s) não detectada(s) — toque para preencher.")
        }
        if (daemons.isEmpty()) {
            warnings.add("Nenhuma sequência alvo detectada à direita.")
        }

        val quality = computeQuality(matrixResult.matrix, matrixResult.missingCells, daemons, leftTokens)

        return ParsedBreachPuzzle(
            matrix = matrixResult.matrix,
            daemons = daemons,
            qualityScore = quality,
            missingMatrixCells = matrixResult.missingCells,
            passUsed = passName,
            warnings = warnings
        )
    }

    /**
     * Combina multiplos passes de OCR escolhendo o melhor resultado como base
     * e preenchendo celulas faltantes ou incertas com leituras de maior confianca dos outros passes.
     */
    fun mergeBest(results: List<ParsedBreachPuzzle>): ParsedBreachPuzzle {
        val valid = results.filter { it.matrix.isNotEmpty() || it.daemons.isNotEmpty() }
        if (valid.isEmpty()) {
            return results.firstOrNull() ?: ParsedBreachPuzzle(
                matrix = emptyList(),
                daemons = emptyList(),
                qualityScore = 0f,
                missingMatrixCells = 0,
                passUsed = "NONE",
                warnings = listOf("Nenhum código hexadecimal reconhecido na imagem.")
            )
        }

        val sorted = valid.sortedWith(
            compareByDescending<ParsedBreachPuzzle> { it.qualityScore }
                .thenByDescending { p -> p.matrix.sumOf { row -> row.count { it.code.isNotEmpty() } } }
        )
        val base = sorted.first()
        if (base.matrix.isEmpty() || sorted.size == 1) return base

        val n = base.matrix.size
        val mergedMatrix = base.matrix.map { it.toMutableList() }.toMutableList()

        for (other in sorted.drop(1)) {
            if (other.matrix.size != n) continue
            for (r in 0 until n) {
                if (other.matrix[r].size != n) continue
                for (c in 0 until n) {
                    val cur = mergedMatrix[r][c]
                    val alt = other.matrix[r][c]
                    if (alt.code.isEmpty()) continue
                    if (cur.code.isEmpty() || alt.confidence > cur.confidence) {
                        mergedMatrix[r][c] = alt
                    }
                }
            }
        }

        var mergedDaemons = base.daemons
        var bestDaemonTokens = mergedDaemons.sumOf { it.size }
        for (other in sorted.drop(1)) {
            val otherTokens = other.daemons.sumOf { it.size }
            if (other.daemons.size > mergedDaemons.size ||
                (other.daemons.size == mergedDaemons.size && otherTokens > bestDaemonTokens)
            ) {
                mergedDaemons = other.daemons
                bestDaemonTokens = otherTokens
            }
        }

        val missingCells = mergedMatrix.sumOf { row -> row.count { it.code.isEmpty() } }
        val filledCells = mergedMatrix.flatten().filter { it.code.isNotEmpty() }
        val avgConf = if (filledCells.isEmpty()) 0f else filledCells.map { it.confidence }.average().toFloat()
        val totalCells = n * n
        val fillRatio = (totalCells - missingCells).toFloat() / totalCells
        val daemonBonus = if (mergedDaemons.isNotEmpty()) 0.25f else 0f
        val sizeValidity = if (n in 4..7) 0.15f else 0f
        val quality = (fillRatio * 0.45f + avgConf * 0.15f + daemonBonus + sizeValidity).coerceIn(0f, 1f)

        val warnings = mutableListOf<String>()
        if (missingCells > 0) {
            warnings.add("$missingCells célula(s) não detectada(s) — toque para preencher.")
        }
        if (mergedDaemons.isEmpty()) {
            warnings.add("Nenhuma sequência alvo detectada à direita.")
        }

        val passesUsed = sorted.map { it.passUsed }.distinct().joinToString("+")
        return ParsedBreachPuzzle(
            matrix = mergedMatrix.map { it.toList() },
            daemons = mergedDaemons,
            qualityScore = quality,
            missingMatrixCells = missingCells,
            passUsed = passesUsed,
            warnings = warnings
        )
    }

    private fun computeQuality(
        matrix: List<List<ParsedCell>>,
        missingCells: Int,
        daemons: List<List<String>>,
        leftTokens: List<NormalizedToken>
    ): Float {
        val totalCells = if (matrix.isEmpty()) 1 else matrix.size * matrix.size
        val fillRatio = if (matrix.isEmpty()) 0f else (totalCells - missingCells).toFloat() / totalCells
        val avgConf = if (leftTokens.isEmpty()) 0f else leftTokens.map { it.confidence }.average().toFloat()
        val daemonBonus = if (daemons.isNotEmpty()) 0.25f else 0f
        val sizeValidity = if (matrix.size in 4..7) 0.15f else 0f
        return (fillRatio * 0.45f + avgConf * 0.15f + daemonBonus + sizeValidity).coerceIn(0f, 1f)
    }

    /**
     * Filtra blocos decorativos pequenos no fundo da tela do Cyberpunk 2077
     * mantendo apenas os tokens na escala principal da matriz/daemons.
     */
    private fun filterMainScaleTokens(tokens: List<NormalizedToken>): List<NormalizedToken> {
        if (tokens.size < 8) return tokens
        val heights = tokens.map { it.box.height }.sorted()
        val startIdx = (heights.size * 0.35f).toInt().coerceAtMost(heights.lastIndex)
        val topSlice = heights.subList(startIdx, heights.size)
        val mainHeight = median(topSlice).coerceAtLeast(10f)
        val minH = mainHeight * 0.62f
        val maxH = mainHeight * 1.65f
        val filtered = tokens.filter { it.box.height in minH..maxH }
        return if (filtered.size >= 6) filtered else tokens
    }

    private fun findMatrixDaemonSplitX(
        tokens: List<NormalizedToken>,
        medW: Float,
        imageWidth: Float
    ): Float {
        val sortedX = tokens.sortedBy { it.box.centerX }
        if (sortedX.size < 6) {
            return if (imageWidth > 0f) imageWidth * 0.55f else Float.MAX_VALUE
        }

        // Busca o maior gap horizontal que deixe um bloco denso de matriz a esquerda (>= 9 tokens)
        var bestGap = 0f
        var bestSplitX = -1f
        val minLeftCount = minOf(9, (sortedX.size * 0.55f).roundToInt().coerceAtLeast(4))

        for (i in 0 until sortedX.size - 1) {
            val leftCount = i + 1
            val rightCount = sortedX.size - leftCount
            if (leftCount < minLeftCount || rightCount < 2) continue

            val gap = sortedX[i + 1].box.centerX - sortedX[i].box.centerX
            if (gap > bestGap) {
                bestGap = gap
                bestSplitX = (sortedX[i].box.centerX + sortedX[i + 1].box.centerX) * 0.5f
            }
        }

        if (bestSplitX > 0f && bestGap > medW * 2.1f) {
            return bestSplitX
        }

        // Fallback pela coordenada relativa quando a foto esta bem enquadrada no HUD
        return if (imageWidth > 0f) imageWidth * 0.54f else sortedX.last().box.centerX + medW
    }

    private data class MatrixBuildResult(
        val matrix: List<List<ParsedCell>>,
        val missingCells: Int,
        val minY: Float = 0f,
        val maxY: Float = 0f,
        val slope: Float = 0f
    )

    private fun reconstructMatrix(
        tokens: List<NormalizedToken>,
        medW: Float,
        medH: Float
    ): MatrixBuildResult {
        if (tokens.size < 4) return MatrixBuildResult(emptyList(), 0)

        // 1. Agrupa por linhas seguindo da esquerda para a direita (resistente a inclinacao da foto)
        val rawRows = clusterRowsTiltAware(tokens, medH * 0.58f)
        if (rawRows.isEmpty()) return MatrixBuildResult(emptyList(), 0)

        // Remove eventuais linhas espurias no topo/rodape (ex: rotulos distantes)
        val filteredRows = filterOutlierRows(rawRows)
        if (filteredRows.isEmpty()) return MatrixBuildResult(emptyList(), 0)

        val validTokens = filteredRows.flatten()
        val refX = validTokens.map { it.box.centerX }.average().toFloat()
        val slope = estimateSlope(filteredRows)

        fun corrY(tok: NormalizedToken): Float = tok.box.centerY - slope * (tok.box.centerX - refX)

        // Reagrupa linhas usando Y corrigido pela inclinacao quando ha tilt perceptivel
        val alignedRows = if (abs(slope) > 0.01f) {
            clusterByCorrectedY(validTokens, medH * 0.58f, ::corrY)
        } else {
            filteredRows
        }

        // 2. Descobre centros de colunas via clustering 1D em X
        val colClusters = clusterCenters1D(
            alignedRows.flatten().map { it.box.centerX },
            medW * 0.70f
        )

        val rowCentersRaw = alignedRows.map { row ->
            row.map { corrY(it) }.average().toFloat()
        }.sorted()

        val inferredN = inferSquareSize(
            rowCount = rowCentersRaw.size,
            colCount = colClusters.size,
            maxTokensInRow = alignedRows.maxOf { it.size }
        )

        val rowCenters = regularizeCenters(rowCentersRaw, inferredN)
        val colCenters = regularizeCenters(colClusters, inferredN)

        // 3. Associa cada token a celula (r, c) mais proxima
        val grid = Array(inferredN) { Array<NormalizedToken?>(inferredN) { null } }
        val gridDist = Array(inferredN) { FloatArray(inferredN) { Float.MAX_VALUE } }

        val rowStep = estimateStep(rowCenters).coerceAtLeast(medH * 1.1f)
        val colStep = estimateStep(colCenters).coerceAtLeast(medW * 1.1f)

        for (tok in alignedRows.flatten()) {
            val cy = corrY(tok)
            var bestR = 0
            var bestRd = Float.MAX_VALUE
            for (r in rowCenters.indices) {
                val d = abs(cy - rowCenters[r])
                if (d < bestRd) {
                    bestRd = d
                    bestR = r
                }
            }

            var bestC = 0
            var bestCd = Float.MAX_VALUE
            for (c in colCenters.indices) {
                val d = abs(tok.box.centerX - colCenters[c])
                if (d < bestCd) {
                    bestCd = d
                    bestC = c
                }
            }

            if (bestRd > rowStep * 0.72f || bestCd > colStep * 0.72f) continue
            val normDist = (bestRd / rowStep) + (bestCd / colStep) - tok.confidence * 0.15f
            if (normDist < gridDist[bestR][bestC]) {
                gridDist[bestR][bestC] = normDist
                grid[bestR][bestC] = tok
            }
        }

        var missing = 0
        val matrix = List(inferredN) { r ->
            List(inferredN) { c ->
                val tok = grid[r][c]
                if (tok == null) {
                    missing++
                    ParsedCell("", 0f)
                } else {
                    ParsedCell(tok.code, tok.confidence)
                }
            }
        }
        val minY = validTokens.minOf { it.box.centerY }
        val maxY = validTokens.maxOf { it.box.centerY }
        return MatrixBuildResult(matrix, missing, minY, maxY, slope)
    }

    private fun reconstructDaemons(
        tokens: List<NormalizedToken>,
        medW: Float,
        medH: Float,
        slope: Float
    ): List<List<String>> {
        if (tokens.isEmpty()) return emptyList()
        val rows = if (abs(slope) > 0.01f) {
            val refX = tokens.map { it.box.centerX }.average().toFloat()
            clusterByCorrectedY(tokens, medH * 0.65f) { t -> t.box.centerY - slope * (t.box.centerX - refX) }
        } else {
            clusterRowsTiltAware(tokens, medH * 0.65f)
        }
        val result = ArrayList<List<String>>(rows.size)

        for (row in rows) {
            val sorted = row.sortedBy { it.box.centerX }
            // Mantem sequencia continua a esquerda (descarta texto distante da descricao do daemon)
            val seq = ArrayList<String>(sorted.size)
            for (i in sorted.indices) {
                if (i > 0) {
                    val gap = sorted[i].box.left - sorted[i - 1].box.right
                    if (gap > medW * 2.8f) break
                }
                seq.add(sorted[i].code)
            }
            if (seq.size in 2..6) {
                result.add(seq)
            }
        }
        return result.take(5)
    }

    /**
     * Percorre tokens da esquerda para a direita associando cada token a linha cujo
     * elemento mais a direita esteja verticalmente mais proximo (tolerante a fotos inclinadas).
     */
    private fun clusterRowsTiltAware(
        tokens: List<NormalizedToken>,
        tolerance: Float
    ): List<List<NormalizedToken>> {
        val sortedX = tokens.sortedBy { it.box.centerX }
        val rows = ArrayList<MutableList<NormalizedToken>>()

        for (tok in sortedX) {
            var bestRowIdx = -1
            var bestDy = Float.MAX_VALUE
            for (i in rows.indices) {
                val lastTok = rows[i].last()
                val dy = abs(tok.box.centerY - lastTok.box.centerY)
                if (dy <= tolerance && dy < bestDy) {
                    bestDy = dy
                    bestRowIdx = i
                }
            }
            if (bestRowIdx >= 0) {
                rows[bestRowIdx].add(tok)
            } else {
                rows.add(mutableListOf(tok))
            }
        }

        return rows.sortedBy { row -> row.map { it.box.centerY }.average() }
    }

    private fun estimateSlope(rows: List<List<NormalizedToken>>): Float {
        val slopes = ArrayList<Float>()
        for (row in rows) {
            if (row.size < 3) continue
            val sorted = row.sortedBy { it.box.centerX }
            for (i in 0 until sorted.size - 1) {
                val dx = sorted[i + 1].box.centerX - sorted[i].box.centerX
                if (dx > 5f) {
                    slopes.add((sorted[i + 1].box.centerY - sorted[i].box.centerY) / dx)
                }
            }
        }
        if (slopes.isEmpty()) return 0f
        val med = median(slopes)
        return if (abs(med) < 0.25f) med else 0f
    }

    private fun clusterByCorrectedY(
        tokens: List<NormalizedToken>,
        tolerance: Float,
        ySelector: (NormalizedToken) -> Float
    ): List<List<NormalizedToken>> {
        val sorted = tokens.sortedBy(ySelector)
        val groups = ArrayList<MutableList<NormalizedToken>>()
        val groupMeans = ArrayList<Float>()

        for (tok in sorted) {
            val y = ySelector(tok)
            if (groups.isEmpty() || abs(y - groupMeans.last()) > tolerance) {
                groups.add(mutableListOf(tok))
                groupMeans.add(y)
            } else {
                val g = groups.last()
                g.add(tok)
                groupMeans[groupMeans.lastIndex] = g.map(ySelector).average().toFloat()
            }
        }
        return groups
    }

    private fun filterOutlierRows(rows: List<List<NormalizedToken>>): List<List<NormalizedToken>> {
        if (rows.size <= 4) return rows
        val ys = rows.map { it.map { t -> t.box.centerY }.average().toFloat() }
        val steps = (0 until ys.size - 1).map { ys[it + 1] - ys[it] }.filter { it > 1f }
        val medStep = if (steps.isEmpty()) return rows else median(steps)

        return rows.filterIndexed { idx, row ->
            if (row.size >= 3) return@filterIndexed true
            val distPrev = if (idx > 0) ys[idx] - ys[idx - 1] else Float.MAX_VALUE
            val distNext = if (idx + 1 < ys.size) ys[idx + 1] - ys[idx] else Float.MAX_VALUE
            val nearest = minOf(distPrev, distNext)
            nearest <= medStep * 1.85f
        }
    }

    private fun clusterCenters1D(values: List<Float>, tolerance: Float): List<Float> {
        if (values.isEmpty()) return emptyList()
        val sorted = values.sorted()
        val clusters = ArrayList<MutableList<Float>>()
        for (v in sorted) {
            if (clusters.isEmpty() || v - clusters.last().average().toFloat() > tolerance) {
                clusters.add(mutableListOf(v))
            } else {
                clusters.last().add(v)
            }
        }
        return clusters.map { it.average().toFloat() }
    }

    private fun inferSquareSize(rowCount: Int, colCount: Int, maxTokensInRow: Int): Int {
        val candidate = maxOf(rowCount, colCount, maxTokensInRow)
        return candidate.coerceIn(4, 7)
    }

    private fun regularizeCenters(centers: List<Float>, targetN: Int): List<Float> {
        if (centers.isEmpty()) return List(targetN) { it.toFloat() }
        if (centers.size == 1) return List(targetN) { centers[0] + it * 40f }
        if (centers.size == targetN) return centers.sorted()

        val sorted = centers.sorted()
        val step = estimateStep(sorted)
        if (sorted.size > targetN) {
            return sorted.take(targetN)
        }

        // Preenche eventuais lacunas internas e estende ate targetN
        val filled = ArrayList<Float>(targetN)
        filled.add(sorted.first())
        for (i in 1 until sorted.size) {
            val diff = sorted[i] - filled.last()
            val jumps = (diff / step).roundToInt().coerceAtLeast(1)
            for (k in 1 until jumps) {
                if (filled.size < targetN) {
                    filled.add(filled.last() + diff / jumps)
                }
            }
            if (filled.size < targetN) {
                filled.add(sorted[i])
            }
        }
        while (filled.size < targetN) {
            filled.add(filled.last() + step)
        }
        return filled
    }

    private fun estimateStep(sortedCenters: List<Float>): Float {
        if (sortedCenters.size < 2) return 40f
        val diffs = (0 until sortedCenters.size - 1)
            .map { sortedCenters[it + 1] - sortedCenters[it] }
            .filter { it > 1f }
        if (diffs.isEmpty()) return 40f
        val minDiff = diffs.minOrNull()!!
        // Usa apenas passos proximos ao passo unitario (descarta lacunas duplas)
        val unitDiffs = diffs.filter { it <= minDiff * 1.55f }
        return if (unitDiffs.isNotEmpty()) median(unitDiffs) else median(diffs)
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[mid - 1] + sorted[mid]) * 0.5f
        } else {
            sorted[mid]
        }
    }
}
