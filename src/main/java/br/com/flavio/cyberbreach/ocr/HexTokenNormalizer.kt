package br.com.flavio.cyberbreach.ocr

import br.com.flavio.cyberbreach.model.CanonicalHexCodes
import br.com.flavio.cyberbreach.model.NormalizedToken
import br.com.flavio.cyberbreach.model.OcrTokenBox
import kotlin.math.abs

/**
 * Normaliza caixas de texto vindas do OCR para os 6 codigos canonicos do Breach Protocol:
 * 1C, 55, 7A, BD, E9, FF.
 */
object HexTokenNormalizer {

    private val UI_STOP_WORDS = setOf(
        "CODE", "MATRIX", "BUFFER", "SEQUENCE", "SEQUENCES", "REQUIRED", "UPLOAD",
        "BREACH", "PROTOCOL", "TIME", "REMAINING", "DATAMINE", "ICEPICK", "OPTICS",
        "CAMERA", "TURRET", "REBOOT", "MASS", "VULNERABILITY", "SHUTDOWN", "ACTIVE",
        "MATRIZ", "CODIGO", "CODIGOS", "SEQUENCIA", "SEQUENCIAS", "NECESSARIA",
        "TEMPO", "INVASAO", "PROTOCOLO", "CARREGAR", "V1", "V2", "V3", "V4",
        "BRECHA", "RESTANTE", "NAVEGACAO", "CARREGAMENTO", "PARA",
        // Palavras curtas de 2 letras comuns em descricoes PT-BR / EN que nao sao hex
        "DE", "DA", "DO", "EM", "NA", "NO", "SE", "ES", "OS", "AS", "AO", "OU",
        "UM", "TO", "IN", "OF", "IF", "IS", "ON", "OK", "OR", "AT", "BY", "IT", "UP"
    )

    private val CHAR_CONFUSION_COST = mapOf(
        '1' to mapOf('1' to 0f, 'I' to 0.08f, 'L' to 0.08f, '!' to 0.15f, 'T' to 0.26f, '7' to 0.34f, 'J' to 0.30f),
        'C' to mapOf('C' to 0f, 'G' to 0.20f, '(' to 0.18f, 'O' to 0.26f, '0' to 0.26f, 'Q' to 0.34f, 'E' to 0.38f),
        '5' to mapOf('5' to 0f, 'S' to 0.08f, '$' to 0.12f, '6' to 0.22f, '8' to 0.28f),
        '7' to mapOf('7' to 0f, 'Z' to 0.22f, 'T' to 0.24f, '2' to 0.24f, '1' to 0.32f, 'Y' to 0.35f, '/' to 0.28f),
        'A' to mapOf('A' to 0f, '4' to 0.14f, 'R' to 0.30f, 'H' to 0.36f),
        'B' to mapOf('B' to 0f, '8' to 0.12f, 'R' to 0.26f, '6' to 0.30f, '3' to 0.42f, '0' to 0.42f, 'P' to 0.40f),
        'D' to mapOf('D' to 0f, '0' to 0.14f, 'O' to 0.14f, 'Q' to 0.28f, '8' to 0.28f, 'B' to 0.30f),
        'E' to mapOf('E' to 0f, 'F' to 0.20f, '3' to 0.30f, 'B' to 0.36f, 'C' to 0.40f),
        '9' to mapOf('9' to 0f, '8' to 0.20f, 'Q' to 0.22f, '0' to 0.24f, 'O' to 0.24f, 'G' to 0.24f, '6' to 0.28f, 'D' to 0.28f, 'S' to 0.38f),
        'F' to mapOf('F' to 0f, 'E' to 0.20f, 'P' to 0.22f, 'T' to 0.34f)
    )

    private const val MAX_ACCEPTED_COST = 0.52f
    private val TIMER_REGEX = Regex("^\\d{1,2}[.,:]\\d{2}$")

    fun extractTokens(rawBoxes: List<OcrTokenBox>): List<NormalizedToken> {
        if (rawBoxes.isEmpty()) return emptyList()

        // 1. Quebra caixas multi-palavra por espacos/delimitadores internos, mantendo estimativa de largura
        val expanded = ArrayList<OcrTokenBox>(rawBoxes.size)
        for (box in rawBoxes) {
            val trimmed = box.text.trim()
            if (trimmed.isEmpty() || TIMER_REGEX.matches(trimmed)) continue
            val parts = trimmed.split(Regex("[\\s,;:|/\\\\]+")).filter { it.isNotEmpty() }
            if (parts.size <= 1) {
                expanded.add(box)
            } else {
                val totalChars = parts.sumOf { it.length }.coerceAtLeast(1)
                var cursorX = box.left
                val totalW = box.width
                for (p in parts) {
                    val share = (p.length.toFloat() / totalChars) * totalW
                    expanded.add(
                        OcrTokenBox(
                            text = p,
                            left = cursorX,
                            top = box.top,
                            right = cursorX + share,
                            bottom = box.bottom
                        )
                    )
                    cursorX += share
                }
            }
        }

        // 2. Junta pares de caixas de 1 caractere que pertencam ao mesmo token (ex: "1" + "C")
        val merged = mergeAdjacentSingleCharBoxes(expanded)

        // 3. Normaliza (e faz split quando ML Kit cola "1C55BD" em um bloco unico)
        val result = ArrayList<NormalizedToken>(merged.size)
        for (box in merged) {
            val cleaned = sanitizeRaw(box.text)
            if (cleaned.isEmpty() || cleaned in UI_STOP_WORDS) continue

            if (cleaned.length == 2) {
                normalizePair(cleaned)?.let { (code, conf) ->
                    result.add(NormalizedToken(code, box, conf, box.text))
                }
            } else if (cleaned.length == 3) {
                val c1 = normalizePair(cleaned.take(2))
                val c2 = normalizePair(cleaned.takeLast(2))
                val c3 = normalizePair("${cleaned[0]}${cleaned[2]}")
                val best = listOfNotNull(c1, c2, c3).maxByOrNull { it.second }
                best?.let { (code, conf) ->
                    result.add(NormalizedToken(code, box, (conf - 0.10f).coerceAtLeast(0.40f), box.text))
                }
            } else if (cleaned.length in 4..14 && cleaned.length % 2 == 0) {
                val pairs = cleaned.chunked(2)
                val normalizedPairs = pairs.map { normalizePair(it) }
                if (normalizedPairs.all { it != null }) {
                    val segWidth = box.width / pairs.size
                    pairs.forEachIndexed { idx, _ ->
                        val (code, conf) = normalizedPairs[idx]!!
                        val subBox = OcrTokenBox(
                            text = pairs[idx],
                            left = box.left + idx * segWidth,
                            top = box.top,
                            right = box.left + (idx + 1) * segWidth,
                            bottom = box.bottom
                        )
                        result.add(NormalizedToken(code, subBox, conf, box.text))
                    }
                }
            }
        }
        return result
    }

    fun normalizePair(rawPair: String): Pair<String, Float>? {
        val clean = sanitizeRaw(rawPair)
        if (clean.length != 2) return null
        if (clean in UI_STOP_WORDS) return null
        if (clean in CanonicalHexCodes.SET) return clean to 1.0f

        var bestCode: String? = null
        var bestCost = Float.MAX_VALUE

        for (target in CanonicalHexCodes.ALL) {
            val c0 = charCost(target[0], clean[0])
            val c1 = charCost(target[1], clean[1])
            val totalCost = c0 + c1
            if (totalCost < bestCost) {
                bestCost = totalCost
                bestCode = target
            }
        }

        return if (bestCode != null && bestCost <= MAX_ACCEPTED_COST) {
            bestCode to (1f - bestCost).coerceIn(0.45f, 0.99f)
        } else {
            null
        }
    }

    private fun charCost(expected: Char, observed: Char): Float {
        if (expected == observed) return 0f
        return CHAR_CONFUSION_COST[expected]?.get(observed) ?: 1.0f
    }

    private fun sanitizeRaw(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text.uppercase()) {
            when {
                ch in '0'..'9' || ch in 'A'..'Z' || ch == '$' || ch == '(' || ch == '/' || ch == '!' -> sb.append(ch)
                ch == '|' -> sb.append('1')
            }
        }
        return sb.toString()
    }

    private fun mergeAdjacentSingleCharBoxes(boxes: List<OcrTokenBox>): List<OcrTokenBox> {
        if (boxes.size < 2) return boxes
        val sorted = boxes.sortedWith(compareBy<OcrTokenBox> { it.centerY }.thenBy { it.left })
        val consumed = BooleanArray(sorted.size)
        val out = ArrayList<OcrTokenBox>(sorted.size)

        for (i in sorted.indices) {
            if (consumed[i]) continue
            val a = sorted[i]
            val cleanA = sanitizeRaw(a.text)
            if (cleanA.length == 1 && i + 1 < sorted.size) {
                // Procura parceiro de 1 caractere na mesma linha e muito proximo a direita
                var bestPartner = -1
                var bestGap = Float.MAX_VALUE
                for (j in sorted.indices) {
                    if (j == i || consumed[j]) continue
                    val b = sorted[j]
                    val cleanB = sanitizeRaw(b.text)
                    if (cleanB.length != 1) continue
                    val avgH = (a.height + b.height) * 0.5f
                    if (abs(a.centerY - b.centerY) > avgH * 0.55f) continue
                    val gap = b.left - a.right
                    val maxGap = maxOf(a.width, b.width) * 1.15f
                    if (gap >= -avgH * 0.2f && gap <= maxGap && gap < bestGap) {
                        bestGap = gap
                        bestPartner = j
                    }
                }
                if (bestPartner >= 0) {
                    val b = sorted[bestPartner]
                    val combined = cleanA + sanitizeRaw(b.text)
                    if (normalizePair(combined) != null) {
                        consumed[i] = true
                        consumed[bestPartner] = true
                        out.add(
                            OcrTokenBox(
                                text = combined,
                                left = minOf(a.left, b.left),
                                top = minOf(a.top, b.top),
                                right = maxOf(a.right, b.right),
                                bottom = maxOf(a.bottom, b.bottom)
                            )
                        )
                        continue
                    }
                }
            }
            consumed[i] = true
            out.add(a)
        }
        return out
    }
}
