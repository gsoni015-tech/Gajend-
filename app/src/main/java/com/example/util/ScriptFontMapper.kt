package com.example.util

/**
 * Script-aware segmentation and font mapping for mixed Hindi / English text.
 *
 * When the user selects Kruti Dev or Mangal, ONLY Hindi segments are mapped/styled
 * with the Hindi font; English/Latin runs, URLs, emails, and codes remain untouched.
 */
object ScriptFontMapper {

    enum class ScriptType {
        HINDI_DEVANAGARI,
        HINDI_KRUTI_DEV,
        LATIN_ENGLISH,
        NEUTRAL
    }

    enum class HindiFontMode(val id: String, val label: String) {
        AUTO("auto", "Auto"),
        KRUTI_DEV("kruti", "Kruti Dev (Auto-Map)"),
        MANGAL("mangal", "Mangal / Hindi Unicode")
    }

    data class ScriptSegment(
        val text: String,
        val script: ScriptType
    )

    private fun isDevanagariChar(c: Char): Boolean =
        c in '\u0900'..'\u097F' || c in '\uA8E0'..'\uA8FF' || c == '\u200C' || c == '\u200D'

    private fun isLatinLetter(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z'

    /**
     * Segments text into Hindi (Devanagari or legacy Kruti Dev) vs English/Latin spans.
     * Neutral characters (spaces, digits, punctuation) attach to the adjacent script run so
     * visual styling stays smooth without per-space font switching jitter.
     */
    fun segmentByScript(text: String, treatAsKrutiWhenLikely: Boolean = true): List<ScriptSegment> {
        if (text.isEmpty()) return emptyList()

        // If the entire text contains NO Unicode Devanagari and looks strongly like legacy Kruti Dev,
        // segment word-by-word keeping URLs/emails/all-caps codes as English.
        val hasDevanagari = text.any { isDevanagariChar(it) }
        if (!hasDevanagari && treatAsKrutiWhenLikely && KrutiDevConverter.isLikelyKrutiDev(text)) {
            return segmentLegacyKrutiMixedText(text)
        }

        val raw = mutableListOf<ScriptSegment>()
        val buf = StringBuilder()
        var currentScript: ScriptType? = null

        fun flush() {
            if (buf.isNotEmpty()) {
                raw.add(ScriptSegment(buf.toString(), currentScript ?: ScriptType.NEUTRAL))
                buf.setLength(0)
            }
        }

        for (ch in text) {
            val chScript = when {
                isDevanagariChar(ch) -> ScriptType.HINDI_DEVANAGARI
                isLatinLetter(ch) -> ScriptType.LATIN_ENGLISH
                else -> ScriptType.NEUTRAL
            }
            if (currentScript == null) {
                currentScript = chScript
                buf.append(ch)
            } else if (chScript == currentScript || chScript == ScriptType.NEUTRAL) {
                buf.append(ch)
            } else if (currentScript == ScriptType.NEUTRAL) {
                // Attach leading neutral chars to the first concrete script encountered
                currentScript = chScript
                buf.append(ch)
            } else {
                // Keep trailing spaces outside script switch cleanly
                val trailingStart = buf.length
                var splitAt = trailingStart
                while (splitAt > 0 && buf[splitAt - 1].isWhitespace()) {
                    splitAt--
                }
                if (splitAt < buf.length) {
                    val ws = buf.substring(splitAt)
                    buf.setLength(splitAt)
                    flush()
                    currentScript = ScriptType.NEUTRAL
                    buf.append(ws)
                    flush()
                } else {
                    flush()
                }
                currentScript = chScript
                buf.append(ch)
            }
        }
        flush()
        return raw
    }

    private fun segmentLegacyKrutiMixedText(text: String): List<ScriptSegment> {
        val result = mutableListOf<ScriptSegment>()
        val tokenRegex = Regex("""(\S+|\s+)""")
        var currentType: ScriptType? = null
        val buf = StringBuilder()

        fun flush() {
            if (buf.isNotEmpty()) {
                result.add(ScriptSegment(buf.toString(), currentType ?: ScriptType.NEUTRAL))
                buf.setLength(0)
            }
        }

        for (m in tokenRegex.findAll(text)) {
            val tok = m.value
            val tType = when {
                tok.isBlank() -> ScriptType.NEUTRAL
                looksLikeEnglishToken(tok) -> ScriptType.LATIN_ENGLISH
                else -> ScriptType.HINDI_KRUTI_DEV
            }
            if (currentType == null) {
                currentType = tType
                buf.append(tok)
            } else if (tType == currentType || tType == ScriptType.NEUTRAL) {
                buf.append(tok)
            } else if (currentType == ScriptType.NEUTRAL) {
                currentType = tType
                buf.append(tok)
            } else {
                flush()
                currentType = tType
                buf.append(tok)
            }
        }
        flush()
        return result
    }

    private fun looksLikeEnglishToken(token: String): Boolean {
        val lower = token.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.")) return true
        if (token.contains("@") && token.contains(".")) return true
        // Common all-caps acronyms (e.g., PDF, MS, GST, OTP, USB, OTG) or pure digits
        val stripped = token.trim('.', ',', ':', ';', '(', ')', '[', ']', '"', '\'', '!')
        if (stripped.isEmpty()) return false
        if (stripped.all { it.isDigit() || it == '-' || it == '/' || it == '.' }) return false
        if (stripped.length in 2..6 && stripped.all { it in 'A'..'Z' }) return true
        return false
    }

    /**
     * Converts Unicode Devanagari Hindi text into approximate Kruti Dev 010 keystroke mapping
     * (used for automatic Kruti Dev font mapping when typing/pasting/voice-typing Hindi).
     * English/Latin segments passed into this function are preserved untouched.
     */
    fun unicodeToKrutiDev(input: String): String {
        if (input.isEmpty() || input.none { isDevanagariChar(it) }) return input

        // Step 1: Normalize pre-base i-matra ('ि') placement for Kruti Dev (comes BEFORE consonant)
        val reordered = reorderShortIMatraForKruti(input)
        // Step 2: Apply longest-match replacements
        val out = StringBuilder(reordered.length)
        var i = 0
        while (i < reordered.length) {
            var matched = false
            for ((uSeq, kSeq) in unicodeToKrutiRules) {
                if (reordered.startsWith(uSeq, i)) {
                    out.append(kSeq)
                    i += uSeq.length
                    matched = true
                    break
                }
            }
            if (!matched) {
                out.append(reordered[i])
                i++
            }
        }
        return out.toString()
    }

    private fun reorderShortIMatraForKruti(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (isDevanagariConsonant(ch)) {
                // Collect optional conjunct chain (C + ् + C)
                var end = i + 1
                while (end + 1 < s.length && s[end] == '\u094D' && isDevanagariConsonant(s[end + 1])) {
                    end += 2
                }
                if (end < s.length && s[end] == '\u093F') { // short i matra ि
                    sb.append('\u093F')
                    sb.append(s, i, end)
                    i = end + 1
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun isDevanagariConsonant(c: Char): Boolean = c in '\u0915'..'\u0939' || c in '\u0958'..'\u095F'

    private val unicodeToKrutiRules: List<Pair<String, String>> = listOf(
        // Multi-char conjuncts & vowels
        "क्ष" to "{k",
        "त्र" to "=k",
        "ज्ञ" to "K",
        "श्र" to "J",
        "प्र" to "iz",
        "क्र" to "Ø",
        "ग्र" to "xz",
        "ब्र" to "cz",
        "द्र" to "nz",
        "औ" to "vkS",
        "ओ" to "vks",
        "आ" to "vk",
        "ई" to "bZ",
        "ऊ" to "Å",
        "ऐ" to ",s",
        // Nukta forms
        "क़" to "d+",
        "ख़" to "[k+",
        "ग़" to "x+",
        "ज़" to "t+",
        "ड़" to "M+",
        "ढ़" to "<+",
        "फ़" to "Q+",
        // Half consonants (consonant + halant)
        "क्" to "D",
        "ख्" to "[",
        "ग्" to "X",
        "घ्" to "?",
        "च्" to "P",
        "ज्" to "T",
        "त्" to "R",
        "थ्" to "F",
        "ध्" to "/",
        "न्" to "U",
        "प्" to "I",
        "फ्" to "¶",
        "ब्" to "C",
        "भ्" to "H",
        "म्" to "E",
        "य्" to ";",
        "ल्" to "Y",
        "व्" to "O",
        "श्" to "'",
        "ष्" to "\"",
        "स्" to "L",
        "ण्" to ".",
        // Independent vowels
        "अ" to "v",
        "इ" to "b",
        "उ" to "m",
        "ए" to ",",
        "ऋ" to "½",
        // Consonants
        "क" to "d",
        "ख" to "[k",
        "ग" to "x",
        "घ" to "?k",
        "ङ" to "³",
        "च" to "p",
        "छ" to "N",
        "ज" to "t",
        "झ" to ">",
        "ञ" to "¥",
        "ट" to "V",
        "ठ" to "B",
        "ड" to "M",
        "ढ" to "<",
        "ण" to ".k",
        "त" to "r",
        "थ" to "Fk",
        "द" to "n",
        "ध" to "/k",
        "न" to "u",
        "प" to "i",
        "फ" to "Q",
        "ब" to "c",
        "भ" to "Hk",
        "म" to "e",
        "य" to ";",
        "र" to "j",
        "ल" to "y",
        "व" to "o",
        "श" to "'k",
        "ष" to "\"k",
        "स" to "l",
        "ह" to "g",
        // Matras & signs
        "ा" to "k",
        "ि" to "f",
        "ी" to "h",
        "ु" to "q",
        "ू" to "w",
        "ृ" to "`",
        "े" to "s",
        "ै" to "S",
        "ो" to "ks",
        "ौ" to "kS",
        "ं" to "a",
        "ँ" to "¡",
        "ः" to "%",
        "्" to "~",
        "।" to "|",
        "॥" to "||"
    )

    /**
     * Converts a plain text line into HTML spans where Hindi and English segments are
     * explicitly tagged so applying Kruti Dev or Mangal affects ONLY Hindi portions.
     */
    fun toScriptAwareHtml(text: String, mode: HindiFontMode): String {
        val segments = segmentByScript(text, treatAsKrutiWhenLikely = true)
        val sb = StringBuilder()
        for (seg in segments) {
            when (seg.script) {
                ScriptType.HINDI_DEVANAGARI -> {
                    when (mode) {
                        HindiFontMode.KRUTI_DEV -> {
                            val mapped = unicodeToKrutiDev(seg.text)
                            sb.append("""<span data-script="hi" data-unicode="${escapeHtmlAttr(seg.text)}" class="script-kruti">${escapeHtml(mapped)}</span>""")
                        }
                        HindiFontMode.MANGAL, HindiFontMode.AUTO -> {
                            sb.append("""<span data-script="hi" class="script-mangal">${escapeHtml(seg.text)}</span>""")
                        }
                    }
                }
                ScriptType.HINDI_KRUTI_DEV -> {
                    when (mode) {
                        HindiFontMode.MANGAL -> {
                            val uni = KrutiDevConverter.krutiDevToUnicode(seg.text)
                            sb.append("""<span data-script="hi" class="script-mangal">${escapeHtml(uni)}</span>""")
                        }
                        HindiFontMode.KRUTI_DEV, HindiFontMode.AUTO -> {
                            sb.append("""<span data-script="hi" class="script-kruti">${escapeHtml(seg.text)}</span>""")
                        }
                    }
                }
                ScriptType.LATIN_ENGLISH, ScriptType.NEUTRAL -> {
                    sb.append("""<span data-script="en" class="script-latin">${escapeHtml(seg.text)}</span>""")
                }
            }
        }
        return sb.toString()
    }

    private fun escapeHtml(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }

    private fun escapeHtmlAttr(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }
}
