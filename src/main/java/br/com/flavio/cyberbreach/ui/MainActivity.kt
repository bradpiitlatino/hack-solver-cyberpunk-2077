package br.com.flavio.cyberbreach.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import br.com.flavio.cyberbreach.R
import br.com.flavio.cyberbreach.data.BreachPreferences
import br.com.flavio.cyberbreach.data.PuzzleSessionStore
import br.com.flavio.cyberbreach.data.SolverLaunchPayload
import br.com.flavio.cyberbreach.databinding.ActivityMainBinding
import br.com.flavio.cyberbreach.ocr.BreachOcrEngine
import br.com.flavio.cyberbreach.ocr.ImagePreprocessor
import br.com.flavio.cyberbreach.solver.SamplePuzzles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: BreachPreferences

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var isProcessing = false

    private var minZoomRatio = 1f
    private var maxZoomRatio = 1f
    private var currentZoomRatio = 1f
    private var isPinching = false
    private var didPinchInGesture = false

    private val requestCameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            binding.permissionBanner.visibility = View.GONE
            startCamera()
        } else {
            binding.permissionBanner.visibility = View.VISIBLE
        }
    }

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            processGalleryUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()

        prefs = BreachPreferences(this)
        renderBufferChips()
        setupTouchToFocusAndZoom()
        setupZoomButtons()
        updateZoomUi(1f)

        binding.btnGrantCamera.setOnClickListener {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }

        binding.btnScan.setOnClickListener {
            captureAndSolve()
        }

        binding.btnGallery.setOnClickListener {
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        binding.btnManual.setOnClickListener {
            showDemoAndManualDialog()
        }

        ensureCameraPermissionAndStart()
    }

    private fun applySystemBarInsets() {
        val baseTopMargin = (binding.topBar.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        val baseBottomMargin = (binding.bottomControls.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.topBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = baseTopMargin + safe.top
            }
            binding.bottomControls.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = baseBottomMargin + safe.bottom
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun ensureCameraPermissionAndStart() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            binding.permissionBanner.visibility = View.GONE
            startCamera()
        } else {
            binding.permissionBanner.visibility = View.VISIBLE
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
            cameraProvider = provider

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = binding.previewView.surfaceProvider
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            imageCapture = capture

            try {
                provider.unbindAll()
                val boundCamera = provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture
                )
                camera = boundCamera
                boundCamera.cameraInfo.zoomState.observe(this) { state ->
                    if (state != null) {
                        minZoomRatio = state.minZoomRatio
                        maxZoomRatio = state.maxZoomRatio
                        if (!isPinching) {
                            currentZoomRatio = state.zoomRatio
                            updateZoomUi(currentZoomRatio)
                        }
                        binding.btnZoom3x.visibility = if (maxZoomRatio >= 2.8f) View.VISIBLE else View.GONE
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Erro ao iniciar câmera: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun setupZoomButtons() {
        binding.btnZoom1x.setOnClickListener { applyZoomRatio(1f) }
        binding.btnZoom2x.setOnClickListener { applyZoomRatio(2f) }
        binding.btnZoom3x.setOnClickListener { applyZoomRatio(3f) }
    }

    private fun applyZoomRatio(targetRatio: Float) {
        val cam = camera ?: return
        val clamped = targetRatio.coerceIn(minZoomRatio, maxZoomRatio)
        currentZoomRatio = clamped
        cam.cameraControl.setZoomRatio(clamped)
        updateZoomUi(clamped)
    }

    private fun updateZoomUi(ratio: Float) {
        binding.tvZoomLevel.text = String.format(Locale.US, "%.1fx", ratio)
        updateZoomChip(binding.btnZoom1x, abs(ratio - 1f) < 0.25f)
        updateZoomChip(binding.btnZoom2x, abs(ratio - 2f) < 0.35f)
        updateZoomChip(binding.btnZoom3x, abs(ratio - 3f) < 0.45f)
    }

    private fun updateZoomChip(view: TextView, selected: Boolean) {
        view.setBackgroundResource(
            if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
        )
        view.setTextColor(
            ContextCompat.getColor(
                this,
                if (selected) R.color.text_on_yellow else R.color.text_primary
            )
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchToFocusAndZoom() {
        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    isPinching = true
                    didPinchInGesture = true
                    currentZoomRatio = camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: currentZoomRatio
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return false
                    currentZoomRatio = (currentZoomRatio * detector.scaleFactor)
                        .coerceIn(minZoomRatio, maxZoomRatio)
                    cam.cameraControl.setZoomRatio(currentZoomRatio)
                    updateZoomUi(currentZoomRatio)
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    isPinching = false
                }
            }
        )

        binding.scannerOverlay.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> didPinchInGesture = false
                MotionEvent.ACTION_POINTER_DOWN -> didPinchInGesture = true
            }
            scaleDetector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP &&
                !didPinchInGesture &&
                !scaleDetector.isInProgress &&
                event.pointerCount == 1
            ) {
                val cam = camera ?: return@setOnTouchListener true
                val factory = binding.previewView.meteringPointFactory
                val point = factory.createPoint(event.x, event.y)
                val action = FocusMeteringAction.Builder(point).build()
                cam.cameraControl.startFocusAndMetering(action)
            }
            true
        }
    }

    private fun renderBufferChips() {
        binding.bufferChipContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        val current = prefs.bufferSize

        for (size in 4..9) {
            val tv = TextView(this).apply {
                text = size.toString()
                textSize = 12f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                val selected = size == current
                setBackgroundResource(
                    if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (selected) R.color.text_on_yellow else R.color.text_primary
                    )
                )
                val lp = LinearLayout.LayoutParams((32 * dp).toInt(), (30 * dp).toInt()).apply {
                    marginStart = (5 * dp).toInt()
                }
                layoutParams = lp
                setOnClickListener {
                    prefs.bufferSize = size
                    renderBufferChips()
                }
            }
            binding.bufferChipContainer.addView(tv)
        }
    }

    private fun captureAndSolve() {
        if (isProcessing) return
        val capture = imageCapture
        if (capture == null) {
            Toast.makeText(
                this,
                "Câmera não iniciada. Use Galeria ou Demo / Manual.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        isProcessing = true
        binding.loadingOverlay.visibility = View.VISIBLE

        val outFile = File(cacheDir, "breach_capture_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    lifecycleScope.launch {
                        try {
                            val (puzzle, photoPath) = withContext(Dispatchers.Default) {
                                val bmp = ImagePreprocessor.decodeOrientedBitmap(outFile)
                                    ?: error("Não foi possível decodificar a foto capturada.")
                                try {
                                    val parsed = BreachOcrEngine.recognize(bmp)
                                    parsed to outFile.absolutePath
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                            }
                            launchSolver(puzzle, photoPath = photoPath)
                        } catch (e: Exception) {
                            Toast.makeText(
                                this@MainActivity,
                                "Falha ao analisar foto: ${e.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        } finally {
                            isProcessing = false
                            binding.loadingOverlay.visibility = View.GONE
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isProcessing = false
                    binding.loadingOverlay.visibility = View.GONE
                    Toast.makeText(
                        this@MainActivity,
                        "Erro na captura: ${exception.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    private fun processGalleryUri(uri: Uri) {
        if (isProcessing) return
        isProcessing = true
        binding.loadingOverlay.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val (puzzle, cachedPath) = withContext(Dispatchers.Default) {
                    val bmp = ImagePreprocessor.decodeOrientedBitmap(this@MainActivity, uri)
                        ?: error("Não foi possível abrir a imagem selecionada.")
                    val previewFile = File(cacheDir, "breach_gallery_${System.currentTimeMillis()}.jpg")
                    runCatching {
                        FileOutputStream(previewFile).use { fos ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                        }
                    }
                    try {
                        val parsed = BreachOcrEngine.recognize(bmp)
                        val validPath = if (previewFile.exists()) previewFile.absolutePath else null
                        parsed to validPath
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
                launchSolver(puzzle, photoPath = cachedPath)
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Erro ao ler imagem: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isProcessing = false
                binding.loadingOverlay.visibility = View.GONE
            }
        }
    }

    private fun showDemoAndManualDialog() {
        val samples = SamplePuzzles.all()
        val items = buildList {
            samples.forEach { add("${it.title} (${it.subtitle})") }
            add("Grade 5x5 vazia (Digitar manual)")
            add("Grade 6x6 vazia (Digitar manual)")
            add("Sobre & Privacidade")
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Exemplos & Modo Manual")
            .setItems(items) { _, which ->
                when {
                    which < samples.size -> {
                        val sample = samples[which]
                        launchSolver(
                            puzzle = sample.puzzle,
                            overrideBuffer = sample.bufferSize,
                            titleHint = sample.title
                        )
                    }
                    which == samples.size -> {
                        launchSolver(
                            puzzle = SamplePuzzles.emptyGrid(5),
                            titleHint = "Modo Manual 5x5"
                        )
                    }
                    which == samples.size + 1 -> {
                        launchSolver(
                            puzzle = SamplePuzzles.emptyGrid(6),
                            titleHint = "Modo Manual 6x6"
                        )
                    }
                    else -> showAboutPrivacyDialog()
                }
            }
            .show()
    }

    private fun showAboutPrivacyDialog() {
        AlertDialog.Builder(this)
            .setTitle("Hack Solver 2077 (v1.0.0)")
            .setMessage(
                "Processamento 100% offline no dispositivo.\n\n" +
                    "• Câmera e galeria são usadas apenas localmente para ler a matriz e as sequências do minigame.\n" +
                    "• Nenhuma foto, dado pessoal ou telemetria é enviada para servidores.\n\n" +
                    "Aviso: ferramenta independente feita por fã para auxiliar no minigame Breach Protocol de Cyberpunk 2077. " +
                    "Não afiliada à CD PROJEKT RED."
            )
            .setPositiveButton("OK") { d, _ -> d.dismiss() }
            .show()
    }

    private fun launchSolver(
        puzzle: br.com.flavio.cyberbreach.model.ParsedBreachPuzzle,
        overrideBuffer: Int? = null,
        photoPath: String? = null,
        titleHint: String? = null
    ) {
        val safePuzzle = if (puzzle.matrix.isEmpty()) {
            SamplePuzzles.emptyGrid(5).copy(
                daemons = if (puzzle.daemons.isNotEmpty()) puzzle.daemons else listOf(listOf("1C", "55")),
                warnings = listOf("Matriz não detectada na foto — preencha tocando nas células.")
            )
        } else {
            puzzle
        }

        val sessionId = PuzzleSessionStore.put(
            SolverLaunchPayload(
                puzzle = safePuzzle,
                bufferSize = overrideBuffer ?: prefs.bufferSize,
                photoPath = photoPath,
                titleHint = titleHint
            )
        )
        startActivity(
            Intent(this, SolverActivity::class.java).putExtra(SolverActivity.EXTRA_SESSION_ID, sessionId)
        )
    }

    override fun onResume() {
        super.onResume()
        renderBufferChips()
    }
}
