package br.com.flavio.cyberbreach.solver

import br.com.flavio.cyberbreach.model.BreachProblem
import br.com.flavio.cyberbreach.model.BreachSolution
import br.com.flavio.cyberbreach.model.CellPos

/**
 * Solver exato e de alta performance para o minigame Breach Protocol de Cyberpunk 2077.
 *
 * Regras modeladas:
 * 1. Passo 0 deve ser escolhido na linha 0 (row == 0).
 * 2. Passos impares escolhem na mesma coluna do passo anterior; passos pares (> 0) na mesma linha.
 * 3. Nenhuma celula pode ser visitada duas vezes.
 * 4. Comprimento maximo do caminho <= bufferSize.
 * 5. Um daemon e resolvido quando sua sequencia aparece como subarray contiguo no caminho
 *    (suportando sobreposicoes / overlaps e codigos filler / ponte).
 * 6. Celulas vazias ("", "??") sao ignoradas como nao selecionaveis.
 */
object BreachSolver {

    fun solve(problem: BreachProblem, timeoutMs: Long = 1200L): BreachSolution {
        val startNs = System.nanoTime()
        val rows = problem.matrix.size
        val cols = problem.matrix.firstOrNull()?.size ?: 0
        val activeDaemons = problem.daemons.filter { it.enabled && it.sequence.isNotEmpty() }

        if (rows == 0 || cols == 0 || problem.bufferSize <= 0 || activeDaemons.isEmpty()) {
            return BreachSolution(
                path = emptyList(),
                tokens = emptyList(),
                solvedDaemonIds = emptySet(),
                totalEnabledDaemons = activeDaemons.size,
                priorityScore = 0,
                nodesExplored = 0,
                elapsedMs = 0L,
                truncatedByTimeout = false
            )
        }

        // Mapeia todos os tokens presentes para IDs inteiros 0..K-1
        val tokenToId = HashMap<String, Int>()
        fun idFor(raw: String): Int {
            val clean = raw.trim().uppercase()
            return tokenToId.getOrPut(clean) { tokenToId.size }
        }

        val grid = IntArray(rows * cols) { -1 }
        for (r in 0 until rows) {
            val rowList = problem.matrix[r]
            for (c in 0 until minOf(cols, rowList.size)) {
                val cell = rowList[c].trim().uppercase()
                if (cell.isNotEmpty() && cell != "??") {
                    grid[r * cols + c] = idFor(cell)
                }
            }
        }

        val daemonCount = activeDaemons.size
        val daemonSeqs = Array(daemonCount) { d ->
            IntArray(activeDaemons[d].sequence.size) { i ->
                idFor(activeDaemons[d].sequence[i])
            }
        }
        val alphabetSize = tokenToId.size.coerceAtLeast(1)

        // Pre-computa automato KMP para cada daemon: nextState[d][state * alphabetSize + tokenId]
        val nextStateTables = Array(daemonCount) { d ->
            buildKmpTable(daemonSeqs[d], alphabetSize)
        }

        val daemonPriorities = IntArray(daemonCount) { d -> activeDaemons[d].priority.coerceAtLeast(1) }
        val daemonLengths = IntArray(daemonCount) { d -> daemonSeqs[d].size }
        val allSolvedMask = if (daemonCount >= 31) Int.MAX_VALUE else (1 shl daemonCount) - 1
        val maxDepth = minOf(problem.bufferSize, rows * cols)
        val deadlineNs = startNs + timeoutMs.coerceAtLeast(50L) * 1_000_000L

        val visited = BooleanArray(rows * cols)
        val pathRows = IntArray(maxDepth)
        val pathCols = IntArray(maxDepth)
        val pathTokens = IntArray(maxDepth)
        val states = Array(maxDepth + 1) { IntArray(daemonCount) }

        // Buffers pre-alocados por profundidade para ordenacao de movimentos sem alocacao no loop
        val maxBranch = maxOf(rows, cols)
        val candIdxByDepth = Array(maxDepth) { IntArray(maxBranch) }
        val candScoreByDepth = Array(maxDepth) { IntArray(maxBranch) }

        var bestSolvedCount = 0
        var bestPriorityScore = 0
        var bestPathLength = Int.MAX_VALUE
        var bestRows = IntArray(0)
        var bestCols = IntArray(0)
        var bestTokens = IntArray(0)
        var bestSolvedMask = 0

        var nodes = 0
        var timedOut = false

        fun isBetter(solvedCount: Int, priorityScore: Int, pathLen: Int): Boolean {
            if (solvedCount != bestSolvedCount) return solvedCount > bestSolvedCount
            if (priorityScore != bestPriorityScore) return priorityScore > bestPriorityScore
            return pathLen < bestPathLength
        }

        fun recordSolution(solvedMask: Int, solvedCount: Int, priorityScore: Int, depth: Int) {
            bestSolvedCount = solvedCount
            bestPriorityScore = priorityScore
            bestPathLength = depth
            bestSolvedMask = solvedMask
            bestRows = pathRows.copyOf(depth)
            bestCols = pathCols.copyOf(depth)
            bestTokens = pathTokens.copyOf(depth)
        }

        fun dfs(depth: Int, prevRow: Int, prevCol: Int, solvedMask: Int, solvedCount: Int, priorityScore: Int) {
            if (timedOut) return
            nodes++
            if ((nodes and 4095) == 0 && System.nanoTime() >= deadlineNs) {
                timedOut = true
                return
            }

            if (solvedCount > 0 && isBetter(solvedCount, priorityScore, depth)) {
                recordSolution(solvedMask, solvedCount, priorityScore, depth)
            }

            if (solvedMask == allSolvedMask || depth >= maxDepth) {
                return
            }

            val remaining = maxDepth - depth

            // Upper bound: quantos daemons ainda cabem nos passos restantes
            var maxReachableCount = solvedCount
            var maxReachablePriority = priorityScore
            var minStepsNeededForOneMore = Int.MAX_VALUE
            val curState = states[depth]

            for (d in 0 until daemonCount) {
                if ((solvedMask and (1 shl d)) == 0) {
                    val needed = daemonLengths[d] - curState[d]
                    if (needed <= remaining) {
                        maxReachableCount++
                        maxReachablePriority += daemonPriorities[d]
                        if (needed < minStepsNeededForOneMore) {
                            minStepsNeededForOneMore = needed
                        }
                    }
                }
            }

            if (maxReachableCount == solvedCount) {
                // Nenhum daemon adicional pode ser completado com os slots restantes
                return
            }
            if (maxReachableCount < bestSolvedCount) return
            if (maxReachableCount == bestSolvedCount) {
                if (maxReachablePriority < bestPriorityScore) return
                if (maxReachablePriority == bestPriorityScore && depth + minStepsNeededForOneMore >= bestPathLength) {
                    return
                }
            }

            val pickFromRow = (depth and 1) == 0
            val fixedAxis = if (depth == 0) 0 else if (pickFromRow) prevRow else prevCol
            val axisLimit = if (pickFromRow) cols else rows

            val candIdx = candIdxByDepth[depth]
            val candScore = candScoreByDepth[depth]
            var candCount = 0

            for (i in 0 until axisLimit) {
                val r = if (pickFromRow) fixedAxis else i
                val c = if (pickFromRow) i else fixedAxis
                val flat = r * cols + c
                if (visited[flat]) continue
                val tok = grid[flat]
                if (tok < 0) continue

                var score = 0
                for (d in 0 until daemonCount) {
                    if ((solvedMask and (1 shl d)) != 0) continue
                    val nextSt = nextStateTables[d][curState[d] * alphabetSize + tok]
                    if (nextSt == daemonLengths[d]) {
                        score += 1000 + daemonPriorities[d] * 10
                    } else if (nextSt > curState[d]) {
                        score += 10 * nextSt
                    }
                }

                candIdx[candCount] = flat
                candScore[candCount] = score
                candCount++
            }

            if (candCount == 0) return

            // Insertion sort em arrays pequenos (max 7 elementos) - zero alocacao
            for (i in 1 until candCount) {
                val keyIdx = candIdx[i]
                val keyScore = candScore[i]
                var j = i - 1
                while (j >= 0 && candScore[j] < keyScore) {
                    candIdx[j + 1] = candIdx[j]
                    candScore[j + 1] = candScore[j]
                    j--
                }
                candIdx[j + 1] = keyIdx
                candScore[j + 1] = keyScore
            }

            val nextStateArr = states[depth + 1]
            for (k in 0 until candCount) {
                if (timedOut) break
                val flat = candIdx[k]
                val r = flat / cols
                val c = flat % cols
                val tok = grid[flat]

                var newMask = solvedMask
                var newSolvedCount = solvedCount
                var newPriority = priorityScore

                for (d in 0 until daemonCount) {
                    if ((solvedMask and (1 shl d)) != 0) {
                        nextStateArr[d] = daemonLengths[d]
                        continue
                    }
                    val nextSt = nextStateTables[d][curState[d] * alphabetSize + tok]
                    if (nextSt == daemonLengths[d]) {
                        newMask = newMask or (1 shl d)
                        newSolvedCount++
                        newPriority += daemonPriorities[d]
                    }
                    nextStateArr[d] = nextSt
                }

                visited[flat] = true
                pathRows[depth] = r
                pathCols[depth] = c
                pathTokens[depth] = tok

                dfs(depth + 1, r, c, newMask, newSolvedCount, newPriority)

                visited[flat] = false
            }
        }

        dfs(depth = 0, prevRow = 0, prevCol = 0, solvedMask = 0, solvedCount = 0, priorityScore = 0)

        val idToToken = Array(tokenToId.size) { "" }
        for ((tok, id) in tokenToId) {
            idToToken[id] = tok
        }

        val solvedIds = HashSet<Int>()
        for (d in 0 until daemonCount) {
            if ((bestSolvedMask and (1 shl d)) != 0) {
                solvedIds.add(activeDaemons[d].id)
            }
        }

        val pathList = List(bestRows.size) { i -> CellPos(bestRows[i], bestCols[i]) }
        val tokenList = List(bestTokens.size) { i -> idToToken[bestTokens[i]] }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        return BreachSolution(
            path = pathList,
            tokens = tokenList,
            solvedDaemonIds = solvedIds,
            totalEnabledDaemons = daemonCount,
            priorityScore = bestPriorityScore,
            nodesExplored = nodes,
            elapsedMs = elapsedMs,
            truncatedByTimeout = timedOut
        )
    }

    private fun buildKmpTable(pattern: IntArray, alphabetSize: Int): IntArray {
        val m = pattern.size
        val lps = IntArray(m)
        var len = 0
        var i = 1
        while (i < m) {
            if (pattern[i] == pattern[len]) {
                len++
                lps[i] = len
                i++
            } else if (len != 0) {
                len = lps[len - 1]
            } else {
                lps[i] = 0
                i++
            }
        }

        // Tabela de transicao para estados 0..m (estado m permanece m quando ja resolvido)
        val table = IntArray((m + 1) * alphabetSize)
        for (state in 0 until m) {
            for (ch in 0 until alphabetSize) {
                var s = state
                while (s > 0 && pattern[s] != ch) {
                    s = lps[s - 1]
                }
                if (pattern[s] == ch) {
                    s++
                }
                table[state * alphabetSize + ch] = s
            }
        }
        for (ch in 0 until alphabetSize) {
            table[m * alphabetSize + ch] = m
        }
        return table
    }
}
