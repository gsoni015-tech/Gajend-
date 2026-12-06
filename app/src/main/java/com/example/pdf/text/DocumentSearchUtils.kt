package com.example.pdf.text

import java.text.Normalizer
import java.util.Locale

/**
 * Language-agnostic text normalization and matching helpers supporting Hindi (Devanagari),
 * English, Indic scripts, Arabic, CJK, and Latin diacritics.
 */
object DocumentSearchUtils {

    private val ZERO_WIDTH_REGEX = Regex("[\\u200B\\u200C\\u200D\\uFEFF]")
    private val MULTI_WHITESPACE_REGEX = Regex("\\s+")
    private val COMBINING_LATIN_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizeUnicode(raw: String): String {
        if (raw.isEmpty()) return ""
        val withoutZeroWidth = ZERO_WIDTH_REGEX.replace(raw, "")
        return Normalizer.normalize(withoutZeroWidth, Normalizer.Form.NFC)
    }

    fun normalizeForMatching(raw: String): String {
        val nfc = normalizeUnicode(raw).trim()
        if (nfc.isEmpty()) return ""
        return MULTI_WHITESPACE_REGEX.replace(nfc, " ")
    }

    fun isSearchableQuery(query: String): Boolean {
        val clean = normalizeForMatching(query)
        if (clean.isEmpty()) return false
        // Allow 1-character searches for non-ASCII scripts (e.g., Hindi/CJK/Arabic words),
        // and require >= 2 chars for plain ASCII queries to avoid noise on single English letters.
        return clean.length >= 2 || clean.any { it.code > 127 }
    }

    fun containsMultilingual(haystack: String, needle: String): Boolean {
        return indexOfMultilingual(haystack, needle, 0).first >= 0
    }

    /**
     * Finds [needle] inside [haystack] using NFC normalization and whitespace collapsing,
     * falling back to Latin diacritic folding when both strings use Latin characters.
     *
     * @return Pair(startIndexInHaystack, matchedLengthInHaystack), or (-1, 0) if not found.
     */
    fun indexOfMultilingual(
        haystack: String,
        needle: String,
        startIndex: Int = 0
    ): Pair<Int, Int> {
        val cleanNeedle = normalizeForMatching(needle)
        if (cleanNeedle.isEmpty() || haystack.isEmpty()) return -1 to 0

        val normalizedHaystack = normalizeUnicode(haystack)
        val safeStart = startIndex.coerceIn(0, normalizedHaystack.length)

        // 1. Direct NFC case-insensitive match
        val directIdx = normalizedHaystack.indexOf(cleanNeedle, safeStart, ignoreCase = true)
        if (directIdx >= 0) {
            return directIdx to cleanNeedle.length
        }

        // 2. Whitespace-tolerant regex match (handles line wraps or double kerning spaces in PDFs)
        val tokens = cleanNeedle.split(' ').filter { it.isNotEmpty() }
        if (tokens.size > 1) {
            val pattern = tokens.joinToString("\\s+") { Regex.escape(it) }
            val regex = Regex(pattern, setOf(RegexOption.IGNORE_CASE))
            val match = regex.find(normalizedHaystack, safeStart)
            if (match != null) {
                return match.range.first to (match.range.last - match.range.first + 1)
            }
        }

        // 3. Latin-only diacritic-folded fallback (e.g., "cafe" matching "café") — preserves Devanagari matras strictly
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

        return -1 to 0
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
