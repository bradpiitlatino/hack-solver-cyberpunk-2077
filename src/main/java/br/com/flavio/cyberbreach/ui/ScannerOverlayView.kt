package br.com.flavio.cyberbreach.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Overlay HUD sobre o preview da camera indicando onde enquadrar
 * a Matriz de Codigo (esquerda) e as Sequencias / Daemons (direita).
 */
class ScannerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 6, 8, 14)
        style = Paint.Style.FILL
    }

    private val matrixStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
    }

    private val daemonStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00F0FF")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.0f)
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        style = Paint.Style.STROKE
        strokeWidth = dp(4f)
        strokeCap = Paint.Cap.SQUARE
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 9, 10, 15)
        style = Paint.Style.FILL
    }

    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FCEE0A")
        textSize = dp(11f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val daemonLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00F0FF")
        textSize = dp(11f)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val outerRect = RectF()
    private val matrixRect = RectF()
    private val daemonRect = RectF()
    private val clipPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val marginH = w * 0.055f
        val boxWidth = w - marginH * 2f
        val boxHeight = (boxWidth * 0.62f).coerceAtMost(h * 0.44f)
        val top = (h - boxHeight) * 0.44f
        val bottom = top + boxHeight

        outerRect.set(marginH, top, w - marginH, bottom)

        // Recorte interno transparente sobre o preview
        clipPath.reset()
        clipPath.addRect(0f, 0f, w, h, Path.Direction.CW)
        clipPath.addRect(outerRect, Path.Direction.CCW)
        canvas.drawPath(clipPath, dimPaint)

        val splitGap = dp(8f)
        val matrixRight = outerRect.left + outerRect.width() * 0.56f
        matrixRect.set(outerRect.left, outerRect.top, matrixRight - splitGap * 0.5f, outerRect.bottom)
        daemonRect.set(matrixRight + splitGap * 0.5f, outerRect.top, outerRect.right, outerRect.bottom)

        canvas.drawRect(matrixRect, matrixStrokePaint)
        canvas.drawRect(daemonRect, daemonStrokePaint)

        drawCorners(canvas, outerRect)

        // Etiquetas dos quadros
        drawBadge(canvas, matrixRect.left + dp(6f), matrixRect.top - dp(6f), "MATRIZ", labelTextPaint)
        drawBadge(canvas, daemonRect.left + dp(6f), daemonRect.top - dp(6f), "SEQUÊNCIAS", daemonLabelPaint)
    }

    private fun drawBadge(canvas: Canvas, x: Float, baselineY: Float, text: String, paint: Paint) {
        val tw = paint.measureText(text)
        val padH = dp(6f)
        val top = baselineY - dp(12f)
        val bottom = baselineY + dp(4f)
        canvas.drawRect(x - padH, top, x + tw + padH, bottom, labelBgPaint)
        canvas.drawText(text, x, baselineY, paint)
    }

    private fun drawCorners(canvas: Canvas, r: RectF) {
        val len = dp(18f)
        // Top-Left
        canvas.drawLine(r.left, r.top, r.left + len, r.top, cornerPaint)
        canvas.drawLine(r.left, r.top, r.left, r.top + len, cornerPaint)
        // Top-Right
        canvas.drawLine(r.right - len, r.top, r.right, r.top, cornerPaint)
        canvas.drawLine(r.right, r.top, r.right, r.top + len, cornerPaint)
        // Bottom-Left
        canvas.drawLine(r.left, r.bottom - len, r.left, r.bottom, cornerPaint)
        canvas.drawLine(r.left, r.bottom, r.left + len, r.bottom, cornerPaint)
        // Bottom-Right
        canvas.drawLine(r.right - len, r.bottom, r.right, r.bottom, cornerPaint)
        canvas.drawLine(r.right, r.bottom - len, r.right, r.bottom, cornerPaint)
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density
}
