package com.example.pdf.text

import java.util.Locale

/**
 * General-purpose, pure-Kotlin bidirectional Roman-Hindi (Hinglish) <-> Devanagari
 * phonetic matcher. Works algorithmically for ANY arbitrary Hindi word (without
 * relying on a fixed word dictionary) across Unicode Hindi, OCR Hindi, and legacy
 * Kruti Dev PDFs.
 *
 * Handles:
 * - Vowel length variance: a/aa, i/ee/ii, u/oo/uu, e/ai, o/au/ou
 * - Consonant equivalences: v/w, s/sh, f/ph, j/z, k/c/q, ch/chh/cch, retroflex/dental t/d/n
 * - Aspirated & doubled clusters: च्च/च्छ <-> ch/chh/cch, त्थ <-> th/tth, द्ध <-> dh/ddh, tt/t, pp/p, etc.
 * - Anusvara / nasal assimilation: ं/ँ matches both n and m before p/b/f/v/w (e.g., संबंध <-> sambandh)
 * - Conjuncts: क्ष (ksh/x), त्र (tr), ज्ञ (gy/gya), plus general halant/reph clusters (प्रार्थना <-> prarthna)
 * - Symmetric 'a'/schwa flexibility (e.g., प्रार्थना <-> prarthna/prarthana, भुगतान <-> bhugtan/bhugatan, पत्र <-> patra)
 * - Exact original character span tracking for tight bounding-box highlights on PDF pages
 */
object HindiTransliterator {

    data class PhoneticMatch(
        val startIndex: Int,
        val length: Int,
        val matchedDevanagari: String
    )

    private data class SkeletonResult(
        val skeleton: String,
        val origStarts: IntArray,
        val origEnds: IntArray
    )

    /**
     * Generates a clean, algorithmic Devanagari preview for ANY Roman-Hindi query
     * (shown as a subtle search-bar badge like "parivar • परिवार").
     */
    fun suggestDevanagariDisplay(rawQuery: String): String? {
        val clean = rawQuery.trim()
        if (clean.length < 2) return null
        if (clean.any { it in '\u0900'..'\u097F' }) return null
        if (!clean.all { it in 'a'..'z' || it in 'A'..'Z' || it == ' ' }) return null
        val words = clean.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > 5) return null
        val converted = words.joinToString(" ") { romanWordToDevanagari(it) }
        return converted.takeIf { it.isNotBlank() && it.any { ch -> ch in '\u0900'..'\u097F' } }
    }

    /**
     * Finds ANY Roman-Hindi / Hinglish query inside [devanagariText] using algorithmic
     * phonetic skeleton matching and returns exact character bounds in [devanagariText]
     * so PDF bounding-box highlighting wraps the exact matched Hindi word.
     */
    fun findRomanInDevanagari(
        devanagariText: String,
        romanQuery: String,
        startIndex: Int = 0
    ): PhoneticMatch? {
        val queryTrim = romanQuery.trim()
        if (devanagariText.isEmpty() || queryTrim.length < 2) return null
        if (!queryTrim.all { it in 'a'..'z' || it in 'A'..'Z' || it.isWhitespace() }) return null
        if (!devanagariText.any { it in '\u0900'..'\u097F' }) return null

        val safeStart = startIndex.coerceIn(0, devanagariText.length)
        val needleSkeleton = romanToPhoneticSkeleton(queryTrim)
        if (needleSkeleton.length < 2) return null

        val tail = if (safeStart > 0) devanagariText.substring(safeStart) else devanagariText
        val haySkel = buildDevanagariSkeleton(tail, omitNonInitialA = false)
        if (haySkel.skeleton.isEmpty()) return null

        // 1. Strict canonical phonetic skeleton match (handles single words, prefixes & phrases)
        val directIdx = haySkel.skeleton.indexOf(needleSkeleton)
        if (directIdx >= 0) {
            return sliceOriginalMatch(devanagariText, safeStart, haySkel, directIdx, needleSkeleton.length)
        }

        // 2. Symmetric non-initial-'a'/schwa-flexible fallback:
        //    Handles inherent schwa omission/addition AND optional trailing 'a' even when words
        //    also contain ा matras (e.g., प्रार्थना <-> prarthna/prarthana, भुगतान <-> bhugtan,
        //    न्यायालय <-> nyayalay, पत्र <-> patra, विवरण <-> vivran, कार्यालय <-> karyalay).
        val looseNeedle = stripNonInitialA(needleSkeleton)
        if (looseNeedle.length >= 3) {
            val looseHay = buildDevanagariSkeleton(tail, omitNonInitialA = true)
            val looseIdx = looseHay.skeleton.indexOf(looseNeedle)
            if (looseIdx >= 0) {
                return sliceOriginalMatch(devanagariText, safeStart, looseHay, looseIdx, looseNeedle.length)
            }
        }

        // 3. Algorithmic English-loanword phonetic fallback (zero word list):
        //    Matches English words written in Mangal / Unicode Hindi (e.g., report <-> रिपोर्ट,
        //    office <-> ऑफिस, police <-> पुलिस, notice <-> नोटिस, number <-> नंबर, order <-> ऑर्डर,
        //    section <-> सेक्शन, case <-> केस, date <-> डेट, name <-> नेम, page <-> पेज, file <-> फाइल).
        val loanwordRewritten = rewriteEnglishLoanwordPhonetics(queryTrim)
        if (loanwordRewritten.isNotEmpty() && !loanwordRewritten.equals(queryTrim, ignoreCase = true)) {
            val loanSkel = romanToPhoneticSkeleton(loanwordRewritten)
            if (loanSkel.length >= 2) {
                val loanDirect = haySkel.skeleton.indexOf(loanSkel)
                if (loanDirect >= 0) {
                    return sliceOriginalMatch(devanagariText, safeStart, haySkel, loanDirect, loanSkel.length)
                }
                val loanLoose = stripNonInitialA(loanSkel)
                if (loanLoose.length >= 3) {
                    val looseHay = buildDevanagariSkeleton(tail, omitNonInitialA = true)
                    val loanLooseIdx = looseHay.skeleton.indexOf(loanLoose)
                    if (loanLooseIdx >= 0) {
                        return sliceOriginalMatch(devanagariText, safeStart, looseHay, loanLooseIdx, loanLoose.length)
                    }
                }
            }
        }

        // 3b. Whole-word consonant-skeleton fallback for single English loanwords with shifted vowels
        //     (e.g., police <-> पुलिस, number <-> नंबर, letter <-> लेटर, officer <-> ऑफिसर).
        //     Guarded by >= 3 consonants and exact word boundaries to avoid false positives.
        val singleWord = loanwordRewritten.trim()
        if (!singleWord.contains(' ') && singleWord.length >= 4) {
            val queryCons = extractConsonantSkeleton(romanToPhoneticSkeleton(singleWord))
            if (queryCons.length >= 3) {
                val wordMatch = findWholeDevanagariWordByConsonants(tail, queryCons, safeStart, devanagariText)
                if (wordMatch != null) return wordMatch
            }
        }

        return null
    }

    private fun rewriteEnglishLoanwordPhonetics(raw: String): String {
        val words = raw.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        return words.joinToString(" ") { w -> rewriteSingleEnglishWord(w) }
    }

    private fun rewriteSingleEnglishWord(word: String): String {
        var s = word
        // Silent leading clusters & digraphs
        if (s.startsWith("wr") && s.length > 3) s = s.substring(1)
        if (s.startsWith("kn") && s.length > 3) s = s.substring(1)
        if (s.startsWith("re") && s.length >= 5 && s[2] !in "aeiou") {
            s = "ri" + s.substring(2)
        }
        s = s.replace("ssion", "san")
            .replace("tion", "san")
            .replace("sion", "san")
            .replace("dge", "j")
            .replace("ck", "k")
            .replace("qu", "kw")
            .replace("ea", "ee")
            .replace("oa", "o")
            .replace("au", "o")
            .replace("aw", "o")
        // Soft 'c' before e / i / y sounds like 's' (police, office, notice, service, city, section)
        val softC = StringBuilder(s.length)
        for (i in s.indices) {
            val ch = s[i]
            val next = s.getOrNull(i + 1)
            if (ch == 'c' && next != null && next in "eiy") {
                softC.append('s')
            } else {
                softC.append(ch)
            }
        }
        s = softC.toString()
        // Final '-er' / '-or' sounds like 'ar' (number, order, letter, officer, doctor, member, sector)
        if ((s.endsWith("er") || s.endsWith("or")) && s.length >= 4) {
            s = s.dropLast(2) + "ar"
        }
        // Long 'a' in CaCe -> CeC (case->kes, date->det, name->nem, page->pej, rate->ret, state->stet)
        if (s.length >= 4 && s.endsWith("e") && s[s.length - 2] !in "aeiou" && s[s.length - 3] == 'a') {
            s = s.substring(0, s.length - 3) + "e" + s[s.length - 2]
        } else if (s.length >= 5 && s.endsWith("ise")) {
            // Unstressed English '-ice'/'-ise' suffix (office->offis, police->polis, notice->notis, service->servis)
            s = s.dropLast(1)
        } else if (s.length >= 4 && s.endsWith("e") && s[s.length - 2] !in "aeiou" && s[s.length - 3] == 'i') {
            // Long 'i' in CiCe -> CaiC (file->fail, time->taim, line->lain, online->onlain, site->sait)
            s = s.substring(0, s.length - 3) + "ai" + s[s.length - 2]
        } else if (s.length >= 4 && s.endsWith("e") && s[s.length - 2] !in "aeiou" && s[s.length - 3] == 'y') {
            s = s.substring(0, s.length - 3) + "ai" + s[s.length - 2]
        } else if (s.length >= 4 && s.endsWith("e") && s[s.length - 2] != 'e') {
            // Silent trailing 'e' (rule->rul, code->kod, note->not)
            s = s.dropLast(1)
        }
        // Final soft 'g' (page->pej, stage->stej, charge->charj, image->imej, college->kollej)
        if (s.endsWith("g") && word.endsWith("ge") && s.length >= 3) {
            s = s.dropLast(1) + "j"
        }
        return s
    }

    private fun extractConsonantSkeleton(phoneticSkeleton: String): String {
        val sb = StringBuilder(phoneticSkeleton.length)
        for (ch in phoneticSkeleton) {
            if (ch == ' ' || ch in "aeiou") continue
            if (sb.isNotEmpty() && sb.last() == ch) continue
            sb.append(ch)
        }
        return sb.toString()
    }

    private fun findWholeDevanagariWordByConsonants(
        tail: String,
        targetConsonants: String,
        safeStart: Int,
        fullText: String
    ): PhoneticMatch? {
        var i = 0
        val len = tail.length
        while (i < len) {
            while (i < len && !isDevanagariChar(tail[i])) i++
            val wordStart = i
            while (i < len && isDevanagariChar(tail[i])) i++
            val wordEnd = i
            if (wordEnd > wordStart) {
                val word = tail.substring(wordStart, wordEnd)
                val wordSkel = buildDevanagariSkeleton(word, omitNonInitialA = false).skeleton
                if (wordSkel.isNotEmpty() && extractConsonantSkeleton(wordSkel) == targetConsonants) {
                    val absStart = safeStart + wordStart
                    val absEnd = (safeStart + wordEnd).coerceAtMost(fullText.length)
                    return PhoneticMatch(
                        startIndex = absStart,
                        length = (absEnd - absStart).coerceAtLeast(1),
                        matchedDevanagari = fullText.substring(absStart, absEnd)
                    )
                }
            }
        }
        return null
    }

    private fun sliceOriginalMatch(
        devanagariText: String,
        safeStart: Int,
        skel: SkeletonResult,
        matchStart: Int,
        matchLen: Int
    ): PhoneticMatch {
        val endSkel = (matchStart + matchLen - 1).coerceIn(matchStart, skel.origEnds.lastIndex)
        val absStart = (safeStart + skel.origStarts[matchStart]).coerceIn(safeStart, devanagariText.length - 1)
        val absEnd = (safeStart + skel.origEnds[endSkel]).coerceIn(absStart + 1, devanagariText.length)
        return PhoneticMatch(
            startIndex = absStart,
            length = absEnd - absStart,
            matchedDevanagari = devanagariText.substring(absStart, absEnd)
        )
    }

    /**
     * Converts ANY Roman/Hinglish text into a canonical single-char-per-phoneme skeleton.
     * Uppercase symbols represent aspirated/affricate phonemes so doubled clusters like
     * cch/chh/chch, tth, ddh, kkh, ggh, jjh, bbh collapse identically to Devanagari.
     */
    fun romanToPhoneticSkeleton(raw: String): String {
        val s = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (s.isEmpty()) return ""

        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            val next = s.getOrNull(i + 1)
            val next2 = s.getOrNull(i + 2)
            val next3 = s.getOrNull(i + 3)
            when {
                ch == ' ' -> {
                    if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                    i++
                }
                // Affricates: cch, chh, chch, ch -> 'C'
                ch == 'c' && next == 'h' && next2 == 'c' && next3 == 'h' -> {
                    appendCollapsed(sb, 'C'); i += 4
                }
                ch == 'c' && next == 'c' && next2 == 'h' -> {
                    appendCollapsed(sb, 'C'); i += 3
                }
                ch == 'c' && next == 'h' && next2 == 'h' -> {
                    appendCollapsed(sb, 'C'); i += 3
                }
                ch == 'c' && next == 'h' -> {
                    appendCollapsed(sb, 'C'); i += 2
                }
                // Conjunct ksh / x -> ks
                ch == 'k' && next == 's' && next2 == 'h' -> {
                    appendCollapsed(sb, 'k'); appendCollapsed(sb, 's'); i += 3
                }
                ch == 's' && next == 'h' -> { appendCollapsed(sb, 's'); i += 2 }
                // Doubled aspirated clusters (e.g., tth, ddh, kkh, ggh, jjh, bbh, pph)
                ch == 'p' && next == 'p' && next2 == 'h' -> { appendCollapsed(sb, 'f'); i += 3 }
                ch == 'p' && next == 'h' -> { appendCollapsed(sb, 'f'); i += 2 }
                ch == 'k' && next == 'k' && next2 == 'h' -> { appendCollapsed(sb, 'K'); i += 3 }
                ch == 'k' && next == 'h' -> { appendCollapsed(sb, 'K'); i += 2 }
                ch == 'g' && next == 'g' && next2 == 'h' -> { appendCollapsed(sb, 'G'); i += 3 }
                ch == 'g' && next == 'h' -> { appendCollapsed(sb, 'G'); i += 2 }
                ch == 'j' && next == 'j' && next2 == 'h' -> { appendCollapsed(sb, 'J'); i += 3 }
                ch == 'j' && next == 'h' -> { appendCollapsed(sb, 'J'); i += 2 }
                ch == 't' && next == 't' && next2 == 'h' -> { appendCollapsed(sb, 'T'); i += 3 }
                ch == 't' && next == 'h' -> { appendCollapsed(sb, 'T'); i += 2 }
                ch == 'd' && next == 'd' && next2 == 'h' -> { appendCollapsed(sb, 'D'); i += 3 }
                ch == 'd' && next == 'h' -> { appendCollapsed(sb, 'D'); i += 2 }
                ch == 'b' && next == 'b' && next2 == 'h' -> { appendCollapsed(sb, 'B'); i += 3 }
                ch == 'b' && next == 'h' -> { appendCollapsed(sb, 'B'); i += 2 }
                ch == 'r' && next == 'h' -> { appendCollapsed(sb, 'r'); i += 2 }
                // Vowel equivalences
                ch == 'a' && next == 'a' -> { appendCollapsed(sb, 'a'); i += 2 }
                ch == 'e' && next == 'e' -> { appendCollapsed(sb, 'i'); i += 2 }
                ch == 'i' && next == 'i' -> { appendCollapsed(sb, 'i'); i += 2 }
                ch == 'o' && next == 'o' -> { appendCollapsed(sb, 'u'); i += 2 }
                ch == 'u' && next == 'u' -> { appendCollapsed(sb, 'u'); i += 2 }
                ch == 'a' && next == 'i' -> { appendCollapsed(sb, 'e'); i += 2 }
                ch == 'a' && next == 'u' -> { appendCollapsed(sb, 'o'); i += 2 }
                ch == 'o' && next == 'u' -> { appendCollapsed(sb, 'o'); i += 2 }
                // Labial nasal assimilation: 'm' before p/b/f/v/w matches Hindi anusvara ं ('n')
                ch == 'm' && next != null && next in "pbfvw" -> {
                    appendCollapsed(sb, 'n'); i++
                }
                ch == 'w' -> { appendCollapsed(sb, 'v'); i++ }
                ch == 'q' -> { appendCollapsed(sb, 'k'); i++ }
                ch == 'c' -> { appendCollapsed(sb, 'k'); i++ }
                ch == 'z' -> { appendCollapsed(sb, 'j'); i++ }
                ch == 'x' -> { appendCollapsed(sb, 'k'); appendCollapsed(sb, 's'); i++ }
                else -> { appendCollapsed(sb, ch); i++ }
            }
        }
        return sb.toString().trim()
    }

    /**
     * Strips every 'a' except word-initial 'a', allowing schwa omission/insertion
     * and optional trailing 'a' symmetrically across Roman and Devanagari.
     */
    private fun stripNonInitialA(skeleton: String): String {
        val sb = StringBuilder(skeleton.length)
        var atWordStart = true
        for (ch in skeleton) {
            if (ch == ' ') {
                if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
                atWordStart = true
                continue
            }
            if (ch == 'a' && !atWordStart) continue
            if (sb.isNotEmpty() && sb.last() == ch) continue
            sb.append(ch)
            atWordStart = false
        }
        return sb.toString().trim()
    }

    private fun appendCollapsed(sb: StringBuilder, ch: Char) {
        if (ch != ' ' && sb.isNotEmpty() && sb.last() == ch) return
        sb.append(ch)
    }

    /**
     * Converts ANY Devanagari text into a canonical phonetic skeleton while preserving
     * exact original character span indices for tight bounding-box highlighting.
     */
    private fun buildDevanagariSkeleton(text: String, omitNonInitialA: Boolean): SkeletonResult {
        val sb = StringBuilder(text.length * 2)
        val starts = IntArray(text.length * 3 + 4)
        val ends = IntArray(text.length * 3 + 4)
        var outLen = 0
        var atWordStart = true

        fun emit(token: String, origStart: Int, origEnd: Int) {
            for (c in token) {
                if (c == ' ') {
                    if (outLen == 0 || sb[outLen - 1] == ' ') continue
                    if (outLen >= starts.size) return
                    sb.append(' ')
                    starts[outLen] = origStart
                    ends[outLen] = origEnd
                    outLen++
                    atWordStart = true
                    continue
                }
                if (omitNonInitialA && c == 'a' && !atWordStart) continue
                // Fold Devanagari diphthongs identically to Roman (e.g., फाइल / टाइम / भाई / अकाउंट)
                if (!omitNonInitialA && outLen > 0 && sb[outLen - 1] == 'a' && (c == 'i' || c == 'u')) {
                    sb.setCharAt(outLen - 1, if (c == 'i') 'e' else 'o')
                    if (origEnd > ends[outLen - 1]) ends[outLen - 1] = origEnd
                    continue
                }
                if (outLen > 0 && sb[outLen - 1] == c) {
                    // Extend the original end span so geminate clusters (च्च, त्त, ल्ल) highlight completely
                    if (origEnd > ends[outLen - 1]) ends[outLen - 1] = origEnd
                    continue
                }
                if (outLen >= starts.size) return
                sb.append(c)
                starts[outLen] = origStart
                ends[outLen] = origEnd
                outLen++
                atWordStart = false
            }
        }

        val len = text.length
        var i = 0
        while (i < len) {
            val ch = text[i]
            val next = text.getOrNull(i + 1)
            val next2 = text.getOrNull(i + 2)

            // Conjuncts: क्ष, त्र, ज्ञ
            if (next == '\u094D' && next2 != null) {
                val conj = when {
                    ch == 'क' && next2 == 'ष' -> "ks"
                    ch == 'त' && next2 == 'र' -> "tr"
                    ch == 'ज' && next2 == 'ञ' -> "gy"
                    else -> null
                }
                if (conj != null) {
                    val after = text.getOrNull(i + 3)
                    val endIdx = if (after == '\u094D') i + 4 else i + 3
                    emit(conj, i, endIdx)
                    if (after != null && isMatra(after)) {
                        val vowel = mapMatra(after)
                        if (vowel.isNotEmpty()) emit(vowel, i, endIdx + 1)
                        i = endIdx + 1
                    } else {
                        val isEndOfWord = after == null || after.isWhitespace() || !isDevanagariChar(after)
                        if (after != '\u094D' && !isEndOfWord && !omitNonInitialA) {
                            emit("a", i, endIdx)
                        }
                        i = endIdx
                    }
                    continue
                }

                // Unaspirated half-consonant before its aspirated pair (e.g., च्छ -> C, त्थ -> T, द्ध -> D, क्ख -> K)
                val pairCode = unaspiratedPlusAspiratedCode(ch, next2)
                if (pairCode != null) {
                    // Skip the redundant unaspirated half-consonant; advance to the aspirated one
                    // while letting its span start from the half-consonant via origStart offset below.
                    var pos = i + 3
                    if (pos < len && text[pos] == '\u093C') pos++ // optional nukta
                    emit(pairCode, i, pos)
                    val follow = text.getOrNull(pos)
                    if (follow == '\u094D') {
                        i = pos + 1
                    } else if (follow != null && isMatra(follow)) {
                        val vowel = mapMatra(follow)
                        if (vowel.isNotEmpty()) emit(vowel, i, pos + 1)
                        i = pos + 1
                    } else {
                        val isEndOfWord = follow == null || follow.isWhitespace() || !isDevanagariChar(follow)
                        if (!isEndOfWord && !omitNonInitialA) emit("a", i, pos)
                        i = pos
                    }
                    continue
                }
            }

            if (isDevanagariConsonant(ch)) {
                val roman = mapDevanagariConsonant(ch)
                var pos = i + 1
                if (pos < len && text[pos] == '\u093C') pos++ // nukta
                val mappedCons = if (pos > i + 1) {
                    when (ch) {
                        'ज' -> "j"
                        'फ' -> "f"
                        'ड' -> "r"
                        'ढ' -> "r"
                        else -> roman
                    }
                } else {
                    roman
                }
                emit(mappedCons, i, pos)

                val follow = text.getOrNull(pos)
                if (follow == '\u094D') {
                    i = pos + 1
                } else if (follow != null && isMatra(follow)) {
                    val vowel = mapMatra(follow)
                    if (vowel.isNotEmpty()) emit(vowel, i, pos + 1)
                    i = pos + 1
                } else {
                    val isEndOfWord = follow == null || follow.isWhitespace() || !isDevanagariChar(follow)
                    if (!isEndOfWord && !omitNonInitialA) {
                        emit("a", i, pos)
                    }
                    i = pos
                }
                continue
            }

            when (ch) {
                'अ', 'आ' -> emit("a", i, i + 1)
                'इ', 'ई' -> emit("i", i, i + 1)
                'उ', 'ऊ' -> emit("u", i, i + 1)
                'ए', 'ऐ', 'ऍ', 'ॲ' -> emit("e", i, i + 1)
                'ओ', 'औ', 'ऑ' -> emit("o", i, i + 1)
                'ऋ' -> emit("ri", i, i + 1)
                '\u0902', '\u0901' -> emit("n", i, i + 1) // anusvara / chandrabindu
                '\u0903' -> emit("h", i, i + 1) // visarga
                in 'a'..'z', in 'A'..'Z', in '0'..'9' -> emit(ch.lowercaseChar().toString(), i, i + 1)
                else -> {
                    if (ch.isWhitespace() || ch == '-' || ch == '/' || ch == ',') {
                        emit(" ", i, i + 1)
                    }
                }
            }
            i++
        }

        return SkeletonResult(
            skeleton = sb.toString(),
            origStarts = starts.copyOf(outLen),
            origEnds = ends.copyOf(outLen)
        )
    }

    private fun unaspiratedPlusAspiratedCode(first: Char, second: Char): String? = when {
        first == 'च' && second == 'छ' -> "C"
        first == 'क' && second == 'ख' -> "K"
        first == 'ग' && second == 'घ' -> "G"
        first == 'ज' && second == 'झ' -> "J"
        (first == 'ट' && second == 'ठ') || (first == 'त' && second == 'थ') -> "T"
        (first == 'ड' && second == 'ढ') || (first == 'द' && second == 'ध') -> "D"
        first == 'प' && second == 'फ' -> "f"
        first == 'ब' && second == 'भ' -> "B"
        else -> null
    }

    private fun isDevanagariChar(ch: Char): Boolean = ch in '\u0900'..'\u097F'

    private fun isDevanagariConsonant(ch: Char): Boolean = ch in '\u0915'..'\u0939'

    private fun isMatra(ch: Char): Boolean =
        ch in '\u093E'..'\u094C' || ch == '\u0962' || ch == '\u0963'

    private fun mapDevanagariConsonant(ch: Char): String = when (ch) {
        'क' -> "k"
        'ख' -> "K"
        'ग' -> "g"
        'घ' -> "G"
        'ङ' -> "n"
        'च', 'छ' -> "C"
        'ज' -> "j"
        'झ' -> "J"
        'ञ' -> "n"
        'ट', 'त' -> "t"
        'ठ', 'थ' -> "T"
        'ड', 'द' -> "d"
        'ढ', 'ध' -> "D"
        'ण', 'न' -> "n"
        'प' -> "p"
        'फ' -> "f"
        'ब' -> "b"
        'भ' -> "B"
        'म' -> "m"
        'य' -> "y"
        'र' -> "r"
        'ल', 'ळ' -> "l"
        'व' -> "v"
        'श', 'ष', 'स' -> "s"
        'ह' -> "h"
        else -> ""
    }

    private fun mapMatra(ch: Char): String = when (ch) {
        '\u093E' -> "a" // ा
        '\u093F', '\u0940' -> "i" // ि ी
        '\u0941', '\u0942' -> "u" // ु ू
        '\u0943' -> "ri" // ृ
        '\u0945', '\u0946', '\u0947', '\u0948' -> "e" // ॅ े ै
        '\u0949', '\u094A', '\u094B', '\u094C' -> "o" // ॉ ो ौ
        else -> ""
    }

    /**
     * Algorithmic rule-based Roman -> Devanagari converter for the live search-bar hint chip.
     * Works for ANY word without any fixed word list.
     */
    private fun romanWordToDevanagari(raw: String): String {
        val word = raw.lowercase(Locale.ROOT)
        val sb = StringBuilder(word.length)
        var i = 0
        var prevWasConsonant = false

        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)
            val next2 = word.getOrNull(i + 2)

            // Vowel handling
            val vowelMatch: Pair<String, Int>? = when {
                ch == 'a' && next == 'a' -> (if (prevWasConsonant) "ा" else "आ") to 2
                ch == 'e' && next == 'e' -> (if (prevWasConsonant) "ी" else "ई") to 2
                ch == 'i' && next == 'i' -> (if (prevWasConsonant) "ी" else "ई") to 2
                ch == 'o' && next == 'o' -> (if (prevWasConsonant) "ू" else "ऊ") to 2
                ch == 'u' && next == 'u' -> (if (prevWasConsonant) "ू" else "ऊ") to 2
                ch == 'a' && next == 'i' -> (if (prevWasConsonant) "ै" else "ऐ") to 2
                ch == 'a' && next == 'u' -> (if (prevWasConsonant) "ौ" else "औ") to 2
                ch == 'o' && next == 'u' -> (if (prevWasConsonant) "ौ" else "औ") to 2
                // Common Hindi '-ar' suffix in longer words (e.g., parivar -> परिवार, sarkar -> सरकार, samachar -> समाचार)
                ch == 'a' && prevWasConsonant && word.length >= 5 && next == 'r' && next2 == null -> "ा" to 1
                ch == 'a' -> (if (prevWasConsonant) "" else "अ") to 1
                ch == 'i' -> (if (prevWasConsonant) "ि" else "इ") to 1
                ch == 'u' -> (if (prevWasConsonant) "ु" else "उ") to 1
                ch == 'e' -> (if (prevWasConsonant) "े" else "ए") to 1
                ch == 'o' -> (if (prevWasConsonant) "ो" else "ओ") to 1
                else -> null
            }
            if (vowelMatch != null) {
                sb.append(vowelMatch.first)
                i += vowelMatch.second
                prevWasConsonant = false
                continue
            }

            // Use anusvara ं when n/m precedes a stop/labial inside a word (e.g., sambandh -> संबंध)
            if ((ch == 'm' && next != null && next in "pbfvw") ||
                (ch == 'n' && next != null && next in "kgcjtd")
            ) {
                if (!prevWasConsonant) {
                    sb.append('ं')
                    i++
                    prevWasConsonant = false
                    continue
                }
            }

            // Consonant handling
            val consMatch: Pair<String, Int>? = when {
                ch == 'c' && next == 'h' && next2 == 'h' -> "छ" to 3
                ch == 'k' && next == 's' && next2 == 'h' -> "क्ष" to 3
                ch == 'g' && next == 'y' -> "ज्ञ" to 2
                ch == 't' && next == 'r' -> "त्र" to 2
                ch == 'c' && next == 'h' -> "च" to 2
                ch == 'k' && next == 'h' -> "ख" to 2
                ch == 'g' && next == 'h' -> "घ" to 2
                ch == 'j' && next == 'h' -> "झ" to 2
                ch == 't' && next == 'h' -> "थ" to 2
                ch == 'd' && next == 'h' -> "ध" to 2
                ch == 'p' && next == 'h' -> "फ" to 2
                ch == 'b' && next == 'h' -> "भ" to 2
                ch == 's' && next == 'h' -> "श" to 2
                ch == 'k' || ch == 'c' || ch == 'q' -> "क" to 1
                ch == 'g' -> "ग" to 1
                ch == 'j' || ch == 'z' -> "ज" to 1
                ch == 't' -> "त" to 1
                ch == 'd' -> "द" to 1
                ch == 'n' -> "न" to 1
                ch == 'p' -> "प" to 1
                ch == 'f' -> "फ" to 1
                ch == 'b' -> "ब" to 1
                ch == 'm' -> "म" to 1
                ch == 'y' -> "य" to 1
                ch == 'r' -> "र" to 1
                ch == 'l' -> "ल" to 1
                ch == 'v' || ch == 'w' -> "व" to 1
                ch == 's' -> "स" to 1
                ch == 'h' -> "ह" to 1
                ch == 'x' -> "क्स" to 1
                else -> null
            }
            if (consMatch != null) {
                if (prevWasConsonant && (ch == 'r' || ch == 'y') && consMatch.first.length == 1) {
                    sb.append('\u094D')
                }
                sb.append(consMatch.first)
                i += consMatch.second
                prevWasConsonant = true
                continue
            }

            i++
            prevWasConsonant = false
        }
        return sb.toString()
    }
}
