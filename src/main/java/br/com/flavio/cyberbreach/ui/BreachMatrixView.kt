package br.com.flavio.cyberbreach.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import br.com.flavio.cyberbreach.model.CellPos
import br.com.flavio.cyberbreach.model.ParsedCell
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * View interativa da Matriz de Breach Protocol.
 * Renderiza codigos hex, rotulos L1..LN / C1..CN, caminho com setas e badges 1..K,
 * destaque de passo selecionado e suporta toque em qualquer celula para edicao.
 */
class BreachMatrixView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onCellClickListener: ((row: Int, col: Int) -> Unit)? = null

    private var matrix: List<List<ParsedCell>> = emptyList()
    private var path: List<CellPos> = emptyList()
    private var stepByCell: Map<CellPos, Int> = emptyMap()
    private var activeStepIndex: Int = -1 // -1 = mostra todo o caminho

    private val gridLeftMargin: Float get() = dp(26f)
    private val gridTopMargin: Float get() = dp(26f)
    private val gridPadding: Float get() = dp(8f)

    private var cellSize = 0f
    private var cellGap = 0f
    private var gridStartX = 0f
    private var gridStartY = 0f

    private val cellBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141926")
        style = Paint.Style.FILL
    }
    private val cellFirstRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1D2233")
        style = Paint.Style.FILL
    }
    private val cellActiveAxisBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1B2D3D")
        style = Paint.Style.FILL
    }
    private val cellSelectedPathBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A2A14")
        style = Paint.Style.FILL
    }
    private val cellFocusedBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3E380B")
        style = Paint.Style.FILL
    }
    private val cellMissingBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A121C")
        style = Paint.Style.FILL
    }

    private val cellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2B344D")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
    }
    private val cellMissingBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF2A6D")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
    }
    private val cellPathBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00F0FF")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.0f)
    }
    private val cellFocusedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.8f)
    }

    private val tokenTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F4F6FA")
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val tokenMissingTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF2A6D")
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7D8AA3")
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
    }
    private val axisHighlightLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00F0FF")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.8f)
        strokeCap = Paint.Cap.ROUND
    }
    private val lineHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        style = Paint.Style.STROKE
        strokeWidth = dp(3.4f)
        strokeCap = Paint.Cap.ROUND
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        style = Paint.Style.FILL
    }
    private val badgeFocusedBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#39FF14")
        style = Paint.Style.FILL
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#090A0F")
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val rectTmp = RectF()
    private val arrowPath = Path()

    fun setData(
        newMatrix: List<List<ParsedCell>>,
        solutionPath: List<CellPos>,
        selectedStepIndex: Int = -1
    ) {
        matrix = newMatrix
        path = solutionPath
        activeStepIndex = selectedStepIndex
        stepByCell = solutionPath.mapIndexed { idx, pos -> pos to (idx + 1) }.toMap()
        requestLayout()
        invalidate()
    }

    fun setActiveStep(stepIndex: Int) {
        activeStepIndex = stepIndex
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val n = matrix.size.coerceAtLeast(5)
        val desiredHeight = (width * 0.96f).toInt().coerceAtLeast((dp(52f) * n).toInt())
        setMeasuredDimension(width, resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rows = matrix.size
        val cols = matrix.firstOrNull()?.size ?: 0
        if (rows == 0 || cols == 0) return

        val n = maxOf(rows, cols)
        val usableW = width - gridLeftMargin - gridPadding
        val usableH = height - gridTopMargin - gridPadding
        val gridSpan = minOf(usableW, usableH).coerceAtLeast(dp(120f))

        cellGap = dp(5f)
        cellSize = (gridSpan - cellGap * (n - 1)) / n
        gridStartX = gridLeftMargin + (usableW - gridSpan) * 0.5f
        gridStartY = gridTopMargin + (usableH - gridSpan) * 0.5f

        val focusedPos: CellPos? = if (activeStepIndex in path.indices) path[activeStepIndex] else null
        val highlightRow: Int? = when {
            activeStepIndex == 0 -> 0
            activeStepIndex > 0 && activeStepIndex % 2 == 0 && activeStepIndex in path.indices -> path[activeStepIndex].row
            activeStepIndex == -1 && path.isNotEmpty() -> 0
            else -> null
        }
        val highlightCol: Int? = when {
            activeStepIndex > 0 && activeStepIndex % 2 == 1 && activeStepIndex in path.indices -> path[activeStepIndex].col
            else -> null
        }

        // Rotulos de colunas (C1..CN)
        for (c in 0 until cols) {
            val cx = cellCenterX(c)
            val paint = if (highlightCol == c) axisHighlightLabelPaint else axisLabelPaint
            canvas.drawText("C${c + 1}", cx, gridStartY - dp(8f), paint)
        }

        // Rotulos de linhas (L1..LN)
        for (r in 0 until rows) {
            val cy = cellCenterY(r) + dp(4f)
            val paint = if (highlightRow == r) axisHighlightLabelPaint else axisLabelPaint
            canvas.drawText("L${r + 1}", gridStartX - dp(14f), cy, paint)
        }

        tokenTextPaint.textSize = (cellSize * 0.36f).coerceIn(dp(13f), dp(22f))
        tokenMissingTextPaint.textSize = tokenTextPaint.textSize
        badgeTextPaint.textSize = (cellSize * 0.24f).coerceIn(dp(10f), dp(14f))

        // Celulas
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val cell = matrix[r][c]
                val pos = CellPos(r, c)
                val left = gridStartX + c * (cellSize + cellGap)
                val top = gridStartY + r * (cellSize + cellGap)
                rectTmp.set(left, top, left + cellSize, top + cellSize)

                val stepNum = stepByCell[pos]
                val isFocused = focusedPos == pos
                val isMissing = cell.code.isEmpty()
                val inActiveAxis = (highlightRow == r) || (highlightCol == c)

                val bgPaint = when {
                    isMissing -> cellMissingBgPaint
                    isFocused -> cellFocusedBgPaint
                    stepNum != null -> cellSelectedPathBgPaint
                    inActiveAxis -> cellActiveAxisBgPaint
                    r == 0 -> cellFirstRowBgPaint
                    else -> cellBgPaint
                }
                val borderPaint = when {
                    isFocused -> cellFocusedBorderPaint
                    isMissing -> cellMissingBorderPaint
                    stepNum != null -> cellPathBorderPaint
                    else -> cellBorderPaint
                }

                canvas.drawRoundRect(rectTmp, dp(6f), dp(6f), bgPaint)
                canvas.drawRoundRect(rectTmp, dp(6f), dp(6f), borderPaint)

                val label = if (isMissing) "??" else cell.code
                val tPaint = if (isMissing) tokenMissingTextPaint else tokenTextPaint
                val textY = rectTmp.centerY() - (tPaint.descent() + tPaint.ascent()) * 0.5f
                canvas.drawText(label, rectTmp.centerX(), textY, tPaint)
            }
        }

        // Linhas e setas do caminho
        if (path.size >= 2) {
            for (i in 0 until path.size - 1) {
                val a = path[i]
                val b = path[i + 1]
                val x1 = cellCenterX(a.col)
                val y1 = cellCenterY(a.row)
                val x2 = cellCenterX(b.col)
                val y2 = cellCenterY(b.row)

                val isFocusedSegment = (activeStepIndex == i || activeStepIndex == i + 1)
                val p = if (isFocusedSegment) lineHighlightPaint else linePaint
                drawConnectorArrow(canvas, x1, y1, x2, y2, p)
            }
        }

        // Badges numerados 1..K no canto superior direito de cada celula do caminho
        val badgeRadius = (cellSize * 0.19f).coerceIn(dp(8f), dp(12f))
        for (i in path.indices) {
            val pos = path[i]
            val right = gridStartX + pos.col * (cellSize + cellGap) + cellSize
            val top = gridStartY + pos.row * (cellSize + cellGap)
            val bx = right - badgeRadius * 0.75f
            val by = top + badgeRadius * 0.75f
            val bg = if (i == activeStepIndex) badgeFocusedBgPaint else badgeBgPaint
            canvas.drawCircle(bx, by, badgeRadius, bg)

            val ty = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
            canvas.drawText((i + 1).toString(), bx, ty, badgeTextPaint)
        }
    }

    private fun drawConnectorArrow(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        paint: Paint
    ) {
        val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val inset = cellSize * 0.25f
        val sx = (x1 + cos(angle) * inset).toFloat()
        val sy = (y1 + sin(angle) * inset).toFloat()
        val ex = (x2 - cos(angle) * inset).toFloat()
        val ey = (y2 - sin(angle) * inset).toFloat()

        canvas.drawLine(sx, sy, ex, ey, paint)

        val headLen = dp(7f)
        val wingAngle = Math.toRadians(28.0)
        arrowPath.reset()
        arrowPath.moveTo(ex, ey)
        arrowPath.lineTo(
            (ex - headLen * cos(angle - wingAngle)).toFloat(),
            (ey - headLen * sin(angle - wingAngle)).toFloat()
        )
        arrowPath.moveTo(ex, ey)
        arrowPath.lineTo(
            (ex - headLen * cos(angle + wingAngle)).toFloat(),
            (ey - headLen * sin(angle + wingAngle)).toFloat()
        )
        canvas.drawPath(arrowPath, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP && matrix.isNotEmpty() && cellSize > 0f) {
            val rows = matrix.size
            val cols = matrix.first().size
            val col = ((event.x - gridStartX) / (cellSize + cellGap)).toInt()
            val row = ((event.y - gridStartY) / (cellSize + cellGap)).toInt()
            if (row in 0 until rows && col in 0 until cols) {
                val cellLeft = gridStartX + col * (cellSize + cellGap)
                val cellTop = gridStartY + row * (cellSize + cellGap)
                if (event.x in cellLeft..(cellLeft + cellSize) && event.y in cellTop..(cellTop + cellSize)) {
                    onCellClickListener?.invoke(row, col)
                    performClick()
                    return true
                }
            }
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun cellCenterX(col: Int): Float = gridStartX + col * (cellSize + cellGap) + cellSize * 0.5f
    private fun cellCenterY(row: Int): Float = gridStartY + row * (cellSize + cellGap) + cellSize * 0.5f
    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
