package com.example.pdf.text

import com.example.util.KrutiDevConverter
import java.text.Normalizer
import java.util.Locale

/**
 * Language-agnostic and cross-font text normalization and matching helpers supporting
 * Hindi (Devanagari Unicode & Kruti Dev / DevLys legacy fonts), English, Indic scripts,
 * Arabic, CJK, ligatures, kerning-spaced PDF glyphs, and Latin diacritics.
 */
object DocumentSearchUtils {

    private val INVISIBLE_FORMAT_REGEX = Regex("[\\u00AD\\u200B\\u200C\\u200D\\u200E\\u200F\\u2060\\uFEFF]")
    private val MULTI_WHITESPACE_REGEX = Regex("\\s+")
    private val COMBINING_LATIN_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizeUnicode(raw: String): String {
        if (raw.isEmpty()) return ""
        val withoutZeroWidth = INVISIBLE_FORMAT_REGEX.replace(raw, "")
        // NFKC folds ligatures (ﬁ -> fi, ﬂ -> fl) and fullwidth glyphs while keeping Indic text searchable
        return Normalizer.normalize(withoutZeroWidth, Normalizer.Form.NFKC)
    }

    fun normalizeForMatching(raw: String): String {
        val nfkc = normalizeUnicode(raw).trim()
        if (nfkc.isEmpty()) return ""
        return MULTI_WHITESPACE_REGEX.replace(nfkc, " ")
    }

    fun isSearchableQuery(query: String): Boolean {
        return normalizeForMatching(query).isNotEmpty()
    }

    fun containsMultilingual(
        haystack: String,
        needle: String,
        assumeKrutiDev: Boolean = false
    ): Boolean {
        return indexOfMultilingual(
            haystack = haystack,
            needle = needle,
            startIndex = 0,
            assumeKrutiDev = assumeKrutiDev
        ).first >= 0
    }

    /**
     * Finds [needle] inside [haystack] using NFKC normalization, whitespace collapsing,
     * kerning-space tolerance, Latin diacritic folding, digit-script equivalence, and
     * automatic Kruti Dev <-> Unicode Hindi cross-font matching.
     *
     * @return Pair(startIndexInNormalizedHaystack, matchedLength), or (-1, 0) if not found.
     */
    fun indexOfMultilingual(
        haystack: String,
        needle: String,
        startIndex: Int = 0,
        assumeKrutiDev: Boolean = false
    ): Pair<Int, Int> {
        val cleanNeedle = normalizeForMatching(needle)
        if (cleanNeedle.isEmpty() || haystack.isEmpty()) return -1 to 0

        val normalizedHaystack = normalizeUnicode(haystack)
        if (normalizedHaystack.isEmpty()) return -1 to 0
        val safeStart = startIndex.coerceIn(0, normalizedHaystack.length)

        // 1. Direct NFKC case-insensitive match
        val directIdx = normalizedHaystack.indexOf(cleanNeedle, safeStart, ignoreCase = true)
        if (directIdx >= 0) {
            return directIdx to cleanNeedle.length
        }

        // 2. Whitespace-tolerant regex match (handles line wraps or double kerning spaces in PDFs)
        val tokens = cleanNeedle.split(' ').filter { it.isNotEmpty() }
        if (tokens.size in 2..12) {
            val match = runCatching {
                val pattern = tokens.joinToString("\\s+") { Regex.escape(it) }
                Regex(pattern, setOf(RegexOption.IGNORE_CASE)).find(normalizedHaystack, safeStart)
            }.getOrNull()
            if (match != null) {
                return match.range.first to (match.range.last - match.range.first + 1)
            }
        }

        // 3. Kerning / spaced-character PDF match (e.g. "I n v o i c e" or "भ ा र त" -> "भारत")
        val compactNeedle = cleanNeedle.filter { !it.isWhitespace() }
        if (compactNeedle.length in 2..16 && normalizedHaystack.length <= 60_000 && normalizedHaystack.contains(' ')) {
            val kernMatch = runCatching {
                val charPattern = compactNeedle
                    .map { Regex.escape(it.toString()) }
                    .joinToString("\\s{0,3}")
                Regex(charPattern, setOf(RegexOption.IGNORE_CASE)).find(normalizedHaystack, safeStart)
            }.getOrNull()
            if (kernMatch != null) {
                return kernMatch.range.first to (kernMatch.range.last - kernMatch.range.first + 1)
            }
        }

        // 4. Latin-only diacritic-folded fallback (e.g., "cafe" matching "café") — preserves Devanagari matras strictly
        if (cleanNeedle.all { it.code < 0x0250 }) {
            val foldedNeedle = foldLatinDiacritics(cleanNeedle)
            val foldedHaystack = foldLatinDiacritics(normalizedHaystack)
            if (foldedHaystack.length == normalizedHaystack.length) {
                val foldedIdx = foldedHaystack.indexOf(foldedNeedle, safeStart, ignoreCase = true)
                if (foldedIdx >= 0) {
                    return foldedIdx to foldedNeedle.length
                }
            }
        }

        // 5. Devanagari <-> ASCII digit normalization (e.g. "2025" <-> "२०२५")
        if (cleanNeedle.any { it in '0'..'9' || it in '\u0966'..'\u096F' } &&
            normalizedHaystack.any { it in '\u0966'..'\u096F' || it in '0'..'9' }
        ) {
            val asciiNeedle = foldDevanagariDigits(cleanNeedle)
            val asciiHaystack = foldDevanagariDigits(normalizedHaystack)
            val digitIdx = asciiHaystack.indexOf(asciiNeedle, safeStart, ignoreCase = true)
            if (digitIdx >= 0) {
                return digitIdx to asciiNeedle.length
            }
        }

        // 6. Cross-font Kruti Dev <-> Unicode Devanagari matching
        val needleHasDevanagari = cleanNeedle.any { it in '\u0900'..'\u097F' }
        val haystackHasDevanagari = normalizedHaystack.any { it in '\u0900'..'\u097F' }

        if (assumeKrutiDev || (!haystackHasDevanagari && (needleHasDevanagari || KrutiDevConverter.isLikelyKrutiDev(normalizedHaystack)))) {
            val tail = if (safeStart > 0) normalizedHaystack.substring(safeStart) else normalizedHaystack
            val unicodeTail = KrutiDevConverter.krutiDevToUnicode(tail)
            val uniMatchIdx = findInConvertedText(unicodeTail, cleanNeedle)
            if (uniMatchIdx >= 0) {
                val ratio = if (unicodeTail.isNotEmpty()) tail.length.toFloat() / unicodeTail.length.toFloat() else 1f
                val approxStart = (safeStart + (uniMatchIdx * ratio).toInt())
                    .coerceIn(safeStart, (normalizedHaystack.length - 1).coerceAtLeast(safeStart))
                val approxLen = ((cleanNeedle.length * ratio).toInt())
                    .coerceIn(1, (normalizedHaystack.length - approxStart).coerceAtLeast(1))
                return approxStart to approxLen
            }
        }

        // Reverse: user pasted Kruti Dev text into Search box while document is Unicode Devanagari
        if (haystackHasDevanagari && !needleHasDevanagari) {
            val convertedNeedle = KrutiDevConverter.krutiDevToUnicode(cleanNeedle)
            if (convertedNeedle != cleanNeedle && convertedNeedle.any { it in '\u0900'..'\u097F' }) {
                val revIdx = findInConvertedText(normalizedHaystack, convertedNeedle, safeStart)
                if (revIdx >= 0) {
                    return revIdx to convertedNeedle.length.coerceAtMost(normalizedHaystack.length - revIdx)
                }
            }
        }

        // 7. Roman-Hindi (Hinglish) phonetic match -> Unicode Hindi / OCR Hindi / Kruti Dev
        //    e.g., typing "parivad", "pariwad", "parivaad", or "pari" matches "परिवाद" (and Kruti Dev "ifjokn")
        if (!needleHasDevanagari && cleanNeedle.all { it in 'a'..'z' || it in 'A'..'Z' || it.isWhitespace() }) {
            if (haystackHasDevanagari) {
                val phoneticHit = HindiTransliterator.findRomanInDevanagari(
                    devanagariText = normalizedHaystack,
                    romanQuery = cleanNeedle,
                    startIndex = safeStart
                )
                if (phoneticHit != null) {
                    return phoneticHit.startIndex to phoneticHit.length
                }
            } else if (assumeKrutiDev || KrutiDevConverter.isLikelyKrutiDev(normalizedHaystack)) {
                val tail = if (safeStart > 0) normalizedHaystack.substring(safeStart) else normalizedHaystack
                val unicodeTail = KrutiDevConverter.krutiDevToUnicode(tail)
                val phoneticHit = HindiTransliterator.findRomanInDevanagari(
                    devanagariText = unicodeTail,
                    romanQuery = cleanNeedle,
                    startIndex = 0
                )
                if (phoneticHit != null && unicodeTail.isNotEmpty()) {
                    val ratio = tail.length.toFloat() / unicodeTail.length.toFloat()
                    val approxStart = (safeStart + (phoneticHit.startIndex * ratio).toInt())
                        .coerceIn(safeStart, (normalizedHaystack.length - 1).coerceAtLeast(safeStart))
                    val approxLen = ((phoneticHit.length * ratio).toInt())
                        .coerceIn(1, (normalizedHaystack.length - approxStart).coerceAtLeast(1))
                    return approxStart to approxLen
                }
            }
        }

        return -1 to 0
    }

    private fun findInConvertedText(
        haystack: String,
        needle: String,
        startIndex: Int = 0
    ): Int {
        if (haystack.isEmpty() || needle.isEmpty()) return -1
        val safeStart = startIndex.coerceIn(0, haystack.length)
        val idx = haystack.indexOf(needle, safeStart, ignoreCase = true)
        if (idx >= 0) return idx

        val tokens = needle.split(' ').filter { it.isNotEmpty() }
        if (tokens.size > 1) {
            val pattern = tokens.joinToString("\\s+") { Regex.escape(it) }
            val match = Regex(pattern, RegexOption.IGNORE_CASE).find(haystack, safeStart)
            if (match != null) return match.range.first
        }

        val asciiNeedle = foldDevanagariDigits(needle)
        val asciiHaystack = foldDevanagariDigits(haystack)
        if (asciiNeedle != needle || asciiHaystack != haystack) {
            val dIdx = asciiHaystack.indexOf(asciiNeedle, safeStart, ignoreCase = true)
            if (dIdx >= 0) return dIdx
        }
        return -1
    }

    private fun foldDevanagariDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '\u0966'..'\u096F') {
                sb.append(('0'.code + (ch.code - 0x0966)).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun foldLatinDiacritics(input: String): String {
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        val sb = StringBuilder(input.length)
        for (ch in nfd) {
            val block = Character.UnicodeBlock.of(ch)
            val isLatinDiacritic = Character.getType(ch) == Character.NON_SPACING_MARK.toInt() &&
                (block == Character.UnicodeBlock.COMBINING_DIACRITICAL_MARKS)
            if (!isLatinDiacritic) {
                sb.append(ch)
            }
        }
        return COMBINING_LATIN_DIACRITICS_REGEX.replace(sb.toString(), "").lowercase(Locale.ROOT)
    }
}
