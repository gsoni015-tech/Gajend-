package com.example.pdf.text

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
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
    val characterCount: Int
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

object PdfTextExtractor {

    private val textCache = object : LinkedHashMap<String, Map<Int, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<Int, String>>?): Boolean {
            return size > 12
        }
    }

    /**
     * Extracts text from all pages in the PDF file asynchronously.
     * Supports uncompressed and FlateDecode streams, /Pages tree resolution,
     * /ObjStm object streams, UTF-16BE BOM strings, and /ToUnicode CMaps
     * for Hindi (Devanagari), English, and Unicode PDFs.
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
        val extracted = extractAllTextFromBytes(bytes)

        synchronized(textCache) {
            textCache[cacheKey] = extracted
        }
        extracted
    }

    /**
     * Pure-Kotlin entry point for extracting per-page text from raw PDF bytes (also unit-testable).
     */
    fun extractAllTextFromBytes(bytes: ByteArray): Map<Int, String> {
        if (bytes.isEmpty()) return emptyMap()
        val pageTextMap = linkedMapOf<Int, String>()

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
                        val pageFontCMaps = resolvePageFontCMaps(pageObj, objects, cmapsByObjId)
                        val contentStreamIds = resolvePageContentObjectIds(pageObj, objects)
                        val sb = StringBuilder()

                        for (streamId in contentStreamIds) {
                            val streamObj = objects[streamId] ?: continue
                            val streamBytes = streamObj.decodedStreamBytes ?: streamObj.rawStreamBytes ?: continue
                            val text = extractTextFromContentStream(
                                contentBytes = streamBytes,
                                fontCMaps = pageFontCMaps,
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
                            val formCMaps = resolvePageFontCMaps(formObj, objects, cmapsByObjId)
                                .ifEmpty { pageFontCMaps }
                            val text = extractTextFromContentStream(
                                contentBytes = formBytes,
                                fontCMaps = formCMaps,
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
                        }
                    }

                    if (pageTextMap.isNotEmpty()) {
                        return pageTextMap
                    }
                }

                // Fallback when /Pages catalog tree is incomplete: inspect content streams directly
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
                            fontCMaps = emptyMap(),
                            fallbackCMap = globalCMap
                        )
                    )
                    if (text.isNotBlank()) {
                        pageTextMap[fallbackPageIdx] = text
                        fallbackPageIdx++
                    }
                }
                if (pageTextMap.isNotEmpty()) {
                    return pageTextMap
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
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return pageTextMap
    }

    suspend fun extractPageText(
        file: File,
        pageIndex: Int,
        totalPages: Int,
        context: Context? = null,
        uriString: String? = null
    ): PageTextContent = withContext(Dispatchers.IO) {
        val allText = extractAllText(file, context, uriString)
        val text = allText[pageIndex]
            ?: if (allText.size == 1 && totalPages <= 1) allText.values.firstOrNull().orEmpty() else ""

        val normalized = DocumentSearchUtils.normalizeUnicode(text)
        val words = if (normalized.isNotBlank()) normalized.trim().split(Regex("\\s+")).size else 0
        val chars = normalized.length

        PageTextContent(
            pageIndex = pageIndex,
            pageNumber = pageIndex + 1,
            text = normalized,
            wordCount = words,
            characterCount = chars
        )
    }

    /**
     * Searches for a keyword query across all extracted PDF pages in Hindi, English, or any language.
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
            val pageNum = (pageIdx + 1).coerceAtLeast(1)
            var startIndex = 0
            val tempSnippets = mutableListOf<String>()

            while (startIndex < text.length) {
                val (matchIdx, matchLen) = DocumentSearchUtils.indexOfMultilingual(text, query, startIndex)
                if (matchIdx < 0 || matchLen <= 0) break

                val snippetStart = (matchIdx - 32).coerceAtLeast(0)
                val snippetEnd = (matchIdx + matchLen + 40).coerceAtMost(text.length)
                val snippet = (if (snippetStart > 0) "..." else "") +
                    text.substring(snippetStart, snippetEnd).replace('\n', ' ').trim() +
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
                        decodedStreamBytes = if (dict.contains("/FlateDecode") || dict.contains("/Fl")) {
                            inflateSafe(rawStreamBytes) ?: rawStreamBytes
                        } else {
                            rawStreamBytes
                        }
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

    private fun inflateSafe(data: ByteArray): ByteArray? {
        return try {
            InflaterInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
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

    private fun resolvePageFontCMaps(
        pageObj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>,
        cmapsByObjId: Map<Int, PdfToUnicodeCMap>
    ): Map<String, PdfToUnicodeCMap> {
        val result = HashMap<String, PdfToUnicodeCMap>()
        val resourcesText = resolveResourcesDict(pageObj, objects)
        if (resourcesText.isBlank()) return result

        val fontDictBody = extractFontDictBody(resourcesText, objects)
        if (fontDictBody.isBlank()) return result

        val fontEntryRegex = Regex("/([A-Za-z0-9_+.-]+)\\s+(\\d+)\\s+\\d+\\s+R")
        for (entry in fontEntryRegex.findAll(fontDictBody)) {
            val fontAlias = entry.groupValues[1]
            val fontObjId = entry.groupValues[2].toIntOrNull() ?: continue
            val fontObj = objects[fontObjId] ?: continue
            val toUnicodeId = Regex("/ToUnicode\\s+(\\d+)\\s+\\d+\\s+R")
                .find(fontObj.dict)?.groupValues?.get(1)?.toIntOrNull()
            if (toUnicodeId != null) {
                cmapsByObjId[toUnicodeId]?.let { result[fontAlias] = it }
            }
        }
        return result
    }

    private fun resolveResourcesDict(
        obj: PdfIndirectObject,
        objects: Map<Int, PdfIndirectObject>
    ): String {
        val refMatch = Regex("/Resources\\s+(\\d+)\\s+\\d+\\s+R").find(obj.dict)
        if (refMatch != null) {
            val resId = refMatch.groupValues[1].toIntOrNull()
            return resId?.let { objects[it]?.dict }.orEmpty()
        }
        val inlineMatch = Regex("/Resources\\s*<<([\\s\\S]*)>>").find(obj.dict)
        if (inlineMatch != null) return inlineMatch.groupValues[1]

        // Inherit /Resources from /Parent if needed
        val parentId = Regex("/Parent\\s+(\\d+)\\s+\\d+\\s+R")
            .find(obj.dict)?.groupValues?.get(1)?.toIntOrNull()
        if (parentId != null) {
            objects[parentId]?.let { return resolveResourcesDict(it, objects) }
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
        fontCMaps: Map<String, PdfToUnicodeCMap>,
        fallbackCMap: PdfToUnicodeCMap
    ): String {
        val content = String(contentBytes, Charsets.ISO_8859_1)
        val sb = StringBuilder()
        var currentFont: String? = null
        var i = 0

        fun activeCMap(): PdfToUnicodeCMap? {
            return currentFont?.let { fontCMaps[it] } ?: fallbackCMap.takeIf { !it.isEmpty() }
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
                    currentFont = tfMatch.groupValues[1]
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
                    appendDecoded(decodeLiteralBytes(rawBytes, activeCMap()))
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
                        appendDecoded(decodeHexString(hex, activeCMap()))
                        if (op == "'" || op == "\"") sb.append('\n')
                        i = afterWs + op.length
                    }
                    continue
                }
            }

            // Array [...] TJ
            if (ch == '[') {
                val (arrayText, nextIdx) = readAndDecodeTjArray(content, i, activeCMap())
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
                    sb.append(decodeLiteralBytes(rawBytes, cmap))
                    i = nextIdx
                }
                c == '<' && (i + 1 >= content.length || content[i + 1] != '<') -> {
                    val endHex = content.indexOf('>', i + 1)
                    if (endHex > i) {
                        sb.append(decodeHexString(content.substring(i + 1, endHex), cmap))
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
                    if (num != null && num <= -180f && sb.isNotEmpty() && !sb.last().isWhitespace()) {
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

    private fun decodeLiteralBytes(rawBytes: ByteArray, cmap: PdfToUnicodeCMap?): String {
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
                    val mapped = cmap.oneByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code in 32..126) {
                        sb.append(code.toChar())
                    }
                }
                if (matched) return sb.toString()
            }
        }
        return decodeUtf8OrLatin(rawBytes)
    }

    private fun decodeHexString(rawHex: String, cmap: PdfToUnicodeCMap?): String {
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
                    val mapped = cmap.oneByteMap[code]
                    if (mapped != null) {
                        sb.append(mapped)
                        matched = true
                    } else if (code in 32..126) {
                        sb.append(code.toChar())
                    }
                    i += 2
                }
                if (matched) return sb.toString()
            }
        }

        // 3. Raw bytes fallback (detect UTF-16BE without BOM when 4-hex codepoints look like Unicode, e.g. 0928 or 0041)
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        if (bytes.size >= 4 && bytes.size % 2 == 0) {
            val highBytes = (0 until bytes.size step 2).map { bytes[it].toInt() and 0xFF }
            val looksUtf16Be = highBytes.count { it == 0x00 || it in 0x09..0x0D || it in 0x06..0x06 } == highBytes.size &&
                highBytes.any { it == 0x00 || it in 0x09..0x0D }
            if (looksUtf16Be) {
                return String(bytes, Charsets.UTF_16BE)
            }
        }
        return decodeUtf8OrLatin(bytes)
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
            decodeUtf8OrLatin(bytes)
        }
    }

    private fun decodeUtf8OrLatin(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (!utf8.contains('\uFFFD')) {
            utf8
        } else {
            String(bytes, Charsets.ISO_8859_1)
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
