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
                lowerPath.endsWith(".docx") || lowerPath.endsWith(".docm") || lowerPath.endsWith(".dotx") ||
                    lowerPath.endsWith(".doc") || lowerPath.endsWith(".rtf") || lowerPath.endsWith(".odt") ||
                    lowerTitle.endsWith(".docx") || lowerTitle.endsWith(".docm") || lowerTitle.endsWith(".dotx") ||
                    lowerTitle.endsWith(".doc") || lowerTitle.endsWith(".rtf") || lowerTitle.endsWith(".odt") -> WORD
                lowerPath.endsWith(".xlsx") || lowerPath.endsWith(".xlsm") || lowerPath.endsWith(".xls") ||
                    lowerPath.endsWith(".csv") || lowerPath.endsWith(".ods") ||
                    lowerTitle.endsWith(".xlsx") || lowerTitle.endsWith(".xlsm") || lowerTitle.endsWith(".xls") ||
                    lowerTitle.endsWith(".csv") || lowerTitle.endsWith(".ods") -> EXCEL
                lowerPath.endsWith(".pptx") || lowerPath.endsWith(".ppt") ||
                    lowerPath.endsWith(".ppsx") || lowerPath.endsWith(".pps") || lowerPath.endsWith(".odp") ||
                    lowerTitle.endsWith(".pptx") || lowerTitle.endsWith(".ppt") ||
                    lowerTitle.endsWith(".ppsx") || lowerTitle.endsWith(".pps") || lowerTitle.endsWith(".odp") -> PPT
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

@Immutable
@Entity(
    tableName = "trashed_files",
    indices = [Index(value = ["deletedAtTimestamp"])]
)
data class TrashedPdfEntity(
    @PrimaryKey
    val trashId: String,
    val originalPath: String,
    val originalUriString: String,
    val trashFilePath: String,
    val title: String,
    val sizeBytes: Long,
    val lastModifiedTimestamp: Long,
    val lastOpenedTimestamp: Long,
    val isFavorite: Boolean,
    val pageCount: Int,
    val isLocked: Boolean,
    val password: String,
    val folderName: String,
    val fileType: String,
    val deletedAtTimestamp: Long,
    val expiresAtTimestamp: Long
)

@Immutable
@Entity(
    tableName = "custom_folders",
    indices = [Index(value = ["name"])]
)
data class CustomFolderEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val colorHex: Long = 0xFF1E3A8AL,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "custom_tags",
    indices = [Index(value = ["name"])]
)
data class CustomTagEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val colorHex: Long = 0xFF0F766EL,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "document_folder_links",
    indices = [Index(value = ["folderId"])]
)
data class DocumentFolderLinkEntity(
    @PrimaryKey
    val documentPath: String,
    val folderId: String
)

@Immutable
@Entity(
    tableName = "document_tag_links",
    primaryKeys = ["documentPath", "tagId"],
    indices = [Index(value = ["tagId"])]
)
data class DocumentTagLinkEntity(
    val documentPath: String,
    val tagId: String
)

@Immutable
@Entity(
    tableName = "document_search_pages",
    primaryKeys = ["documentPath", "pageIndex"],
    indices = [Index(value = ["documentPath"])]
)
data class DocumentSearchPageEntity(
    val documentPath: String,
    val pageIndex: Int,
    val lastModifiedAt: Long,
    val source: String, // "EMBEDDED" or "OCR"
    val isKrutiDev: Boolean = false,
    val charCount: Int = 0
)
