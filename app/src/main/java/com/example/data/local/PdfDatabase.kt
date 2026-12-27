package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PdfEntity::class,
        BookmarkEntity::class,
        TrashedPdfEntity::class,
        CustomFolderEntity::class,
        CustomTagEntity::class,
        DocumentFolderLinkEntity::class,
        DocumentTagLinkEntity::class,
        DocumentSearchPageEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class PdfDatabase : RoomDatabase() {
    abstract fun pdfDao(): PdfDao

    companion object {
        @Volatile
        private var INSTANCE: PdfDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pdf_files ADD COLUMN fileType TEXT NOT NULL DEFAULT 'PDF'")
                db.execSQL(
                    """
                    UPDATE pdf_files SET fileType = CASE
                        WHEN LOWER(path) LIKE '%.pdf' OR LOWER(title) LIKE '%.pdf' THEN 'PDF'
                        WHEN LOWER(path) LIKE '%.doc' OR LOWER(path) LIKE '%.docx' OR LOWER(path) LIKE '%.rtf'
                          OR LOWER(title) LIKE '%.doc' OR LOWER(title) LIKE '%.docx' OR LOWER(title) LIKE '%.rtf' THEN 'WORD'
                        WHEN LOWER(path) LIKE '%.xls' OR LOWER(path) LIKE '%.xlsx' OR LOWER(path) LIKE '%.csv'
                          OR LOWER(title) LIKE '%.xls' OR LOWER(title) LIKE '%.xlsx' OR LOWER(title) LIKE '%.csv' THEN 'EXCEL'
                        WHEN LOWER(path) LIKE '%.ppt' OR LOWER(path) LIKE '%.pptx' OR LOWER(path) LIKE '%.pps' OR LOWER(path) LIKE '%.ppsx'
                          OR LOWER(title) LIKE '%.ppt' OR LOWER(title) LIKE '%.pptx' OR LOWER(title) LIKE '%.pps' OR LOWER(title) LIKE '%.ppsx' THEN 'PPT'
                        WHEN LOWER(path) LIKE '%.txt' OR LOWER(path) LIKE '%.md' OR LOWER(path) LIKE '%.log'
                          OR LOWER(title) LIKE '%.txt' OR LOWER(title) LIKE '%.md' OR LOWER(title) LIKE '%.log' THEN 'TEXT'
                        ELSE 'OTHER'
                    END
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_files_fileType ON pdf_files(fileType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pdf_files_lastModifiedTimestamp ON pdf_files(lastModifiedTimestamp)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS trashed_files (
                        trashId TEXT NOT NULL PRIMARY KEY,
                        originalPath TEXT NOT NULL,
                        originalUriString TEXT NOT NULL,
                        trashFilePath TEXT NOT NULL,
                        title TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        lastModifiedTimestamp INTEGER NOT NULL,
                        lastOpenedTimestamp INTEGER NOT NULL,
                        isFavorite INTEGER NOT NULL,
                        pageCount INTEGER NOT NULL,
                        isLocked INTEGER NOT NULL,
                        password TEXT NOT NULL,
                        folderName TEXT NOT NULL,
                        fileType TEXT NOT NULL,
                        deletedAtTimestamp INTEGER NOT NULL,
                        expiresAtTimestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_trashed_files_deletedAtTimestamp ON trashed_files(deletedAtTimestamp)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_folders (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        colorHex INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_folders_name ON custom_folders(name)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_tags (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        colorHex INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_tags_name ON custom_tags(name)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS document_folder_links (
                        documentPath TEXT NOT NULL PRIMARY KEY,
                        folderId TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_document_folder_links_folderId ON document_folder_links(folderId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS document_tag_links (
                        documentPath TEXT NOT NULL,
                        tagId TEXT NOT NULL,
                        PRIMARY KEY(documentPath, tagId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_document_tag_links_tagId ON document_tag_links(tagId)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS document_search_pages (
                        documentPath TEXT NOT NULL,
                        pageIndex INTEGER NOT NULL,
                        lastModifiedAt INTEGER NOT NULL,
                        source TEXT NOT NULL,
                        isKrutiDev INTEGER NOT NULL,
                        charCount INTEGER NOT NULL,
                        PRIMARY KEY(documentPath, pageIndex)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_document_search_pages_documentPath ON document_search_pages(documentPath)")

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
                } catch (_: Exception) {
                    // Graceful fallback for rare older Android builds without FTS5 compiled in SQLite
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
                }
            }
        }

        fun getInstance(context: Context): PdfDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PdfDatabase::class.java,
                    "narayani_pdf.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
