package br.com.flavio.cyberbreach.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import br.com.flavio.cyberbreach.R
import br.com.flavio.cyberbreach.data.BreachPreferences
import br.com.flavio.cyberbreach.data.PuzzleSessionStore
import br.com.flavio.cyberbreach.databinding.ActivitySolverBinding
import br.com.flavio.cyberbreach.databinding.ItemDaemonCardBinding
import br.com.flavio.cyberbreach.model.BreachProblem
import br.com.flavio.cyberbreach.model.BreachSolution
import br.com.flavio.cyberbreach.model.DaemonTarget
import br.com.flavio.cyberbreach.model.ParsedCell
import br.com.flavio.cyberbreach.ocr.ImagePreprocessor
import br.com.flavio.cyberbreach.solver.BreachSolver
import br.com.flavio.cyberbreach.solver.SamplePuzzles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SolverActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySolverBinding
    private lateinit var prefs: BreachPreferences

    private var matrix: MutableList<MutableList<ParsedCell>> = mutableListOf()
    private val daemons: MutableList<DaemonTarget> = mutableListOf()
    private var nextDaemonId = 1
    private var bufferSize = 6
    private var photoPath: String? = null
    private var warnings: List<String> = emptyList()

    private var currentSolution: BreachSolution? = null
    private var activeStepIndex = -1
    private var solveJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySolverBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()

        prefs = BreachPreferences(this)

        val sessionId = intent.getIntExtra(EXTRA_SESSION_ID, -1)
        val payload = PuzzleSessionStore.get(sessionId)

        if (payload != null) {
            matrix = payload.puzzle.matrix.map { row -> row.toMutableList() }.toMutableList()
            bufferSize = payload.bufferSize.coerceIn(4, 9)
            photoPath = payload.photoPath
            warnings = payload.puzzle.warnings
            payload.titleHint?.let { binding.tvHeaderTitle.text = it.uppercase() }

            val rawDaemons = if (payload.puzzle.daemons.isNotEmpty()) {
                payload.puzzle.daemons
            } else {
                listOf(listOf("1C", "55"))
            }
            rawDaemons.forEachIndexed { idx, seq ->
                daemons.add(
                    DaemonTarget(
                        id = nextDaemonId++,
                        name = "DAEMON ${idx + 1}",
                        sequence = seq,
                        enabled = true,
                        priority = 1 shl idx.coerceAtMost(10)
                    )
                )
            }
        } else {
            val fallback = SamplePuzzles.all().first()
            matrix = fallback.puzzle.matrix.map { it.toMutableList() }.toMutableList()
            bufferSize = fallback.bufferSize
            fallback.puzzle.daemons.forEachIndexed { idx, seq ->
                daemons.add(
                    DaemonTarget(
                        id = nextDaemonId++,
                        name = "DAEMON ${idx + 1}",
                        sequence = seq,
                        enabled = true,
                        priority = 1 shl idx
                    )
                )
            }
        }

        if (!photoPath.isNullOrBlank() && File(photoPath!!).exists()) {
            binding.btnViewPhoto.visibility = View.VISIBLE
            binding.btnViewPhoto.setOnClickListener { showCapturedPhotoDialog() }
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnNewPhoto.setOnClickListener { finish() }

        binding.matrixView.onCellClickListener = { r, c ->
            val current = matrix.getOrNull(r)?.getOrNull(c)?.code ?: ""
            TokenPickerBottomSheet(r, c, current) { newCode ->
                matrix[r][c] = ParsedCell(newCode, 1f)
                solveNow()
            }.show(supportFragmentManager, "token_picker")
        }

        binding.btnPrevStep.setOnClickListener {
            val path = currentSolution?.path ?: return@setOnClickListener
            if (path.isEmpty()) return@setOnClickListener
            activeStepIndex = if (activeStepIndex <= 0) 0 else activeStepIndex - 1
            refreshStepUi()
        }

        binding.btnNextStep.setOnClickListener {
            val path = currentSolution?.path ?: return@setOnClickListener
            if (path.isEmpty()) return@setOnClickListener
            activeStepIndex = if (activeStepIndex < 0) 0 else (activeStepIndex + 1).coerceAtMost(path.lastIndex)
            refreshStepUi()
        }

        binding.btnAllSteps.setOnClickListener {
            activeStepIndex = -1
            refreshStepUi()
        }

        binding.btnAddDaemon.setOnClickListener {
            DaemonEditorBottomSheet(
                title = "NOVO DAEMON",
                initialSequence = listOf("1C", "55"),
                allowDelete = false,
                onSave = { seq ->
                    val idx = daemons.size
                    daemons.add(
                        DaemonTarget(
                            id = nextDaemonId++,
                            name = "DAEMON ${idx + 1}",
                            sequence = seq,
                            enabled = true,
                            priority = 1 shl idx.coerceAtMost(10)
                        )
                    )
                    solveNow()
                },
                onDelete = {}
            ).show(supportFragmentManager, "daemon_new")
        }

        renderBufferChips()
        renderMatrixSizeChips()
        solveNow()
    }

    private fun applySystemBarInsets() {
        val baseTopPad = binding.headerBar.paddingTop
        val baseScrollBottomPad = binding.solverScrollView.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.headerBar.setPadding(
                binding.headerBar.paddingLeft,
                baseTopPad + safe.top,
                binding.headerBar.paddingRight,
                binding.headerBar.paddingBottom
            )
            binding.solverScrollView.setPadding(
                binding.solverScrollView.paddingLeft,
                binding.solverScrollView.paddingTop,
                binding.solverScrollView.paddingRight,
                baseScrollBottomPad + safe.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun renderBufferChips() {
        binding.solverBufferChips.removeAllViews()
        val dp = resources.displayMetrics.density
        for (size in 4..9) {
            val tv = TextView(this).apply {
                text = size.toString()
                textSize = 11f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                val selected = size == bufferSize
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SolverActivity,
                        if (selected) R.color.text_on_yellow else R.color.text_primary
                    )
                )
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (28 * dp).toInt()).apply {
                    marginStart = (4 * dp).toInt()
                }
                setOnClickListener {
                    bufferSize = size
                    prefs.bufferSize = size
                    renderBufferChips()
                    solveNow()
                }
            }
            binding.solverBufferChips.addView(tv)
        }
    }

    private fun renderMatrixSizeChips() {
        binding.solverSizeChips.removeAllViews()
        val dp = resources.displayMetrics.density
        val curSize = matrix.size
        for (size in 4..7) {
            val tv = TextView(this).apply {
                text = "${size}x${size}"
                textSize = 11f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                val selected = size == curSize
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SolverActivity,
                        if (selected) R.color.text_on_yellow else R.color.text_primary
                    )
                )
                layoutParams = LinearLayout.LayoutParams((44 * dp).toInt(), (28 * dp).toInt()).apply {
                    marginStart = (4 * dp).toInt()
                }
                setOnClickListener {
                    resizeMatrix(size)
                    renderMatrixSizeChips()
                    solveNow()
                }
            }
            binding.solverSizeChips.addView(tv)
        }
    }

    private fun resizeMatrix(newSize: Int) {
        val resized = MutableList(newSize) { r ->
            MutableList(newSize) { c ->
                matrix.getOrNull(r)?.getOrNull(c) ?: ParsedCell("", 0f)
            }
        }
        matrix = resized
    }

    private fun solveNow() {
        solveJob?.cancel()
        val matrixSnapshot = matrix.map { row -> row.map { it.code } }
        val daemonsSnapshot = daemons.toList()
        val bufSnapshot = bufferSize

        solveJob = lifecycleScope.launch {
            val solution = withContext(Dispatchers.Default) {
                BreachSolver.solve(
                    BreachProblem(
                        matrix = matrixSnapshot,
                        daemons = daemonsSnapshot,
                        bufferSize = bufSnapshot
                    )
                )
            }
            currentSolution = solution
            activeStepIndex = -1
            renderAll(solution)
        }
    }

    private fun renderAll(solution: BreachSolution) {
        val missingCount = matrix.sumOf { row -> row.count { it.code.isEmpty() } }
        val solvedCount = solution.solvedDaemonIds.size
        val totalEnabled = solution.totalEnabledDaemons

        when {
            totalEnabled == 0 -> {
                binding.tvStatusBanner.setBackgroundResource(R.drawable.bg_banner_warn)
                binding.tvStatusBanner.text = "ATIVE OU ADICIONE PELO MENOS UM DAEMON ABAIXO."
            }
            solvedCount == totalEnabled -> {
                binding.tvStatusBanner.setBackgroundResource(R.drawable.bg_banner_ok)
                binding.tvStatusBanner.text =
                    "✓ $solvedCount/$totalEnabled DAEMONS RESOLVIDOS • ${solution.path.size}/$bufferSize BUFFER • ${solution.elapsedMs}ms"
            }
            solvedCount > 0 -> {
                binding.tvStatusBanner.setBackgroundResource(R.drawable.bg_banner_warn)
                binding.tvStatusBanner.text =
                    "⚠ $solvedCount/$totalEnabled DAEMONS RESOLVIDOS • ${solution.path.size}/$bufferSize BUFFER • TOQUE NAS CÉLULAS PARA CORRIGIR SE O OCR ERROU"
            }
            else -> {
                binding.tvStatusBanner.setBackgroundResource(R.drawable.bg_banner_warn)
                binding.tvStatusBanner.text =
                    "✕ NENHUM DAEMON ALCANÇÁVEL COM BUFFER $bufferSize — VERIFIQUE A MATRIZ OU AUMENTE O BUFFER"
            }
        }

        if (missingCount > 0 || warnings.isNotEmpty()) {
            val msg = buildString {
                if (missingCount > 0) {
                    append("$missingCount célula(s) em vermelho sem leitura — toque nelas para preencher.")
                } else {
                    append(warnings.joinToString(" • "))
                }
            }
            binding.tvMissingHint.text = msg
            binding.tvMissingHint.visibility = View.VISIBLE
        } else {
            binding.tvMissingHint.visibility = View.GONE
        }

        binding.matrixView.setData(
            newMatrix = matrix.map { it.toList() },
            solutionPath = solution.path,
            selectedStepIndex = activeStepIndex
        )

        refreshStepUi()
        renderDaemons(solution)
    }

    private fun refreshStepUi() {
        val solution = currentSolution ?: return
        binding.matrixView.setActiveStep(activeStepIndex)

        binding.btnAllSteps.setBackgroundResource(
            if (activeStepIndex == -1) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
        )
        binding.btnAllSteps.setTextColor(
            ContextCompat.getColor(
                this,
                if (activeStepIndex == -1) R.color.text_on_yellow else R.color.text_primary
            )
        )

        binding.stepChipsContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        if (solution.path.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Sem caminho encontrado"
                textSize = 12f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                setTextColor(ContextCompat.getColor(this@SolverActivity, R.color.text_secondary))
            }
            binding.stepChipsContainer.addView(emptyTv)
            return
        }

        solution.path.forEachIndexed { idx, pos ->
            val token = solution.tokens.getOrElse(idx) { "" }
            val selected = idx == activeStepIndex
            val chip = TextView(this).apply {
                text = "${idx + 1}: L${pos.row + 1}·C${pos.col + 1} [$token]"
                textSize = 12f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SolverActivity,
                        if (selected) R.color.text_on_yellow else R.color.cyber_yellow
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (6 * dp).toInt()
                }
                setOnClickListener {
                    activeStepIndex = if (activeStepIndex == idx) -1 else idx
                    refreshStepUi()
                }
            }
            binding.stepChipsContainer.addView(chip)
        }
    }

    private fun renderDaemons(solution: BreachSolution) {
        binding.daemonsContainer.removeAllViews()
        daemons.forEachIndexed { index, daemon ->
            val card = ItemDaemonCardBinding.inflate(layoutInflater, binding.daemonsContainer, false)
            card.tvDaemonName.text = daemon.name
            card.tvDaemonSeq.text = daemon.sequence.joinToString("  ")

            card.switchDaemon.setOnCheckedChangeListener(null)
            card.switchDaemon.isChecked = daemon.enabled
            card.switchDaemon.setOnCheckedChangeListener { _, isChecked ->
                daemons[index] = daemon.copy(enabled = isChecked)
                solveNow()
            }

            if (!daemon.enabled) {
                card.tvDaemonStatus.text = "IGNORADO"
                card.tvDaemonStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            } else if (daemon.id in solution.solvedDaemonIds) {
                card.tvDaemonStatus.text = "✓ RESOLVIDO"
                card.tvDaemonStatus.setTextColor(ContextCompat.getColor(this, R.color.cyber_green))
            } else {
                card.tvDaemonStatus.text = "✕ FORA"
                card.tvDaemonStatus.setTextColor(ContextCompat.getColor(this, R.color.cyber_pink))
            }

            card.btnEditDaemon.setOnClickListener {
                DaemonEditorBottomSheet(
                    title = "EDITAR ${daemon.name}",
                    initialSequence = daemon.sequence,
                    allowDelete = daemons.size > 1,
                    onSave = { newSeq ->
                        daemons[index] = daemon.copy(sequence = newSeq)
                        solveNow()
                    },
                    onDelete = {
                        daemons.removeAt(index)
                        solveNow()
                    }
                ).show(supportFragmentManager, "daemon_edit_$index")
            }

            binding.daemonsContainer.addView(card.root)
        }
    }

    private fun showCapturedPhotoDialog() {
        val path = photoPath ?: return
        val bmp = ImagePreprocessor.decodeOrientedBitmap(File(path)) ?: return
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            setPadding(16, 16, 16, 16)
        }
        AlertDialog.Builder(this)
            .setTitle("Foto Capturada")
            .setView(iv)
            .setPositiveButton("Fechar") { d, _ -> d.dismiss() }
            .show()
    }

    companion object {
        const val EXTRA_SESSION_ID = "extra_session_id"
    }
}
