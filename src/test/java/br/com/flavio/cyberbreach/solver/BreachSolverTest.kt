package br.com.flavio.cyberbreach.solver

import br.com.flavio.cyberbreach.model.BreachProblem
import br.com.flavio.cyberbreach.model.CellPos
import br.com.flavio.cyberbreach.model.DaemonTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreachSolverTest {

    private fun assertValidPath(matrix: List<List<String>>, path: List<CellPos>, bufferSize: Int) {
        assertTrue("Path length ${path.size} exceeds buffer $bufferSize", path.size <= bufferSize)
        if (path.isEmpty()) return

        assertEquals("First step must be on row 0", 0, path[0].row)
        val visited = HashSet<CellPos>()
        for (i in path.indices) {
            val pos = path[i]
            assertTrue("Row out of bounds", pos.row in matrix.indices)
            assertTrue("Col out of bounds", pos.col in matrix[0].indices)
            assertTrue("Cell visited twice: $pos", visited.add(pos))
            assertTrue("Cell is empty", matrix[pos.row][pos.col].isNotEmpty())
            if (i > 0) {
                val prev = path[i - 1]
                if (i % 2 == 1) {
                    assertEquals("Odd step $i must stay in same col", prev.col, pos.col)
                } else {
                    assertEquals("Even step $i must stay in same row", prev.row, pos.row)
                }
            }
        }
    }

    @Test
    fun enforcesAlternatingAxisAndNoReuse() {
        val matrix = listOf(
            listOf("55", "1C", "BD", "E9", "7A"),
            listOf("7A", "55", "FF", "1C", "BD"),
            listOf("BD", "E9", "1C", "55", "E9"),
            listOf("1C", "7A", "55", "BD", "FF"),
            listOf("E9", "BD", "7A", "FF", "55")
        )
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "55")),
            DaemonTarget(2, "D2", listOf("55", "E9", "BD"))
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 5))

        assertEquals(setOf(1, 2), sol.solvedDaemonIds)
        assertValidPath(matrix, sol.path, 5)
    }

    @Test
    fun solvesWithOverlapAndFillerBridge() {
        // D1 = [1C, 55], D2 = [55, 7A, BD], D3 = [BD, E9] -> overlap perfeito seria 5 tokens: 1C 55 7A BD E9
        // Aqui forca uso de filler porque (0,1)=1C -> col 1 precisa descer para 55 em (1,1), etc.
        val matrix = listOf(
            listOf("7A", "1C", "BD", "55", "E9"),
            listOf("FF", "55", "E9", "1C", "7A"),
            listOf("1C", "BD", "7A", "FF", "55"),
            listOf("E9", "7A", "55", "BD", "1C"),
            listOf("BD", "FF", "1C", "7A", "E9")
        )
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "55"), priority = 1),
            DaemonTarget(2, "D2", listOf("55", "7A", "BD"), priority = 2),
            DaemonTarget(3, "D3", listOf("BD", "E9"), priority = 4)
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 7))

        assertEquals(setOf(1, 2, 3), sol.solvedDaemonIds)
        assertValidPath(matrix, sol.path, 7)
    }

    @Test
    fun breaksTiesByPriorityAndShorterPath() {
        val matrix = listOf(
            listOf("1C", "55", "7A", "BD"),
            listOf("55", "7A", "BD", "E9"),
            listOf("7A", "BD", "E9", "FF"),
            listOf("BD", "E9", "FF", "1C")
        )
        // Buffer 2 so permite resolver 1 daemon de tamanho 2; D2 tem prioridade maior (4 > 1)
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "55"), priority = 1),
            DaemonTarget(2, "D2", listOf("7A", "BD"), priority = 4)
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 2))

        assertEquals(setOf(2), sol.solvedDaemonIds)
        assertEquals(2, sol.path.size)
        assertValidPath(matrix, sol.path, 2)
    }

    @Test
    fun handlesPartialSolutionWhenBufferTooSmallForAll() {
        val matrix = listOf(
            listOf("1C", "55", "7A", "BD"),
            listOf("E9", "FF", "1C", "55"),
            listOf("7A", "BD", "E9", "FF"),
            listOf("55", "1C", "FF", "7A")
        )
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "FF"), priority = 1),
            DaemonTarget(2, "D2", listOf("E9", "7A", "BD"), priority = 2)
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 3))

        assertTrue(sol.solvedDaemonIds.isNotEmpty())
        assertTrue(sol.solvedDaemonIds.size <= 2)
        assertValidPath(matrix, sol.path, 3)
    }

    @Test
    fun solves7x7Buffer8Fast() {
        val codes = listOf("1C", "55", "7A", "BD", "E9", "FF")
        val matrix = List(7) { r ->
            List(7) { c -> codes[(r * 3 + c * 2) % codes.size] }
        }
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "7A", "E9"), priority = 1),
            DaemonTarget(2, "D2", listOf("E9", "55", "BD"), priority = 2),
            DaemonTarget(3, "D3", listOf("BD", "FF", "1C"), priority = 4)
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 8), timeoutMs = 1200L)

        assertTrue("Expected solver under 500ms, took ${sol.elapsedMs}ms", sol.elapsedMs < 500L)
        assertValidPath(matrix, sol.path, 8)
    }

    @Test
    fun solvesRealPhoto1MatrixAndDaemonsWithBuffer7() {
        val matrix = listOf(
            listOf("55", "BD", "7A", "7A", "7A", "1C"),
            listOf("E9", "1C", "7A", "E9", "1C", "BD"),
            listOf("1C", "BD", "55", "7A", "7A", "BD"),
            listOf("55", "E9", "1C", "BD", "7A", "1C"),
            listOf("55", "E9", "7A", "E9", "BD", "1C"),
            listOf("55", "E9", "7A", "E9", "E9", "E9")
        )
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("7A", "E9"), priority = 1),
            DaemonTarget(2, "D2", listOf("E9", "BD", "1C"), priority = 2),
            DaemonTarget(3, "D3", listOf("55", "55", "E9"), priority = 4)
        )
        val sol = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 7))

        assertEquals(setOf(1, 2, 3), sol.solvedDaemonIds)
        assertValidPath(matrix, sol.path, 7)
    }

    @Test
    fun solvesRealPhoto2MatrixAndDaemonsWithBuffer6And7() {
        val matrix = listOf(
            listOf("7A", "7A", "E9", "7A", "55", "1C"),
            listOf("1C", "7A", "55", "1C", "1C", "BD"),
            listOf("55", "BD", "55", "55", "E9", "E9"),
            listOf("1C", "BD", "BD", "1C", "55", "55"),
            listOf("1C", "55", "1C", "7A", "55", "55"),
            listOf("55", "7A", "BD", "1C", "55", "1C")
        )
        val daemons = listOf(
            DaemonTarget(1, "D1", listOf("1C", "1C"), priority = 1),
            DaemonTarget(2, "D2", listOf("55", "55", "55"), priority = 2),
            DaemonTarget(3, "D3", listOf("55", "BD", "7A"), priority = 4)
        )

        val solBuf6 = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 6))
        assertTrue(solBuf6.solvedDaemonIds.size >= 2)
        assertValidPath(matrix, solBuf6.path, 6)

        val solBuf7 = BreachSolver.solve(BreachProblem(matrix, daemons, bufferSize = 7))
        assertEquals(setOf(1, 2, 3), solBuf7.solvedDaemonIds)
        assertValidPath(matrix, solBuf7.path, 7)
    }

    @Test
    fun solvesRealTv5x5PhotosWithBuffer4() {
        // Photo 3
        val m3 = listOf(
            listOf("1C", "55", "55", "1C", "55"),
            listOf("55", "55", "1C", "55", "55"),
            listOf("55", "1C", "55", "1C", "1C"),
            listOf("1C", "E9", "BD", "55", "E9"),
            listOf("1C", "1C", "E9", "E9", "1C")
        )
        val d3 = listOf(
            DaemonTarget(1, "D1", listOf("1C", "1C"), priority = 1),
            DaemonTarget(2, "D2", listOf("1C", "55"), priority = 2),
            DaemonTarget(3, "D3", listOf("55", "55", "1C"), priority = 4)
        )
        val s3 = BreachSolver.solve(BreachProblem(m3, d3, bufferSize = 4))
        assertTrue(s3.solvedDaemonIds.size >= 2)
        assertValidPath(m3, s3.path, 4)

        // Photo 4
        val m4 = listOf(
            listOf("55", "1C", "1C", "1C", "BD"),
            listOf("BD", "1C", "BD", "1C", "1C"),
            listOf("1C", "1C", "BD", "E9", "BD"),
            listOf("BD", "1C", "55", "BD", "BD"),
            listOf("BD", "BD", "BD", "1C", "55")
        )
        val d4 = listOf(
            DaemonTarget(1, "D1", listOf("1C", "BD"), priority = 1),
            DaemonTarget(2, "D2", listOf("1C", "1C"), priority = 2),
            DaemonTarget(3, "D3", listOf("1C", "BD", "1C"), priority = 4)
        )
        val s4 = BreachSolver.solve(BreachProblem(m4, d4, bufferSize = 4))
        assertEquals(setOf(1, 2, 3), s4.solvedDaemonIds)
        assertValidPath(m4, s4.path, 4)

        // Photo 5
        val m5 = listOf(
            listOf("1C", "55", "55", "E9", "55"),
            listOf("55", "55", "55", "1C", "BD"),
            listOf("1C", "E9", "BD", "BD", "55"),
            listOf("1C", "55", "55", "E9", "1C"),
            listOf("55", "55", "E9", "1C", "1C")
        )
        val d5 = listOf(
            DaemonTarget(1, "D1", listOf("E9", "55"), priority = 1),
            DaemonTarget(2, "D2", listOf("55", "55"), priority = 2),
            DaemonTarget(3, "D3", listOf("55", "1C", "BD"), priority = 4)
        )
        val s5 = BreachSolver.solve(BreachProblem(m5, d5, bufferSize = 4))
        assertTrue(s5.solvedDaemonIds.size >= 2)
        assertValidPath(m5, s5.path, 4)
    }
}
