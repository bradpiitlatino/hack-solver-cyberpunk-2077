package br.com.flavio.cyberbreach.data

import br.com.flavio.cyberbreach.model.ParsedBreachPuzzle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class SolverLaunchPayload(
    val puzzle: ParsedBreachPuzzle,
    val bufferSize: Int,
    val photoPath: String? = null,
    val titleHint: String? = null
)

object PuzzleSessionStore {
    private val seq = AtomicInteger(1)
    private val store = ConcurrentHashMap<Int, SolverLaunchPayload>()

    fun put(payload: SolverLaunchPayload): Int {
        val id = seq.getAndIncrement()
        store[id] = payload
        // Limpa sessoes antigas para evitar acumulo em memoria
        val cutoff = id - 8
        store.keys.filter { it < cutoff }.forEach { store.remove(it) }
        return id
    }

    fun get(id: Int): SolverLaunchPayload? = store[id]
}
