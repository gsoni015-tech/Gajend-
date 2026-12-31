package com.example.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.data.cache.PdfFastCacheManager
import com.example.data.local.BookmarkEntity
import com.example.data.local.CustomFolderEntity
import com.example.data.local.CustomTagEntity
import com.example.data.local.DocumentFolderLinkEntity
import com.example.data.local.DocumentTagLinkEntity
import com.example.data.local.PdfDao
import com.example.data.local.PdfDatabase
import com.example.data.local.PdfEntity
import com.example.data.local.TrashedPdfEntity
import com.example.util.ExternalStorageHelper
import com.example.util.PermissionUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class DeleteOutcome(
    val removedCount: Int,
    val trashedIds: List<String> = emptyList(),
    val failedTitles: List<String> = emptyList()
)

class PdfRepository(private val context: Context) {
    private val dao: PdfDao = PdfDatabase.getInstance(context).pdfDao()
    private val scanMutex = Mutex()

    val allPdfs: Flow<List<PdfEntity>> = dao.getAllPdfs()
    val favoritePdfs: Flow<List<PdfEntity>> = dao.getFavoritePdfs()
    val recentPdfs: Flow<List<PdfEntity>> = dao.getRecentPdfs()
    val trashedFiles: Flow<List<TrashedPdfEntity>> = dao.getAllTrashedPdfs()
    val trashedCount: Flow<Int> = dao.getTrashedCount()
    val customFolders: Flow<List<CustomFolderEntity>> = dao.getAllCustomFolders()
    val customTags: Flow<List<CustomTagEntity>> = dao.getAllCustomTags()
    val documentFolderLinks: Flow<List<DocumentFolderLinkEntity>> = dao.getAllDocumentFolderLinks()
    val documentTagLinks: Flow<List<DocumentTagLinkEntity>> = dao.getAllDocumentTagLinks()

    private val narayaniDirCanonical: String by lazy {
        canonicalPathSafe(File(context.filesDir, "NarayaniDocuments"))
    }

    private val recycleBinDir: File by lazy {
        File(context.filesDir, ".recycle_bin").apply { mkdirs() }
    }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        // Clean up any old demo files per user request
        cleanupDemoFiles()
        // Auto-purge expired Recycle Bin entries (older than 30 days)
        purgeExpiredTrash()
        // Automatically fetch real documents from device memory
        autoFetchDeviceDocuments()
    }

    private suspend fun cleanupDemoFiles() = withContext(Dispatchers.IO) {
        val demoNames = listOf(
            "Narayani_User_Guide.pdf",
            "Service_Agreement_Sample.pdf",
            "Monthly_Financial_Summary.pdf"
        )
        for (name in demoNames) {
            val file = File(File(context.filesDir, "NarayaniDocuments"), name)
            if (file.exists()) {
                file.delete()
            }
        }
        // Remove demo entities from database
        val allPaths = dao.getAllPaths()
        for (p in allPaths) {
            if (demoNames.any { p.endsWith(it) } || p.contains("Demo Documents")) {
                dao.deletePdf(p)
            }
        }
    }

    private fun canonicalPathSafe(file: File): String {
        return try {
            file.canonicalPath
        } catch (_: Exception) {
            file.absolutePath
        }
    }

    private fun fileSignature(title: String, sizeBytes: Long): String? {
        val clean = title.trim().lowercase()
        return if (clean.isNotEmpty() && sizeBytes > 0L) "$clean|$sizeBytes" else null
    }

    private fun isPrivateStorageImport(entity: PdfEntity): Boolean {
        if (entity.path.startsWith("content://")) return false
        val canonical = canonicalPathSafe(File(entity.path))
        return canonical.startsWith(narayaniDirCanonical) && entity.folderName == "Storage"
    }

    private fun isEntityAccessible(entity: PdfEntity): Boolean {
        return if (entity.path.startsWith("content://")) {
            try {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(entity.path), "r")?.use { true } ?: false
            } catch (_: Exception) {
                false
            }
        } else {
            val f = File(entity.path)
            f.exists() && f.canRead() && f.length() > 0L
        }
    }

    private fun mergeEntityMetadata(preferred: PdfEntity, duplicate: PdfEntity): PdfEntity {
        val mergedFavorite = preferred.isFavorite || duplicate.isFavorite
        val mergedOpened = maxOf(preferred.lastOpenedTimestamp, duplicate.lastOpenedTimestamp)
        val mergedLocked = preferred.isLocked || duplicate.isLocked
        val mergedPassword = when {
            preferred.isLocked && preferred.password.isNotBlank() -> preferred.password
            duplicate.isLocked && duplicate.password.isNotBlank() -> duplicate.password
            else -> preferred.password.ifBlank { duplicate.password }
        }
        val mergedUri = preferred.uriString.ifBlank { duplicate.uriString }
        return preferred.copy(
            uriString = mergedUri,
            isFavorite = mergedFavorite,
            lastOpenedTimestamp = mergedOpened,
            isLocked = mergedLocked,
            password = mergedPassword
        )
    }

    /**
     * Removes duplicate rows in Room caused by canonical path aliases (/sdcard vs /storage/emulated/0),
     * content:// MediaStore rows vs real file paths, or duplicate NarayaniDocuments Storage imports.
     */
    private suspend fun deduplicateDatabaseInternal() {
        val allEntities = dao.getAllPdfsList()
        if (allEntities.size <= 1) return

        val toDeletePaths = linkedSetOf<String>()
        val toUpsert = linkedMapOf<String, PdfEntity>()

        fun entityPriority(e: PdfEntity): Int {
            return when {
                !e.path.startsWith("content://") && !isPrivateStorageImport(e) -> 3
                !e.path.startsWith("content://") -> 2
                else -> 1
            }
        }

        val keptByCanonical = linkedMapOf<String, PdfEntity>()
        val keptByUri = linkedMapOf<String, PdfEntity>()
        val keptBySignature = linkedMapOf<String, PdfEntity>()

        // Process higher-priority entries first so real external paths win over content:// & private copies
        val ordered = allEntities.sortedWith(
            compareByDescending<PdfEntity> { entityPriority(it) }
                .thenByDescending { it.lastOpenedTimestamp }
                .thenByDescending { it.lastModifiedTimestamp }
        )

        for (rawEntity in ordered) {
            val normalizedPath = if (rawEntity.path.startsWith("content://")) {
                rawEntity.path
            } else {
                canonicalPathSafe(File(rawEntity.path))
            }
            val entity = if (normalizedPath != rawEntity.path) {
                toDeletePaths.add(rawEntity.path)
                rawEntity.copy(path = normalizedPath)
            } else {
                rawEntity
            }

            // 1. Exact canonical path duplicate
            val dupByPath = keptByCanonical[entity.path]
            if (dupByPath != null) {
                val merged = mergeEntityMetadata(dupByPath, entity)
                keptByCanonical[dupByPath.path] = merged
                toUpsert[merged.path] = merged
                if (rawEntity.path != dupByPath.path) toDeletePaths.add(rawEntity.path)
                continue
            }

            // 2. Exact content URI duplicate
            val uriKey = entity.uriString.takeIf { it.isNotBlank() }
            val dupByUri = uriKey?.let { keptByUri[it] }
            if (dupByUri != null) {
                val merged = mergeEntityMetadata(dupByUri, entity)
                keptByCanonical[dupByUri.path] = merged
                toUpsert[merged.path] = merged
                toDeletePaths.add(rawEntity.path)
                if (entity.path != dupByUri.path) toDeletePaths.add(entity.path)
                continue
            }

            // 3. Same (title, sizeBytes) when one of the pair is a content:// entry or an imported Storage copy
            val sig = fileSignature(entity.title, entity.sizeBytes)
            val dupBySig = sig?.let { keptBySignature[it] }
            val isRedundantCounterpart = dupBySig != null && (
                entity.path.startsWith("content://") ||
                    dupBySig.path.startsWith("content://") ||
                    isPrivateStorageImport(entity) ||
                    isPrivateStorageImport(dupBySig)
                )
            if (dupBySig != null && isRedundantCounterpart) {
                val merged = mergeEntityMetadata(dupBySig, entity)
                keptByCanonical[dupBySig.path] = merged
                toUpsert[merged.path] = merged
                toDeletePaths.add(rawEntity.path)
                if (entity.path != dupBySig.path) toDeletePaths.add(entity.path)
                if (isPrivateStorageImport(entity)) {
                    try { File(entity.path).delete() } catch (_: Exception) {}
                }
                continue
            }

            // Keep this entity
            keptByCanonical[entity.path] = entity
            if (normalizedPath != rawEntity.path) {
                toUpsert[entity.path] = entity
            }
            if (uriKey != null) keptByUri.putIfAbsent(uriKey, entity)
            if (sig != null) keptBySignature.putIfAbsent(sig, entity)
        }

        if (toDeletePaths.isNotEmpty()) {
            toDeletePaths.chunked(500).forEach { chunk ->
                dao.deletePdfsByPaths(chunk)
            }
        }
        if (toUpsert.isNotEmpty()) {
            dao.insertPdfs(toUpsert.values.toList())
        }
    }

    suspend fun autoFetchDeviceDocuments() = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val currentEntities = dao.getAllPdfsList()
            val existingByPath = HashMap<String, PdfEntity>(currentEntities.size * 2 + 16)
            val existingPaths = HashSet<String>(currentEntities.size * 2 + 16)
            val existingUris = HashSet<String>(currentEntities.size * 2 + 16)
            val existingBySignature = HashMap<String, PdfEntity>(currentEntities.size * 2 + 16)

            for (entity in currentEntities) {
                existingByPath[entity.path] = entity
                existingPaths.add(entity.path)
                if (!entity.path.startsWith("content://")) {
                    val canonical = canonicalPathSafe(File(entity.path))
                    existingPaths.add(canonical)
                    existingByPath.putIfAbsent(canonical, entity)
                }
                if (entity.uriString.isNotBlank()) {
                    existingUris.add(entity.uriString)
                }
                fileSignature(entity.title, entity.sizeBytes)?.let { sig ->
                    existingBySignature.putIfAbsent(sig, entity)
                }
            }

            val pendingNew = LinkedHashMap<String, PdfEntity>()
            val pendingUpdated = LinkedHashMap<String, PdfEntity>()
            val pathsToDelete = linkedSetOf<String>()
            val alreadyDeletedPaths = HashSet<String>()
            val firstWarmCandidates = ArrayList<PdfEntity>(5)
            var didInitialFlush = false

            suspend fun flushDiscoveredBatches(force: Boolean = false) {
                val threshold = if (!didInitialFlush) 20 else 80
                if (!force && pendingNew.size < threshold && pendingUpdated.size < threshold) {
                    return
                }
                if (pathsToDelete.isNotEmpty()) {
                    val deleteCopy = pathsToDelete.toList()
                    alreadyDeletedPaths.addAll(deleteCopy)
                    pathsToDelete.clear()
                    deleteCopy.chunked(500).forEach { chunk ->
                        dao.deletePdfsByPaths(chunk)
                    }
                }
                if (pendingUpdated.isNotEmpty()) {
                    val updatedCopy = pendingUpdated.values.toList()
                    pendingUpdated.clear()
                    dao.insertPdfs(updatedCopy)
                }
                if (pendingNew.isNotEmpty()) {
                    val newCopy = pendingNew.values.toList()
                    pendingNew.clear()
                    dao.insertPdfs(newCopy)
                    didInitialFlush = true
                    if (firstWarmCandidates.size < 5) {
                        for (item in newCopy) {
                            if (firstWarmCandidates.size >= 5) break
                            firstWarmCandidates.add(item)
                        }
                    }
                }
            }

            fun isFileMetadataChanged(existing: PdfEntity, candidate: PdfEntity): Boolean {
                return existing.sizeBytes != candidate.sizeBytes ||
                    kotlin.math.abs(existing.lastModifiedTimestamp - candidate.lastModifiedTimestamp) > 1000L ||
                    existing.fileType != candidate.fileType
            }

            fun registerDiscoveredEntity(candidate: PdfEntity, isExternalFile: Boolean) {
                val sig = fileSignature(candidate.title, candidate.sizeBytes)
                val existingSigMatch = sig?.let { existingBySignature[it] }
                val existingExact = existingByPath[candidate.path]

                if (existingExact != null) {
                    if (isFileMetadataChanged(existingExact, candidate)) {
                        val merged = mergeEntityMetadata(candidate, existingExact).copy(
                            isFavorite = existingExact.isFavorite,
                            lastOpenedTimestamp = existingExact.lastOpenedTimestamp,
                            isLocked = existingExact.isLocked,
                            password = existingExact.password
                        )
                        pendingUpdated[merged.path] = merged
                        PdfFastCacheManager.evictByEntity(context, existingExact)
                    }
                    return
                }

                if (existingPaths.contains(candidate.path) ||
                    (candidate.uriString.isNotBlank() && existingUris.contains(candidate.uriString))
                ) {
                    return
                }

                // Upgrade legacy content:// or redundant NarayaniDocuments Storage copy to the real external path
                if (isExternalFile && existingSigMatch != null &&
                    (existingSigMatch.path.startsWith("content://") || isPrivateStorageImport(existingSigMatch))
                ) {
                    val upgraded = mergeEntityMetadata(candidate, existingSigMatch)
                    pathsToDelete.add(existingSigMatch.path)
                    if (isPrivateStorageImport(existingSigMatch)) {
                        try { File(existingSigMatch.path).delete() } catch (_: Exception) {}
                    }
                    pendingNew.remove(existingSigMatch.path)
                    pendingNew[upgraded.path] = upgraded
                    existingPaths.add(upgraded.path)
                    existingByPath[upgraded.path] = upgraded
                    if (upgraded.uriString.isNotBlank()) existingUris.add(upgraded.uriString)
                    if (sig != null) existingBySignature[sig] = upgraded
                    return
                }

                // Skip adding content:// or NarayaniDocuments Storage duplicate if real external copy already exists
                if (!isExternalFile && existingSigMatch != null) {
                    return
                }

                pendingNew[candidate.path] = candidate
                existingPaths.add(candidate.path)
                existingByPath[candidate.path] = candidate
                if (candidate.uriString.isNotBlank()) existingUris.add(candidate.uriString)
                if (sig != null) existingBySignature.putIfAbsent(sig, candidate)
            }

            // Stage 1 (Instant): Scan app documents and primary user document folders first, then flush immediately
            val extRoot = try { Environment.getExternalStorageDirectory() } catch (_: Exception) { null }
            val canReadExt = PermissionUtils.hasLegacyDirectFileAccess(context) ||
                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                (extRoot != null && extRoot.exists() && extRoot.canRead())

            val priorityRoots = mutableListOf<File>()
            try {
                priorityRoots.add(File(context.filesDir, "NarayaniDocuments"))
                if (canReadExt) {
                    priorityRoots.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
                    priorityRoots.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS))
                    if (extRoot != null) {
                        priorityRoots.add(File(extRoot, "Download"))
                        priorityRoots.add(File(extRoot, "Documents"))
                        priorityRoots.add(File(extRoot, "WhatsApp/Media/WhatsApp Documents"))
                        priorityRoots.add(File(extRoot, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"))
                        priorityRoots.add(File(extRoot, "Telegram/Telegram Documents"))
                    }
                }
            } catch (_: Exception) {}

            val visitedDirs = HashSet<String>()
            for (dir in priorityRoots) {
                scanDirectoryRecursively(
                    dir = dir,
                    currentDepth = 0,
                    maxDepth = 4,
                    visitedDirs = visitedDirs,
                    onFileFound = { entity, isExternal ->
                        registerDiscoveredEntity(entity, isExternalFile = isExternal)
                    }
                )
            }
            flushDiscoveredBatches(force = true)

            // Stage 2 (Fast MediaStore Document Query): Avoid per-row Binder openAssetFileDescriptor IPC
            try {
                val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                } else {
                    MediaStore.Files.getContentUri("external")
                }

                val projection = buildList {
                    add(MediaStore.Files.FileColumns._ID)
                    add(MediaStore.Files.FileColumns.DATA)
                    add(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    add(MediaStore.Files.FileColumns.SIZE)
                    add(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    add(MediaStore.Files.FileColumns.MIME_TYPE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        add(MediaStore.MediaColumns.RELATIVE_PATH)
                    }
                }.toTypedArray()

                val nameColSql = MediaStore.Files.FileColumns.DISPLAY_NAME
                val dataColSql = MediaStore.Files.FileColumns.DATA
                val mimeColSql = MediaStore.Files.FileColumns.MIME_TYPE

                val selection = "(" +
                    "$nameColSql LIKE '%.pdf' OR " +
                    "$nameColSql LIKE '%.docx' OR $nameColSql LIKE '%.doc' OR $nameColSql LIKE '%.rtf' OR " +
                    "$nameColSql LIKE '%.xlsx' OR $nameColSql LIKE '%.xls' OR $nameColSql LIKE '%.csv' OR " +
                    "$nameColSql LIKE '%.pptx' OR $nameColSql LIKE '%.ppt' OR $nameColSql LIKE '%.ppsx' OR $nameColSql LIKE '%.pps' OR " +
                    "$nameColSql LIKE '%.txt' OR $nameColSql LIKE '%.md' OR $nameColSql LIKE '%.log' OR " +
                    "$mimeColSql = 'application/pdf' OR " +
                    "$mimeColSql = 'application/msword' OR " +
                    "$mimeColSql = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' OR " +
                    "$mimeColSql = 'application/rtf' OR $mimeColSql = 'text/rtf' OR " +
                    "$mimeColSql = 'application/vnd.ms-excel' OR " +
                    "$mimeColSql = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' OR " +
                    "$mimeColSql = 'text/csv' OR $mimeColSql = 'application/csv' OR " +
                    "$mimeColSql = 'application/vnd.ms-powerpoint' OR " +
                    "$mimeColSql = 'application/vnd.openxmlformats-officedocument.presentationml.presentation' OR " +
                    "$mimeColSql = 'application/vnd.openxmlformats-officedocument.presentationml.slideshow' OR " +
                    "$mimeColSql = 'text/plain' OR $mimeColSql = 'text/markdown' OR " +
                    "$dataColSql LIKE '%.pdf' OR $dataColSql LIKE '%.docx' OR $dataColSql LIKE '%.doc' OR " +
                    "$dataColSql LIKE '%.xlsx' OR $dataColSql LIKE '%.xls' OR $dataColSql LIKE '%.csv' OR " +
                    "$dataColSql LIKE '%.pptx' OR $dataColSql LIKE '%.ppt' OR " +
                    "$dataColSql LIKE '%.txt' OR $dataColSql LIKE '%.md'" +
                    ")"

                val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

                context.contentResolver.query(
                    collectionUri,
                    projection,
                    selection,
                    null,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                    val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                    val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                    val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else -1

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val filePath = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                        val displayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val cursorSize = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        val modified = if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L
                        val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null

                        val file = if (filePath.isNotBlank()) File(filePath) else null
                        val hasRealReadableFile = file != null && file.exists() && file.canRead()
                        val sizeBytes = when {
                            cursorSize > 0L -> cursorSize
                            hasRealReadableFile -> file!!.length()
                            else -> 0L
                        }
                        if (!hasRealReadableFile && sizeBytes <= 0L) continue

                        var resolvedTitle = displayName ?: file?.name ?: "Document_$id"
                        if (resolvedTitle.startsWith(".")) continue
                        if (!hasKnownDocumentExtension(resolvedTitle)) {
                            extensionFromMimeType(mimeType)?.let { ext -> resolvedTitle += ext }
                        }
                        if (!hasKnownDocumentExtension(resolvedTitle)) continue

                        val contentUri = ContentUris.withAppendedId(collectionUri, id)
                        val effectivePath = if (hasRealReadableFile) {
                            canonicalPathSafe(file!!)
                        } else {
                            contentUri.toString()
                        }
                        val folderFromRel = relPath
                            ?.trimEnd('/')
                            ?.substringAfterLast('/')
                            ?.takeIf { it.isNotBlank() }
                        val folderName = file?.parentFile?.name ?: folderFromRel ?: "Storage"

                        val entity = PdfEntity(
                            path = effectivePath,
                            title = resolvedTitle,
                            uriString = contentUri.toString(),
                            sizeBytes = if (sizeBytes > 0) sizeBytes else 1024L,
                            lastModifiedTimestamp = if (modified > 0) modified else (file?.lastModified() ?: System.currentTimeMillis()),
                            folderName = folderName
                        )
                        registerDiscoveredEntity(entity, isExternalFile = hasRealReadableFile)
                        if (pendingNew.size >= 50) {
                            flushDiscoveredBatches(force = false)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            flushDiscoveredBatches(force = true)

            // Stage 3: Remaining shared storage subdirectories (skipping DCIM/media folders)
            if (canReadExt && extRoot != null) {
                scanDirectoryRecursively(
                    dir = extRoot,
                    currentDepth = 0,
                    maxDepth = 4,
                    visitedDirs = visitedDirs,
                    onFileFound = { entity, isExternal ->
                        registerDiscoveredEntity(entity, isExternalFile = isExternal)
                    }
                )
                flushDiscoveredBatches(force = true)
            }

            // Stage 3b: Mounted removable storage volumes (USB OTG pen drives, microSD cards)
            val removableVolumes = ExternalStorageHelper.getMountedRemovableVolumes(context)
            for (vol in removableVolumes) {
                val volDir = vol.directory
                if (vol.isMounted && volDir != null && volDir.exists() && volDir.canRead()) {
                    scanDirectoryRecursively(
                        dir = volDir,
                        currentDepth = 0,
                        maxDepth = 5,
                        visitedDirs = visitedDirs,
                        onFileFound = { entity, isExternal ->
                            registerDiscoveredEntity(
                                entity.copy(folderName = vol.label.ifBlank { entity.folderName }),
                                isExternalFile = isExternal
                            )
                        }
                    )
                }
            }
            flushDiscoveredBatches(force = true)

            // Stage 3c: Persisted SAF folder trees (pen drives / external folders granted via system picker)
            val persistedTrees = ExternalStorageHelper.getPersistedTrees(context)
            for (tree in persistedTrees) {
                val docs = ExternalStorageHelper.scanTreeDocuments(context, Uri.parse(tree.uriString))
                for (doc in docs) {
                    val uriStr = doc.uri.toString()
                    val entity = PdfEntity(
                        path = uriStr,
                        title = doc.name,
                        uriString = uriStr,
                        sizeBytes = doc.sizeBytes,
                        lastModifiedTimestamp = doc.lastModifiedMs,
                        folderName = doc.folderLabel.ifBlank { tree.label }
                    )
                    registerDiscoveredEntity(entity, isExternalFile = true)
                    if (pendingNew.size >= 50) {
                        flushDiscoveredBatches(force = false)
                    }
                }
            }
            flushDiscoveredBatches(force = true)

            // Stage 4: Background deduplication, deleted-file pruning, and cache warm-up
            deduplicateDatabaseInternal()

            val hasMediaStoreReadAccess = PermissionUtils.hasStoragePermission(context)
            val hasDirectFs = PermissionUtils.hasLegacyDirectFileAccess(context)
            val appFilesCanonical = canonicalPathSafe(context.filesDir)
            val appCacheCanonical = canonicalPathSafe(context.cacheDir)
            val missingPaths = mutableListOf<String>()

            for (existing in currentEntities) {
                if (existing.path in alreadyDeletedPaths || existing.path in pathsToDelete) continue
                // Preserve SAF external/pen-drive entries even while the USB drive is temporarily unplugged
                if (existing.path.startsWith("content://") && !existing.path.startsWith("content://media/")) {
                    continue
                }
                val canVerify = if (existing.path.startsWith("content://")) {
                    hasMediaStoreReadAccess
                } else {
                    val canonical = canonicalPathSafe(File(existing.path))
                    canonical.startsWith(appFilesCanonical) ||
                        canonical.startsWith(appCacheCanonical) ||
                        hasDirectFs ||
                        (File(existing.path).parentFile?.let { it.exists() && it.canRead() } == true)
                }
                if (canVerify && !isEntityAccessible(existing)) {
                    missingPaths.add(existing.path)
                    PdfFastCacheManager.evictByEntity(context, existing)
                }
            }

            if (missingPaths.isNotEmpty()) {
                missingPaths.chunked(500).forEach { chunk ->
                    dao.deletePdfsByPaths(chunk)
                }
            }

            firstWarmCandidates.forEach { entity ->
                PdfFastCacheManager.warmCacheAsync(context, entity)
            }
        }
    }

    private fun scanDirectoryRecursively(
        dir: File,
        currentDepth: Int,
        maxDepth: Int,
        visitedDirs: HashSet<String>,
        onFileFound: (PdfEntity, Boolean) -> Unit
    ) {
        if (!dir.exists() || !dir.isDirectory || currentDepth > maxDepth) return
        val dirCanonical = canonicalPathSafe(dir)
        if (!visitedDirs.add(dirCanonical)) return

        val files = dir.listFiles() ?: return
        val isNarayaniDir = dirCanonical.startsWith(narayaniDirCanonical)

        for (f in files) {
            val name = f.name
            if (name.startsWith(".")) continue
            if (f.isDirectory) {
                val lowerName = name.lowercase()
                if (lowerName == "android" && currentDepth == 0) {
                    val waDocs = File(f, "media/com.whatsapp/WhatsApp/Media/WhatsApp Documents")
                    if (waDocs.exists()) {
                        scanDirectoryRecursively(waDocs, currentDepth + 1, maxDepth, visitedDirs, onFileFound)
                    }
                    continue
                }
                if (lowerName in SKIPPED_MEDIA_AND_SYSTEM_DIRS) continue
                scanDirectoryRecursively(f, currentDepth + 1, maxDepth, visitedDirs, onFileFound)
            } else if (f.isFile && f.length() > 0 && hasKnownDocumentExtension(name)) {
                val fCanonical = canonicalPathSafe(f)
                val entity = PdfEntity(
                    path = fCanonical,
                    title = name,
                    uriString = Uri.fromFile(f).toString(),
                    sizeBytes = f.length(),
                    lastModifiedTimestamp = f.lastModified(),
                    folderName = dir.name
                )
                onFileFound(entity, !isNarayaniDir)
            }
        }
    }

    private companion object {
        const val TRASH_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

        val SKIPPED_MEDIA_AND_SYSTEM_DIRS = setOf(
            "dcim",
            "pictures",
            "movies",
            "music",
            "alarms",
            "notifications",
            "ringtones",
            "podcasts",
            "audiobooks",
            "thumbnails",
            "cache",
            "temp",
            "tmp",
            "lost.dir",
            "whatsapp images",
            "whatsapp video",
            "whatsapp audio",
            "whatsapp voice notes",
            "whatsapp video notes",
            "whatsapp stickers",
            "whatsapp animated gifs",
            "whatsapp profile photos",
            "telegram images",
            "telegram video",
            "telegram audio"
        )
    }

    private fun resolveRealFilePathFromUri(uri: Uri): String? {
        try {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val f = uri.path?.let { File(it) }
                if (f != null && f.exists() && f.canRead()) {
                    return canonicalPathSafe(f)
                }
            }
            if (uri.scheme.equals("content", ignoreCase = true)) {
                if (uri.authority == "com.android.externalstorage.documents" && DocumentsContract.isDocumentUri(context, uri)) {
                    val docId = DocumentsContract.getDocumentId(uri)
                    if (docId.startsWith("primary:", ignoreCase = true)) {
                        val rel = docId.substringAfter(":")
                        val candidate = File(Environment.getExternalStorageDirectory(), rel)
                        if (candidate.exists() && candidate.canRead()) {
                            return canonicalPathSafe(candidate)
                        }
                    }
                }
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DATA),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (dataCol >= 0 && cursor.moveToFirst()) {
                        val path = cursor.getString(dataCol)
                        if (!path.isNullOrBlank()) {
                            val f = File(path)
                            if (f.exists() && f.canRead()) {
                                return canonicalPathSafe(f)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private fun hasKnownDocumentExtension(name: String): Boolean {
        return ExternalStorageHelper.isSupportedDocumentName(name)
    }

    /**
     * Scans a newly authorized SAF directory tree (e.g., USB OTG pen drive) and inserts
     * discovered documents into Room immediately. Returns the count of indexed documents.
     */
    suspend fun scanAndImportExternalTree(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        val treeInfo = ExternalStorageHelper.persistTreeUri(context, treeUri)
        val discovered = ExternalStorageHelper.scanTreeDocuments(context, treeUri)
        if (discovered.isEmpty()) return@withContext 0
        val existingByPath = dao.getAllPdfsList().associateBy { it.path }
        val toInsert = discovered.map { doc ->
            val uriStr = doc.uri.toString()
            val prev = existingByPath[uriStr]
            if (prev != null) {
                prev.copy(
                    title = doc.name,
                    sizeBytes = doc.sizeBytes,
                    lastModifiedTimestamp = doc.lastModifiedMs,
                    folderName = doc.folderLabel.ifBlank { treeInfo.label }
                )
            } else {
                PdfEntity(
                    path = uriStr,
                    title = doc.name,
                    uriString = uriStr,
                    sizeBytes = doc.sizeBytes,
                    lastModifiedTimestamp = doc.lastModifiedMs,
                    folderName = doc.folderLabel.ifBlank { treeInfo.label }
                )
            }
        }
        toInsert.chunked(200).forEach { chunk ->
            dao.insertPdfs(chunk)
        }
        toInsert.size
    }

    suspend fun removeExternalTreeAndEntries(uriString: String) = withContext(Dispatchers.IO) {
        ExternalStorageHelper.removeTreeUri(context, uriString)
        val all = dao.getAllPdfsList()
        val treePrefix = try {
            val id = DocumentsContract.getTreeDocumentId(Uri.parse(uriString))
            "tree/${Uri.encode(id)}"
        } catch (_: Exception) {
            uriString
        }
        val toRemove = all.filter {
            it.path.startsWith("content://") &&
                (it.path.contains(treePrefix, ignoreCase = true) || it.path.startsWith(uriString))
        }.map { it.path }
        if (toRemove.isNotEmpty()) {
            toRemove.chunked(200).forEach { dao.deletePdfsByPaths(it) }
        }
    }

    private fun extensionFromMimeType(mimeType: String?): String? {
        val mime = mimeType?.trim()?.lowercase() ?: return null
        return when {
            mime == "application/pdf" || mime == "application/x-pdf" ||
                mime == "application/acrobat" || mime == "applications/vnd.pdf" ||
                mime == "text/pdf" || mime == "text/x-pdf" -> ".pdf"
            mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> ".docx"
            mime == "application/msword" || mime == "application/vnd.ms-word" -> ".doc"
            mime == "application/rtf" || mime == "text/rtf" -> ".rtf"
            mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ||
                mime == "application/vnd.ms-excel.sheet.macroenabled.12" -> ".xlsx"
            mime == "application/vnd.ms-excel" || mime == "application/msexcel" -> ".xls"
            mime == "text/csv" || mime == "text/comma-separated-values" ||
                mime == "application/csv" -> ".csv"
            mime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> ".pptx"
            mime == "application/vnd.openxmlformats-officedocument.presentationml.slideshow" -> ".ppsx"
            mime == "application/vnd.ms-powerpoint" -> ".ppt"
            mime == "text/markdown" || mime == "text/x-markdown" -> ".md"
            mime == "text/plain" -> ".txt"
            else -> null
        }
    }

    private fun detectExtensionFromFileContent(file: File): String? {
        try {
            val header = ByteArray(8)
            val read = java.io.FileInputStream(file).use { it.read(header) }
            if (read >= 4 &&
                header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
            ) {
                return ".pdf"
            }
            if (read >= 4 &&
                header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
            ) {
                java.util.zip.ZipFile(file).use { zip ->
                    if (zip.getEntry("word/document.xml") != null) return ".docx"
                    if (zip.getEntry("xl/workbook.xml") != null) return ".xlsx"
                    if (zip.getEntry("ppt/presentation.xml") != null) return ".pptx"
                }
            }
            if (read >= 4 &&
                header[0] == 0xD0.toByte() && header[1] == 0xCF.toByte() &&
                header[2] == 0x11.toByte() && header[3] == 0xE0.toByte()
            ) {
                val sample = ByteArray(minOf(file.length(), 65536L).toInt())
                java.io.FileInputStream(file).use { it.read(sample) }
                val textUtf16 = String(sample, Charsets.UTF_16LE)
                return when {
                    textUtf16.contains("Workbook") || textUtf16.contains("Worksheet") -> ".xls"
                    textUtf16.contains("PowerPoint Document") -> ".ppt"
                    else -> ".doc"
                }
            }
        } catch (_: Exception) {}
        return null
    }

    suspend fun importPdfFromUri(uri: Uri, hintMimeType: String? = null): PdfEntity? = withContext(Dispatchers.IO) {
        try {
            if (uri.scheme.equals("content", ignoreCase = true)) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Transient ACTION_VIEW / ACTION_SEND grants may not support persistable permission
                }
            }
            val allExisting = dao.getAllPdfsList()
            val uriStr = uri.toString()

            // 1. Return existing entity immediately if exact URI is already in DB
            val existingByUri = allExisting.firstOrNull {
                it.uriString == uriStr || it.path == uriStr
            }
            if (existingByUri != null && isEntityAccessible(existingByUri)) {
                return@withContext existingByUri
            }

            // 2. Resolve direct filesystem path without duplicating into NarayaniDocuments
            val resolvedPath = resolveRealFilePathFromUri(uri)
            if (resolvedPath != null) {
                val existingByPath = allExisting.firstOrNull {
                    it.path == resolvedPath ||
                        (!it.path.startsWith("content://") && canonicalPathSafe(File(it.path)) == resolvedPath)
                }
                if (existingByPath != null) {
                    return@withContext existingByPath
                }

                val resolvedFile = File(resolvedPath)
                val entity = PdfEntity(
                    path = resolvedPath,
                    title = resolvedFile.name,
                    uriString = uriStr,
                    sizeBytes = resolvedFile.length(),
                    lastModifiedTimestamp = resolvedFile.lastModified(),
                    folderName = resolvedFile.parentFile?.name ?: "Storage"
                )
                dao.insertPdf(entity)
                return@withContext entity
            }

            // 3. Query display name & size from ContentResolver safely (providers vary in supported columns)
            var fileName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() } }
                ?: "Document_${System.currentTimeMillis()}"
            var uriSize = -1L
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                        if (nameIndex != -1) {
                            cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                        }
                        if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                            uriSize = cursor.getLong(sizeIndex)
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore provider-specific query restrictions and proceed via openInputStream
            }

            if (!hasKnownDocumentExtension(fileName)) {
                val resolvedMime = hintMimeType ?: try {
                    context.contentResolver.getType(uri)
                } catch (_: Exception) {
                    null
                }
                extensionFromMimeType(resolvedMime)?.let { ext ->
                    fileName += ext
                }
            }

            // 4. Match existing DB entity by (title, sizeBytes) so opening an existing document never creates a duplicate
            val sig = fileSignature(fileName, uriSize)
            if (sig != null) {
                val existingBySig = allExisting.firstOrNull {
                    fileSignature(it.title, it.sizeBytes) == sig && isEntityAccessible(it)
                }
                if (existingBySig != null) {
                    return@withContext existingBySig
                }
            }

            // 5. Copy opaque content:// stream into NarayaniDocuments only when no existing match was found
            val destDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            var destFile = File(destDir, safeName)
            var destCanonical = canonicalPathSafe(destFile)

            val existingAtDest = dao.getPdfByPath(destCanonical)
            if (existingAtDest != null && destFile.exists() && uriSize > 0L && destFile.length() == uriSize) {
                return@withContext existingAtDest
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            if (!hasKnownDocumentExtension(destFile.name)) {
                val sniffedExt = detectExtensionFromFileContent(destFile)
                if (sniffedExt != null) {
                    val renamedFile = File(destDir, "${destFile.name}$sniffedExt")
                    if (destFile.renameTo(renamedFile)) {
                        destFile = renamedFile
                        destCanonical = canonicalPathSafe(destFile)
                    }
                }
            }

            val copiedSig = fileSignature(destFile.name, destFile.length())
            if (copiedSig != null) {
                val existingAfterCopy = allExisting.firstOrNull {
                    fileSignature(it.title, it.sizeBytes) == copiedSig &&
                        it.path != destCanonical &&
                        isEntityAccessible(it)
                }
                if (existingAfterCopy != null) {
                    try { destFile.delete() } catch (_: Exception) {}
                    return@withContext existingAfterCopy
                }
            }

            PdfFastCacheManager.evictByPath(context, destCanonical)
            val preserved = dao.getPdfByPath(destCanonical)
            val entity = PdfEntity(
                path = destCanonical,
                title = destFile.name,
                uriString = Uri.fromFile(destFile).toString(),
                sizeBytes = destFile.length(),
                lastModifiedTimestamp = destFile.lastModified(),
                lastOpenedTimestamp = preserved?.lastOpenedTimestamp ?: 0L,
                isFavorite = preserved?.isFavorite ?: false,
                isLocked = preserved?.isLocked ?: false,
                password = preserved?.password ?: "",
                folderName = "Storage"
            )
            dao.insertPdf(entity)
            PdfFastCacheManager.warmCacheAsync(context, entity)
            entity
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun addCreatedPdf(file: File, folderName: String = "Created"): PdfEntity = withContext(Dispatchers.IO) {
        val canonical = canonicalPathSafe(file)
        val entity = PdfEntity(
            path = canonical,
            title = file.name,
            uriString = Uri.fromFile(file).toString(),
            sizeBytes = file.length(),
            lastModifiedTimestamp = file.lastModified(),
            folderName = folderName
        )
        dao.insertPdf(entity)
        PdfFastCacheManager.warmCacheAsync(context, entity)
        entity
    }

    suspend fun recordOpened(path: String) = withContext(Dispatchers.IO) {
        dao.updateLastOpened(path, System.currentTimeMillis())
        dao.getPdfByPath(path)?.let { entity ->
            PdfFastCacheManager.warmCacheAsync(context, entity)
        }
    }

    suspend fun removeFromRecent(path: String) = withContext(Dispatchers.IO) {
        dao.updateLastOpened(path, 0L)
    }

    suspend fun clearRecentHistory() = withContext(Dispatchers.IO) {
        dao.clearAllRecentHistory()
    }

    suspend fun toggleFavorite(path: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        dao.updateFavorite(path, isFavorite)
    }

    suspend fun setLock(path: String, isLocked: Boolean, pin: String) = withContext(Dispatchers.IO) {
        dao.updateLock(path, isLocked, pin)
    }

    suspend fun movePdfToTrash(path: String): String? = withContext(Dispatchers.IO) {
        movePdfsToTrashWithOutcome(listOf(path)).trashedIds.firstOrNull()
    }

    suspend fun movePdfsToTrash(paths: List<String>): List<String> = withContext(Dispatchers.IO) {
        movePdfsToTrashWithOutcome(paths).trashedIds
    }

    suspend fun movePdfsToTrashWithOutcome(paths: List<String>): DeleteOutcome = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext DeleteOutcome(0)
        val allByPath = dao.getAllPdfsList().associateBy { it.path }
        val now = System.currentTimeMillis()
        val createdTrashIds = mutableListOf<String>()
        val deletedFromLibrary = mutableListOf<String>()
        val failedTitles = mutableListOf<String>()

        recycleBinDir.mkdirs()

        for (path in paths.distinct()) {
            val existing = allByPath[path] ?: dao.getPdfByPath(path) ?: continue
            val isMissingOnDisk = !path.startsWith("content://") && !File(path).exists()
            if (isMissingOnDisk) {
                deletedFromLibrary.add(path)
                continue
            }

            val trashId = UUID.randomUUID().toString()
            val safeName = existing.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "document.pdf" }
            val destFile = File(recycleBinDir, "${trashId}_$safeName")

            val copied = copySourceToFile(path, existing.uriString, destFile)

            if (copied && destFile.exists()) {
                val trashed = TrashedPdfEntity(
                    trashId = trashId,
                    originalPath = existing.path,
                    originalUriString = existing.uriString,
                    trashFilePath = destFile.absolutePath,
                    title = existing.title,
                    sizeBytes = destFile.length().coerceAtLeast(existing.sizeBytes),
                    lastModifiedTimestamp = existing.lastModifiedTimestamp,
                    lastOpenedTimestamp = existing.lastOpenedTimestamp,
                    isFavorite = existing.isFavorite,
                    pageCount = existing.pageCount,
                    isLocked = existing.isLocked,
                    password = existing.password,
                    folderName = existing.folderName,
                    fileType = existing.fileType,
                    deletedAtTimestamp = now,
                    expiresAtTimestamp = now + TRASH_RETENTION_MS
                )
                dao.insertTrashedPdf(trashed)
                val removedOriginal = deletePhysicalFileSmart(path, existing.uriString)
                if (removedOriginal) {
                    createdTrashIds.add(trashId)
                    deletedFromLibrary.add(path)
                } else {
                    // Roll back the private backup if the original file is strictly protected by Android
                    try { if (destFile.exists()) destFile.delete() } catch (_: Exception) {}
                    dao.deleteTrashedById(trashId)
                    failedTitles.add(existing.title)
                }
            } else {
                try { if (destFile.exists()) destFile.delete() } catch (_: Exception) {}
                // If original cannot be backed up into Trash (e.g. expired content URI), try deleting directly only if already missing
                failedTitles.add(existing.title)
            }
        }

        cleanupDeletedLibraryRows(deletedFromLibrary, allByPath)
        DeleteOutcome(
            removedCount = deletedFromLibrary.size,
            trashedIds = createdTrashIds,
            failedTitles = failedTitles
        )
    }

    suspend fun permanentlyDeletePdfs(paths: List<String>): DeleteOutcome = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext DeleteOutcome(0)
        val allByPath = dao.getAllPdfsList().associateBy { it.path }
        val deletedFromLibrary = mutableListOf<String>()
        val failedTitles = mutableListOf<String>()

        for (path in paths.distinct()) {
            val existing = allByPath[path] ?: dao.getPdfByPath(path)
            val title = existing?.title ?: File(path).name
            val uriString = existing?.uriString
            val removed = deletePhysicalFileSmart(path, uriString)
            if (removed) {
                deletedFromLibrary.add(path)
            } else {
                // If it's a stale content:// entry whose stream can no longer be read, remove stale index row
                val isUnreadableContentUri = path.startsWith("content://") && !canOpenContentUri(path)
                if (isUnreadableContentUri) {
                    deletedFromLibrary.add(path)
                } else {
                    failedTitles.add(title)
                }
            }
        }

        cleanupDeletedLibraryRows(deletedFromLibrary, allByPath)
        DeleteOutcome(
            removedCount = deletedFromLibrary.size,
            trashedIds = emptyList(),
            failedTitles = failedTitles
        )
    }

    private suspend fun cleanupDeletedLibraryRows(
        deletedPaths: List<String>,
        allByPath: Map<String, PdfEntity>
    ) {
        if (deletedPaths.isEmpty()) return
        deletedPaths.chunked(500).forEach { chunk ->
            dao.deletePdfsByPaths(chunk)
        }
        val ftsRepo = com.example.data.local.DocumentFtsSearchRepository(context)
        deletedPaths.forEach { p ->
            try {
                dao.deleteDocumentFolderLink(p)
                dao.deleteAllTagLinksForDocument(p)
                ftsRepo.deleteDocumentIndex(p)
            } catch (_: Exception) {}
            val entity = allByPath[p]
            PdfFastCacheManager.evictByPath(
                context = context,
                path = p,
                title = entity?.title.orEmpty(),
                sizeBytes = entity?.sizeBytes ?: 0L
            )
        }
    }

    private fun copySourceToFile(path: String, uriString: String?, destFile: File): Boolean {
        return try {
            when {
                path.startsWith("content://") -> {
                    context.contentResolver.openInputStream(Uri.parse(path))?.use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                        true
                    } ?: false
                }
                else -> {
                    val srcFile = File(path)
                    if (srcFile.exists() && srcFile.canRead()) {
                        srcFile.inputStream().use { input ->
                            FileOutputStream(destFile).use { output -> input.copyTo(output) }
                        }
                        true
                    } else if (!uriString.isNullOrBlank() && uriString.startsWith("content://")) {
                        context.contentResolver.openInputStream(Uri.parse(uriString))?.use { input ->
                            FileOutputStream(destFile).use { output -> input.copyTo(output) }
                            true
                        } ?: false
                    } else {
                        false
                    }
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun canOpenContentUri(uriString: String): Boolean {
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun uniqueDestinationFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists() && counter < 500) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    suspend fun restoreFromTrash(trashId: String): PdfEntity? = withContext(Dispatchers.IO) {
        val trashed = dao.getTrashedById(trashId) ?: return@withContext null
        val backupFile = File(trashed.trashFilePath)
        if (!backupFile.exists()) {
            dao.deleteTrashedById(trashId)
            return@withContext null
        }

        val targetFile: File? = try {
            val originalFile = if (!trashed.originalPath.startsWith("content://")) {
                File(trashed.originalPath)
            } else {
                null
            }
            val preferredDir = originalFile?.parentFile?.takeIf { it.exists() || it.mkdirs() }
            if (preferredDir != null && preferredDir.canWrite()) {
                val dest = uniqueDestinationFile(preferredDir, trashed.title)
                backupFile.inputStream().use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                dest
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } ?: try {
            // Scoped storage fallback: restore safely into app NarayaniDocuments folder
            val fallbackDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val dest = uniqueDestinationFile(fallbackDir, trashed.title)
            backupFile.inputStream().use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            dest
        } catch (_: Exception) {
            null
        }

        if (targetFile == null || !targetFile.exists()) return@withContext null

        val canonical = canonicalPathSafe(targetFile)
        val restored = PdfEntity(
            path = canonical,
            title = targetFile.name,
            uriString = Uri.fromFile(targetFile).toString(),
            sizeBytes = targetFile.length(),
            lastModifiedTimestamp = trashed.lastModifiedTimestamp.coerceAtLeast(targetFile.lastModified()),
            lastOpenedTimestamp = trashed.lastOpenedTimestamp,
            isFavorite = trashed.isFavorite,
            pageCount = trashed.pageCount,
            isLocked = trashed.isLocked,
            password = trashed.password,
            folderName = if (targetFile.parentFile?.name == "NarayaniDocuments") "Restored" else trashed.folderName,
            fileType = trashed.fileType
        )
        dao.insertPdf(restored)
        dao.deleteTrashedById(trashId)
        try { backupFile.delete() } catch (_: Exception) {}
        PdfFastCacheManager.warmCacheAsync(context, restored)
        restored
    }

    suspend fun restoreBatchFromTrash(trashIds: List<String>): Int = withContext(Dispatchers.IO) {
        var count = 0
        for (id in trashIds) {
            if (restoreFromTrash(id) != null) count++
        }
        count
    }

    suspend fun permanentlyDeleteFromTrash(trashId: String) = withContext(Dispatchers.IO) {
        val trashed = dao.getTrashedById(trashId)
        if (trashed != null) {
            try { File(trashed.trashFilePath).delete() } catch (_: Exception) {}
        }
        dao.deleteTrashedById(trashId)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val all = dao.getAllTrashedList()
        all.forEach { item ->
            try { File(item.trashFilePath).delete() } catch (_: Exception) {}
        }
        dao.clearAllTrashed()
    }

    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val expired = dao.getExpiredTrashed(nowMs)
        if (expired.isEmpty()) return@withContext
        expired.forEach { item ->
            try { File(item.trashFilePath).delete() } catch (_: Exception) {}
        }
        dao.deleteExpiredTrashed(nowMs)
    }

    suspend fun deletePdf(path: String) = withContext(Dispatchers.IO) {
        movePdfToTrash(path)
    }

    suspend fun deletePdfs(paths: List<String>) = withContext(Dispatchers.IO) {
        movePdfsToTrash(paths)
    }

    private fun deletePhysicalFileSmart(path: String, uriString: String?): Boolean {
        if (path.startsWith("content://")) {
            val uri = Uri.parse(path)
            return try {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    if (DocumentsContract.deleteDocument(context.contentResolver, uri)) return true
                }
                context.contentResolver.delete(uri, null, null) > 0
            } catch (_: Exception) {
                false
            }
        }

        val file = File(path)
        if (!file.exists()) {
            // Also remove any lingering MediaStore index row
            tryDeleteViaMediaStore(path)
            return true
        }

        // Strategy 1: Direct File.delete()
        try {
            if (file.delete() || !file.exists()) {
                tryDeleteViaMediaStore(path)
                return true
            }
        } catch (_: Exception) {}

        // Strategy 2: Delete via stored content:// URI if present
        if (!uriString.isNullOrBlank() && uriString.startsWith("content://")) {
            try {
                val uri = Uri.parse(uriString)
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    if (DocumentsContract.deleteDocument(context.contentResolver, uri) || !file.exists()) {
                        return true
                    }
                }
                if (context.contentResolver.delete(uri, null, null) > 0 || !file.exists()) {
                    return true
                }
            } catch (_: Exception) {}
        }

        // Strategy 3: Query MediaStore by exact DATA path and delete through ContentResolver
        if (tryDeleteViaMediaStore(path) || !file.exists()) {
            return true
        }

        return !file.exists()
    }

    private fun tryDeleteViaMediaStore(absolutePath: String): Boolean {
        return try {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val projection = arrayOf(MediaStore.Files.FileColumns._ID)
            val selection = "${MediaStore.Files.FileColumns.DATA} = ?"
            context.contentResolver.query(collection, projection, selection, arrayOf(absolutePath), null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID))
                    val itemUri = ContentUris.withAppendedId(collection, id)
                    return context.contentResolver.delete(itemUri, null, null) > 0
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun renamePdf(oldPath: String, newName: String): String = withContext(Dispatchers.IO) {
        val oldFile = File(oldPath)
        val ext = oldFile.extension
        val cleanName = if (newName.endsWith(".$ext", true)) newName else "$newName.$ext"
        val newFile = File(oldFile.parentFile, cleanName)

        if (oldFile.exists()) {
            oldFile.renameTo(newFile)
        }

        val newUri = Uri.fromFile(newFile).toString()
        dao.renamePdf(oldPath, newFile.absolutePath, cleanName, newUri)
        dao.migrateFolderLinkPath(oldPath, newFile.absolutePath)
        dao.migrateTagLinkPath(oldPath, newFile.absolutePath)
        PdfFastCacheManager.evictByPath(context, oldPath)
        dao.getPdfByPath(newFile.absolutePath)?.let { renamed ->
            PdfFastCacheManager.warmCacheAsync(context, renamed)
        }
        newFile.absolutePath
    }

    suspend fun getPdfByPath(path: String): PdfEntity? = withContext(Dispatchers.IO) {
        dao.getPdfByPath(path)
    }

    val allBookmarks: Flow<List<BookmarkEntity>> = dao.getAllBookmarks()

    fun getBookmarksForPdf(path: String): Flow<List<BookmarkEntity>> = dao.getBookmarksForPdf(path)

    suspend fun toggleBookmark(path: String, page: Int, title: String): Boolean = withContext(Dispatchers.IO) {
        if (dao.isBookmarked(path, page)) {
            dao.deleteBookmark(path, page)
            false
        } else {
            val cleanTitle = title.trim().ifBlank { "Page $page" }
            dao.insertBookmark(BookmarkEntity(pdfPath = path, pageNumber = page, title = cleanTitle))
            true
        }
    }

    suspend fun saveOrUpdateBookmark(path: String, page: Int, title: String) = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "Page $page" }
        val existing = dao.getBookmark(path, page)
        if (existing != null) {
            dao.updateBookmarkTitle(path, page, cleanTitle)
        } else {
            dao.insertBookmark(BookmarkEntity(pdfPath = path, pageNumber = page, title = cleanTitle))
        }
    }

    suspend fun removeBookmark(path: String, page: Int) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(path, page)
    }

    suspend fun isBookmarked(path: String, page: Int): Boolean = withContext(Dispatchers.IO) {
        dao.isBookmarked(path, page)
    }

    // Custom Folders (virtual grouping — never moves physical files)
    suspend fun createFolder(name: String, colorHex: Long): CustomFolderEntity? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        val folder = CustomFolderEntity(
            id = "folder_${UUID.randomUUID()}",
            name = clean,
            colorHex = colorHex,
            createdAt = System.currentTimeMillis()
        )
        dao.upsertCustomFolder(folder)
        folder
    }

    suspend fun updateFolder(folderId: String, name: String, colorHex: Long) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext
        dao.updateCustomFolder(folderId, clean, colorHex)
    }

    suspend fun deleteFolder(folderId: String) = withContext(Dispatchers.IO) {
        dao.deleteFolderLinksByFolderId(folderId)
        dao.deleteCustomFolderById(folderId)
    }

    suspend fun setDocumentFolder(documentPath: String, folderId: String?) = withContext(Dispatchers.IO) {
        if (folderId.isNullOrBlank()) {
            dao.deleteDocumentFolderLink(documentPath)
        } else {
            dao.upsertDocumentFolderLink(DocumentFolderLinkEntity(documentPath, folderId))
        }
    }

    suspend fun setDocumentsFolder(documentPaths: Collection<String>, folderId: String?) = withContext(Dispatchers.IO) {
        for (path in documentPaths) {
            if (folderId.isNullOrBlank()) {
                dao.deleteDocumentFolderLink(path)
            } else {
                dao.upsertDocumentFolderLink(DocumentFolderLinkEntity(path, folderId))
            }
        }
    }

    /**
     * Creates real duplicate copies of the selected files, indexes them in the library,
     * and assigns each copy to [targetFolderId] while leaving the originals untouched.
     */
    suspend fun copyDocumentsToFolder(
        documentPaths: Collection<String>,
        targetFolderId: String?,
        targetFolderName: String? = null
    ): Int = withContext(Dispatchers.IO) {
        if (documentPaths.isEmpty()) return@withContext 0
        val allByPath = dao.getAllPdfsList().associateBy { it.path }
        val safeFolderDirName = targetFolderName
            ?.trim()
            ?.replace(Regex("[^a-zA-Z0-9 _-]"), "_")
            ?.ifBlank { "Copied" }
            ?: "Copied"
        val fallbackBaseDir = File(context.filesDir, "NarayaniDocuments/$safeFolderDirName")
        var copiedCount = 0

        for (path in documentPaths.distinct()) {
            val existing = allByPath[path] ?: dao.getPdfByPath(path) ?: continue
            val preferredDir = if (!path.startsWith("content://")) {
                File(path).parentFile?.takeIf { it.exists() && it.canWrite() }
            } else {
                null
            }
            val destDir = (preferredDir ?: fallbackBaseDir).apply { mkdirs() }
            val dotIdx = existing.title.lastIndexOf('.')
            val base = if (dotIdx > 0) existing.title.substring(0, dotIdx) else existing.title
            val ext = if (dotIdx > 0) existing.title.substring(dotIdx) else ""
            val desiredName = "$base (copy)$ext"
            val destFile = uniqueDestinationFile(destDir, desiredName)

            val ok = copySourceToFile(path, existing.uriString, destFile)
            if (ok && destFile.exists()) {
                val canonical = canonicalPathSafe(destFile)
                val copyEntity = PdfEntity(
                    path = canonical,
                    title = destFile.name,
                    uriString = Uri.fromFile(destFile).toString(),
                    sizeBytes = destFile.length(),
                    lastModifiedTimestamp = System.currentTimeMillis(),
                    lastOpenedTimestamp = 0L,
                    isFavorite = false,
                    pageCount = existing.pageCount,
                    isLocked = existing.isLocked,
                    password = existing.password,
                    folderName = targetFolderName?.ifBlank { destDir.name } ?: destDir.name,
                    fileType = existing.fileType
                )
                dao.insertPdf(copyEntity)
                if (!targetFolderId.isNullOrBlank()) {
                    dao.upsertDocumentFolderLink(DocumentFolderLinkEntity(canonical, targetFolderId))
                }
                PdfFastCacheManager.warmCacheAsync(context, copyEntity)
                copiedCount++
            } else {
                try { if (destFile.exists()) destFile.delete() } catch (_: Exception) {}
            }
        }
        copiedCount
    }

    // Custom Tags (many-to-many virtual labels)
    suspend fun createTag(name: String, colorHex: Long): CustomTagEntity? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        val tag = CustomTagEntity(
            id = "tag_${UUID.randomUUID()}",
            name = clean,
            colorHex = colorHex,
            createdAt = System.currentTimeMillis()
        )
        dao.upsertCustomTag(tag)
        tag
    }

    suspend fun updateTag(tagId: String, name: String, colorHex: Long) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext
        dao.updateCustomTag(tagId, clean, colorHex)
    }

    suspend fun deleteTag(tagId: String) = withContext(Dispatchers.IO) {
        dao.deleteTagLinksByTagId(tagId)
        dao.deleteCustomTagById(tagId)
    }

    suspend fun setDocumentTags(documentPath: String, tagIds: Set<String>) = withContext(Dispatchers.IO) {
        dao.deleteAllTagLinksForDocument(documentPath)
        for (tagId in tagIds) {
            dao.insertDocumentTagLink(DocumentTagLinkEntity(documentPath, tagId))
        }
    }

    suspend fun addTagToDocuments(documentPaths: Collection<String>, tagId: String) = withContext(Dispatchers.IO) {
        for (path in documentPaths) {
            dao.insertDocumentTagLink(DocumentTagLinkEntity(path, tagId))
        }
    }

    suspend fun toggleDocumentTag(documentPath: String, tagId: String, currentlyAssigned: Boolean) = withContext(Dispatchers.IO) {
        if (currentlyAssigned) {
            dao.deleteDocumentTagLink(documentPath, tagId)
        } else {
            dao.insertDocumentTagLink(DocumentTagLinkEntity(documentPath, tagId))
        }
    }
}

