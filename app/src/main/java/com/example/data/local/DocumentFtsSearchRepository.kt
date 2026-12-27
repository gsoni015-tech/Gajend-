package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.pdf.text.DocumentSearchUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FtsSearchHit(
    val documentPath: String,
    val title: String,
    val pageIndex: Int,
    val snippet: String,
    val rankScore: Double,
    val source: String
)

data class FtsIndexStats(
    val indexedDocumentCount: Int = 0,
    val indexedPageCount: Int = 0,
    val ocrPageCount: Int = 0
)

/**
 * Persistent SQLite FTS5 full-text search index supporting English, Unicode Hindi
 * (Devanagari), normalized legacy Kruti Dev text, and ML Kit OCR output.
 */
class DocumentFtsSearchRepository(context: Context) {

    private val database: PdfDatabase = PdfDatabase.getInstance(context.applicationContext)

    @Volatile
    private var fts5Supported: Boolean? = null

    private fun ensureFtsTableReady() {
        val db = database.openHelper.writableDatabase
        if (fts5Supported != null) return
        synchronized(this) {
            if (fts5Supported != null) return
            val hasTable = db.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='document_search_fts'"
            ).use { it.moveToFirst() }

            if (!hasTable) {
                try {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS document_search_fts USING fts5(
                            documentPath UNINDEXED,
                            pageIndex UNINDEXED,
                            title,
                            bodyText,
                            tokenize = 'unicode61 remove_diacritics 2'
                        )
                        """.trimIndent()
                    )
                    fts5Supported = true
                } catch (_: Exception) {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS document_search_fts USING fts4(
                            documentPath,
                            pageIndex,
                            title,
                            bodyText,
                            tokenize = unicode61
                        )
                        """.trimIndent()
                    )
                    fts5Supported = false
                }
            } else {
                val sql = db.query(
                    "SELECT sql FROM sqlite_master WHERE type='table' AND name='document_search_fts'"
                ).use { c -> if (c.moveToFirst()) c.getString(0).orEmpty() else "" }
                fts5Supported = sql.contains("fts5", ignoreCase = true)
            }
        }
    }

    suspend fun getIndexedTextMap(documentPath: String): Map<Int, String> = withContext(Dispatchers.IO) {
        ensureFtsTableReady()
        val db = database.openHelper.readableDatabase
        val map = LinkedHashMap<Int, String>()
        db.query(
            "SELECT pageIndex, bodyText FROM document_search_fts WHERE documentPath = ? ORDER BY CAST(pageIndex AS INTEGER) ASC",
            arrayOf(documentPath)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val pageIdx = cursor.getInt(0)
                val body = cursor.getString(1).orEmpty()
                if (body.isNotBlank()) {
                    map[pageIdx] = body
                }
            }
        }
        map
    }

    suspend fun getIndexedPageCount(documentPath: String, lastModifiedAt: Long): Int = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        db.query(
            "SELECT COUNT(*) FROM document_search_pages WHERE documentPath = ? AND lastModifiedAt = ? AND charCount > 0",
            arrayOf(documentPath, lastModifiedAt.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    suspend fun hasOcrPages(documentPath: String): Boolean = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        db.query(
            "SELECT COUNT(*) FROM document_search_pages WHERE documentPath = ? AND source = 'OCR' AND charCount > 0",
            arrayOf(documentPath)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) > 0 else false }
    }

    suspend fun indexDocumentPages(
        documentPath: String,
        title: String,
        lastModifiedAt: Long,
        pages: Map<Int, String>,
        source: String = SOURCE_EMBEDDED,
        krutiPages: Set<Int> = emptySet(),
        replaceExistingForDocument: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) return@withContext
        ensureFtsTableReady()
        val db = database.openHelper.writableDatabase
        db.beginTransaction()
        try {
            if (replaceExistingForDocument) {
                db.delete("document_search_fts", "documentPath = ?", arrayOf(documentPath))
                db.delete("document_search_pages", "documentPath = ?", arrayOf(documentPath))
            }

            val cleanTitle = DocumentSearchUtils.normalizeForMatching(title)
            for ((pageIndex, rawText) in pages) {
                val normalized = DocumentSearchUtils.normalizeForMatching(rawText)
                if (normalized.isEmpty()) continue

                if (!replaceExistingForDocument) {
                    db.delete(
                        "document_search_fts",
                        "documentPath = ? AND pageIndex = ?",
                        arrayOf(documentPath, pageIndex.toString())
                    )
                }

                val ftsValues = ContentValues().apply {
                    put("documentPath", documentPath)
                    put("pageIndex", pageIndex)
                    put("title", cleanTitle)
                    put("bodyText", normalized)
                }
                db.insert("document_search_fts", SQLiteDatabase.CONFLICT_REPLACE, ftsValues)

                val metaValues = ContentValues().apply {
                    put("documentPath", documentPath)
                    put("pageIndex", pageIndex)
                    put("lastModifiedAt", lastModifiedAt)
                    put("source", source)
                    put("isKrutiDev", if (pageIndex in krutiPages) 1 else 0)
                    put("charCount", normalized.length)
                }
                db.insert("document_search_pages", SQLiteDatabase.CONFLICT_REPLACE, metaValues)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun searchGlobal(rawQuery: String, limit: Int = 60): List<FtsSearchHit> = withContext(Dispatchers.IO) {
        val ftsQuery = buildFtsMatchQuery(rawQuery) ?: return@withContext emptyList()
        ensureFtsTableReady()
        val db = database.openHelper.readableDatabase
        val hits = ArrayList<FtsSearchHit>()
        val isFts5 = fts5Supported == true

        val sql = if (isFts5) {
            """
            SELECT f.documentPath, f.title, f.pageIndex,
                   snippet(document_search_fts, 3, '«', '»', '…', 14) AS snip,
                   bm25(document_search_fts, 0.0, 0.0, 4.0, 1.0) AS score,
                   COALESCE(p.source, 'EMBEDDED') AS src
            FROM document_search_fts f
            LEFT JOIN document_search_pages p
              ON p.documentPath = f.documentPath AND p.pageIndex = f.pageIndex
            WHERE document_search_fts MATCH ?
            ORDER BY score ASC
            LIMIT ?
            """.trimIndent()
        } else {
            """
            SELECT f.documentPath, f.title, f.pageIndex,
                   substr(f.bodyText, 1, 140) AS snip,
                   0.0 AS score,
                   COALESCE(p.source, 'EMBEDDED') AS src
            FROM document_search_fts f
            LEFT JOIN document_search_pages p
              ON p.documentPath = f.documentPath AND p.pageIndex = f.pageIndex
            WHERE document_search_fts MATCH ?
            LIMIT ?
            """.trimIndent()
        }

        try {
            db.query(sql, arrayOf(ftsQuery, limit.coerceIn(1, 200).toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    hits.add(
                        FtsSearchHit(
                            documentPath = cursor.getString(0).orEmpty(),
                            title = cursor.getString(1).orEmpty(),
                            pageIndex = cursor.getInt(2),
                            snippet = cursor.getString(3).orEmpty(),
                            rankScore = cursor.getDouble(4),
                            source = cursor.getString(5).orEmpty()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            return@withContext emptyList()
        }
        hits
    }

    suspend fun deleteDocumentIndex(documentPath: String) = withContext(Dispatchers.IO) {
        runCatching {
            ensureFtsTableReady()
            val db = database.openHelper.writableDatabase
            db.delete("document_search_fts", "documentPath = ?", arrayOf(documentPath))
            db.delete("document_search_pages", "documentPath = ?", arrayOf(documentPath))
        }
    }

    suspend fun getStats(): FtsIndexStats = withContext(Dispatchers.IO) {
        val db = database.openHelper.readableDatabase
        val docCount = db.query("SELECT COUNT(DISTINCT documentPath) FROM document_search_pages")
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val pageCount = db.query("SELECT COUNT(*) FROM document_search_pages")
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val ocrCount = db.query("SELECT COUNT(*) FROM document_search_pages WHERE source = 'OCR'")
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }
        FtsIndexStats(docCount, pageCount, ocrCount)
    }

    companion object {
        const val SOURCE_EMBEDDED = "EMBEDDED"
        const val SOURCE_OCR = "OCR"

        /**
         * Safely converts user input (English, Hindi Devanagari, punctuation) into an
         * injection-safe SQLite FTS5 prefix MATCH expression.
         */
        fun buildFtsMatchQuery(raw: String): String? {
            val normalized = DocumentSearchUtils.normalizeForMatching(raw)
            if (normalized.isEmpty()) return null

            val tokens = normalized
                .split(Regex("\\s+"))
                .map { token ->
                    // Keep Unicode letters, Devanagari combining marks, digits, and underscore
                    token.replace(Regex("[^\\p{L}\\p{M}\\p{N}_]"), "")
                }
                .filter { it.isNotEmpty() }
                .take(8)

            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "\"$it\"*" }
        }
    }
}
