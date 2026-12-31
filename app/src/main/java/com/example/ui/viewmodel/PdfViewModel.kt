package com.example.ui.viewmodel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cache.PdfFastCacheManager
import com.example.data.local.AppearanceMode
import com.example.data.local.BookmarkEntity
import com.example.data.local.CustomFolderEntity
import com.example.data.local.CustomTagEntity
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.data.local.SortPreferences
import com.example.data.local.TrashedPdfEntity
import com.example.data.repository.PdfRepository
import com.example.data.sync.StorageContentObserver
import com.example.pdf.OrganizerPageItem
import com.example.pdf.PdfPageOrganizerHelper
import com.example.pdf.PdfToolsHelper
import com.example.pdf.SplitRangeGroup
import com.example.pdf.word.PdfToWordConverter
import com.example.pdf.word.PdfToWordOptions
import com.example.pdf.word.PdfToWordOutcome
import com.example.pdf.word.PdfToWordResult
import com.example.util.ExternalStorageHelper
import com.example.util.ExternalTreeInfo
import com.example.util.ExternalVolumeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class FileListTab(val title: String) {
    ALL("All Documents"),
    PDF("PDF"),
    WORD("Word"),
    EXCEL("Excel"),
    PPT("PPT"),
    TEXT("Text"),
    RECENT("Recent"),
    FAVORITES("Favorites")
}

enum class RecentFilterMode(val title: String) {
    ALL("All"),
    PDF("PDFs"),
    WORD("Word"),
    EXCEL("Excel"),
    PPT("PPT"),
    TEXT("Text")
}

enum class SortGroup(val label: String) {
    DATE("Date Modified"),
    NAME("File Name"),
    SIZE("File Size")
}

enum class SortMode(
    val title: String,
    val subtitle: String,
    val group: SortGroup
) {
    DATE_DESC("Date Modified (Newest)", "Newest first", SortGroup.DATE),
    DATE_ASC("Date Modified (Oldest)", "Oldest first", SortGroup.DATE),
    NAME_ASC("Name (A–Z)", "Alphabetical ascending", SortGroup.NAME),
    NAME_DESC("Name (Z–A)", "Alphabetical descending", SortGroup.NAME),
    SIZE_DESC("File Size (Largest)", "Largest files first", SortGroup.SIZE),
    SIZE_ASC("File Size (Smallest)", "Smallest files first", SortGroup.SIZE);

    companion object {
        fun sortEntities(
            items: List<PdfEntity>,
            mode: SortMode,
            isRecentTab: Boolean = false
        ): List<PdfEntity> {
            val comparator = when (mode) {
                DATE_DESC -> if (isRecentTab) {
                    compareByDescending<PdfEntity> { it.lastOpenedTimestamp }
                        .thenByDescending { it.lastModifiedTimestamp }
                        .thenBy { it.title.lowercase() }
                        .thenBy { it.path }
                } else {
                    compareByDescending<PdfEntity> { it.lastModifiedTimestamp }
                        .thenBy { it.title.lowercase() }
                        .thenBy { it.path }
                }
                DATE_ASC -> compareBy<PdfEntity> { it.lastModifiedTimestamp }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.path }
                NAME_ASC -> compareBy<PdfEntity> { it.title.lowercase() }
                    .thenByDescending { it.lastModifiedTimestamp }
                    .thenBy { it.path }
                NAME_DESC -> compareByDescending<PdfEntity> { it.title.lowercase() }
                    .thenByDescending { it.lastModifiedTimestamp }
                    .thenBy { it.path }
                SIZE_DESC -> compareByDescending<PdfEntity> { it.sizeBytes }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.path }
                SIZE_ASC -> compareBy<PdfEntity> { it.sizeBytes }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.path }
            }
            return items.sortedWith(comparator).distinctBy { it.path }
        }
    }
}

enum class ViewMode {
    LIST, GRID
}

enum class ReaderThemeMode(val title: String) {
    LIGHT("Day Mode"),
    SEPIA("Sepia Mode"),
    DARK("Night Mode")
}

class PdfViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PdfRepository(application)
    private val sortPreferences = SortPreferences(application)

    val selectedTab = MutableStateFlow(FileListTab.ALL)
    val searchQuery = MutableStateFlow("")
    val sortMode = MutableStateFlow(SortMode.DATE_DESC)
    val sortScrollTrigger = MutableStateFlow(0)
    val viewMode = MutableStateFlow(ViewMode.LIST)
    val appearanceMode = MutableStateFlow(AppearanceMode.LIGHT)

    // Virtual custom folder & tag filters (null = no filter active)
    val activeFolderFilterId = MutableStateFlow<String?>(null)
    val activeTagFilterId = MutableStateFlow<String?>(null)

    val isMultiSelectMode = MutableStateFlow(false)
    val selectedPaths = MutableStateFlow<Set<String>>(emptySet())

    val selectedPdf = MutableStateFlow<PdfEntity?>(null)
    val currentBookmarkStatus = MutableStateFlow(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentBookmarks: StateFlow<List<BookmarkEntity>> = selectedPdf
        .flatMapLatest { pdf ->
            if (pdf == null) flowOf(emptyList()) else repository.getBookmarksForPdf(pdf.path)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBookmarks: StateFlow<List<BookmarkEntity>> = repository.allBookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val storageContentObserver = StorageContentObserver(
        context = application,
        onSyncRequested = { reason -> syncDocumentsFromObserver(reason) }
    )

    val isAutoSyncActive: StateFlow<Boolean> = storageContentObserver.isObserving
    val autoSyncCount: StateFlow<Int> = storageContentObserver.syncEventsCount
    val lastAutoSyncTimestamp: StateFlow<Long> = storageContentObserver.lastSyncTimestamp

    val isScanning = MutableStateFlow(false)
    val isProcessing = MutableStateFlow(false)
    val progressMessage = MutableStateFlow("")
    val progressFraction = MutableStateFlow<Float?>(null)
    val isWordConversionRunning = MutableStateFlow(false)
    private var pdfToWordJob: Job? = null
    val pendingOpenDocument = MutableStateFlow<PdfEntity?>(null)
    val pendingInitialPage = MutableStateFlow<Int?>(null)
    private var lastScanCompletedAtMs: Long = 0L

    val removableVolumes = MutableStateFlow<List<ExternalVolumeInfo>>(emptyList())
    val connectedExternalTrees = MutableStateFlow<List<ExternalTreeInfo>>(emptyList())
    private var usbReceiverRegistered = false
    private val usbStorageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshExternalStorageState()
            if (intent?.action == Intent.ACTION_MEDIA_MOUNTED ||
                intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED
            ) {
                viewModelScope.launch {
                    delay(1200L)
                    refreshExternalStorageState()
                    refreshDocuments(force = true)
                }
            }
        }
    }

    val allPdfs = repository.allPdfs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val trashedFiles: StateFlow<List<TrashedPdfEntity>> = repository.trashedFiles.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val trashedCount: StateFlow<Int> = repository.trashedCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    data class TrashUndoEvent(val message: String, val trashIds: List<String>)
    private val _trashUndoEvents = MutableSharedFlow<TrashUndoEvent>(extraBufferCapacity = 4)
    val trashUndoEvents: SharedFlow<TrashUndoEvent> = _trashUndoEvents.asSharedFlow()

    val customFolders: StateFlow<List<CustomFolderEntity>> = repository.customFolders.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val customTags: StateFlow<List<CustomTagEntity>> = repository.customTags.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val documentFolderMap: StateFlow<Map<String, String>> = repository.documentFolderLinks
        .map { links -> links.associate { it.documentPath to it.folderId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val documentTagsMap: StateFlow<Map<String, Set<String>>> = repository.documentTagLinks
        .map { links ->
            val grouped = mutableMapOf<String, MutableSet<String>>()
            for (link in links) {
                grouped.getOrPut(link.documentPath) { mutableSetOf() }.add(link.tagId)
            }
            grouped
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    data class SplitResult(val createdFiles: List<File>, val usedFallback: Boolean)

    sealed class QuickPdfToolRequest {
        data class Split(val entity: PdfEntity) : QuickPdfToolRequest()
        data class Organize(val entity: PdfEntity) : QuickPdfToolRequest()
        data class Merge(val entity: PdfEntity) : QuickPdfToolRequest()
        data class ConvertToWord(val entity: PdfEntity) : QuickPdfToolRequest()
    }

    val pendingQuickPdfTool = MutableStateFlow<QuickPdfToolRequest?>(null)

    val recentSearchQuery = MutableStateFlow("")
    val recentFilterMode = MutableStateFlow(RecentFilterMode.ALL)

    val allRecentFiles: StateFlow<List<PdfEntity>> = combine(
        repository.recentPdfs,
        allPdfs
    ) { recent, _ ->
        filterRecentEntities(
            items = recent,
            filterMode = RecentFilterMode.ALL,
            query = ""
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentFiles: StateFlow<List<PdfEntity>> = combine(
        repository.recentPdfs,
        recentFilterMode,
        recentSearchQuery
    ) { recent, filterMode, query ->
        filterRecentEntities(
            items = recent,
            filterMode = filterMode,
            query = query
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private data class FilterCriteria(
        val tab: FileListTab,
        val query: String,
        val sort: SortMode,
        val folderId: String?,
        val tagId: String?
    )

    private val filterCriteriaFlow = combine(
        selectedTab,
        searchQuery,
        sortMode,
        activeFolderFilterId,
        activeTagFilterId
    ) { tab, query, sort, folderId, tagId ->
        FilterCriteria(tab, query, sort, folderId, tagId)
    }

    // Filtered & sorted documents list without dummy items or ads
    val displayedItems: StateFlow<List<PdfEntity>> = combine(
        allPdfs,
        filterCriteriaFlow,
        documentFolderMap,
        documentTagsMap
    ) { pdfs, criteria, folderMap, tagsMap ->
        var filtered = when (criteria.tab) {
            FileListTab.ALL -> pdfs
            FileListTab.PDF -> pdfs.filter { it.documentType == DocumentType.PDF }
            FileListTab.WORD -> pdfs.filter { it.documentType == DocumentType.WORD }
            FileListTab.EXCEL -> pdfs.filter { it.documentType == DocumentType.EXCEL }
            FileListTab.PPT -> pdfs.filter { it.documentType == DocumentType.PPT }
            FileListTab.TEXT -> pdfs.filter { it.documentType == DocumentType.TEXT }
            FileListTab.RECENT -> pdfs.filter { it.lastOpenedTimestamp > 0 }
            FileListTab.FAVORITES -> pdfs.filter { it.isFavorite }
        }

        if (!criteria.folderId.isNullOrBlank()) {
            filtered = filtered.filter { folderMap[it.path] == criteria.folderId }
        }

        if (!criteria.tagId.isNullOrBlank()) {
            filtered = filtered.filter { tagsMap[it.path]?.contains(criteria.tagId) == true }
        }

        if (criteria.query.isNotBlank()) {
            filtered = filtered.filter { it.title.contains(criteria.query, ignoreCase = true) }
        }

        SortMode.sortEntities(
            items = filtered,
            mode = criteria.sort,
            isRecentTab = (criteria.tab == FileListTab.RECENT)
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            sortMode.value = sortPreferences.sortModeFlow.first()
        }
        viewModelScope.launch {
            appearanceMode.value = sortPreferences.appearanceModeFlow.first()
        }
        try {
            storageContentObserver.register()
        } catch (_: Throwable) {}
        try {
            val mediaFilter = IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addDataScheme("file")
            }
            ContextCompat.registerReceiver(
                application,
                usbStorageReceiver,
                mediaFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
            val usbFilter = IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(
                application,
                usbStorageReceiver,
                usbFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
            usbReceiverRegistered = true
        } catch (_: Throwable) {}
        refreshExternalStorageState()
        viewModelScope.launch {
            isScanning.value = true
            try {
                repository.initialize()
                lastScanCompletedAtMs = System.currentTimeMillis()
            } finally {
                isScanning.value = false
            }
        }
    }

    fun refreshExternalStorageState() {
        val app = getApplication<Application>()
        removableVolumes.value = ExternalStorageHelper.getMountedRemovableVolumes(app)
        connectedExternalTrees.value = ExternalStorageHelper.getPersistedTrees(app)
    }

    fun connectExternalTree(treeUri: Uri, onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            isScanning.value = true
            try {
                val count = repository.scanAndImportExternalTree(treeUri)
                refreshExternalStorageState()
                onComplete(count)
            } finally {
                isScanning.value = false
            }
        }
    }

    fun removeExternalTree(uriString: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            isScanning.value = true
            try {
                repository.removeExternalTreeAndEntries(uriString)
                refreshExternalStorageState()
                onComplete()
            } finally {
                isScanning.value = false
            }
        }
    }

    private suspend fun syncDocumentsFromObserver(@Suppress("UNUSED_PARAMETER") reason: String) {
        try {
            repository.autoFetchDeviceDocuments()
            lastScanCompletedAtMs = System.currentTimeMillis()
        } catch (_: Exception) {}
    }

    override fun onCleared() {
        super.onCleared()
        storageContentObserver.release()
        if (usbReceiverRegistered) {
            try {
                getApplication<Application>().unregisterReceiver(usbStorageReceiver)
            } catch (_: Throwable) {}
            usbReceiverRegistered = false
        }
    }

    fun setSortMode(mode: SortMode) {
        if (sortMode.value != mode) {
            sortMode.value = mode
            sortScrollTrigger.value += 1
        }
        viewModelScope.launch {
            sortPreferences.saveSortMode(mode)
        }
    }

    fun setAppearanceMode(mode: AppearanceMode) {
        appearanceMode.value = mode
        viewModelScope.launch {
            sortPreferences.saveAppearanceMode(mode)
        }
    }

    fun requestQuickPdfTool(request: QuickPdfToolRequest) {
        pendingQuickPdfTool.value = request
    }

    fun clearQuickPdfTool() {
        pendingQuickPdfTool.value = null
    }

    fun setActiveFolderFilter(folderId: String?) {
        activeFolderFilterId.value = if (activeFolderFilterId.value == folderId) null else folderId
    }

    fun setActiveTagFilter(tagId: String?) {
        activeTagFilterId.value = if (activeTagFilterId.value == tagId) null else tagId
    }

    fun clearFolderAndTagFilters() {
        activeFolderFilterId.value = null
        activeTagFilterId.value = null
    }

    fun createFolder(name: String, colorHex: Long, onCreated: (CustomFolderEntity?) -> Unit = {}) {
        viewModelScope.launch {
            val created = repository.createFolder(name, colorHex)
            onCreated(created)
        }
    }

    fun updateFolder(folderId: String, name: String, colorHex: Long) {
        viewModelScope.launch {
            repository.updateFolder(folderId, name, colorHex)
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
            if (activeFolderFilterId.value == folderId) {
                activeFolderFilterId.value = null
            }
        }
    }

    fun createTag(name: String, colorHex: Long, onCreated: (CustomTagEntity?) -> Unit = {}) {
        viewModelScope.launch {
            val created = repository.createTag(name, colorHex)
            onCreated(created)
        }
    }

    fun updateTag(tagId: String, name: String, colorHex: Long) {
        viewModelScope.launch {
            repository.updateTag(tagId, name, colorHex)
        }
    }

    fun deleteTag(tagId: String) {
        viewModelScope.launch {
            repository.deleteTag(tagId)
            if (activeTagFilterId.value == tagId) {
                activeTagFilterId.value = null
            }
        }
    }

    fun setDocumentFolder(documentPath: String, folderId: String?) {
        viewModelScope.launch {
            repository.setDocumentFolder(documentPath, folderId)
        }
    }

    fun setDocumentsFolder(documentPaths: Collection<String>, folderId: String?) {
        viewModelScope.launch {
            repository.setDocumentsFolder(documentPaths, folderId)
        }
    }

    fun setDocumentTags(documentPath: String, tagIds: Set<String>) {
        viewModelScope.launch {
            repository.setDocumentTags(documentPath, tagIds)
        }
    }

    fun addTagToDocuments(documentPaths: Collection<String>, tagId: String) {
        viewModelScope.launch {
            repository.addTagToDocuments(documentPaths, tagId)
        }
    }

    fun toggleDocumentTag(documentPath: String, tagId: String) {
        val assigned = documentTagsMap.value[documentPath]?.contains(tagId) == true
        viewModelScope.launch {
            repository.toggleDocumentTag(documentPath, tagId, assigned)
        }
    }

    fun refreshDocuments(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (isScanning.value || (now - lastScanCompletedAtMs) < 3_000L)) {
            return
        }
        viewModelScope.launch {
            isScanning.value = true
            try {
                repository.autoFetchDeviceDocuments()
                lastScanCompletedAtMs = System.currentTimeMillis()
            } finally {
                isScanning.value = false
            }
        }
    }

    fun requestOpenDocument(entity: PdfEntity) {
        pendingOpenDocument.value = entity
    }

    fun requestOpenDocumentAtPage(entity: PdfEntity, pageNumber: Int) {
        pendingInitialPage.value = pageNumber.coerceAtLeast(1)
        pendingOpenDocument.value = entity
    }

    fun clearPendingOpenDocument() {
        pendingOpenDocument.value = null
    }

    fun consumePendingInitialPage(): Int? {
        val page = pendingInitialPage.value
        pendingInitialPage.value = null
        return page
    }

    fun openPdf(entity: PdfEntity) {
        selectedPdf.value = entity
        PdfFastCacheManager.warmCacheAsync(getApplication(), entity)
        viewModelScope.launch {
            repository.recordOpened(entity.path)
            checkBookmarkStatus(entity.path, 1)
        }
    }

    private var bookmarkCheckJob: Job? = null

    fun checkBookmarkStatus(path: String, page: Int) {
        bookmarkCheckJob?.cancel()
        bookmarkCheckJob = viewModelScope.launch {
            delay(90)
            currentBookmarkStatus.value = repository.isBookmarked(path, page)
        }
    }

    fun toggleCurrentBookmark(path: String, page: Int, title: String) {
        viewModelScope.launch {
            val saved = repository.toggleBookmark(path, page, title)
            currentBookmarkStatus.value = saved
            Toast.makeText(
                getApplication(),
                if (saved) "Bookmarked Page $page" else "Removed bookmark for Page $page",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun saveOrUpdateBookmark(path: String, page: Int, title: String) {
        viewModelScope.launch {
            repository.saveOrUpdateBookmark(path, page, title)
            checkBookmarkStatus(path, page)
            Toast.makeText(getApplication(), "Saved bookmark for Page $page", Toast.LENGTH_SHORT).show()
        }
    }

    fun removeBookmark(path: String, page: Int) {
        viewModelScope.launch {
            repository.removeBookmark(path, page)
            checkBookmarkStatus(path, page)
            Toast.makeText(getApplication(), "Removed bookmark for Page $page", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleFavorite(entity: PdfEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(entity.path, !entity.isFavorite)
        }
    }

    fun removeFromRecent(entity: PdfEntity) {
        viewModelScope.launch {
            repository.removeFromRecent(entity.path)
            Toast.makeText(getApplication(), "Removed from Recent Files", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearRecentHistory() {
        viewModelScope.launch {
            repository.clearRecentHistory()
            Toast.makeText(getApplication(), "Recent history cleared", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun filterRecentEntities(
            items: List<PdfEntity>,
            filterMode: RecentFilterMode = RecentFilterMode.ALL,
            query: String = ""
        ): List<PdfEntity> {
            return items
                .asSequence()
                .filter { it.lastOpenedTimestamp > 0L }
                .filter { entity ->
                    when (filterMode) {
                        RecentFilterMode.ALL -> true
                        RecentFilterMode.PDF -> entity.documentType == DocumentType.PDF
                        RecentFilterMode.WORD -> entity.documentType == DocumentType.WORD
                        RecentFilterMode.EXCEL -> entity.documentType == DocumentType.EXCEL
                        RecentFilterMode.PPT -> entity.documentType == DocumentType.PPT
                        RecentFilterMode.TEXT -> entity.documentType == DocumentType.TEXT
                    }
                }
                .filter { entity ->
                    query.isBlank() || entity.title.contains(query.trim(), ignoreCase = true)
                }
                .sortedWith(
                    compareByDescending<PdfEntity> { it.lastOpenedTimestamp }
                        .thenByDescending { it.lastModifiedTimestamp }
                        .thenBy { it.title.lowercase() }
                        .thenBy { it.path }
                )
                .distinctBy { it.path }
                .toList()
        }
    }

    fun setLockPin(entity: PdfEntity, pin: String) {
        viewModelScope.launch {
            repository.setLock(entity.path, pin.isNotBlank(), pin)
            Toast.makeText(getApplication(), if (pin.isNotBlank()) "PIN Locked" else "Unlocked", Toast.LENGTH_SHORT).show()
        }
    }

    fun lockOrUnlockPdfByUri(uri: Uri, pin: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Updating document PIN..."
            try {
                val entity = repository.importPdfFromUri(uri)
                if (entity != null) {
                    repository.setLock(entity.path, pin.isNotBlank(), pin)
                    Toast.makeText(
                        getApplication(),
                        if (pin.isNotBlank()) "PIN lock set for ${entity.title}" else "PIN removed for ${entity.title}",
                        Toast.LENGTH_SHORT
                    ).show()
                    onComplete(true)
                } else {
                    Toast.makeText(getApplication(), "Could not load selected document", Toast.LENGTH_SHORT).show()
                    onComplete(false)
                }
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "Security error: ${e.message}", Toast.LENGTH_SHORT).show()
                onComplete(false)
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun enterMultiSelectMode(initialPath: String? = null) {
        isMultiSelectMode.value = true
        if (initialPath != null) {
            selectedPaths.value = selectedPaths.value + initialPath
        }
    }

    fun exitMultiSelectMode() {
        isMultiSelectMode.value = false
        selectedPaths.value = emptySet()
    }

    fun toggleSelection(path: String) {
        val current = selectedPaths.value
        selectedPaths.value = if (path in current) current - path else current + path
    }

    fun toggleSelectAll(visiblePaths: List<String>) {
        if (visiblePaths.isEmpty()) return
        val current = selectedPaths.value
        val visibleSet = visiblePaths.toSet()
        val allVisibleSelected = visibleSet.all { it in current }
        selectedPaths.value = if (allVisibleSelected) {
            current - visibleSet
        } else {
            current + visibleSet
        }
    }

    fun deletePdf(entity: PdfEntity) {
        deletePathsToTrash(listOf(entity.path), exitSelection = false, singleLabel = entity.title)
    }

    fun deleteSelected() {
        val pathsToDelete = selectedPaths.value.toList()
        if (pathsToDelete.isEmpty()) {
            exitMultiSelectMode()
            return
        }
        deletePathsToTrash(pathsToDelete, exitSelection = true)
    }

    fun deletePathsToTrash(
        pathsToDelete: List<String>,
        exitSelection: Boolean = false,
        singleLabel: String? = null
    ) {
        if (pathsToDelete.isEmpty()) return
        viewModelScope.launch {
            val outcome = repository.movePdfsToTrashWithOutcome(pathsToDelete)
            if (selectedPdf.value?.path in pathsToDelete) {
                selectedPdf.value = null
            }
            selectedPaths.value = selectedPaths.value - pathsToDelete.toSet()
            if (exitSelection) {
                isMultiSelectMode.value = false
            }

            if (outcome.removedCount > 0) {
                val msg = if (outcome.removedCount == 1 && singleLabel != null) {
                    "Moved \"$singleLabel\" to Recycle Bin"
                } else if (outcome.removedCount == 1) {
                    "Moved 1 file to Recycle Bin"
                } else {
                    "Moved ${outcome.removedCount} files to Recycle Bin"
                }
                if (outcome.trashedIds.isNotEmpty()) {
                    _trashUndoEvents.tryEmit(TrashUndoEvent(msg, outcome.trashedIds))
                } else {
                    Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
                }
            }
            if (outcome.failedTitles.isNotEmpty()) {
                val failedMsg = if (outcome.failedTitles.size == 1) {
                    "Could not delete \"${outcome.failedTitles.first()}\". Try Delete Permanently or check storage access."
                } else {
                    "Could not delete ${outcome.failedTitles.size} protected file(s). Try Delete Permanently or check storage access."
                }
                Toast.makeText(getApplication(), failedMsg, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun permanentlyDeletePdf(entity: PdfEntity) {
        permanentlyDeletePaths(listOf(entity.path), exitSelection = false, singleLabel = entity.title)
    }

    fun permanentlyDeleteSelected() {
        val pathsToDelete = selectedPaths.value.toList()
        if (pathsToDelete.isEmpty()) {
            exitMultiSelectMode()
            return
        }
        permanentlyDeletePaths(pathsToDelete, exitSelection = true)
    }

    fun permanentlyDeletePaths(
        pathsToDelete: List<String>,
        exitSelection: Boolean = false,
        singleLabel: String? = null
    ) {
        if (pathsToDelete.isEmpty()) return
        viewModelScope.launch {
            val outcome = repository.permanentlyDeletePdfs(pathsToDelete)
            if (selectedPdf.value?.path in pathsToDelete) {
                selectedPdf.value = null
            }
            selectedPaths.value = selectedPaths.value - pathsToDelete.toSet()
            if (exitSelection) {
                isMultiSelectMode.value = false
            }

            if (outcome.removedCount > 0) {
                val msg = if (outcome.removedCount == 1 && singleLabel != null) {
                    "Permanently deleted \"$singleLabel\""
                } else if (outcome.removedCount == 1) {
                    "Permanently deleted 1 file"
                } else {
                    "Permanently deleted ${outcome.removedCount} files"
                }
                Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            }
            if (outcome.failedTitles.isNotEmpty()) {
                val failedMsg = if (outcome.failedTitles.size == 1) {
                    "Android blocked deleting \"${outcome.failedTitles.first()}\". Grant All Files Access or delete from file manager."
                } else {
                    "Could not delete ${outcome.failedTitles.size} file(s). Grant All Files Access in Settings."
                }
                Toast.makeText(getApplication(), failedMsg, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun moveDocumentsToFolder(
        paths: Collection<String>,
        targetFolderId: String?,
        targetFolderName: String?,
        exitSelection: Boolean = true
    ) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            repository.setDocumentsFolder(paths, targetFolderId)
            if (exitSelection) {
                exitMultiSelectMode()
            }
            val destLabel = targetFolderName?.takeIf { it.isNotBlank() } ?: "Unfiled"
            val count = paths.size
            Toast.makeText(
                getApplication(),
                if (count == 1) "Moved 1 file to $destLabel" else "Moved $count files to $destLabel",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun copyDocumentsToFolder(
        paths: Collection<String>,
        targetFolderId: String?,
        targetFolderName: String?,
        exitSelection: Boolean = true
    ) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Copying ${paths.size} file${if (paths.size == 1) "" else "s"}..."
            try {
                val copied = repository.copyDocumentsToFolder(paths, targetFolderId, targetFolderName)
                if (exitSelection) {
                    exitMultiSelectMode()
                }
                val destLabel = targetFolderName?.takeIf { it.isNotBlank() } ?: "Unfiled"
                val msg = if (copied == 0) {
                    "Could not copy selected file(s)"
                } else if (copied == 1) {
                    "Copied 1 file to $destLabel"
                } else {
                    "Copied $copied files to $destLabel"
                }
                Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun undoTrashBatch(trashIds: List<String>) {
        if (trashIds.isEmpty()) return
        viewModelScope.launch {
            val restored = repository.restoreBatchFromTrash(trashIds)
            if (restored > 0) {
                val msg = if (restored == 1) "File restored" else "$restored files restored"
                Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun restoreFromTrash(item: TrashedPdfEntity) {
        viewModelScope.launch {
            val restored = repository.restoreFromTrash(item.trashId)
            if (restored != null) {
                Toast.makeText(getApplication(), "Restored: ${restored.title}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(getApplication(), "Could not restore file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun restoreAllFromTrash() {
        val ids = trashedFiles.value.map { it.trashId }
        if (ids.isEmpty()) return
        undoTrashBatch(ids)
    }

    fun permanentlyDeleteFromTrash(item: TrashedPdfEntity) {
        viewModelScope.launch {
            repository.permanentlyDeleteFromTrash(item.trashId)
            Toast.makeText(getApplication(), "Deleted permanently", Toast.LENGTH_SHORT).show()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            repository.emptyTrash()
            Toast.makeText(getApplication(), "Recycle Bin emptied", Toast.LENGTH_SHORT).show()
        }
    }

    fun renamePdf(entity: PdfEntity, newName: String) {
        viewModelScope.launch {
            repository.renamePdf(entity.path, newName)
            Toast.makeText(getApplication(), "Renamed successfully", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Imports PDF without showing any toast message and opens it immediately!
     */
    fun importPdfAndOpen(
        uri: Uri,
        hintMimeType: String? = null,
        onFailed: (() -> Unit)? = null,
        onOpened: (PdfEntity) -> Unit
    ) {
        viewModelScope.launch {
            val entity = repository.importPdfFromUri(uri, hintMimeType)
            if (entity != null) {
                // Open immediately without showing any bottom "imported" toast
                openPdf(entity)
                onOpened(entity)
            } else {
                onFailed?.invoke()
            }
        }
    }

    fun executePdfToJpg(
        context: Context,
        pdfFile: File,
        selectedPages: List<Int>? = null,
        qualityPercent: Int = 90,
        onComplete: (PdfToolsHelper.PdfToJpgResult?) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Converting PDF pages to JPG images..."
            val result = PdfToolsHelper.convertPdfToJpg(context, pdfFile, selectedPages, qualityPercent)
            isProcessing.value = false
            if (result != null) {
                Toast.makeText(
                    context,
                    "Saved ${result.totalPagesConverted} JPG images in ${result.displayLocation}",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(context, "Conversion failed", Toast.LENGTH_SHORT).show()
            }
            onComplete(result)
        }
    }

    fun cancelPdfToWord() {
        pdfToWordJob?.cancel()
        pdfToWordJob = null
        isWordConversionRunning.value = false
        isProcessing.value = false
        progressFraction.value = null
        progressMessage.value = ""
    }

    fun executePdfToWord(
        context: Context,
        sourceFile: File,
        options: PdfToWordOptions,
        onPasswordRequired: ((wrongPassword: Boolean) -> Unit)? = null,
        onComplete: (PdfToWordResult?) -> Unit
    ) {
        pdfToWordJob?.cancel()
        pdfToWordJob = viewModelScope.launch {
            isProcessing.value = true
            isWordConversionRunning.value = true
            progressFraction.value = 0f
            progressMessage.value = "Preparing PDF to Word conversion..."
            val outcome = try {
                PdfToWordConverter.convertWithOutcome(
                    context = context,
                    sourceFile = sourceFile,
                    options = options,
                    onProgress = { current, total, msg ->
                        progressMessage.value = msg
                        if (total > 0) {
                            progressFraction.value = (current.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        }
                    }
                )
            } catch (_: kotlinx.coroutines.CancellationException) {
                PdfToWordOutcome.Cancelled
            } finally {
                isProcessing.value = false
                isWordConversionRunning.value = false
                progressFraction.value = null
                pdfToWordJob = null
            }

            when (outcome) {
                is PdfToWordOutcome.Success -> {
                    val result = outcome.result
                    val createdEntity = repository.addCreatedPdf(result.outputFile, "Converted Word")
                    // Add directly to Recent Files so the user sees their new .docx immediately
                    repository.recordOpened(createdEntity.path)
                    val ocrSuffix = result.ocrNote?.let { " • $it" }.orEmpty()
                    Toast.makeText(
                        context,
                        "Word file ready (${result.pagesConverted} pages$ocrSuffix) in ${result.displayLocation}",
                        Toast.LENGTH_LONG
                    ).show()
                    onComplete(result)
                }
                is PdfToWordOutcome.PasswordRequired -> {
                    if (onPasswordRequired != null) {
                        onPasswordRequired(outcome.wrongPassword)
                    } else {
                        Toast.makeText(
                            context,
                            if (outcome.wrongPassword) "Incorrect password." else "This PDF is password-protected.",
                            Toast.LENGTH_SHORT
                        ).show()
                        onComplete(null)
                    }
                }
                is PdfToWordOutcome.Cancelled -> {
                    Toast.makeText(context, "PDF to Word conversion cancelled", Toast.LENGTH_SHORT).show()
                    onComplete(null)
                }
                is PdfToWordOutcome.Error -> {
                    Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                    onComplete(null)
                }
            }
        }
    }

    fun executeCompressPdf(
        sourceFile: File,
        level: PdfToolsHelper.CompressionLevel,
        onComplete: (PdfToolsHelper.CompressionResult?) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Compressing PDF document..."
            val outDir = File(getApplication<Application>().filesDir, "NarayaniDocuments").apply { mkdirs() }
            val outFile = File(outDir, "${sourceFile.nameWithoutExtension}_compressed.pdf")

            val result = PdfToolsHelper.compressPdf(sourceFile, level, outFile)
            isProcessing.value = false
            if (result != null) {
                repository.addCreatedPdf(result.outputFile, "Compressed")
                Toast.makeText(
                    getApplication(),
                    "Reduced by ${result.percentageSaved}%! Saved to Compressed folder.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(getApplication(), "Compression failed", Toast.LENGTH_SHORT).show()
            }
            onComplete(result)
        }
    }

    fun executeImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        title: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Creating PDF from images..."
            val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val cleanTitle = if (title.endsWith(".pdf", true)) title else "$title.pdf"
            val outFile = File(outDir, cleanTitle)

            val success = PdfToolsHelper.convertImagesToPdf(context, imageUris, outFile)
            isProcessing.value = false
            if (success) {
                repository.addCreatedPdf(outFile, "Created from Images")
                Toast.makeText(context, "PDF Created: $cleanTitle", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to create PDF", Toast.LENGTH_SHORT).show()
            }
            onComplete(success)
        }
    }

    fun executeMergePdfs(
        context: Context,
        pdfFiles: List<File>,
        title: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Merging ${pdfFiles.size} PDF files..."
            val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val cleanTitle = if (title.endsWith(".pdf", true)) title else "$title.pdf"
            val outFile = File(outDir, cleanTitle)

            val success = PdfPageOrganizerHelper.mergePdfsLossless(context, pdfFiles, outFile)
            isProcessing.value = false
            if (success) {
                repository.addCreatedPdf(outFile, "Merged")
                Toast.makeText(context, "Merged PDF Created: $cleanTitle", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to merge PDFs", Toast.LENGTH_SHORT).show()
            }
            onComplete(success)
        }
    }

    fun executeOrganizePdf(
        context: Context,
        sourceFile: File,
        pages: List<OrganizerPageItem>,
        title: String,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = "Saving organized PDF..."
            val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val cleanTitle = if (title.endsWith(".pdf", true)) title else "$title.pdf"
            val outFile = File(outDir, cleanTitle)

            val success = PdfPageOrganizerHelper.saveOrganizedPdf(context, sourceFile, pages, outFile)
            isProcessing.value = false
            if (success) {
                repository.addCreatedPdf(outFile, "Organized")
                Toast.makeText(context, "Saved: $cleanTitle", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to save organized PDF", Toast.LENGTH_SHORT).show()
            }
            onComplete(success)
        }
    }

    fun executeSplitPdfLossless(
        context: Context,
        sourceFile: File,
        groups: List<SplitRangeGroup>,
        flattenedPages: List<Int>,
        separateFiles: Boolean,
        title: String,
        onComplete: (SplitResult) -> Unit
    ) {
        viewModelScope.launch {
            isProcessing.value = true
            progressMessage.value = if (separateFiles) {
                "Splitting into ${groups.size} PDF files..."
            } else {
                "Extracting ${flattenedPages.size} page${if (flattenedPages.size == 1) "" else "s"}..."
            }
            val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val cleanBase = title.removeSuffix(".pdf").removeSuffix(".PDF").trim().ifEmpty { "Split" }

            val result = if (separateFiles) {
                val (files, usedFallback) = PdfPageOrganizerHelper.splitPdfIntoSeparateFiles(
                    context = context,
                    sourceFile = sourceFile,
                    groups = groups,
                    outputDir = outDir,
                    baseName = cleanBase
                )
                files.forEach { file -> repository.addCreatedPdf(file, "Split Pages") }
                SplitResult(createdFiles = files, usedFallback = usedFallback)
            } else {
                val cleanTitle = "$cleanBase.pdf"
                var outFile = File(outDir, cleanTitle)
                var suffix = 2
                while (outFile.exists()) {
                    outFile = File(outDir, "${cleanBase}_$suffix.pdf")
                    suffix++
                }
                val (success, usedFallback) = PdfPageOrganizerHelper.splitPdfByPagesLossless(
                    context = context,
                    sourceFile = sourceFile,
                    oneBasedPages = flattenedPages,
                    outputFile = outFile
                )
                if (success) {
                    repository.addCreatedPdf(outFile, "Split Pages")
                    SplitResult(createdFiles = listOf(outFile), usedFallback = usedFallback)
                } else {
                    SplitResult(createdFiles = emptyList(), usedFallback = usedFallback)
                }
            }

            isProcessing.value = false
            if (result.createdFiles.isEmpty()) {
                Toast.makeText(context, "Failed to split PDF", Toast.LENGTH_SHORT).show()
            } else if (result.usedFallback) {
                Toast.makeText(
                    context,
                    "Split saved (${result.createdFiles.size} file${if (result.createdFiles.size == 1) "" else "s"}) using compatibility mode",
                    Toast.LENGTH_LONG
                ).show()
            } else if (result.createdFiles.size == 1) {
                Toast.makeText(context, "Saved: ${result.createdFiles.first().name}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Created ${result.createdFiles.size} split PDF files", Toast.LENGTH_SHORT).show()
            }
            onComplete(result)
        }
    }

    fun executeSplitPdf(
        context: Context,
        sourceFile: File,
        startPage: Int,
        endPage: Int,
        title: String,
        onComplete: (Boolean) -> Unit
    ) {
        val group = SplitRangeGroup(startPage, endPage)
        val pages = (startPage..endPage).toList()
        executeSplitPdfLossless(
            context = context,
            sourceFile = sourceFile,
            groups = listOf(group),
            flattenedPages = pages,
            separateFiles = false,
            title = title
        ) { result ->
            onComplete(result.createdFiles.isNotEmpty())
        }
    }
    fun registerCreatedDocument(file: File, folderName: String = "Edited") {
        viewModelScope.launch {
            if (file.exists() && file.length() > 0L) {
                repository.addCreatedPdf(file, folderName)
            }
            refreshDocuments(force = true)
        }
    }
}
