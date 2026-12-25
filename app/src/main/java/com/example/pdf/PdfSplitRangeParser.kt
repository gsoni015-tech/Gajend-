package com.example.pdf

data class SplitRangeGroup(
    val startPage: Int, // 1-based inclusive
    val endPage: Int    // 1-based inclusive
) {
    val label: String
        get() = if (startPage == endPage) "p$startPage" else "p${startPage}-${endPage}"

    val pageCount: Int
        get() = (endPage - startPage + 1).coerceAtLeast(0)
}

sealed class SplitRangeParseResult {
    data class Valid(
        val groups: List<SplitRangeGroup>,
        val flattenedPages: List<Int>,       // 1-based, preserves user order
        val uniquePageCount: Int
    ) : SplitRangeParseResult()

    data class Error(val message: String) : SplitRangeParseResult()
}

object PdfSplitRangeParser {
    fun parse(rawInput: String, totalPages: Int): SplitRangeParseResult {
        if (totalPages <= 0) {
            return SplitRangeParseResult.Error("Document has no readable pages.")
        }
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return SplitRangeParseResult.Error("Enter pages like 1-3, 5, 8-10.")
        }

        val tokens = trimmed.split(",", ";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) {
            return SplitRangeParseResult.Error("Enter pages like 1-3, 5, 8-10.")
        }

        val groups = mutableListOf<SplitRangeGroup>()
        val pages = mutableListOf<Int>()

        for (token in tokens) {
            if (token.contains("-")) {
                val parts = token.split("-").map { it.trim() }
                if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
                    return SplitRangeParseResult.Error("Invalid range \"$token\". Use format like 1-3.")
                }
                val start = parts[0].toIntOrNull()
                    ?: return SplitRangeParseResult.Error("Invalid page number in \"$token\".")
                val end = parts[1].toIntOrNull()
                    ?: return SplitRangeParseResult.Error("Invalid page number in \"$token\".")
                if (start < 1 || end < 1 || start > totalPages || end > totalPages) {
                    return SplitRangeParseResult.Error("Pages must be between 1 and $totalPages.")
                }
                if (start > end) {
                    return SplitRangeParseResult.Error("Start page cannot exceed end page in \"$token\".")
                }
                groups.add(SplitRangeGroup(start, end))
                for (p in start..end) {
                    pages.add(p)
                }
            } else {
                val page = token.toIntOrNull()
                    ?: return SplitRangeParseResult.Error("Invalid page number \"$token\".")
                if (page < 1 || page > totalPages) {
                    return SplitRangeParseResult.Error("Page $page is out of bounds (1-$totalPages).")
                }
                groups.add(SplitRangeGroup(page, page))
                pages.add(page)
            }
        }

        if (pages.isEmpty()) {
            return SplitRangeParseResult.Error("No valid pages selected.")
        }

        return SplitRangeParseResult.Valid(
            groups = groups,
            flattenedPages = pages,
            uniquePageCount = pages.toSet().size
        )
    }
}
