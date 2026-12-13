package br.com.flavio.cyberbreach.ocr

import android.graphics.Bitmap
import android.graphics.RectF
import br.com.flavio.cyberbreach.model.OcrTokenBox
import br.com.flavio.cyberbreach.model.ParsedBreachPuzzle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Pipeline OCR offline em 2 estagios:
 * Estagio 1: Pass global na imagem inteira (com upscale leve se for de baixa resolucao).
 * Estagio 2: Localiza ROIs da Matriz e dos Daemons pelas ancoras HUD, recorta com padding,
 * aplica multiplas escalas + nitidez + contraste suave invertido + contraste em bloco,
 * e funde todos os passes sem duplicar tokens na fronteira.
 */
object BreachOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognize(bitmap: Bitmap): ParsedBreachPuzzle {
        val (globalBmp, globalScale) = ImagePreprocessor.upscaleIfSmall(bitmap, minMaxSide = 1400)
        val rawGlobalScaled = try {
            recognizeBoxes(globalBmp)
        } finally {
            if (globalBmp !== bitmap && !globalBmp.isRecycled) globalBmp.recycle()
        }

        val globalBoxes = if (globalScale != 1.0f) {
            rawGlobalScaled.map { box ->
                OcrTokenBox(
                    text = box.text,
                    left = box.left / globalScale,
                    top = box.top / globalScale,
                    right = box.right / globalScale,
                    bottom = box.bottom / globalScale
                )
            }
        } else {
            rawGlobalScaled
        }

        val passGlobal = BreachOcrParser.parse(
            rawBoxes = globalBoxes,
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
            passName = "ORIGINAL"
        )

        if (isComplete(passGlobal)) return passGlobal

        val (matrixRoi, daemonRoi, hardSplitX) = detectHudRois(globalBoxes, bitmap.width, bitmap.height)

        // Matriz: escala ~1200 + escala ~900 + contraste suave + nitidez + bloco
        val matrixPasses = scanRoiPasses(bitmap, matrixRoi, targetMinSide = 1200, includeLowScale = true)
        val daemonPasses = scanRoiPasses(bitmap, daemonRoi, targetMinSide = 1200, includeLowScale = false)

        val candidates = ArrayList<ParsedBreachPuzzle>(6)
        candidates.add(passGlobal)

        val passNames = listOf("ROI_UPSCALED", "ROI_CONTRASTE", "ROI_SHARP", "ROI_BLOCO", "ROI_900")
        for (i in passNames.indices) {
            val mList = matrixPasses.getOrNull(i).orEmpty().filter { it.centerX < hardSplitX }
            val dList = daemonPasses.getOrNull(i.coerceAtMost(daemonPasses.lastIndex)).orEmpty()
                .filter { it.centerX >= hardSplitX }
            if (mList.isNotEmpty() || dList.isNotEmpty()) {
                candidates.add(
                    BreachOcrParser.parse(
                        rawBoxes = mList + dList,
                        imageWidth = bitmap.width,
                        imageHeight = bitmap.height,
                        passName = passNames[i]
                    )
                )
            }
        }

        var merged = BreachOcrParser.mergeBest(candidates)

        // Se ainda achou menos de 3 daemons, foca apenas na regiao exata dos codigos abaixo de "SEQUENCIA"
        if (merged.daemons.size < 3) {
            val narrowDaemonRoi = detectNarrowDaemonRoi(globalBoxes, daemonRoi, bitmap.width, bitmap.height)
            val narrowDaemonPasses = scanRoiPasses(bitmap, narrowDaemonRoi, targetMinSide = 950, includeLowScale = true)
            val bestMatrixBoxes = matrixPasses.firstOrNull().orEmpty().filter { it.centerX < hardSplitX }
            val extraCandidates = narrowDaemonPasses.mapIndexed { idx, dBoxes ->
                BreachOcrParser.parse(
                    rawBoxes = bestMatrixBoxes + dBoxes.filter { it.centerX >= hardSplitX },
                    imageWidth = bitmap.width,
                    imageHeight = bitmap.height,
                    passName = "DAEMON_FOCO_$idx"
                )
            }
            merged = BreachOcrParser.mergeBest(listOf(merged) + extraCandidates)
        }

        return merged
    }

    private suspend fun scanRoiPasses(
        src: Bitmap,
        roi: RectF,
        targetMinSide: Int,
        includeLowScale: Boolean
    ): List<List<OcrTokenBox>> {
        val roiL = roi.left.toInt().coerceIn(0, src.width - 2)
        val roiT = roi.top.toInt().coerceIn(0, src.height - 2)
        val roiR = roi.right.toInt().coerceIn(roiL + 2, src.width)
        val roiB = roi.bottom.toInt().coerceIn(roiT + 2, src.height)

        val (upscaled, scale) = ImagePreprocessor.cropAndUpscale(
            src = src,
            left = roiL,
            top = roiT,
            right = roiR,
            bottom = roiB,
            targetMinSide = targetMinSide
        )

        val results = ArrayList<List<OcrTokenBox>>(5)
        try {
            results.add(recognizeBoxes(upscaled).map { mapFromRoi(it, roiL, roiT, scale) })

            val smoothInv = ImagePreprocessor.buildSmoothHighContrastInverted(upscaled)
            try {
                results.add(recognizeBoxes(smoothInv).map { mapFromRoi(it, roiL, roiT, scale) })
            } finally {
                if (!smoothInv.isRecycled) smoothInv.recycle()
            }

            val sharp = ImagePreprocessor.buildSharpenedBitmap(upscaled)
            try {
                results.add(recognizeBoxes(sharp).map { mapFromRoi(it, roiL, roiT, scale) })
            } finally {
                if (!sharp.isRecycled) sharp.recycle()
            }

            val blockInv = ImagePreprocessor.buildLocalBlockInverted(upscaled)
            try {
                results.add(recognizeBoxes(blockInv).map { mapFromRoi(it, roiL, roiT, scale) })
            } finally {
                if (!blockInv.isRecycled) blockInv.recycle()
            }

            if (includeLowScale) {
                val (lowUp, lowScale) = ImagePreprocessor.cropAndUpscale(
                    src = src,
                    left = roiL,
                    top = roiT,
                    right = roiR,
                    bottom = roiB,
                    targetMinSide = 880
                )
                try {
                    results.add(recognizeBoxes(lowUp).map { mapFromRoi(it, roiL, roiT, lowScale) })
                } finally {
                    if (!lowUp.isRecycled) lowUp.recycle()
                }
            }
        } finally {
            if (!upscaled.isRecycled) upscaled.recycle()
        }
        return results
    }

    private fun mapFromRoi(b: OcrTokenBox, roiLeft: Int, roiTop: Int, scale: Float): OcrTokenBox {
        return OcrTokenBox(
            text = b.text,
            left = roiLeft + b.left / scale,
            top = roiTop + b.top / scale,
            right = roiLeft + b.right / scale,
            bottom = roiTop + b.bottom / scale
        )
    }

    internal data class HudRois(
        val matrixRoi: RectF,
        val daemonRoi: RectF,
        val hardSplitX: Float
    )

    internal fun detectHudRois(
        globalBoxes: List<OcrTokenBox>,
        imgW: Int,
        imgH: Int
    ): HudRois {
        val w = imgW.toFloat()
        val h = imgH.toFloat()

        val hudBoxes = globalBoxes.filter { it.centerY > h * 0.10f && it.centerY < h * 0.92f }

        val leftTimeAnchors = hudBoxes.filter { box ->
            val u = box.text.uppercase()
            (u.contains("TEMPO") || u.contains("RESTANT") || u.contains("BRECH") ||
                u.contains("BREACH") || u.contains("TIME") || u.contains("MATRI") || u.contains("CODE")) &&
                box.centerX < w * 0.55f
        }

        val seqAnchors = hudBoxes.filter { box ->
            val u = box.text.uppercase()
            (u.contains("SEQU") || u.contains("SEQ") || u.contains("NECESS") ||
                u.contains("REQUIR") || u.contains("UPLOAD")) &&
                box.centerX > w * 0.45f
        }

        val bufAnchors = hudBoxes.filter { box ->
            val u = box.text.uppercase()
            (u.contains("BUFFER") || u.contains("UFFER")) && box.centerX > w * 0.40f
        }

        if (leftTimeAnchors.isNotEmpty() || seqAnchors.isNotEmpty() || bufAnchors.isNotEmpty()) {
            val rightCandidatesX = (seqAnchors + bufAnchors).map { it.left }
            // Coloca o split no vao livre entre matriz e painel de sequencias (~10% da largura a esquerda da ancora)
            val splitX = if (rightCandidatesX.isNotEmpty()) {
                (rightCandidatesX.minOrNull()!! - w * 0.09f).coerceIn(w * 0.35f, w * 0.72f)
            } else {
                w * 0.56f
            }

            val timeAnchorBottom = leftTimeAnchors.maxOfOrNull { it.bottom }
            val timeAnchorLeft = leftTimeAnchors.minOfOrNull { it.left }
            val seqAnchorTop = seqAnchors.minOfOrNull { it.top }
            val seqAnchorBottom = seqAnchors.maxOfOrNull { it.bottom }
            val bufAnchorBottom = bufAnchors.maxOfOrNull { it.bottom }

            val matrixLeft = if (timeAnchorLeft != null && timeAnchorLeft > w * 0.14f) {
                (timeAnchorLeft - w * 0.08f).coerceAtLeast(0f)
            } else {
                0f
            }
            val matrixTop = when {
                timeAnchorBottom != null -> (timeAnchorBottom + h * 0.008f).coerceIn(0f, h * 0.70f)
                seqAnchorTop != null -> (seqAnchorTop - h * 0.02f).coerceIn(0f, h * 0.70f)
                bufAnchorBottom != null -> (bufAnchorBottom + h * 0.03f).coerceIn(0f, h * 0.70f)
                else -> h * 0.25f
            }
            val matrixRight = (splitX + w * 0.03f).coerceIn(matrixLeft + w * 0.25f, w)
            val estMatrixHeight = (matrixRight - matrixLeft) * 1.10f
            val matrixBottom = (matrixTop + estMatrixHeight).coerceIn(matrixTop + h * 0.15f, h)

            val daemonLeft = (splitX - w * 0.03f).coerceIn(0f, w * 0.80f)
            val daemonTop = when {
                seqAnchorBottom != null -> (seqAnchorBottom - h * 0.005f).coerceIn(0f, h * 0.75f)
                bufAnchorBottom != null -> (bufAnchorBottom + h * 0.03f).coerceIn(0f, h * 0.75f)
                else -> matrixTop
            }
            val daemonRight = w
            val daemonBottom = (daemonTop + estMatrixHeight * 0.75f).coerceIn(daemonTop + h * 0.12f, h)

            return HudRois(
                matrixRoi = RectF(matrixLeft, matrixTop, matrixRight, matrixBottom),
                daemonRoi = RectF(daemonLeft, daemonTop, daemonRight, daemonBottom),
                hardSplitX = splitX
            )
        }

        val hexTokens = HexTokenNormalizer.extractTokens(hudBoxes)
        if (hexTokens.size >= 6) {
            val minX = hexTokens.minOf { it.box.left }
            val maxX = hexTokens.maxOf { it.box.right }
            val minY = hexTokens.minOf { it.box.top }
            val maxY = hexTokens.maxOf { it.box.bottom }
            val padX = (maxX - minX) * 0.12f
            val padY = (maxY - minY) * 0.15f
            val top = (minY - padY).coerceAtLeast(0f)
            val bottom = (maxY + padY).coerceAtMost(h)
            val left = (minX - padX).coerceAtLeast(0f)
            val right = (maxX + padX).coerceAtMost(w)
            val midSplit = left + (right - left) * 0.58f
            return HudRois(
                matrixRoi = RectF(left, top, (midSplit + w * 0.03f).coerceAtMost(w), bottom),
                daemonRoi = RectF((midSplit - w * 0.03f).coerceAtLeast(0f), top, right, bottom),
                hardSplitX = midSplit
            )
        }

        return HudRois(
            matrixRoi = RectF(w * 0.02f, h * 0.22f, w * 0.62f, h * 0.78f),
            daemonRoi = RectF(w * 0.54f, h * 0.22f, w * 0.99f, h * 0.78f),
            hardSplitX = w * 0.58f
        )
    }

    private fun detectNarrowDaemonRoi(
        globalBoxes: List<OcrTokenBox>,
        fallbackRoi: RectF,
        imgW: Int,
        imgH: Int
    ): RectF {
        val w = imgW.toFloat()
        val h = imgH.toFloat()
        val hudBoxes = globalBoxes.filter { it.centerY > h * 0.10f && it.centerY < h * 0.92f }
        val seqAnchor = hudBoxes.filter { box ->
            val u = box.text.uppercase()
            (u.contains("SEQU") || u.contains("SEQ")) && box.centerX > w * 0.45f
        }.minByOrNull { it.left }

        if (seqAnchor != null) {
            val left = (seqAnchor.left - w * 0.055f).coerceAtLeast(fallbackRoi.left)
            val top = (seqAnchor.bottom - h * 0.005f).coerceAtLeast(0f)
            val right = (left + w * 0.30f).coerceAtMost(w)
            val bottom = (top + h * 0.22f).coerceAtMost(h)
            return RectF(left, top, right, bottom)
        }

        return RectF(
            fallbackRoi.left,
            fallbackRoi.top,
            (fallbackRoi.left + fallbackRoi.width() * 0.62f).coerceAtMost(w),
            (fallbackRoi.top + fallbackRoi.height() * 0.65f).coerceAtMost(h)
        )
    }

    private fun isComplete(puzzle: ParsedBreachPuzzle): Boolean {
        return puzzle.matrix.size in 4..7 &&
            puzzle.missingMatrixCells == 0 &&
            puzzle.daemons.size >= 3 &&
            puzzle.qualityScore >= 0.96f
    }

    private suspend fun recognizeBoxes(bitmap: Bitmap): List<OcrTokenBox> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result: Text = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { text ->
                    if (cont.isActive) cont.resume(text)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
        }

        val boxes = ArrayList<OcrTokenBox>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    val rect = element.boundingBox ?: continue
                    boxes.add(
                        OcrTokenBox(
                            text = element.text,
                            left = rect.left.toFloat(),
                            top = rect.top.toFloat(),
                            right = rect.right.toFloat(),
                            bottom = rect.bottom.toFloat()
                        )
                    )
                }
            }
        }
        return boxes
    }
}
