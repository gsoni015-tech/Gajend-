package com.example.pdf.text

import android.content.Context
import android.net.Uri
import com.example.util.KrutiDevConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

data class TextSearchMatch(
    val pageIndex: Int,
    val pageNumber: Int,
    val matchSnippet: String,
    val occurrenceIndex: Int,
    val totalMatchesOnPage: Int
)

data class PageTextContent(
    val pageIndex: Int,
    val pageNumber: Int,
    val text: String,
    val wordCount: Int,
    val characterCount: Int,
    val isLegacyKrutiDev: Boolean = false,
    val unicodeText: String? = null
)

private data class PdfIndirectObject(
    val id: Int,
    val dict: String,
    val rawStreamBytes: ByteArray?,
    val decodedStreamBytes: ByteArray?
)

private class PdfToUnicodeCMap {
    val twoByteMap = HashMap<Int, String>()
    val oneByteMap = HashMap<Int, String>()

    fun putAllFrom(other: PdfToUnicodeCMap) {
        twoByteMap.putAll(other.twoByteMap)
        oneByteMap.putAll(other.oneByteMap)
    }

    fun isEmpty(): Boolean = twoByteMap.isEmpty() && oneByteMap.isEmpty()
}

private data class PdfFontInfo(
    val alias: String,
    val baseFont: String = "",
    val cmap: PdfToUnicodeCMap? = null,
    val differences: Map<Int, String> = emptyMap(),
    val isMacRoman: Boolean = false,
    val isKrutiFont: Boolean = false
)

object PdfTextExtractor {

    private val WINDOWS_1252: Charset = runCatching { Charset.forName("windows-1252") }
        .getOrElse { Charsets.ISO_8859_1 }

    private val KRUTI_BASE_FONT_KEYWORDS = listOf(
        "kruti", "devlys", "chanakya", "walkman", "shree", "agra", "aps",
        "kundli", "kriti", "chankya", "surekh", "pragati", "susha", "xpress"
    )

    private val textCache = object : LinkedHashMap<String, Map<Int, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<Int, String>>?): Boolean {
            return size > 12
        }
    }

    private val krutiPageCache = object : LinkedHashMap<String, Set<Int>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Set<Int>>?): Boolean {
            return size > 12
        }
    }

    /**
     * Extracts text from all pages in the PDF file asynchronously.
     * Supports uncompressed, FlateDecode, ASCIIHexDecode, and ASCII85Decode streams,
     * /Pages tree resolution with inherited /Resources, /ObjStm object streams,
     * inline/indirect /Font dictionaries, /Encoding /Differences, WinAnsiEncoding (Windows-1252),
     * UTF-16BE BOM strings, /ToUnicode CMaps, and legacy Kruti Dev / DevLys fonts.
     */
    suspend fun extractAllText(
        file: File,
        context: Context? = null,
        uriString: String? = null
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        val cacheKey = "${file.absolutePath}_${file.lastModified()}_${uriString.orEmpty()}"
        synchronized(textCache) {
            textCache[cacheKey]?.let { return@withContext it }
        }

        val bytes = readPdfBytes(file, context, uriString) ?: return@withContext emptyMap()
        val (extracted, krutiPages) = extractAllTextWithMetadataFromBytes(bytes)

        synchronized(textCache) {
            textCache[cacheKey] = extracted
            krutiPageCache[cacheKey] = krutiPages
        }
        extracted
    }

    /**
     * Pure-Kotlin entry point for extracting per-page text from raw PDF bytes (also unit-testable).
     */
    fun extractAllTextFromBytes(bytes: ByteArray): Map<Int, String> {
        return extractAllTextWithMetadataFromBytes(bytes).first
    }

    private fun extractAllTextWithMetadataFromBytes(bytes: ByteArray): Pair<Map<Int, String>, Set<Int>> {
        if (bytes.isEmpty()) return emptyMap<Int, String>() to emptySet()
        val pageTextMap = linkedMapOf<Int, String>()
        val krutiPages = linkedSetOf<Int>()

        try {
            val objects = parseIndirectObjects(bytes)
            if (objects.isNotEmpty()) {
                val cmapsByObjId = parseAllToUnicodeCMaps(objects)
                val globalCMap = PdfToUnicodeCMap().apply {
                    cmapsByObjId.values.forEach { putAllFrom(it) }
                }

                val orderedPageIds = resolveOrderedPageObjectIds(objects)
                if (orderedPageIds.isNotEmpty()) {
                    orderedPageIds.forEachIndexed { pageIdx, pageObjId ->
                        val pageObj = objects[pageObjId] ?: return@forEachIndexed
                        val pageFonts = resolvePageFonts(pageObj, objects, cmapsByObjId)
                        val contentStreamIds = resolvePageContentObjectIds(pageObj, objects)
                        val sb = StringBuilder()

                        for (streamId in contentStreamIds) {
                            val streamObj = objects[streamId] ?: continue
                            val streamBytes = streamObj.decodedStreamBytes ?: streamObj.rawStreamBytes ?: continue
                            val text = extractTextFromContentStream(
                                contentBytes = streamBytes,
                                fonts = pageFonts,
                                fallbackCMap = globalCMap
                            )
                            if (text.isNotBlank()) {
                                if (sb.isNotEmpty()) sb.append("\n")
                                sb.append(text)
                            }
                        }

                        // Include Form XObjects referenced by the page if any extra text lives there
                        val formXObjects = resolvePageFormXObjectIds(pageObj, objects)
                        for (formId in formXObjects) {
                            val formObj = objects[formId] ?: continue
                            val formBytes = formObj.decodedStreamBytes ?: formObj.rawStreamBytes ?: continue
                            val formFonts = resolvePageFonts(formObj, objects, cmapsByObjId)
                                .ifEmpty { pageFonts }
                            val text = extractTextFromContentStream(
                                contentBytes = formBytes,
                                fonts = formFonts,
                                fallbackCMap = globalCMap
                            )
                            if (text.isNotBlank()) {
                                if (sb.isNotEmpty()) sb.append("\n")
                                sb.append(text)
                            }
                        }

                        val clean = cleanExtractedText(sb.toString())
                        if (clean.isNotBlank()) {
                            pageTextMap[pageIdx] = clean
                            if (pageFonts.values.any { it.isKrutiFont } || KrutiDevConverter.isLikelyKrutiDev(clean)) {
                                krutiPages.add(pageIdx)
                            }
                        }
                    }

                    if (pageTextMap.isNotEmpty()) {
                        return pageTextMap to krutiPages
                    }
                }

                // Fallback when /Pages catalog tree is incomplete: inspect content streams directly
                val allFonts = collectAllFallbackFonts(objects, cmapsByObjId)
                var fallbackPageIdx = 0
                for (obj in objects.values) {
                    val streamBytes = obj.decodedStreamBytes ?: obj.rawStreamBytes ?: continue
                    val streamIso = String(streamBytes, Charsets.ISO_8859_1)
                    if (!streamIso.contains("BT") && !streamIso.contains("Tj") && !streamIso.contains("TJ")) {
                        continue
                    }
                    val text = cleanExtractedText(
                        extractTextFromContentStream(
                            contentBytes = streamBytes,
                            fonts = allFonts,
                            fallbackCMap = globalCMap
                        )
                    )
                    if (text.isNotBlank()) {
                        pageTextMap[fallbackPageIdx] = text
                        if (allFonts.values.any { it.isKrutiFont } || KrutiDevConverter.isLikelyKrutiDev(text)) {
                            krutiPages.add(fallbackPageIdx)
                        }
                        fallbackPageIdx++
                    }
                }
                if (pageTextMap.isNotEmpty()) {
                    return pageTextMap to krutiPages
                }
            }

            // Last-resort raw stream scanner for fragment PDFs without standard obj wrappers
            val rawStreams = extractRawStreamsFallback(bytes)
            rawStreams.forEachIndexed { idx, streamBytes ->
                val clean = cleanExtractedText(
                    extractTextFromContentStream(streamBytes, emptyMap(), PdfToUnicodeCMap())
                )
                if (clean.isNotBlank()) {
                    pageTextMap[idx] = clean
                    if (KrutiDevConverter.isLikelyKrutiDev(clean)) {
                        krutiPages.add(idx)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return pageTextMap to krutiPages
    }

    suspend fun extractPageText(
        file: File,
        pageIndex: Int,
        totalPages: Int,
        context: Context? = null,
        uriString: String? = null
    ): PageTextContent = withContext(Dispatchers.IO) {
        val cacheKey = "${file.absolutePath}_${file.lastModified()}_${uriString.orEmpty()}"
        val allText = extractAllText(file, context, uriString)
        val resolvedPageIndex = if (allText.containsKey(pageIndex)) pageIndex
            else if (allText.size == 1 && totalPages <= 1) allText.keys.first()
            else pageIndex
        val text = allText[resolvedPageIndex].orEmpty()

        val normalized = DocumentSearchUtils.normalizeUnicode(text)
        val isKruti = synchronized(textCache) {
            krutiPageCache[cacheKey]?.contains(resolvedPageIndex) == true
        } || KrutiDevConverter.isLikelyKrutiDev(normalized)
        val unicodeConverted = if (isKruti && normalized.isNotBlank()) {
            KrutiDevConverter.krutiDevToUnicode(normalized)
        } else {
            null
        }
        val words = if (normalized.isNotBlank()) normalized.trim().split(Regex("\\s+")).size else 0
        val chars = normalized.length

        PageTextContent(
            pageIndex = pageIndex,
            pageNumber = pageIndex + 1,
            text = normalized,
            wordCount = words,
            characterCount = chars,
            isLegacyKrutiDev = isKruti,
            unicodeText = unicodeConverted
        )
    }

    /**
     * Searches for a keyword query across all extracted PDF pages in Hindi (Unicode & Kruti Dev),
     * English, or any language.
     */
    fun search(
        pageTextMap: Map<Int, String>,
        query: String,
        totalPages: Int = 1
    ): List<TextSearchMatch> {
        if (!DocumentSearchUtils.isSearchableQuery(query)) return emptyList()
        val results = mutableListOf<TextSearchMatch>()

        for ((pageIdx, rawText) in pageTextMap.entries.sortedBy { it.key }) {
            val text = DocumentSearchUtils.normalizeUnicode(rawText)
            if (text.isBlank()) continue
            val isPageKruti = KrutiDevConverter.isLikelyKrutiDev(text)
            val pageNum = (pageIdx + 1).coerceAtLeast(1)
            var startIndex = 0
            val tempSnippets = mutableListOf<String>()

            while (startIndex < text.length) {
                val (matchIdx, matchLen) = DocumentSearchUtils.indexOfMultilingual(
                    haystack = text,
                    needle = query,
                    startIndex = startIndex,
                    assumeKrutiDev = isPageKruti
                )
                if (matchIdx < 0 || matchLen <= 0) break

                val snippetStart = (matchIdx - 32).coerceAtLeast(0)
                val snippetEnd = (matchIdx + matchLen + 40).coerceAtMost(text.length)
                val rawSnippet = text.substring(snippetStart, snippetEnd).replace('\n', ' ').trim()
                val readableSnippet = if (isPageKruti) {
                    KrutiDevConverter.krutiDevToUnicode(rawSnippet)
                } else {
                    rawSnippet
                }
                val snippet = (if (snippetStart > 0) "..." else "") +
                    readableSnippet +
                    (if (snippetEnd < text.length) "..." else "")

                tempSnippets.add(snippet)
                startIndex = (matchIdx + matchLen).coerceAtLeast(startIndex + 1)
            }

            tempSnippets.forEachIndexed { occIdx, snippet ->
                results.add(
                    TextSearchMatch(
                        pageIndex = pageIdx,
                        pageNumber = pageNum,
                        matchSnippet = snippet,
                        occurrenceIndex = occIdx + 1,
                        totalMatchesOnPage = tempSnippets.size
                    )
                )
            }
        }

        return results
    }

    private fun readPdfBytes(file: File, context: Context?, uriString: String?): ByteArray? {
        try {
            if (file.exists() && file.canRead() && file.length() > 0L) {
                return FileInputStream(file).use { it.readBytes() }
            }
        } catch (_: Exception) {
        }
        if (context != null && !uriString.isNullOrBlank()) {
            try {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { input ->
                    return input.readBytes()
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun parseIndirectObjects(bytes: ByteArray): Map<Int, PdfIndirectObject> {
        val objects = linkedMapOf<Int, PdfIndirectObject>()
        val iso = String(bytes, Charsets.ISO_8859_1)
        val objHeaderRegex = Regex("(?<![\\w])(\\d+)\\s+(\\d+)\\s+obj\\b")
        val endObjRegex = Regex("\\bendobj\\b")

        val matches = objHeaderRegex.findAll(iso).toList()
        for (idx in matches.indices) {
            val match = matches[idx]
            val objId = match.groupValues[1].toIntOrNull() ?: continue
            val bodyStart = match.range.last + 1
            val nextHeaderStart = matches.getOrNull(idx + 1)?.range?.first ?: iso.length
            val endObjMatch = endObjRegex.find(iso, bodyStart)
            val bodyEnd = if (endObjMatch != null && endObjMatch.range.first < nextHeaderStart) {
                endObjMatch.range.first
            } else {
                nextHeaderStart
            }
            if (bodyEnd <= bodyStart) continue

            val rawBody = iso.substring(bodyStart, bodyEnd)
            val streamMarker = Regex("\\bstream\\r?\\n?").find(rawBody)
            var dict = rawBody
            var rawStreamBytes: ByteArray? = null
            var decodedStreamBytes: ByteArray? = null

            if (streamMarker != null) {
                dict = rawBody.substring(0, streamMarker.range.first)
                val streamAbsStart = bodyStart + streamMarker.range.last + 1
                val endStreamRel = rawBody.indexOf("endstream", streamMarker.range.last + 1)
                if (endStreamRel >= 0) {
                    var streamAbsEnd = bodyStart + endStreamRel
                    while (streamAbsEnd > streamAbsStart &&
                        (bytes[streamAbsEnd - 1] == '\n'.code.toByte() || bytes[streamAbsEnd - 1] == '\r'.code.toByte())
                    ) {
                        streamAbsEnd--
                    }
                    if (streamAbsEnd > streamAbsStart) {
                        rawStreamBytes = bytes.copyOfRange(streamAbsStart, streamAbsEnd)
                        decodedStreamBytes = decodeStreamWithFilters(dict, rawStreamBytes)
                    }
                }
            }

            objects[objId] = PdfIndirectObject(
                id = objId,
                dict = dict.trim(),
                rawStreamBytes = rawStreamBytes,
                decodedStreamBytes = decodedStreamBytes
            )
        }

        // Expand PDF 1.5+ /ObjStm compressed object streams if present
        val objStmList = objects.values.filter { it.dict.contains("/ObjStm") }.toList()
        for (objStm in objStmList) {
            val streamBytes = objStm.decodedStreamBytes ?: continue
            val firstOffset = Regex("/First\\s+(\\d+)").find(objStm.dict)?.groupValues?.get(1)?.toIntOrNull()
                ?: continue
            val count = Regex("/N\\s+(\\d+)").find(objStm.dict)?.groupValues?.get(1)?.toIntOrNull()
                ?: continue
            if (firstOffset <= 0 || firstOffset >= streamBytes.size || count <= 0) continue

            val streamIso = String(streamBytes, Charsets.ISO_8859_1)
            val headerTokens = streamIso.substring(0, firstOffset).trim().split(Regex("\\s+"))
            val pairs = mutableListOf<Pair<Int, Int>>()
            var p = 0
            while (p + 1 < headerTokens.size && pairs.size < count) {
                val embeddedId = headerTokens[p].toIntOrNull()
                val relOffset = headerTokens[p + 1].toIntOrNull()
                if (embeddedId != null && relOffset != null) {
                    pairs.add(embeddedId to relOffset)
                }
                p += 2
            }

            for (i in pairs.indices) {
                val (embeddedId, relOffset) = pairs[i]
                val start = (firstOffset + relOffset).coerceIn(0, streamIso.length)
                val end = if (i + 1 < pairs.size) {
                    (firstOffset + pairs[i + 1].second).coerceIn(start, streamIso.length)
                } else {
                    streamIso.length
                }
                if (end > start && !objects.containsKey(embeddedId)) {
                    objects[embeddedId] = PdfIndirectObject(
                        id = embeddedId,
                        dict = streamIso.substring(start, end).trim(),
                        rawStreamBytes = null,
                        decodedStreamBytes = null
                    )
                }
            }
        }

        return objects
    }

    private fun decodeStreamWithFilters(dict: String, rawData: ByteArray): ByteArray {
        val filterArrayMatch = Regex("/Filter\\s*\\[([\\s\\S]*?)\\]").find(dict)
        val filters: List<String> = if (filterArrayMatch != null) {
            Regex("/([A-Za-z0-9]+)").findAll(filterArrayMatch.groupValues[1])
                .map { it.groupValues[1] }
                .toList()
        } else {
            val singleFilter = Regex("/Filter\\s*/([A-Za-z0-9]+)").find(dict)?.groupValues?.get(1)
            if (singleFilter != null) listOf(singleFilter) else emptyList()
        }

        var current = rawData
        if (filters.isEmpty()) {
            // Legacy heuristic fallback if /FlateDecode or /Fl appears without standard spacing
            if (dict.contains("/FlateDecode") || Regex("/Fl\\b").containsMatchIn(dict)) {
                return inflateSafe(current) ?: current
            }
            return current
        }

        for (filterName in filters) {
            current = when (filterName) {
                "FlateDecode", "Fl" -> inflateSafe(current) ?: current
                "ASCIIHexDecode", "AHx" -> decodeAsciiHex(current) ?: current
                "ASCII85Decode", "A85" -> decodeAscii85(current) ?: current
                else -> current
            }
        }
        return current
    }

    private fun decodeAsciiHex(data: ByteArray): ByteArray? {
        return try {
            val hex = StringBuilder()
            for (b in data) {
                val c = b.toInt().toChar()
                if (c == '>') break
                if (c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F') hex.append(c)
            }
            if (hex.length % 2 == 1) hex.append('0')
            ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeAscii85(data: ByteArray): ByteArray? {
        return try {
            val out = ByteArrayOutputStream()
            val str = String(data, Charsets.ISO_8859_1)
            val group = IntArray(5)
            var count = 0
            var i = 0
            if (str.trimStart().startsWith("<~")) {
                i = str.indexOf("<~") + 2
            }
            while (i < str.length) {
                val c = str[i]
                if (c == '~' && i + 1 < str.length && str[i + 1] == '>') break
                if (c.isWhitespace()) {
                    i++
                    continue
                }
                if (c == 'z' && count == 0) {
                    out.write(0); out.write(0); out.write(0); out.write(0)
                    i++
                    continue
                }
                if (c in '!'..'u') {
                    group[count++] = c.code - 33
                    if (count == 5) {
                        var value = 0L
                        for (k in 0 until 5) value = value * 85L + group[k]
                        out.write(((value shr 24) and 0xFF).toInt())
                        out.write(((value shr 16) and 0xFF).toInt())
                        out.write(((value shr 8) and 0xFF).toInt())
                        out.write((value and 0xFF).toInt())
                        count = 0
                    }
                }
                i++
            }
            if (count > 1) {
                for (k in count until 5) group[k] = 84
                var value = 0L
                for (k in 0 until 5) value = value * 85L + group[k]
                for (bIdx in 0 until (count - 1)) {
                    out.write(((value shr (24 - 8 * bIdx)) and 0xFF).toInt())
                }
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun inflateSafe(data: ByteArray): ByteArray? {
        try {
            return InflaterInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
        } catch (_: Exception) {
        }
        return try {
            val nowrapInflater = Inflater(true)
            InflaterInputStream(ByteArrayInputStream(data), nowrapInflater).use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseAllToUnicodeCMaps(objects: Map<Int, PdfIndirectObject>): Map<Int, PdfToUnicodeCMap> {
        val result = HashMap<Int, PdfToUnicodeCMap>()
        for ((id, obj) in objects) {
            val streamBytes = obj.decodedStreamBytes ?: obj.rawStreamBytes ?: continue
            val content = String(streamBytes, Charsets.ISO_8859_1)
            if (content.contains("beginbfchar") || content.contains("beginbfrange")) {
                val cmap = parseToUnicodeCMap(content)
                if (!cmap.isEmpty()) {
                    result[id] = cmap
                }
            }
        }
        return result
    }

    private fun parseToUnicodeCMap(cmapText: String): PdfToUnicodeCMap {
        val cmap = PdfToUnicodeCMap()

        // 1. beginbfchar ... endbfchar
        val bfCharRegex = Regex("beginbfchar([\\s\\S]*?)endbfchar")
        for (block in bfCharRegex.findAll(cmapText)) {
            val pairRegex = Regex("<([0-9a-fA-F]+)>\\s*<([0-9a-fA-F]+)>")
            for (pair in pairRegex.findAll(block.groupValues[1])) {
                val srcHex = pair.groupValues[1]
                val dstHex = pair.groupValues[2]
                val srcCode = srcHex.toIntOrNull(16) ?: continue
                val unicode = decodeUtf16BeHex(dstHex)
                if (unicode.isNotEmpty()) {
                    if (srcHex.length <= 2) cmap.oneByteMap[srcCode] = unicode
                    else cmap.twoByteMap[srcCode] = unicode
                }
            }
        }

        // 2. beginbfrange ... endbfrange
        val bfRangeRegex = Regex("beginbfrange([\\s\\S]*?)endbfrange")
        for (block in bfRangeRegex.findAll(cmapText)) {
            val body = block.groupValues[1]
            // Form A: <start> <end> [<u1> <u2> ...]
            val arrayRangeRegex = Regex("<([0-9a-fA-F]+)>\\s*<([0-9a-fA-F]+)>\\s*\\[([\\s\\S]*?)\\]")
            val consumedRanges = mutableListOf<IntRange>()
            for (match in arrayRangeRegex.findAll(body)) {
                consumedRanges.add(match.range)
                val startHex = match.groupValues[1]
                val endHex = match.groupValues[2]
                val startCode = startHex.toIntOrNull(16) ?: continue
                val endCode = endHex.toIntOrNull(16) ?: continue
                val targets = Regex("<([0-9a-fA-F]+)>").findAll(match.groupValues[3]).toList()
                val limit = minOf(endCode - startCode + 1, targets.size).coerceAtMost(4096)
                for (offset in 0 until limit) {
                    val unicode = decodeUtf16BeHex(targets[offset].groupValues[1])
                    if (unicode.isNotEmpty()) {
                        if (startHex.length <= 2) cmap.oneByteMap[startCode + offset] = unicode
                        else cmap.twoByteMap[startCode + offset] = unicode
                    }
                }
            }

            // Form B: <start> <end> <dstStart>
            val seqRangeRegex = Regex("<([0-9a-fA-F]+)>\\s*<([0-9a-fA-F]+)>\\s*<([0-9a-fA-F]+)>")
            for (match in seqRangeRegex.findAll(body)) {
                if (consumedRanges.any { match.range.first in it }) continue
                val startHex = match.groupValues[1]
                val endHex = match.groupValues[2]
                val dstHex = match.groupValues[3]
                val startCode = startHex.toIntOrNull(16) ?: continue
                val endCode = endHex.toIntOrNull(16) ?: continue
                val dstBase = decodeUtf16BeHex(dstHex)
                if (dstBase.isEmpty()) continue

                val count = (endCode - startCode + 1).coerceIn(0, 4096)
                val lastCharCode = dstBase.last().code
                val prefix = dstBase.dropLast(1)
                for (offset in 0 until count) {
                    val mappedChar = (lastCharCode + offset)
                    if (mappedChar in 0..0xFFFF) {
                        val unicode = prefix + mappedChar.toChar()
                        if (startHex.length <= 2) cmap.oneByteMap[startCode + offset] = unicode
                        else cmap.twoByteMap[startCode + offset] = unicode
                    }
                }
            }
        }

        return cmap
    }

    private fun resolveOrderedPageObjectIds(objects: Map<Int, PdfIndirectObject>): List<Int> {
        val catalog = objects.values.firstOrNull {
            Regex("/Type\\s*/Catalog\\b").containsMatchIn(it.dict)
        }
        val rootPagesId = catalog?.let {
            Regex("/Pages\\s+(\\d+)\\s+\\d+\\s+R").find(it.dict)?.groupValues?.get(1)?.toIntOrNull()
        }

        if (rootPagesId != null && objects.containsKey(rootPagesId)) {
            val ordered = mutableListOf<Int>()
            val visited = HashSet<Int>()

            fun walk(nodeId: Int) {
                if (!visited.add(nodeId)) return
                val obj = objects[nodeId] ?: return
                val kidsMatch = Regex("/Kids\\s*\\[([\\s\\S]*?)\\]").find(obj.dict)
                if (kidsMatch != null) {
                    val refRegex = Regex("(\\d+)\\s+\\d+\\s+R")
                    for (ref in refRegex.findAll(kidsMatch.groupValues[1])) {
                        val childId = ref.groupValues[1].toIntOrNull() ?: continue
                        walk(childId)
                    }
                } else if (Regex("/Type\\s*/Page\\b").containsMatchIn(obj.dict)) {
                    ordered.add(nodeId)
                }
            }

            walk(rootPagesId)
            if (ordered.isNotEmpty()) return ordered
        }

        return objects.values
            .filter { Regex("/Type\\s*/Page\\b").containsMatchIn(it.dict) }
            .map { it.id }
    }

    private fun resolvePageFonts(
        pageObj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>,
        cmapsByObjId: Map<Int, PdfToUnicodeCMap>
    ): Map<String, PdfFontInfo> {
        val result = HashMap<String, PdfFontInfo>()
        val fontDictBodies = collectFontDictBodies(pageObj, objects)
        for (fontDictBody in fontDictBodies) {
            parseFontEntriesFromDictBody(fontDictBody, objects, cmapsByObjId, result)
        }
        return result
    }

    private fun collectAllFallbackFonts(
        objects: Map<Int, PdfIndirectObject>,
        cmapsByObjId: Map<Int, PdfToUnicodeCMap>
    ): Map<String, PdfFontInfo> {
        val result = HashMap<String, PdfFontInfo>()
        for (obj in objects.values) {
            if (obj.dict.contains("/Font")) {
                val fontBody = extractFontDictBody(obj.dict, objects)
                if (fontBody.isNotBlank()) {
                    parseFontEntriesFromDictBody(fontBody, objects, cmapsByObjId, result)
                }
            }
        }
        return result
    }

    private fun parseFontEntriesFromDictBody(
        fontDictBody: String,
        objects: Map<Int, PdfIndirectObject>,
        cmapsByObjId: Map<Int, PdfToUnicodeCMap>,
        out: MutableMap<String, PdfFontInfo>
    ) {
        // 1. Indirect font references: /F1 7 0 R
        val refRegex = Regex("/([A-Za-z0-9_+.-]+)\\s+(\\d+)\\s+\\d+\\s+R")
        for (entry in refRegex.findAll(fontDictBody)) {
            val fontAlias = entry.groupValues[1]
            if (out.containsKey(fontAlias)) continue
            val fontObjId = entry.groupValues[2].toIntOrNull() ?: continue
            val fontObj = objects[fontObjId] ?: continue
            out[fontAlias] = buildFontInfo(fontAlias, fontObj.dict, objects, cmapsByObjId)
        }

        // 2. Inline font dictionaries: /F1 << /Type /Font ... >>
        val inlineRegex = Regex("/([A-Za-z0-9_+.-]+)\\s*<<")
        for (entry in inlineRegex.findAll(fontDictBody)) {
            val fontAlias = entry.groupValues[1]
            if (out.containsKey(fontAlias)) continue
            val inlineDict = extractBalancedDictionary(fontDictBody, entry.range.last - 1)
            if (inlineDict.contains("/Subtype") || inlineDict.contains("/BaseFont") || inlineDict.contains("/ToUnicode") || inlineDict.contains("/Encoding")) {
                out[fontAlias] = buildFontInfo(fontAlias, inlineDict, objects, cmapsByObjId)
            }
        }
    }

    private fun buildFontInfo(
        alias: String,
        fontDict: String,
        objects: Map<Int, PdfIndirectObject>,
        cmapsByObjId: Map<Int, PdfToUnicodeCMap>
    ): PdfFontInfo {
        val toUnicodeId = Regex("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R")
            .find(fontDict)?.groupValues?.get(1)?.toIntOrNull()
        val cmap = toUnicodeId?.let { cmapsByObjId[it] }

        val baseFont = Regex("/BaseFont\\s*/([A-Za-z0-9_+.-]+)")
            .find(fontDict)?.groupValues?.get(1).orEmpty()
        val lowerBase = baseFont.lowercase()
        val isKruti = KRUTI_BASE_FONT_KEYWORDS.any { lowerBase.contains(it) }

        val encodingDictBody = resolveEncodingDict(fontDict, objects)
        val isMacRoman = encodingDictBody.contains("/MacRomanEncoding") ||
            Regex("/Encoding\\s*/MacRomanEncoding").containsMatchIn(fontDict)
        val differences = parseDifferencesArray(encodingDictBody)

        return PdfFontInfo(
            alias = alias,
            baseFont = baseFont,
            cmap = cmap,
            differences = differences,
            isMacRoman = isMacRoman,
            isKrutiFont = isKruti
        )
    }

    private fun resolveEncodingDict(fontDict: String, objects: Map<Int, PdfIndirectObject>): String {
        val refMatch = Regex("/Encoding\\s+(\\d+)\\s+\\d+\\s+R").find(fontDict)
        if (refMatch != null) {
            val encId = refMatch.groupValues[1].toIntOrNull()
            return encId?.let { objects[it]?.dict }.orEmpty()
        }
        val inlineStart = Regex("/Encoding\\s*<<").find(fontDict) ?: return ""
        return extractBalancedDictionary(fontDict, inlineStart.range.last - 1)
    }

    private fun parseDifferencesArray(encodingDict: String): Map<Int, String> {
        if (encodingDict.isBlank()) return emptyMap()
        val diffMatch = Regex("/Differences\\s*\\[([\\s\\S]*?)\\]").find(encodingDict) ?: return emptyMap()
        val tokens = diffMatch.groupValues[1].trim().split(Regex("\\s+"))
        val map = HashMap<Int, String>()
        var currentCode = -1
        for (token in tokens) {
            if (token.isBlank()) continue
            val num = token.toIntOrNull()
            if (num != null) {
                currentCode = num
            } else if (token.startsWith("/") && currentCode in 0..255) {
                val glyphName = token.substring(1)
                glyphNameToUnicode(glyphName)?.let { mapped ->
                    map[currentCode] = mapped
                }
                currentCode++
            }
        }
        return map
    }

    private fun glyphNameToUnicode(name: String): String? {
        if (name.length == 1) return name
        if (name.startsWith("uni") && name.length == 7) {
            name.substring(3).toIntOrNull(16)?.let { return it.toChar().toString() }
        }
        if (name.startsWith("u") && name.length in 5..6) {
            name.substring(1).toIntOrNull(16)?.let { cp ->
                if (cp in 0..0xFFFF) return cp.toChar().toString()
            }
        }
        return when (name) {
            "space", "nbspace" -> " "
            "exclam" -> "!"
            "quotedbl" -> "\""
            "numbersign" -> "#"
            "dollar" -> "$"
            "percent" -> "%"
            "ampersand" -> "&"
            "quotesingle" -> "'"
            "parenleft" -> "("
            "parenright" -> ")"
            "asterisk" -> "*"
            "plus" -> "+"
            "comma" -> ","
            "hyphen", "minus" -> "-"
            "period" -> "."
            "slash" -> "/"
            "zero" -> "0"
            "one" -> "1"
            "two" -> "2"
            "three" -> "3"
            "four" -> "4"
            "five" -> "5"
            "six" -> "6"
            "seven" -> "7"
            "eight" -> "8"
            "nine" -> "9"
            "colon" -> ":"
            "semicolon" -> ";"
            "less" -> "<"
            "equal" -> "="
            "greater" -> ">"
            "question" -> "?"
            "at" -> "@"
            "bracketleft" -> "["
            "backslash" -> "\\"
            "bracketright" -> "]"
            "asciicircum" -> "^"
            "underscore" -> "_"
            "grave" -> "`"
            "braceleft" -> "{"
            "bar" -> "|"
            "braceright" -> "}"
            "asciitilde" -> "~"
            "bullet" -> "•"
            "endash" -> "–"
            "emdash" -> "—"
            "quoteleft" -> "‘"
            "quoteright" -> "’"
            "quotedblleft" -> "“"
            "quotedblright" -> "”"
            "quotedblbase" -> "„"
            "quotesinglbase" -> "‚"
            "tilde" -> "˜"
            "trademark" -> "™"
            "fi" -> "fi"
            "fl" -> "fl"
            "ff" -> "ff"
            "ffi" -> "ffi"
            "ffl" -> "ffl"
            else -> null
        }
    }

    private fun collectFontDictBodies(
        startObj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>
    ): List<String> {
        val bodies = mutableListOf<String>()
        val visited = HashSet<Int>()
        var current: PdfIndirectObject? = startObj
        var depth = 0
        while (current != null && depth < 10 && visited.add(current.id)) {
            val res = resolveDirectResourcesDict(current, objects)
            if (res.isNotBlank()) {
                val fontBody = extractFontDictBody(res, objects)
                if (fontBody.isNotBlank()) bodies.add(fontBody)
            }
            val parentId = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R")
                .find(current.dict)?.groupValues?.get(1)?.toIntOrNull()
            current = parentId?.let { objects[it] }
            depth++
        }
        return bodies
    }

    private fun resolveDirectResourcesDict(
        obj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>
    ): String {
        val refMatch = Regex("/Resources\\s+(\\d+)\\s+\\d+\\s+R").find(obj.dict)
        if (refMatch != null) {
            val resId = refMatch.groupValues[1].toIntOrNull()
            return resId?.let { objects[it]?.dict }.orEmpty()
        }
        val inlineStart = Regex("/Resources\\s*<<").find(obj.dict)
        if (inlineStart != null) {
            return extractBalancedDictionary(obj.dict, inlineStart.range.last - 1)
        }
        return obj.dict
    }

    private fun resolveResourcesDict(
        obj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>,
        depth: Int = 0
    ): String {
        if (depth > 8) return ""
        val direct = resolveDirectResourcesDict(obj, objects)
        if (direct.isNotBlank() && direct != obj.dict) return direct

        val parentId = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R")
            .find(obj.dict)?.groupValues?.get(1)?.toIntOrNull()
        if (parentId != null) {
            objects[parentId]?.let {
                val parentRes = resolveResourcesDict(it, objects, depth + 1)
                if (parentRes.isNotBlank()) return parentRes
            }
        }
        return obj.dict
    }

    private fun extractFontDictBody(resourcesText: String, objects: Map<Int, PdfIndirectObject>): String {
        val refMatch = Regex("/Font\\s+(\\d+)\\s+\\d+\\s+R").find(resourcesText)
        if (refMatch != null) {
            val fontDictId = refMatch.groupValues[1].toIntOrNull()
            return fontDictId?.let { objects[it]?.dict }.orEmpty()
        }
        val inlineStart = Regex("/Font\\s*<<").find(resourcesText) ?: return ""
        return extractBalancedDictionary(resourcesText, inlineStart.range.last - 1)
    }

    private fun extractBalancedDictionary(text: String, openIndex: Int): String {
        var depth = 0
        var i = openIndex
        while (i < text.length - 1) {
            if (text[i] == '<' && text[i + 1] == '<') {
                depth++
                i += 2
                continue
            }
            if (text[i] == '>' && text[i + 1] == '>') {
                depth--
                if (depth <= 0) {
                    return text.substring(openIndex + 2, i)
                }
                i += 2
                continue
            }
            i++
        }
        return text.substring((openIndex + 2).coerceAtMost(text.length))
    }

    private fun resolvePageContentObjectIds(
        pageObj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>
    ): List<Int> {
        val singleRef = Regex("/Contents\\s+(\\d+)\\s+\\d+\\s+R").find(pageObj.dict)
        if (singleRef != null) {
            val id = singleRef.groupValues[1].toIntOrNull()
            return if (id != null && objects.containsKey(id)) listOf(id) else emptyList()
        }
        val arrayMatch = Regex("/Contents\\s*\\[([\\s\\S]*?)\\]").find(pageObj.dict)
        if (arrayMatch != null) {
            return Regex("(\\d+)\\s+\\d+\\s+R")
                .findAll(arrayMatch.groupValues[1])
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .filter { objects.containsKey(it) }
                .toList()
        }
        return emptyList()
    }

    private fun resolvePageFormXObjectIds(
        pageObj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>
    ): List<Int> {
        val res = resolveResourcesDict(pageObj, objects)
        val xObjIdx = Regex("/XObject\\s*<<").find(res)
        val xObjDict = when {
            xObjIdx != null -> extractBalancedDictionary(res, xObjIdx.range.last - 1)
            else -> {
                val refId = Regex("/XObject\\s+(\\d+)\\s+\\d+\\s+R").find(res)?.groupValues?.get(1)?.toIntOrNull()
                refId?.let { objects[it]?.dict }.orEmpty()
            }
        }
        if (xObjDict.isBlank()) return emptyList()
        return Regex("(\\d+)\\s+\\d+\\s+R")
            .findAll(xObjDict)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { id -> objects[id]?.dict?.contains("/Form") == true }
            .toList()
    }

    private fun extractTextFromContentStream(
        contentBytes: ByteArray,
        fonts: Map<String, PdfFontInfo>,
        fallbackCMap: PdfToUnicodeCMap
    ): String {
        val content = String(contentBytes, Charsets.ISO_8859_1)
        val sb = StringBuilder()
        var currentFontAlias: String? = null
        var i = 0

        fun activeFont(): PdfFontInfo? = currentFontAlias?.let { fonts[it] }

        fun activeCMap(): PdfToUnicodeCMap? {
            return activeFont()?.cmap ?: fallbackCMap.takeIf { !it.isEmpty() }
        }

        fun appendDecoded(decoded: String) {
            if (decoded.isEmpty()) return
            sb.append(decoded)
        }

        while (i < content.length) {
            val ch = content[i]

            // Skip PDF comments
            if (ch == '%') {
                while (i < content.length && content[i] != '\n' && content[i] != '\r') i++
                continue
            }

            // Font selection: /F1 12 Tf
            if (ch == '/') {
                val tfMatch = Regex("^/([A-Za-z0-9_+.-]+)\\s+[0-9.+-]+\\s+Tf\\b")
                    .find(content.substring(i, minOf(i + 48, content.length)))
                if (tfMatch != null) {
                    currentFontAlias = tfMatch.groupValues[1]
                    i += tfMatch.value.length
                    continue
                }
            }

            // Line movement / paragraph operators
            if (ch == 'T') {
                val tail = content.substring(i, minOf(i + 8, content.length))
                if (tail.startsWith("T*") && (tail.length == 2 || tail[2].isWhitespace())) {
                    if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                    i += 2
                    continue
                }
                if ((tail.startsWith("Td") || tail.startsWith("TD") || tail.startsWith("Tm")) &&
                    (tail.length == 2 || tail[2].isWhitespace() || tail[2] == '(' || tail[2] == '[' || tail[2] == '<')
                ) {
                    if (sb.isNotEmpty() && !sb.last().isWhitespace()) sb.append(' ')
                    i += 2
                    continue
                }
            }

            if (ch == 'E' && i + 1 < content.length && content[i + 1] == 'T' &&
                (i + 2 >= content.length || content[i + 2].isWhitespace())
            ) {
                if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                i += 2
                continue
            }

            // Literal string (...) followed by Tj / ' / "
            if (ch == '(') {
                val (rawBytes, nextIdx) = readPdfLiteralStringBytes(content, i)
                i = nextIdx
                val afterWs = skipPdfWhitespace(content, i)
                val op = peekPdfOperator(content, afterWs)
                if (op == "Tj" || op == "'" || op == "\"") {
                    appendDecoded(decodeLiteralBytes(rawBytes, activeFont(), activeCMap()))
                    if (op == "'" || op == "\"") sb.append('\n')
                    i = afterWs + op.length
                }
                continue
            }

            // Hex string <...> followed by Tj / ' / "
            if (ch == '<' && (i + 1 >= content.length || content[i + 1] != '<')) {
                val endHex = content.indexOf('>', i + 1)
                if (endHex > i) {
                    val hex = content.substring(i + 1, endHex)
                    i = endHex + 1
                    val afterWs = skipPdfWhitespace(content, i)
                    val op = peekPdfOperator(content, afterWs)
                    if (op == "Tj" || op == "'" || op == "\"") {
                        appendDecoded(decodeHexString(hex, activeFont(), activeCMap()))
                        if (op == "'" || op == "\"") sb.append('\n')
                        i = afterWs + op.length
                    }
                    continue
                }
            }

            // Array [...] TJ
            if (ch == '[') {
                val (arrayText, nextIdx) = readAndDecodeTjArray(content, i, activeFont(), activeCMap())
                i = nextIdx
                val afterWs = skipPdfWhitespace(content, i)
                val op = peekPdfOperator(content, afterWs)
                if (op == "TJ") {
                    appendDecoded(arrayText)
                    i = afterWs + 2
                }
                continue
            }

            i++
        }

        return DocumentSearchUtils.normalizeUnicode(sb.toString())
    }

    private fun readAndDecodeTjArray(
        content: String,
        startBracketIdx: Int,
        fontInfo: PdfFontInfo?,
        cmap: PdfToUnicodeCMap?
    ): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startBracketIdx + 1
        while (i < content.length) {
            val c = content[i]
            when {
                c == ']' -> return sb.toString() to (i + 1)
                c == '(' -> {
                    val (rawBytes, nextIdx) = readPdfLiteralStringBytes(content, i)
                    sb.append(decodeLiteralBytes(rawBytes, fontInfo, cmap))
                    i = nextIdx
                }
                c == '<' && (i + 1 >= content.length || content[i + 1] != '<') -> {
                    val endHex = content.indexOf('>', i + 1)
                    if (endHex > i) {
                        sb.append(decodeHexString(content.substring(i + 1, endHex), fontInfo, cmap))
                        i = endHex + 1
                    } else {
                        i++
                    }
                }
                c == '-' || c.isDigit() -> {
                    var endNum = i + 1
                    while (endNum < content.length && (content[endNum].isDigit() || content[endNum] == '.')) {
                        endNum++
                    }
                    val num = content.substring(i, endNum).toFloatOrNull()
                    if (num != null && num <= -140f && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                        sb.append(' ')
                    }
                    i = endNum
                }
                else -> i++
            }
        }
        return sb.toString() to i
    }

    private fun readPdfLiteralStringBytes(content: String, openParenIdx: Int): Pair<ByteArray, Int> {
        val out = ArrayList<Byte>()
        var depth = 1
        var i = openParenIdx + 1
        while (i < content.length && depth > 0) {
            val c = content[i]
            when (c) {
                '\\' -> {
                    if (i + 1 >= content.length) break
                    val next = content[i + 1]
                    when (next) {
                        'n' -> { out.add('\n'.code.toByte()); i += 2 }
                        'r' -> { out.add('\r'.code.toByte()); i += 2 }
                        't' -> { out.add('\t'.code.toByte()); i += 2 }
                        'b' -> { out.add('\b'.code.toByte()); i += 2 }
                        'f' -> { out.add(12.toByte()); i += 2 }
                        '(' -> { out.add('('.code.toByte()); i += 2 }
                        ')' -> { out.add(')'.code.toByte()); i += 2 }
                        '\\' -> { out.add('\\'.code.toByte()); i += 2 }
                        '\r' -> {
                            i += if (i + 2 < content.length && content[i + 2] == '\n') 3 else 2
                        }
                        '\n' -> i += 2
                        in '0'..'7' -> {
                            var octEnd = i + 2
                            while (octEnd < content.length && octEnd < i + 4 && content[octEnd] in '0'..'7') {
                                octEnd++
                            }
                            val octalVal = content.substring(i + 1, octEnd).toIntOrNull(8) ?: 0
                            out.add((octalVal and 0xFF).toByte())
                            i = octEnd
                        }
                        else -> {
                            out.add((next.code and 0xFF).toByte())
                            i += 2
                        }
                    }
                }
                '(' -> {
                    depth++
                    out.add('('.code.toByte())
                    i++
                }
                ')' -> {
                    depth--
                    if (depth > 0) out.add(')'.code.toByte())
                    i++
                }
                else -> {
                    out.add((c.code and 0xFF).toByte())
                    i++
                }
            }
        }
        return out.toByteArray() to i
    }

    private fun decodeLiteralBytes(
        rawBytes: ByteArray,
        fontInfo: PdfFontInfo?,
        cmap: PdfToUnicodeCMap?
    ): String {
        if (rawBytes.isEmpty()) return ""
        // UTF-16BE BOM (0xFE 0xFF)
        if (rawBytes.size >= 2 && rawBytes[0] == 0xFE.toByte() && rawBytes[1] == 0xFF.toByte()) {
            return String(rawBytes, 2, rawBytes.size - 2, Charsets.UTF_16BE)
        }
        if (cmap != null && !cmap.isEmpty()) {
            if (cmap.twoByteMap.isNotEmpty() && rawBytes.size % 2 == 0) {
                val sb = StringBuilder()
                var matched = false
                var idx = 0
                while (idx + 1 < rawBytes.size) {
                    val code = ((rawBytes[idx].toInt() and 0xFF) shl 8) or (rawBytes[idx + 1].toInt() and 0xFF)
                    val mapped = cmap.twoByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code in 32..126) {
                        sb.append(code.toChar())
                    }
                    idx += 2
                }
                if (matched) return sb.toString()
            }
            if (cmap.oneByteMap.isNotEmpty()) {
                val sb = StringBuilder()
                var matched = false
                for (b in rawBytes) {
                    val code = b.toInt() and 0xFF
                    val diff = fontInfo?.differences?.get(code)
                    val mapped = diff ?: cmap.oneByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code >= 32) {
                        sb.append(decodeSingleByteWindows1252(code))
                    }
                }
                if (matched) return sb.toString()
            }
        }
        if (fontInfo != null && fontInfo.differences.isNotEmpty()) {
            val sb = StringBuilder(rawBytes.size)
            for (b in rawBytes) {
                val code = b.toInt() and 0xFF
                val diff = fontInfo.differences[code]
                if (diff != null) {
                    sb.append(diff)
                } else if (code >= 32 || code == 10 || code == 13 || code == 9) {
                    sb.append(decodeSingleByteWindows1252(code))
                }
            }
            return sb.toString()
        }
        return decodeUtf8OrWin1252(rawBytes)
    }

    private fun decodeHexString(
        rawHex: String,
        fontInfo: PdfFontInfo?,
        cmap: PdfToUnicodeCMap?
    ): String {
        val hex = rawHex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (hex.length < 2) return ""
        val padded = if (hex.length % 2 == 1) "${hex}0" else hex

        // 1. UTF-16BE BOM <FEFF...>
        if (padded.startsWith("FEFF", ignoreCase = true) && padded.length >= 4) {
            return decodeUtf16BeHex(padded.substring(4))
        }

        // 2. Active font /ToUnicode CMap
        if (cmap != null && !cmap.isEmpty()) {
            if (cmap.twoByteMap.isNotEmpty() && padded.length % 4 == 0) {
                val sb = StringBuilder()
                var matched = false
                var i = 0
                while (i + 3 < padded.length) {
                    val code = padded.substring(i, i + 4).toInt(16)
                    val mapped = cmap.twoByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code in 32..126) {
                        sb.append(code.toChar())
                    }
                    i += 4
                }
                if (matched) return sb.toString()
            }
            if (cmap.oneByteMap.isNotEmpty()) {
                val sb = StringBuilder()
                var matched = false
                var i = 0
                while (i + 1 < padded.length) {
                    val code = padded.substring(i, i + 2).toInt(16)
                    val diff = fontInfo?.differences?.get(code)
                    val mapped = diff ?: cmap.oneByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code >= 32) {
                        sb.append(decodeSingleByteWindows1252(code))
                    }
                    i += 2
                }
                if (matched) return sb.toString()
            }
        }

        // 3. /Differences single-byte encoding or raw bytes fallback
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        if (fontInfo != null && fontInfo.differences.isNotEmpty()) {
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val code = b.toInt() and 0xFF
                val diff = fontInfo.differences[code]
                if (diff != null) sb.append(diff)
                else if (code >= 32) sb.append(decodeSingleByteWindows1252(code))
            }
            return sb.toString()
        }

        if (bytes.size >= 4 && bytes.size % 2 == 0) {
            val highBytes = (0 until bytes.size step 2).map { bytes[it].toInt() and 0xFF }
            val looksUtf16Be = highBytes.count { it == 0x00 || it in 0x09..0x0D || it == 0x06 } == highBytes.size &&
                highBytes.any { it == 0x00 || it in 0x09..0x0D }
            if (looksUtf16Be) {
                return String(bytes, Charsets.UTF_16BE)
            }
        }
        return decodeUtf8OrWin1252(bytes)
    }

    private fun decodeUtf16BeHex(rawHex: String): String {
        val clean = rawHex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (clean.length < 2) return ""
        val padded = if (clean.length % 4 == 2) "00$clean" else if (clean.length % 2 == 1) "${clean}0" else clean
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size >= 2 && bytes.size % 2 == 0) {
            String(bytes, Charsets.UTF_16BE)
        } else {
            decodeUtf8OrWin1252(bytes)
        }
    }

    private fun decodeSingleByteWindows1252(code: Int): Char {
        return if (code in 0x80..0x9F) {
            String(byteArrayOf(code.toByte()), WINDOWS_1252).firstOrNull() ?: code.toChar()
        } else {
            code.toChar()
        }
    }

    private fun decodeUtf8OrWin1252(bytes: ByteArray): String {
        val hasHighBytes = bytes.any { (it.toInt() and 0xFF) in 0x80..0x9F }
        val utf8 = String(bytes, Charsets.UTF_8)
        // If bytes contain Windows-1252 punctuation (e.g. 0x91..0x99) not valid in UTF-8, UTF-8 yields \uFFFD
        return if (!utf8.contains('\uFFFD') && !hasHighBytes) {
            utf8
        } else if (!utf8.contains('\uFFFD')) {
            // Check whether decoding as UTF-8 produced replacement or valid multi-byte UTF-8
            utf8
        } else {
            String(bytes, WINDOWS_1252)
        }
    }

    private fun skipPdfWhitespace(content: String, start: Int): Int {
        var idx = start
        while (idx < content.length && content[idx].isWhitespace()) idx++
        return idx
    }

    private fun peekPdfOperator(content: String, idx: Int): String {
        if (idx >= content.length) return ""
        return when {
            content.startsWith("TJ", idx) -> "TJ"
            content.startsWith("Tj", idx) -> "Tj"
            content[idx] == '\'' -> "'"
            content[idx] == '"' -> "\""
            else -> ""
        }
    }

    private fun extractRawStreamsFallback(bytes: ByteArray): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        var i = 0
        val streamKeyword = "stream".toByteArray(Charsets.US_ASCII)
        val endstreamKeyword = "endstream".toByteArray(Charsets.US_ASCII)

        while (i < bytes.size - 6) {
            val streamPos = indexOfBytes(bytes, streamKeyword, i)
            if (streamPos == -1) break

            var contentStart = streamPos + 6
            if (contentStart < bytes.size && bytes[contentStart] == '\r'.code.toByte()) contentStart++
            if (contentStart < bytes.size && bytes[contentStart] == '\n'.code.toByte()) contentStart++

            val endstreamPos = indexOfBytes(bytes, endstreamKeyword, contentStart)
            if (endstreamPos == -1) break

            val streamData = bytes.copyOfRange(contentStart, endstreamPos)
            val decompressed = inflateSafe(streamData) ?: streamData
            val iso = String(decompressed, Charsets.ISO_8859_1)
            if (iso.contains("BT") || iso.contains("Tj") || iso.contains("TJ")) {
                result.add(decompressed)
            }
            i = endstreamPos + 9
        }
        return result
    }

    private fun cleanExtractedText(text: String): String {
        return text.lines()
            .map { it.trim().replace(Regex("\\s{2,}"), " ") }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    private fun indexOfBytes(source: ByteArray, target: ByteArray, fromIndex: Int): Int {
        if (fromIndex >= source.size || target.isEmpty()) return -1
        outer@ for (i in fromIndex..(source.size - target.size)) {
            for (j in target.indices) {
                if (source[i + j] != target[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
