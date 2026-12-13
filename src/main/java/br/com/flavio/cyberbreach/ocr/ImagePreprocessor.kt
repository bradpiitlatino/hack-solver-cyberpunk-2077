package br.com.flavio.cyberbreach.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream

object ImagePreprocessor {

    private const val MAX_DIMENSION = 2000

    fun decodeOrientedBitmap(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: return null

        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val rotation = context.contentResolver.openInputStream(uri)?.use {
            readExifRotation(it)
        } ?: 0

        return applyRotationAndScale(raw, rotation)
    }

    fun decodeOrientedBitmap(file: File): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)

        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val rotation = exif?.let { orientationToDegrees(it) } ?: 0
        return applyRotationAndScale(raw, rotation)
    }

    /**
     * Recorta uma regiao (ROI) e amplia com filtragem bilinear para suavizar moire de TV
     * e elevar a altura dos caracteres para ~32-48px (faixa ideal do ML Kit).
     */
    fun cropAndUpscale(
        src: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        targetMinSide: Int = 1200
    ): Pair<Bitmap, Float> {
        val cl = left.coerceIn(0, src.width - 2)
        val ct = top.coerceIn(0, src.height - 2)
        val cr = right.coerceIn(cl + 2, src.width)
        val cb = bottom.coerceIn(ct + 2, src.height)

        val cw = cr - cl
        val ch = cb - ct
        val cropped = Bitmap.createBitmap(src, cl, ct, cw, ch)

        val minSide = minOf(cw, ch).coerceAtLeast(1)
        val maxSide = maxOf(cw, ch).coerceAtLeast(1)
        var scale = (targetMinSide.toFloat() / minSide).coerceIn(1.5f, 4.0f)
        if (maxSide * scale > 2000f) {
            scale = (2000f / maxSide).coerceAtLeast(1.0f)
        }

        if (scale <= 1.05f) {
            return cropped to 1.0f
        }

        val newW = (cw * scale).toInt().coerceAtLeast(2)
        val newH = (ch * scale).toInt().coerceAtLeast(2)
        val upscaled = Bitmap.createScaledBitmap(cropped, newW, newH, true)
        if (upscaled !== cropped) {
            cropped.recycle()
        }
        return upscaled to (newW.toFloat() / cw.toFloat())
    }

    /**
     * Amplia a imagem inteira caso seja de baixa resolucao (< 1200px no maior lado).
     */
    fun upscaleIfSmall(src: Bitmap, minMaxSide: Int = 1400): Pair<Bitmap, Float> {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide >= minMaxSide) return src to 1.0f
        val scale = (minMaxSide.toFloat() / maxSide).coerceIn(1.0f, 2.5f)
        val newW = (src.width * scale).toInt().coerceAtLeast(2)
        val newH = (src.height * scale).toInt().coerceAtLeast(2)
        val upscaled = Bitmap.createScaledBitmap(src, newW, newH, true)
        return upscaled to (newW.toFloat() / src.width.toFloat())
    }

    /**
     * Converte texto neon / branco sobre fundo azul/roxo em texto preto nitido sobre fundo claro,
     * aplicando blur gaussiano 3x3 leve antes do stretch para reduzir serrilhado e moire da TV.
     */
    fun buildSmoothHighContrastInverted(src: Bitmap): Bitmap {
        val width = src.width
        val height = src.height
        val pixels = IntArray(width * height)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val rawLuma = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            rawLuma[i] = (0.35f * r + 0.55f * g + 0.10f * b).toInt().coerceIn(0, 255)
        }

        // Blur suave 3x3 ([1,2,1; 2,4,2; 1,2,1] / 16)
        val smoothed = IntArray(pixels.size)
        val hist = IntArray(256)
        for (y in 0 until height) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(height - 1)
            val row = y * width
            val rowM = ym * width
            val rowP = yp * width
            for (x in 0 until width) {
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(width - 1)
                val sum = rawLuma[rowM + xm] + 2 * rawLuma[rowM + x] + rawLuma[rowM + xp] +
                    2 * rawLuma[row + xm] + 4 * rawLuma[row + x] + 2 * rawLuma[row + xp] +
                    rawLuma[rowP + xm] + 2 * rawLuma[rowP + x] + rawLuma[rowP + xp]
                val v = (sum shr 4).coerceIn(0, 255)
                smoothed[row + x] = v
                hist[v]++
            }
        }

        val total = pixels.size
        val lowCut = (total * 0.03f).toInt()
        val highCut = (total * 0.97f).toInt()
        var acc = 0
        var minV = 0
        var maxV = 255
        var foundMin = false
        for (v in 0..255) {
            acc += hist[v]
            if (!foundMin && acc >= lowCut) {
                minV = v
                foundMin = true
            }
            if (acc >= highCut) {
                maxV = v
                break
            }
        }
        val span = (maxV - minV).coerceAtLeast(24)

        val outPixels = IntArray(pixels.size)
        for (i in pixels.indices) {
            val norm = ((smoothed[i] - minV).toFloat() / span).coerceIn(0f, 1f)
            // Gamma < 1 puxa caracteres brilhantes (mas abaixo da barra branca) para preto solido apos inversao
            val boosted = Math.pow(norm.toDouble(), 0.65).toFloat()
            val inv = (255f * (1f - boosted)).toInt().coerceIn(0, 255)
            outPixels[i] = Color.rgb(inv, inv, inv)
        }

        return Bitmap.createBitmap(outPixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Contraste adaptativo em janela grande (1/7 do menor lado do ROI) sobre luma suavizada 3x3:
     * neutraliza a barra branca acima da linha 1 e o bloom roxo sem amplificar moire pixel-a-pixel.
     */
    fun buildLocalBlockInverted(src: Bitmap): Bitmap {
        val width = src.width
        val height = src.height
        val pixels = IntArray(width * height)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val rawLuma = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            rawLuma[i] = (0.35f * r + 0.55f * g + 0.10f * b).toInt().coerceIn(0, 255)
        }

        val stride = width + 1
        val integral = LongArray(stride * (height + 1))
        val smoothed = IntArray(pixels.size)
        for (y in 0 until height) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(height - 1)
            val row = y * width
            val rowM = ym * width
            val rowP = yp * width
            val intRow = (y + 1) * stride
            val prevIntRow = y * stride
            var rowSum = 0L
            for (x in 0 until width) {
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(width - 1)
                val sum3 = rawLuma[rowM + xm] + 2 * rawLuma[rowM + x] + rawLuma[rowM + xp] +
                    2 * rawLuma[row + xm] + 4 * rawLuma[row + x] + 2 * rawLuma[row + xp] +
                    rawLuma[rowP + xm] + 2 * rawLuma[rowP + x] + rawLuma[rowP + xp]
                val v = (sum3 shr 4).coerceIn(0, 255)
                smoothed[row + x] = v
                rowSum += v
                integral[intRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val radius = (minOf(width, height) / 8).coerceIn(28, 130)
        val outPixels = IntArray(pixels.size)
        for (y in 0 until height) {
            val y1 = (y - radius).coerceAtLeast(0)
            val y2 = (y + radius).coerceAtMost(height - 1)
            val rowOffset = y * width
            val intY1 = y1 * stride
            val intY2 = (y2 + 1) * stride
            for (x in 0 until width) {
                val x1 = (x - radius).coerceAtLeast(0)
                val x2 = (x + radius).coerceAtMost(width - 1)
                val area = ((x2 - x1 + 1) * (y2 - y1 + 1)).toLong()
                val sum = integral[intY2 + x2 + 1] -
                    integral[intY1 + x2 + 1] -
                    integral[intY2 + x1] +
                    integral[intY1 + x1]
                val localMean = (sum / area).toInt()
                val diff = smoothed[rowOffset + x] - localMean
                val out = (238f - diff * 3.4f).toInt().coerceIn(0, 255)
                outPixels[rowOffset + x] = Color.rgb(out, out, out)
            }
        }

        return Bitmap.createBitmap(outPixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Aplica nitidez (unsharp mask leve) em RGB para recuperar bordas de texto pequeno/borrado apos upscale.
     */
    fun buildSharpenedBitmap(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val ym = (y - 1).coerceAtLeast(0)
            val yp = (y + 1).coerceAtMost(h - 1)
            val row = y * w
            val rowM = ym * w
            val rowP = yp * w
            for (x in 0 until w) {
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(w - 1)

                val c = pixels[row + x]
                val t = pixels[rowM + x]
                val b = pixels[rowP + x]
                val l = pixels[row + xm]
                val r = pixels[row + xp]

                val nr = (5 * ((c shr 16) and 0xFF) - ((t shr 16) and 0xFF) - ((b shr 16) and 0xFF) - ((l shr 16) and 0xFF) - ((r shr 16) and 0xFF)).coerceIn(0, 255)
                val ng = (5 * ((c shr 8) and 0xFF) - ((t shr 8) and 0xFF) - ((b shr 8) and 0xFF) - ((l shr 8) and 0xFF) - ((r shr 8) and 0xFF)).coerceIn(0, 255)
                val nb = (5 * (c and 0xFF) - (t and 0xFF) - (b and 0xFF) - (l and 0xFF) - (r and 0xFF)).coerceIn(0, 255)

                out[row + x] = Color.rgb(nr, ng, nb)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun computeInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        val largest = maxOf(w, h)
        while (largest / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    private fun readExifRotation(stream: InputStream): Int {
        val exif = runCatching { ExifInterface(stream) }.getOrNull() ?: return 0
        return orientationToDegrees(exif)
    }

    private fun orientationToDegrees(exif: ExifInterface): Int {
        return when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }

    private fun applyRotationAndScale(src: Bitmap, rotationDeg: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        val scale = if (maxSide > MAX_DIMENSION) MAX_DIMENSION.toFloat() / maxSide else 1f
        if (rotationDeg == 0 && scale == 1f) return src

        val matrix = Matrix()
        if (scale != 1f) matrix.postScale(scale, scale)
        if (rotationDeg != 0) matrix.postRotate(rotationDeg.toFloat())
        val result = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (result !== src) src.recycle()
        return result
    }
}
