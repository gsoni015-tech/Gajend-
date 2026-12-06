package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class DocumentType {
    PDF, WORD, EXCEL, PPT, TEXT, OTHER;

    companion object {
        fun resolve(path: String, title: String): DocumentType {
            val lowerPath = path.lowercase()
            val lowerTitle = title.lowercase()
            return when {
                lowerPath.endsWith(".pdf") || lowerTitle.endsWith(".pdf") -> PDF
                lowerPath.endsWith(".docx") || lowerPath.endsWith(".doc") || lowerPath.endsWith(".rtf") ||
                    lowerTitle.endsWith(".docx") || lowerTitle.endsWith(".doc") || lowerTitle.endsWith(".rtf") -> WORD
                lowerPath.endsWith(".xlsx") || lowerPath.endsWith(".xls") || lowerPath.endsWith(".csv") ||
                    lowerTitle.endsWith(".xlsx") || lowerTitle.endsWith(".xls") || lowerTitle.endsWith(".csv") -> EXCEL
                lowerPath.endsWith(".pptx") || lowerPath.endsWith(".ppt") ||
                    lowerPath.endsWith(".ppsx") || lowerPath.endsWith(".pps") ||
                    lowerTitle.endsWith(".pptx") || lowerTitle.endsWith(".ppt") ||
                    lowerTitle.endsWith(".ppsx") || lowerTitle.endsWith(".pps") -> PPT
                lowerPath.endsWith(".txt") || lowerPath.endsWith(".md") || lowerPath.endsWith(".log") ||
                    lowerTitle.endsWith(".txt") || lowerTitle.endsWith(".md") || lowerTitle.endsWith(".log") -> TEXT
                else -> OTHER
            }
        }
    }
}

@Immutable
@Entity(
    tableName = "pdf_files",
    indices = [
        Index(value = ["fileType"]),
        Index(value = ["lastModifiedTimestamp"])
    ]
)
data class PdfEntity(
    @PrimaryKey
    val path: String,
    val title: String,
    val uriString: String,
    val sizeBytes: Long,
    val lastModifiedTimestamp: Long,
    val lastOpenedTimestamp: Long = 0L,
    val isFavorite: Boolean = false,
    val pageCount: Int = 1,
    val isLocked: Boolean = false,
    val password: String = "",
    val folderName: String = "Documents",
    val fileType: String = DocumentType.resolve(path, title).name
) {
    val documentType: DocumentType
        get() = DocumentType.resolve(path, title)
}

@Immutable
@Entity(tableName = "pdf_bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val pdfPath: String,
    val pageNumber: Int,
    val title: String,
    val timestamp: Long = System.currentTimeMillis()
)
