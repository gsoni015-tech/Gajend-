package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDao {
    @Query("SELECT * FROM pdf_files ORDER BY lastModifiedTimestamp DESC")
    fun getAllPdfs(): Flow<List<PdfEntity>>

    @Query("SELECT * FROM pdf_files WHERE fileType = :fileType ORDER BY lastModifiedTimestamp DESC")
    fun getDocumentsByType(fileType: String): Flow<List<PdfEntity>>

    @Query("SELECT COUNT(*) FROM pdf_files")
    fun getTotalDocumentCount(): Flow<Int>

    @Query("SELECT * FROM pdf_files WHERE isFavorite = 1 ORDER BY lastModifiedTimestamp DESC")
    fun getFavoritePdfs(): Flow<List<PdfEntity>>

    @Query("SELECT * FROM pdf_files WHERE lastOpenedTimestamp > 0 ORDER BY lastOpenedTimestamp DESC")
    fun getRecentPdfs(): Flow<List<PdfEntity>>

    @Query("SELECT * FROM pdf_files WHERE path = :path LIMIT 1")
    suspend fun getPdfByPath(path: String): PdfEntity?

    @Query("SELECT path FROM pdf_files")
    suspend fun getAllPaths(): List<String>

    @Query("SELECT * FROM pdf_files ORDER BY lastModifiedTimestamp DESC")
    suspend fun getAllPdfsList(): List<PdfEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPdf(pdf: PdfEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPdfs(pdfs: List<PdfEntity>)

    @Update
    suspend fun updatePdf(pdf: PdfEntity)

    @Query("UPDATE pdf_files SET isFavorite = :isFavorite WHERE path = :path")
    suspend fun updateFavorite(path: String, isFavorite: Boolean)

    @Query("UPDATE pdf_files SET lastOpenedTimestamp = :timestamp WHERE path = :path")
    suspend fun updateLastOpened(path: String, timestamp: Long)

    @Query("UPDATE pdf_files SET lastOpenedTimestamp = 0 WHERE lastOpenedTimestamp > 0")
    suspend fun clearAllRecentHistory()

    @Query("UPDATE pdf_files SET isLocked = :isLocked, password = :password WHERE path = :path")
    suspend fun updateLock(path: String, isLocked: Boolean, password: String)

    @Query("UPDATE pdf_files SET path = :newPath, title = :newTitle, uriString = :newUri WHERE path = :oldPath")
    suspend fun renamePdf(oldPath: String, newPath: String, newTitle: String, newUri: String)

    @Query("DELETE FROM pdf_files WHERE path = :path")
    suspend fun deletePdf(path: String)

    @Query("DELETE FROM pdf_files WHERE path IN (:paths)")
    suspend fun deletePdfsByPaths(paths: List<String>)

    // Bookmarks
    @Query("SELECT * FROM pdf_bookmarks WHERE pdfPath = :pdfPath ORDER BY pageNumber ASC")
    fun getBookmarksForPdf(pdfPath: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM pdf_bookmarks ORDER BY timestamp DESC")
    fun getAllBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("UPDATE pdf_bookmarks SET title = :title, timestamp = :timestamp WHERE pdfPath = :pdfPath AND pageNumber = :page")
    suspend fun updateBookmarkTitle(pdfPath: String, page: Int, title: String, timestamp: Long = System.currentTimeMillis())

    @Query("SELECT * FROM pdf_bookmarks WHERE pdfPath = :pdfPath AND pageNumber = :page LIMIT 1")
    suspend fun getBookmark(pdfPath: String, page: Int): BookmarkEntity?

    @Query("DELETE FROM pdf_bookmarks WHERE pdfPath = :pdfPath AND pageNumber = :page")
    suspend fun deleteBookmark(pdfPath: String, page: Int)

    @Query("SELECT COUNT(*) > 0 FROM pdf_bookmarks WHERE pdfPath = :pdfPath AND pageNumber = :page")
    suspend fun isBookmarked(pdfPath: String, page: Int): Boolean

    // Recycle Bin (Trash)
    @Query("SELECT * FROM trashed_files ORDER BY deletedAtTimestamp DESC")
    fun getAllTrashedPdfs(): Flow<List<TrashedPdfEntity>>

    @Query("SELECT COUNT(*) FROM trashed_files")
    fun getTrashedCount(): Flow<Int>

    @Query("SELECT * FROM trashed_files WHERE trashId = :trashId LIMIT 1")
    suspend fun getTrashedById(trashId: String): TrashedPdfEntity?

    @Query("SELECT * FROM trashed_files WHERE trashId IN (:trashIds)")
    suspend fun getTrashedByIds(trashIds: List<String>): List<TrashedPdfEntity>

    @Query("SELECT * FROM trashed_files WHERE expiresAtTimestamp <= :nowMs")
    suspend fun getExpiredTrashed(nowMs: Long): List<TrashedPdfEntity>

    @Query("SELECT * FROM trashed_files")
    suspend fun getAllTrashedList(): List<TrashedPdfEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashedPdf(trashed: TrashedPdfEntity)

    @Query("DELETE FROM trashed_files WHERE trashId = :trashId")
    suspend fun deleteTrashedById(trashId: String)

    @Query("DELETE FROM trashed_files WHERE expiresAtTimestamp <= :nowMs")
    suspend fun deleteExpiredTrashed(nowMs: Long)

    @Query("DELETE FROM trashed_files")
    suspend fun clearAllTrashed()

    // Custom Folders
    @Query("SELECT * FROM custom_folders ORDER BY name COLLATE NOCASE ASC")
    fun getAllCustomFolders(): Flow<List<CustomFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomFolder(folder: CustomFolderEntity)

    @Query("UPDATE custom_folders SET name = :name, colorHex = :colorHex WHERE id = :id")
    suspend fun updateCustomFolder(id: String, name: String, colorHex: Long)

    @Query("DELETE FROM custom_folders WHERE id = :id")
    suspend fun deleteCustomFolderById(id: String)

    // Custom Tags
    @Query("SELECT * FROM custom_tags ORDER BY name COLLATE NOCASE ASC")
    fun getAllCustomTags(): Flow<List<CustomTagEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomTag(tag: CustomTagEntity)

    @Query("UPDATE custom_tags SET name = :name, colorHex = :colorHex WHERE id = :id")
    suspend fun updateCustomTag(id: String, name: String, colorHex: Long)

    @Query("DELETE FROM custom_tags WHERE id = :id")
    suspend fun deleteCustomTagById(id: String)

    // Document Folder Links
    @Query("SELECT * FROM document_folder_links")
    fun getAllDocumentFolderLinks(): Flow<List<DocumentFolderLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentFolderLink(link: DocumentFolderLinkEntity)

    @Query("DELETE FROM document_folder_links WHERE documentPath = :documentPath")
    suspend fun deleteDocumentFolderLink(documentPath: String)

    @Query("DELETE FROM document_folder_links WHERE folderId = :folderId")
    suspend fun deleteFolderLinksByFolderId(folderId: String)

    @Query("UPDATE document_folder_links SET documentPath = :newPath WHERE documentPath = :oldPath")
    suspend fun migrateFolderLinkPath(oldPath: String, newPath: String)

    // Document Tag Links
    @Query("SELECT * FROM document_tag_links")
    fun getAllDocumentTagLinks(): Flow<List<DocumentTagLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocumentTagLink(link: DocumentTagLinkEntity)

    @Query("DELETE FROM document_tag_links WHERE documentPath = :documentPath AND tagId = :tagId")
    suspend fun deleteDocumentTagLink(documentPath: String, tagId: String)

    @Query("DELETE FROM document_tag_links WHERE documentPath = :documentPath")
    suspend fun deleteAllTagLinksForDocument(documentPath: String)

    @Query("DELETE FROM document_tag_links WHERE tagId = :tagId")
    suspend fun deleteTagLinksByTagId(tagId: String)

    @Query("UPDATE document_tag_links SET documentPath = :newPath WHERE documentPath = :oldPath")
    suspend fun migrateTagLinkPath(oldPath: String, newPath: String)
}

