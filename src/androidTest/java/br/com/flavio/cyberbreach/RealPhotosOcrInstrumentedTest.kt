package br.com.flavio.cyberbreach

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.flavio.cyberbreach.model.BreachProblem
import br.com.flavio.cyberbreach.model.DaemonTarget
import br.com.flavio.cyberbreach.ocr.BreachOcrEngine
import br.com.flavio.cyberbreach.solver.BreachSolver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RealPhotosOcrInstrumentedTest {

    @Test
    fun recognizesAndSolvesRealPhoto1() = runBlocking {
        val expectedMatrix = listOf(
            listOf("55", "BD", "7A", "7A", "7A", "1C"),
            listOf("E9", "1C", "7A", "E9", "1C", "BD"),
            listOf("1C", "BD", "55", "7A", "7A", "BD"),
            listOf("55", "E9", "1C", "BD", "7A", "1C"),
            listOf("55", "E9", "7A", "E9", "BD", "1C"),
            listOf("55", "E9", "7A", "E9", "E9", "E9")
        )
        val expectedDaemons = listOf(
            listOf("7A", "E9"),
            listOf("E9", "BD", "1C"),
            listOf("55", "55", "E9")
        )

        verifyRealPhoto(
            assetName = "photo1_real.jpg",
            expectedMatrix = expectedMatrix,
            expectedDaemons = expectedDaemons,
            bufferSize = 7,
            minDaemons = 2,
            requireExactDaemons = false
        )
    }

    @Test
    fun recognizesAndSolvesRealPhoto2() = runBlocking {
        val expectedMatrix = listOf(
            listOf("7A", "7A", "E9", "7A", "55", "1C"),
            listOf("1C", "7A", "55", "1C", "1C", "BD"),
            listOf("55", "BD", "55", "55", "E9", "E9"),
            listOf("1C", "BD", "BD", "1C", "55", "55"),
            listOf("1C", "55", "1C", "7A", "55", "55"),
            listOf("55", "7A", "BD", "1C", "55", "1C")
        )
        val expectedDaemons = listOf(
            listOf("1C", "1C"),
            listOf("55", "55", "55"),
            listOf("55", "BD", "7A")
        )

        verifyRealPhoto(
            assetName = "photo2_real.jpg",
            expectedMatrix = expectedMatrix,
            expectedDaemons = expectedDaemons,
            bufferSize = 6,
            minDaemons = 3,
            requireExactDaemons = true
        )
    }

    @Test
    fun recognizesAndSolvesRealPhoto3() = runBlocking {
        val expectedMatrix = listOf(
            listOf("1C", "55", "55", "1C", "55"),
            listOf("55", "55", "1C", "55", "55"),
            listOf("55", "1C", "55", "1C", "1C"),
            listOf("1C", "E9", "BD", "55", "E9"),
            listOf("1C", "1C", "E9", "E9", "1C")
        )
        val expectedDaemons = listOf(
            listOf("1C", "1C"),
            listOf("1C", "55"),
            listOf("55", "55", "1C")
        )

        verifyRealPhoto(
            assetName = "photo3_real.webp",
            expectedMatrix = expectedMatrix,
            expectedDaemons = expectedDaemons,
            bufferSize = 4,
            minDaemons = 3,
            requireExactDaemons = true
        )
    }

    @Test
    fun recognizesAndSolvesRealPhoto4() = runBlocking {
        val expectedMatrix = listOf(
            listOf("55", "1C", "1C", "1C", "BD"),
            listOf("BD", "1C", "BD", "1C", "1C"),
            listOf("1C", "1C", "BD", "E9", "BD"),
            listOf("BD", "1C", "55", "BD", "BD"),
            listOf("BD", "BD", "BD", "1C", "55")
        )
        val expectedDaemons = listOf(
            listOf("1C", "BD"),
            listOf("1C", "1C"),
            listOf("1C", "BD", "1C")
        )

        verifyRealPhoto(
            assetName = "photo4_real.webp",
            expectedMatrix = expectedMatrix,
            expectedDaemons = expectedDaemons,
            bufferSize = 4,
            minDaemons = 3,
            requireExactDaemons = true
        )
    }

    @Test
    fun recognizesAndSolvesRealPhoto5() = runBlocking {
        val expectedMatrix = listOf(
            listOf("1C", "55", "55", "E9", "55"),
            listOf("55", "55", "55", "1C", "BD"),
            listOf("1C", "E9", "BD", "BD", "55"),
            listOf("1C", "55", "55", "E9", "1C"),
            listOf("55", "55", "E9", "1C", "1C")
        )
        val expectedDaemons = listOf(
            listOf("E9", "55"),
            listOf("55", "55"),
            listOf("55", "1C", "BD")
        )

        verifyRealPhoto(
            assetName = "photo5_real.webp",
            expectedMatrix = expectedMatrix,
            expectedDaemons = expectedDaemons,
            bufferSize = 4,
            minDaemons = 3,
            requireExactDaemons = true
        )
    }

    private suspend fun verifyRealPhoto(
        assetName: String,
        expectedMatrix: List<List<String>>,
        expectedDaemons: List<List<String>>,
        bufferSize: Int,
        minDaemons: Int,
        requireExactDaemons: Boolean
    ) {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val bitmap = ctx.assets.open(assetName).use { BitmapFactory.decodeStream(it) }
            ?: error("Nao foi possivel carregar $assetName")

        val expectedSize = expectedMatrix.size
        try {
            val parsed = BreachOcrEngine.recognize(bitmap)
            Log.i(TAG, "[$assetName] passUsed=${parsed.passUsed} quality=${parsed.qualityScore} missing=${parsed.missingMatrixCells}")
            parsed.matrix.forEachIndexed { r, row ->
                Log.i(TAG, "[$assetName] Row $r: ${row.joinToString(" ") { it.code.ifEmpty { "??" } }}")
            }
            parsed.daemons.forEachIndexed { d, seq ->
                Log.i(TAG, "[$assetName] Daemon $d: ${seq.joinToString(" ")}")
            }

            assertEquals("$assetName matrix size", expectedSize, parsed.matrix.size)
            assertTrue("$assetName daemons count >= $minDaemons (got ${parsed.daemons.size})", parsed.daemons.size >= minDaemons)

            var correctCells = 0
            val totalCells = expectedSize * expectedSize
            for (r in 0 until expectedSize) {
                for (c in 0 until expectedSize) {
                    val got = parsed.matrix[r].getOrNull(c)?.code ?: ""
                    val exp = expectedMatrix[r][c]
                    if (got == exp) {
                        correctCells++
                    } else {
                        Log.w(TAG, "[$assetName] Mismatch at ($r,$c): expected=$exp got='$got'")
                    }
                }
            }
            val accuracy = correctCells.toFloat() / totalCells
            Log.i(TAG, "[$assetName] Matrix accuracy: $correctCells/$totalCells (${(accuracy * 100).toInt()}%)")

            assertTrue("$assetName accuracy too low: $correctCells/$totalCells", accuracy >= 0.95f)
            if (requireExactDaemons) {
                assertEquals("$assetName daemons mismatch", expectedDaemons, parsed.daemons)
            } else {
                assertEquals("$assetName first daemon", expectedDaemons[0], parsed.daemons[0])
            }

            val problem = BreachProblem(
                matrix = parsed.matrix.map { row -> row.map { it.code } },
                daemons = parsed.daemons.mapIndexed { idx, seq ->
                    DaemonTarget(idx + 1, "D${idx + 1}", seq, enabled = true, priority = 1 shl idx)
                },
                bufferSize = bufferSize
            )
            val solution = BreachSolver.solve(problem)
            Log.i(TAG, "[$assetName] Solved=${solution.solvedDaemonIds.size}/${parsed.daemons.size} in ${solution.elapsedMs}ms path=${solution.path}")
            assertTrue("$assetName should solve at least 1 daemon", solution.solvedDaemonIds.isNotEmpty())
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "RealPhotosOcrTest"
    }
}
