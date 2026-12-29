package com.example.util

object KrutiDevConverter {
    // Ordered carefully: longest / compound sequences first, half+consonant forms before standalone half-letters.
    private val krutiToUnicodeRules: List<Pair<String, String>> = listOf(
        // Multi-character vowels & conjuncts (3+ chars)
        "vks" to "ओ",
        "vkS" to "औ",
        "mQ" to "ऊ",
        // Full consonants formed with 'k' (aa-matra completing half consonant) MUST come before half-letter rules
        "[k" to "ख",
        "?k" to "घ",
        ".k" to "ण",
        "Fk" to "थ",
        "/k" to "ध",
        "Hk" to "भ",
        "Qk" to "फ",
        "'k" to "श",
        "\"k" to "ष",
        "{k" to "क्ष",
        "=k" to "त्र",
        "«k" to "त्र",
        // Nukta consonants
        "Q+" to "फ़",
        "K+" to "क़",
        "x+" to "ग़",
        "t+" to "ज़",
        "M+" to "ड़",
        "<+" to "ढ़",
        "d+" to "क़",
        "[k+" to "ख़",
        // Special 2-char vowels & matras
        "vk" to "आ",
        "bZ" to "ई",
        "ks" to "ो",
        "kS" to "ौ",
        ",s" to "ऐ",
        // Rakar / conjunct sequences
        "iz" to "प्र",
        "xz" to "ग्र",
        "cz" to "ब्र",
        "nz" to "द्र",
        "Ø" to "क्र",
        "Ï" to "क्र",
        // Special symbols & Kruti Dev 010 Windows-1252 extended glyphs (0x80..0xFF)
        "˜" to "ज़्",
        "ø" to "फ़्",
        "ù" to "झ्",
        "ú" to "झ्",
        "û" to "ख्",
        "ü" to "ख्",
        "ý" to "दृ",
        "þ" to "दृ",
        "å" to "ट",
        "æ" to "ठ",
        "è" to "ढ",
        "é" to "ण",
        "ê" to "त",
        "ë" to "थ",
        "ì" to "द",
        "í" to "ध",
        "î" to "न",
        "ï" to "प",
        "ð" to "फ",
        "ñ" to "ब",
        "ò" to "भ",
        "ó" to "म",
        "ô" to "य",
        "õ" to "र",
        "ö" to "ल",
        "÷" to "व",
        "\u2018" to "ष्", // ‘
        "\u2019" to "द्व", // ’
        "\u201C" to "ड्ड", // “
        "\u201D" to "द्ध", // ”
        "\u2022" to "द्द", // •
        "\u2014" to "दृ", // —
        "\u2122" to "ऋ", // ™
        "»" to "हृ",
        "±" to "ह्न",
        "²" to "ह्म",
        "³" to "ह्य",
        "´" to "ह्र",
        "µ" to "क्त",
        "¶" to "क्र",
        "·" to "द्ग",
        "¸" to "द्घ",
        "¹" to "त्त",
        "º" to "त्थ",
        "½" to "द्र",
        "¾" to "ध्र",
        "¿" to "श्र",
        "À" to "द्य",
        "Á" to "द्व",
        "Â" to "ट्र",
        "Ã" to "ड्र",
        "Ä" to "ढ्र",
        "Å" to "ऊ",
        "Æ" to "ठ्ठ",
        "Ç" to "ठ",
        "È" to "ड",
        "É" to "ढ",
        "Ê" to "ण",
        "«" to "त्र",
        "=" to "त्र",
        "|" to "।",
        // Standalone vowels
        "v" to "अ",
        "b" to "इ",
        "m" to "उ",
        "," to "ए",
        // Half consonants & full consonants
        "D" to "क्",
        "d" to "क",
        "[" to "ख्",
        "X" to "ग्",
        "x" to "ग",
        "?" to "घ्",
        "P" to "च्",
        "p" to "च",
        "N" to "छ",
        "t" to "ज",
        "T" to "ट्",
        "V" to "ट",
        "B" to "ठ",
        "M" to "ड",
        "<" to "ढ",
        "." to "ण्",
        "R" to "त्",
        "r" to "त",
        "F" to "थ्",
        "n" to "द",
        "G" to "ध्",
        "/" to "ध्",
        "U" to "न्",
        "u" to "न",
        "I" to "प्",
        "i" to "प",
        "Q" to "फ्",
        "Y" to "ब्",
        "c" to "ब",
        "H" to "भ्",
        "E" to "म्",
        "e" to "म",
        ";" to "य",
        "j" to "र",
        "y" to "ल",
        "O" to "व्",
        "o" to "व",
        "'" to "श्",
        "\"" to "ष्",
        "L" to "स्",
        "l" to "स",
        "g" to "ह",
        "{" to "क्ष्",
        "K" to "ज्ञ",
        "J" to "श्र",
        // Matras & signs ('f' = short-i before consonant, 'Z' = repha after consonant)
        "k" to "ा",
        "h" to "ी",
        "q" to "ु",
        "w" to "ू",
        "`" to "ृ",
        "s" to "े",
        "S" to "ै",
        "a" to "ं",
        "¡" to "ँ",
        "%" to "ः",
        "W" to "ॉ",
        "~" to "्",
        "+" to "़",
        "z" to "्र",
        "ç" to "्र"
    )

    private const val SHORT_I_MARKER = '\uE001'
    private const val REPHA_MARKER = '\uE002'

    fun krutiDevToUnicode(krutiText: String): String {
        if (krutiText.isEmpty()) return ""
        val sb = StringBuilder(krutiText.length)
        var i = 0
        while (i < krutiText.length) {
            val ch = krutiText[i]
            if (ch == 'f') {
                sb.append(SHORT_I_MARKER)
                i++
                continue
            }
            if (ch == 'Z') {
                sb.append(REPHA_MARKER)
                i++
                continue
            }

            var matched = false
            for ((k, u) in krutiToUnicodeRules) {
                if (krutiText.startsWith(k, i)) {
                    sb.append(u)
                    i += k.length
                    matched = true
                    break
                }
            }
            if (!matched) {
                sb.append(ch)
                i++
            }
        }

        // Clean up halant + aa-matra artifacts (e.g. half consonant + 'k' separated by spaces or edge cases)
        var result = sb.toString()
            .replace("\u094D\u093E", "")
            .replace("अा", "आ")
            .replace("आे", "ओ")
            .replace("आै", "औ")
            .replace("एै", "ऐ")

        // Reorder short-i marker ('f') from BEFORE the consonant cluster to AFTER the consonant cluster
        result = reorderShortI(result)
        // Reorder repha marker ('Z') from AFTER the consonant+matra syllable to BEFORE the consonant cluster
        result = reorderRepha(result)
        return result
    }

    private fun reorderShortI(input: String): String {
        if (!input.contains(SHORT_I_MARKER)) return input
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == SHORT_I_MARKER) {
                var j = i + 1
                // Consume conjunct prefix: (consonant + halant)* + final consonant (+ nukta)
                var consumedConsonant = false
                while (j < input.length) {
                    val c = input[j]
                    if (isDevanagariConsonant(c)) {
                        consumedConsonant = true
                        j++
                        if (j < input.length && input[j] == '\u093C') j++ // nukta
                        if (j < input.length && input[j] == '\u094D') {
                            j++ // halant -> continue conjunct
                            continue
                        }
                        break
                    } else {
                        break
                    }
                }
                if (consumedConsonant) {
                    out.append(input, i + 1, j)
                    out.append('\u093F') // ि
                    i = j
                } else {
                    out.append('\u093F')
                    i++
                }
            } else {
                out.append(input[i])
                i++
            }
        }
        return out.toString()
    }

    private fun reorderRepha(input: String): String {
        if (!input.contains(REPHA_MARKER)) return input
        val out = StringBuilder(input)
        var idx = out.indexOf(REPHA_MARKER)
        while (idx >= 0) {
            out.deleteCharAt(idx)
            var insertPos = idx
            // Skip trailing dependent vowel signs / anusvara / chandrabindu / visarga / nukta backwards
            while (insertPos > 0 && isDevanagariTrailingMark(out[insertPos - 1])) {
                insertPos--
            }
            // Step before the base consonant (and any joined half-consonants C + ्)
            if (insertPos > 0 && isDevanagariConsonant(out[insertPos - 1])) {
                insertPos--
                while (insertPos >= 2 && out[insertPos - 1] == '\u094D' && isDevanagariConsonant(out[insertPos - 2])) {
                    insertPos -= 2
                }
            }
            out.insert(insertPos, "र्")
            idx = out.indexOf(REPHA_MARKER, insertPos + 2)
        }
        return out.toString()
    }

    private fun isDevanagariConsonant(c: Char): Boolean {
        return c in '\u0915'..'\u0939' || c in '\u0958'..'\u095F'
    }

    private fun isDevanagariTrailingMark(c: Char): Boolean {
        return c == '\u093C' || // nukta
            c in '\u093E'..'\u094C' || // vowel signs
            c == '\u0901' || c == '\u0902' || c == '\u0903' // chandrabindu, anusvara, visarga
    }

    private val ENGLISH_STOPWORDS = setOf(
        "the", "and", "for", "with", "from", "this", "that", "are", "was", "were",
        "have", "has", "not", "but", "you", "your", "our", "all", "can", "will",
        "page", "date", "name", "total", "amount", "invoice", "report", "please",
        "document", "office", "number", "address", "email", "http", "https"
    )

    private val UNAMBIGUOUS_KRUTI_CHARS = setOf(
        '˜', 'ø', 'ý', 'þ', 'ð', 'ñ', '¶', 'Ø', 'Ç', 'È', 'É', 'Ê',
        'À', 'Á', 'Â', 'Ã', 'Ä', 'Å', 'Æ', 'µ', '´', '¿'
    )

    private val KRUTI_CEDILLA_PREFIX_REGEX = Regex("\\bç[a-zA-Z]{2,}|çfr|çi|çk|çca|ç[a-z]{1,2}=")

    private val KRUTI_EXACT_TOKENS = listOf(
        "vks", "vkS", "bZ", "lsok esa", "egksn;", "dk;kZy;", "ljdkj",
        "izfrfyfi", "çfrfyfi", "fnukad", "i=kad", "foHkkx", "vf/kdkjh",
        "jktLFkku", "dk;Z", "vkns'k", "fu;e", "gLrk{kj", "mijksDr",
        "d`i;k", "blfy,", "gSa", "tkrk gS", "fd;k", "fy,", "esa ", "Hkkjr"
    )

    private val KRUTI_DIGRAPH_REGEX = Regex(
        "\\b(?:[A-Za-z]*k;k[A-Za-z]*|[A-Za-z]+y;|i=[A-Za-z]*|\\[[kKgGcCjJtTdDpPbB]|/[kKgGcCjJtTdDpPbB])"
    )

    fun isLikelyKrutiDev(text: String): Boolean {
        if (text.isBlank()) return false
        val sample = text.take(800)
        // If text already contains Unicode Devanagari (Mangal/Noto/OCR), it is NOT legacy Kruti Dev encoding
        if (sample.any { it in '\u0900'..'\u097F' }) return false

        var score = 0
        for (token in KRUTI_EXACT_TOKENS) {
            if (sample.contains(token)) score += 2
        }
        for (ch in sample) {
            if (ch in UNAMBIGUOUS_KRUTI_CHARS) {
                score += 2
                if (score >= 8) break
            }
        }
        if (KRUTI_CEDILLA_PREFIX_REGEX.containsMatchIn(sample)) {
            score += 2
        }
        score += KRUTI_DIGRAPH_REGEX.findAll(sample).count().coerceAtMost(4)

        val lowerWords = sample.lowercase().split(Regex("[^a-z]+"))
        var englishHits = 0
        val seenEnglish = HashSet<String>()
        for (w in lowerWords) {
            if (w in ENGLISH_STOPWORDS && seenEnglish.add(w)) {
                englishHits++
                if (englishHits >= 3) break
            }
        }

        // Require strong Kruti evidence when a page is visibly written in English
        return if (englishHits >= 3) score >= 6 else score >= 2
    }
}
