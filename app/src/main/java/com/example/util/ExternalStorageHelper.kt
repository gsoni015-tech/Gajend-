package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import java.io.File

/**
 * Represents a physically mounted external/removable storage volume (USB OTG pen drive, SD card, etc.).
 */
data class ExternalVolumeInfo(
    val id: String,
    val label: String,
    val directory: File?,
    val isRemovable: Boolean,
    val isPrimary: Boolean,
    val isMounted: Boolean
)

/**
 * Represents a user-authorized SAF directory tree (e.g. a pen drive root or external folder).
 */
data class ExternalTreeInfo(
    val uriString: String,
    val label: String
)

/**
 * Detects removable USB OTG pen drives / SD cards via StorageManager and manages
 * persisted Storage Access Framework (SAF) folder trees so users can browse and
 * open documents directly from external drives on all Android versions (including 11+).
 */
object ExternalStorageHelper {
    private const val PREFS_NAME = "external_storage_prefs"
    private const val KEY_TREE_URIS = "persisted_tree_uris"
    private const val MAX_TREE_DEPTH = 6
    private const val MAX_TREE_FILES = 5000

    private val SUPPORTED_EXTENSIONS = setOf(
        "pdf", "docx", "docm", "dotx", "doc", "rtf", "odt",
        "xlsx", "xlsm", "xls", "csv", "ods",
        "pptx", "ppt", "ppsx", "pps", "odp",
        "txt", "md", "log"
    )

    fun isSupportedDocumentName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }

    /**
     * Lists all mounted removable storage volumes (USB OTG pen drives, microSD cards, etc.).
     * On Android 11+ (API 30+), directory paths come straight from StorageVolume.directory.
     * On Android 7–10, tries reflective StorageVolume.getPathFile() safely.
     */
    fun getMountedRemovableVolumes(context: Context): List<ExternalVolumeInfo> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return emptyList()
        val result = mutableListOf<ExternalVolumeInfo>()
        try {
            val volumes = sm.storageVolumes
            for (vol in volumes) {
                if (!vol.isRemovable) continue
                val state = vol.state ?: ""
                val isMounted = state.equals("mounted", ignoreCase = true) ||
                    state.equals("mounted_ro", ignoreCase = true)
                val dir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    vol.directory
                } else {
                    try {
                        val m = vol.javaClass.getMethod("getPathFile")
                        m.invoke(vol) as? File
                    } catch (_: Exception) {
                        try {
                            val m = vol.javaClass.getMethod("getPath")
                            (m.invoke(vol) as? String)?.let { File(it) }
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                val label = try {
                    vol.getDescription(context)?.takeIf { it.isNotBlank() } ?: "External Drive"
                } catch (_: Exception) {
                    "External Drive"
                }
                val id = vol.uuid?.takeIf { it.isNotBlank() } ?: dir?.absolutePath ?: label
                result.add(
                    ExternalVolumeInfo(
                        id = id,
                        label = label,
                        directory = dir,
                        isRemovable = true,
                        isPrimary = vol.isPrimary,
                        isMounted = isMounted
                    )
                )
            }
        } catch (_: Exception) {}

        // Fallback: probe /storage for mounted UUID volumes not reported above (e.g. custom ROMs / OTG hubs)
        if (result.isEmpty()) {
            try {
                val storageRoot = File("/storage")
                val entries = storageRoot.listFiles() ?: emptyArray()
                for (entry in entries) {
                    val name = entry.name
                    if (name == "emulated" || name == "self" || name.startsWith(".")) continue
                    if (entry.isDirectory && entry.exists()) {
                        result.add(
                            ExternalVolumeInfo(
                                id = entry.absolutePath,
                                label = "USB / SD ($name)",
                                directory = entry,
                                isRemovable = true,
                                isPrimary = false,
                                isMounted = true
                            )
                        )
                    }
                }
            } catch (_: Exception) {}
        }
        return result
    }

    /**
     * Persists read (and write if allowed) permission for a SAF directory tree (e.g. a pen drive).
     */
    fun persistTreeUri(context: Context, treeUri: Uri): ExternalTreeInfo {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, rwFlags)
        } catch (_: Exception) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_TREE_URIS, emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(treeUri.toString())
        prefs.edit().putStringSet(KEY_TREE_URIS, existing).apply()
        return ExternalTreeInfo(
            uriString = treeUri.toString(),
            label = formatTreeLabel(treeUri)
        )
    }

    fun removeTreeUri(context: Context, uriString: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_TREE_URIS, emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.remove(uriString)
        prefs.edit().putStringSet(KEY_TREE_URIS, existing).apply()
        try {
            val uri = Uri.parse(uriString)
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {}
    }

    fun getPersistedTrees(context: Context): List<ExternalTreeInfo> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getStringSet(KEY_TREE_URIS, emptySet()) ?: emptySet()
        val systemGranted = try {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        } catch (_: Exception) {
            saved
        }
        val merged = (saved + systemGranted).filter { it.isNotBlank() }
        return merged.map { uriStr ->
            ExternalTreeInfo(
                uriString = uriStr,
                label = formatTreeLabel(Uri.parse(uriStr))
            )
        }
    }

    fun formatTreeLabel(treeUri: Uri): String {
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            treeUri.lastPathSegment ?: "External Storage"
        }
        val cleaned = docId
            .replace("primary:", "Internal / ")
            .replace(":", " / ")
            .trim(' ', '/')
        return when {
            cleaned.isBlank() -> "External Drive"
            Regex("^[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}").containsMatchIn(cleaned) -> "USB / SD ($cleaned)"
            else -> cleaned
        }
    }

    data class DiscoveredTreeDocument(
        val uri: Uri,
        val name: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
        val folderLabel: String
    )

    /**
     * Fast cursor-based traversal of a granted SAF tree URI (works for USB OTG pen drives,
     * SD cards, and external cloud/document providers).
     */
    fun scanTreeDocuments(context: Context, treeUri: Uri): List<DiscoveredTreeDocument> {
        val found = mutableListOf<DiscoveredTreeDocument>()
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return emptyList()
        }
        val rootLabel = formatTreeLabel(treeUri)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val queue = ArrayDeque<Triple<String, String, Int>>()
        queue.add(Triple(rootDocId, rootLabel, 0))
        val visited = HashSet<String>()

        while (queue.isNotEmpty() && found.size < MAX_TREE_FILES) {
            val (parentDocId, parentLabel, depth) = queue.removeFirst()
            if (depth > MAX_TREE_DEPTH || !visited.add(parentDocId)) continue

            val childrenUri = try {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            } catch (_: Exception) {
                continue
            }

            try {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && found.size < MAX_TREE_FILES) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                        if (displayName.isBlank() || displayName.startsWith(".")) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val lower = displayName.lowercase()
                            if (lower !in setOf("android", "dcim", "lost.dir", "\$recycle.bin", "system volume information")) {
                                queue.add(Triple(childId, displayName, depth + 1))
                            }
                        } else if (isSupportedDocumentName(displayName)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                            val lastMod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else System.currentTimeMillis()
                            found.add(
                                DiscoveredTreeDocument(
                                    uri = docUri,
                                    name = displayName,
                                    sizeBytes = size.coerceAtLeast(0L),
                                    lastModifiedMs = if (lastMod > 0L) lastMod else System.currentTimeMillis(),
                                    folderLabel = parentLabel
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Skip unreadable folders gracefully
            }
        }
        return found
    }
}
