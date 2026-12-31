package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.example.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ViewList
import com.example.ui.components.AllSavedBookmarksDialog
import com.example.ui.components.DeleteOptionsDialog
import com.example.ui.components.DocumentThumbnailView
import com.example.ui.components.DocumentQuickPreviewBottomSheet
import com.example.ui.components.FolderTransferMode
import com.example.ui.components.MoveOrCopyFolderSheet
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.data.local.CustomFolderEntity
import com.example.data.local.CustomTagEntity
import com.example.ui.components.AssignFolderAndTagsSheet
import com.example.ui.components.FolderAndTagFilterStrip
import com.example.ui.components.ManageFoldersAndTagsDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.util.PermissionUtils
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentPinDialog
import com.example.ui.components.LazyGridFastScrollbar
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandOnPrimaryContainer
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.FileListTab
import com.example.ui.viewmodel.PdfViewModel
import com.example.ui.viewmodel.SortGroup
import com.example.ui.viewmodel.SortMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Stable
class AutoHideCategoryBarController(
    initialVisible: Boolean = true
) {
    var isVisible by mutableStateOf(initialVisible)
        internal set
    var interactionTick by mutableIntStateOf(0)
        internal set

    fun bumpVisibility() {
        isVisible = true
        interactionTick += 1
    }
}

@Composable
fun rememberAutoHideCategoryBarController(
    isScrolling: Boolean,
    autoHideDelayMs: Long = 3_000L
): AutoHideCategoryBarController {
    val controller = remember { AutoHideCategoryBarController(initialVisible = true) }

    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            controller.bumpVisibility()
        }
    }

    LaunchedEffect(controller.isVisible, controller.interactionTick, isScrolling, autoHideDelayMs) {
        if (controller.isVisible && !isScrolling) {
            kotlinx.coroutines.delay(autoHideDelayMs)
            controller.isVisible = false
        }
    }

    return controller
}

fun Modifier.autoRevealCategoryOnTouch(controller: AutoHideCategoryBarController): Modifier =
    pointerInput(controller) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            controller.bumpVisibility()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
            controller.bumpVisibility()
        }
    }

@Composable
fun FileListCategoryTabsRow(
    selectedTab: FileListTab,
    visible: Boolean,
    onSelectTab: (FileListTab) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
        exit = shrinkVertically(animationSpec = tween(240)) + fadeOut(animationSpec = tween(180))
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("file_list_category_bar")
        ) {
            items(FileListTab.entries.toTypedArray()) { tab ->
                val isSelected = tab == selectedTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("file_list_tab_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = tab.title,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileListScreen(
    viewModel: PdfViewModel,
    onOpenDocument: (PdfEntity) -> Unit,
    modifier: Modifier = Modifier,
    categoryAutoHideDelayMs: Long = 3_000L
) {
    val context = LocalContext.current
    val displayedItems by viewModel.displayedItems.collectAsState()
    val allPdfs by viewModel.allPdfs.collectAsState()
    val allBookmarks by viewModel.allBookmarks.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortMode by viewModel.sortMode.collectAsState()
    val sortScrollTrigger by viewModel.sortScrollTrigger.collectAsState()

    val isScanning by viewModel.isScanning.collectAsState()
    val isAutoSyncActive by viewModel.isAutoSyncActive.collectAsState()
    val autoSyncCount by viewModel.autoSyncCount.collectAsState()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsState()
    val selectedPaths by viewModel.selectedPaths.collectAsState()
    val customFolders by viewModel.customFolders.collectAsState()
    val customTags by viewModel.customTags.collectAsState()
    val documentFolderMap by viewModel.documentFolderMap.collectAsState()
    val documentTagsMap by viewModel.documentTagsMap.collectAsState()
    val activeFolderFilterId by viewModel.activeFolderFilterId.collectAsState()
    val activeTagFilterId by viewModel.activeTagFilterId.collectAsState()
    val removableVolumes by viewModel.removableVolumes.collectAsState()
    val connectedExternalTrees by viewModel.connectedExternalTrees.collectAsState()
    var showExternalStorageDialog by remember { mutableStateOf(false) }
    var dismissedUsbBanner by remember { mutableStateOf(false) }
    var hasPermission by remember { mutableStateOf(PermissionUtils.hasStoragePermission(context)) }

    val folderCounts = remember(allPdfs, documentFolderMap) {
        val counts = mutableMapOf<String, Int>()
        for (doc in allPdfs) {
            val fid = documentFolderMap[doc.path] ?: continue
            counts[fid] = (counts[fid] ?: 0) + 1
        }
        counts
    }
    val tagCounts = remember(allPdfs, documentTagsMap) {
        val counts = mutableMapOf<String, Int>()
        for (doc in allPdfs) {
            val tIds = documentTagsMap[doc.path] ?: continue
            for (tid in tIds) counts[tid] = (counts[tid] ?: 0) + 1
        }
        counts
    }
    val foldersById = remember(customFolders) { customFolders.associateBy { it.id } }
    val tagsById = remember(customTags) { customTags.associateBy { it.id } }

    BackHandler(enabled = isMultiSelectMode) {
        viewModel.exitMultiSelectMode()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.exitMultiSelectMode()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val wasGranted = hasPermission
                val isNowGranted = PermissionUtils.hasStoragePermission(context)
                if (isNowGranted != wasGranted) {
                    hasPermission = isNowGranted
                }
                viewModel.refreshDocuments(force = isNowGranted && !wasGranted)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        val granted = PermissionUtils.hasStoragePermission(context)
        hasPermission = granted
        viewModel.refreshDocuments(force = false)
    }

    var showRenameDialogFor by remember { mutableStateOf<PdfEntity?>(null) }
    var showPinDialogFor by remember { mutableStateOf<PdfEntity?>(null) }
    var showDetailsDialogFor by remember { mutableStateOf<PdfEntity?>(null) }
    var showDeleteConfirmFor by remember { mutableStateOf<PdfEntity?>(null) }
    var showMultiDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showManageLabelsDialog by remember { mutableStateOf(false) }
    var assignLabelsForEntity by remember { mutableStateOf<PdfEntity?>(null) }
    var showBulkAssignLabelsSheet by remember { mutableStateOf(false) }
    var transferMode by remember { mutableStateOf<FolderTransferMode?>(null) }
    var transferPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showAllBookmarksDialog by remember { mutableStateOf(false) }
    var previewEntityForSheet by remember { mutableStateOf<PdfEntity?>(null) }
    var isGridView by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val isAnyScrolling = listState.isScrollInProgress || gridState.isScrollInProgress
    val categoryBarController = rememberAutoHideCategoryBarController(
        isScrolling = isAnyScrolling,
        autoHideDelayMs = categoryAutoHideDelayMs
    )

    var previousTopPath by remember { mutableStateOf<String?>(null) }
    val currentTopPath = displayedItems.firstOrNull()?.path

    LaunchedEffect(sortScrollTrigger) {
        if (sortScrollTrigger > 0) {
            if (isGridView) {
                gridState.animateScrollToItem(0)
            } else {
                listState.animateScrollToItem(0)
            }
        }
    }

    // Keep newly inserted/created top files immediately visible (prevents Compose key-anchoring from hiding index 0 above the fold)
    LaunchedEffect(currentTopPath, isGridView) {
        val prev = previousTopPath
        if (prev != null && currentTopPath != null && currentTopPath != prev) {
            val prevNewIndex = displayedItems.indexOfFirst { it.path == prev }
            val currentFirstVisible = if (isGridView) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
            val wasAnchoredAtOldTop = prevNewIndex > 0 && currentFirstVisible in 0..prevNewIndex
            val wasAtTop = currentFirstVisible <= 1
            if (wasAnchoredAtOldTop || (wasAtTop && sortMode == SortMode.DATE_DESC)) {
                if (isGridView) {
                    gridState.scrollToItem(0)
                } else {
                    listState.scrollToItem(0)
                }
            }
        }
        previousTopPath = currentTopPath
    }

    val onQuickPreviewAction = remember { { entity: PdfEntity -> previewEntityForSheet = entity } }
    val onToggleFavoriteAction = remember(viewModel) { { entity: PdfEntity -> viewModel.toggleFavorite(entity) } }
    val onRenameAction = remember { { entity: PdfEntity -> showRenameDialogFor = entity } }
    val onDeleteAction = remember { { entity: PdfEntity -> showDeleteConfirmFor = entity } }
    val onSetPinAction = remember { { entity: PdfEntity -> showPinDialogFor = entity } }
    val onShowDetailsAction = remember { { entity: PdfEntity -> showDetailsDialogFor = entity } }
    val onShareAction = remember(context) { { entity: PdfEntity -> shareDocument(context, entity) } }
    val onToggleSelectAction = remember(viewModel) { { entity: PdfEntity -> viewModel.toggleSelection(entity.path) } }
    val onEnterMultiSelectAction = remember(viewModel) { { entity: PdfEntity -> viewModel.enterMultiSelectMode(entity.path) } }
    val onAssignLabelsAction = remember { { entity: PdfEntity -> assignLabelsForEntity = entity } }
    val onMoveToFolderAction = remember {
        { entity: PdfEntity ->
            transferPaths = listOf(entity.path)
            transferMode = FolderTransferMode.MOVE
        }
    }
    val onCopyToFolderAction = remember {
        { entity: PdfEntity ->
            transferPaths = listOf(entity.path)
            transferMode = FolderTransferMode.COPY
        }
    }
    val onQuickOrganizeAction = remember(viewModel) { { entity: PdfEntity -> viewModel.requestQuickPdfTool(PdfViewModel.QuickPdfToolRequest.Organize(entity)) } }
    val onQuickSplitAction = remember(viewModel) { { entity: PdfEntity -> viewModel.requestQuickPdfTool(PdfViewModel.QuickPdfToolRequest.Split(entity)) } }
    val onQuickMergeAction = remember(viewModel) { { entity: PdfEntity -> viewModel.requestQuickPdfTool(PdfViewModel.QuickPdfToolRequest.Merge(entity)) } }
    val onQuickWordAction = remember(viewModel) { { entity: PdfEntity -> viewModel.requestQuickPdfTool(PdfViewModel.QuickPdfToolRequest.ConvertToWord(entity)) } }

    // Folder picker: loads file and directly opens it without bottom "imported" toast
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.importPdfAndOpen(it) { openedEntity ->
                onOpenDocument(openedEntity)
            }
        }
    }

    // External storage / USB OTG pen drive folder picker (persisted SAF tree)
    val externalTreePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            viewModel.connectExternalTree(treeUri) { count ->
                val msg = if (count > 0) {
                    "$count documents connected from external drive"
                } else {
                    "Folder connected (no supported documents found)"
                }
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .autoRevealCategoryOnTouch(categoryBarController),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 860.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (isMultiSelectMode) {
                                val visiblePaths = remember(displayedItems) { displayedItems.map { it.path } }
                                val allVisibleSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in selectedPaths }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .padding(horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { viewModel.exitMultiSelectMode() },
                                                modifier = Modifier.testTag("exit_multi_select_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Cancel Selection",
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Text(
                                                text = if (selectedPaths.isEmpty()) "Select files" else "${selectedPaths.size} selected",
                                                style = TextStyle(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = visiblePaths.isNotEmpty()) {
                                                    viewModel.toggleSelectAll(visiblePaths)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                .testTag("select_all_checkbox")
                                        ) {
                                            Checkbox(
                                                checked = allVisibleSelected,
                                                onCheckedChange = null,
                                                enabled = visiblePaths.isNotEmpty(),
                                                colors = CheckboxDefaults.colors(checkedColor = BrandPrimary),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "All",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (visiblePaths.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val hasSelection = selectedPaths.isNotEmpty()
                                        Surface(
                                            onClick = {
                                                if (hasSelection) {
                                                    transferPaths = selectedPaths.toList()
                                                    transferMode = FolderTransferMode.MOVE
                                                }
                                            },
                                            enabled = hasSelection,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (hasSelection) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.testTag("bulk_move_folder_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                                    contentDescription = "Move to Folder",
                                                    tint = if (hasSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Move",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = {
                                                if (hasSelection) {
                                                    transferPaths = selectedPaths.toList()
                                                    transferMode = FolderTransferMode.COPY
                                                }
                                            },
                                            enabled = hasSelection,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (hasSelection) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.testTag("bulk_copy_folder_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ContentCopy,
                                                    contentDescription = "Copy to Folder",
                                                    tint = if (hasSelection) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Copy",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasSelection) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = {
                                                if (hasSelection) {
                                                    val entities = displayedItems.filter { it.path in selectedPaths }
                                                    shareMultipleDocuments(context, entities)
                                                }
                                            },
                                            enabled = hasSelection,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (hasSelection) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.testTag("bulk_share_selected_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Share,
                                                    contentDescription = "Share Selected",
                                                    tint = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Share",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }

                                        Surface(
                                            onClick = {
                                                if (hasSelection) {
                                                    showBulkAssignLabelsSheet = true
                                                }
                                            },
                                            enabled = hasSelection,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (hasSelection) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.testTag("bulk_assign_folder_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Folder,
                                                    contentDescription = "Tags",
                                                    tint = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Tags",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasSelection) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                        }

                                        Button(
                                            onClick = {
                                                if (hasSelection) {
                                                    showMultiDeleteConfirmDialog = true
                                                }
                                            },
                                            enabled = hasSelection,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = BrandCrimson,
                                                contentColor = Color.White,
                                                disabledContainerColor = MaterialTheme.colorScheme.outline,
                                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(36.dp)
                                                .testTag("delete_selected_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete Selected",
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (selectedPaths.isEmpty()) "Delete" else "Delete (${selectedPaths.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Image(
                                            painter = painterResource(id = R.drawable.narayani_pdf_logo_1793504887925),
                                            contentDescription = "Narayani Logo",
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "Narayani PDF",
                                                style = TextStyle(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 16.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.testTag("auto_sync_status_badge")
                                            ) {
                                                Text(
                                                    text = "${displayedItems.size} docs",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (isAutoSyncActive) {
                                                    Spacer(modifier = Modifier.width(5.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.Sync,
                                                        contentDescription = "Background storage sync active",
                                                        tint = Color(0xFF16A34A),
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Text(
                                                        text = if (autoSyncCount > 0) "Synced" else "Auto-Sync",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = Color(0xFF16A34A)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Right actions (Bookmarks, Refresh, Sort, Grid/List, Open Document)
                                    Row(verticalAlignment = Alignment.CenterVertically) {

                                        Box(contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = { showAllBookmarksDialog = true },
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .testTag("library_bookmarks_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Bookmarks,
                                                    contentDescription = "Saved Bookmarks",
                                                    tint = if (allBookmarks.isNotEmpty()) BrandCrimson else BrandPrimary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            if (allBookmarks.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 5.dp, end = 5.dp)
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(BrandCrimson)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { viewModel.refreshDocuments(force = true) },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("refresh_documents_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Scan Storage",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }

                                        val isCustomSortActive = sortMode != SortMode.DATE_DESC
                                        Box(contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = { showSortSheet = true },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isCustomSortActive) BrandPrimaryContainer else Color.Transparent
                                                    )
                                                    .testTag("sort_documents_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Sort,
                                                    contentDescription = "Sort Documents",
                                                    tint = BrandPrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            if (isCustomSortActive) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 6.dp, end = 6.dp)
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(BrandPrimary)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { isGridView = !isGridView },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("toggle_grid_list_view_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isGridView) Icons.Default.ViewList else Icons.Default.GridView,
                                                contentDescription = if (isGridView) "Switch to List View" else "Switch to Grid View",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        val hasUsbOrTree = removableVolumes.isNotEmpty() || connectedExternalTrees.isNotEmpty()
                                        Box(contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = {
                                                    viewModel.refreshExternalStorageState()
                                                    showExternalStorageDialog = true
                                                },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("external_usb_storage_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Usb,
                                                    contentDescription = "USB / Pen Drive Storage",
                                                    tint = if (hasUsbOrTree) Color(0xFF0F766E) else BrandPrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            if (hasUsbOrTree) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(top = 8.dp, end = 8.dp)
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF16A34A))
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                filePicker.launch(SUPPORTED_DOCUMENT_MIME_TYPES)
                                            },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("open_folder_file_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.FolderOpen,
                                                contentDescription = "Open File",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                    // Compact Search Box
                    CompactSearchBox(
                        query = searchQuery,
                        onQueryChange = {
                            categoryBarController.bumpVisibility()
                            viewModel.searchQuery.value = it
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )

                    // Auto In-Out Category Tabs (shows on touch/scroll, auto-hides when idle)
                    FileListCategoryTabsRow(
                        selectedTab = selectedTab,
                        visible = categoryBarController.isVisible,
                        onSelectTab = { tab ->
                            categoryBarController.bumpVisibility()
                            viewModel.selectedTab.value = tab
                        }
                    )

                    // Virtual Custom Folders & Tags Filter Strip
                    FolderAndTagFilterStrip(
                        folders = customFolders,
                        tags = customTags,
                        activeFolderId = activeFolderFilterId,
                        activeTagId = activeTagFilterId,
                        folderCounts = folderCounts,
                        tagCounts = tagCounts,
                        onSelectFolder = { viewModel.setActiveFolderFilter(it) },
                        onSelectTag = { viewModel.setActiveTagFilter(it) },
                        onOpenManage = { showManageLabelsDialog = true }
                    )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp)
            ) {
                // Document access prompt on Android 11+ when All Files permission is not granted yet
                if (!hasPermission && PermissionUtils.requiresDocumentAccessGrant()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("document_access_banner"),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFEFF6FF),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBFDBFE))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = BrandPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Document Access Permission",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = BrandPrimary
                                )
                                Text(
                                    text = "Allow document access to fetch PDF, Word, Excel, PPT & Text files automatically.",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { PermissionUtils.openStorageAccessSettings(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("grant_document_access_button")
                            ) {
                                Text("Allow", fontSize = 11.sp)
                            }
                        }
                    }
                }

                // USB OTG / Pen Drive detected banner
                if (!dismissedUsbBanner && removableVolumes.any { it.isMounted }) {
                    val driveNames = removableVolumes.filter { it.isMounted }.joinToString(", ") { it.label }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .testTag("usb_drive_detected_banner"),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFECFDF5),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6EE7B7))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Usb,
                                contentDescription = "External Drive",
                                tint = Color(0xFF047857),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "External Drive / Pen Drive Detected",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF065F46)
                                )
                                Text(
                                    text = "$driveNames • Tap Connect to view files",
                                    fontSize = 11.sp,
                                    color = Color(0xFF047857)
                                )
                            }
                            Button(
                                onClick = { showExternalStorageDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF047857)),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Connect", fontSize = 11.sp)
                            }
                            IconButton(
                                onClick = { dismissedUsbBanner = true },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color(0xFF065F46),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

            // Scanning indicator
            if (isScanning) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFEFF6FF),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBFDBFE))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = BrandPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Scanning device memory for documents...",
                            fontSize = 12.sp,
                            color = BrandPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (displayedItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isScanning) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                CircularProgressIndicator(color = BrandPrimary)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Scanning device memory for documents...",
                                    fontSize = 14.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = TextTertiary,
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        "No files match \"$searchQuery\""
                                    } else {
                                        "No documents loaded yet — browse or scan device documents"
                                    },
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!hasPermission && PermissionUtils.requiresDocumentAccessGrant()) {
                                        Button(
                                            onClick = { PermissionUtils.openStorageAccessSettings(context) },
                                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.testTag("empty_grant_document_access_button")
                                        ) {
                                            Text("Allow Access", fontSize = 13.sp)
                                        }
                                    } else {
                                        Button(
                                            onClick = { viewModel.refreshDocuments(force = true) },
                                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Scan Storage", fontSize = 13.sp)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            filePicker.launch(SUPPORTED_DOCUMENT_MIME_TYPES)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4B5563)),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Browse Folder", fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (isGridView) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 150.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = displayedItems,
                                key = { it.path },
                                contentType = { it.documentType }
                            ) { entity ->
                                DocumentGridItemCard(
                                    entity = entity,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isSelected = entity.path in selectedPaths,
                                    assignedFolder = documentFolderMap[entity.path]?.let { foldersById[it] },
                                    assignedTags = documentTagsMap[entity.path].orEmpty().mapNotNull { tagsById[it] },
                                    onClick = onOpenDocument,
                                    onToggleSelect = onToggleSelectAction,
                                    onEnterMultiSelect = onEnterMultiSelectAction,
                                    onQuickPreview = onQuickPreviewAction,
                                    onToggleFavorite = onToggleFavoriteAction,
                                    onRename = onRenameAction,
                                    onDelete = onDeleteAction,
                                    onSetPin = onSetPinAction,
                                    onShowDetails = onShowDetailsAction,
                                    onAssignLabels = onAssignLabelsAction,
                                    onMoveToFolder = onMoveToFolderAction,
                                    onCopyToFolder = onCopyToFolderAction,
                                    onQuickOrganize = onQuickOrganizeAction,
                                    onQuickSplit = onQuickSplitAction,
                                    onQuickMerge = onQuickMergeAction,
                                    onQuickConvertToWord = onQuickWordAction,
                                    onShare = onShareAction
                                )
                            }
                        }
                        LazyGridFastScrollbar(
                            gridState = gridState,
                            totalItemsCount = displayedItems.size,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            bubbleLabelProvider = { idx, total -> "${idx + 1} / $total" },
                            testTag = "file_grid_fast_scrollbar"
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = displayedItems,
                                key = { it.path },
                                contentType = { it.documentType }
                            ) { entity ->
                                DocumentItemCard(
                                    entity = entity,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isSelected = entity.path in selectedPaths,
                                    assignedFolder = documentFolderMap[entity.path]?.let { foldersById[it] },
                                    assignedTags = documentTagsMap[entity.path].orEmpty().mapNotNull { tagsById[it] },
                                    onClick = onOpenDocument,
                                    onToggleSelect = onToggleSelectAction,
                                    onEnterMultiSelect = onEnterMultiSelectAction,
                                    onQuickPreview = onQuickPreviewAction,
                                    onToggleFavorite = onToggleFavoriteAction,
                                    onRename = onRenameAction,
                                    onDelete = onDeleteAction,
                                    onSetPin = onSetPinAction,
                                    onShowDetails = onShowDetailsAction,
                                    onAssignLabels = onAssignLabelsAction,
                                    onMoveToFolder = onMoveToFolderAction,
                                    onCopyToFolder = onCopyToFolderAction,
                                    onQuickOrganize = onQuickOrganizeAction,
                                    onQuickSplit = onQuickSplitAction,
                                    onQuickMerge = onQuickMergeAction,
                                    onQuickConvertToWord = onQuickWordAction,
                                    onShare = onShareAction
                                )
                            }
                        }
                        LazyListFastScrollbar(
                            listState = listState,
                            totalItemsCount = displayedItems.size,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            bubbleLabelProvider = { idx, total -> "${idx + 1} / $total" },
                            testTag = "file_list_fast_scrollbar"
                        )
                    }
                }
            }
        }
    }
    }

    // Dialogs
    showRenameDialogFor?.let { entity ->
        var newName by remember { mutableStateOf(entity.title.substringBeforeLast('.')) }
        AlertDialog(
            onDismissRequest = { showRenameDialogFor = null },
            title = { Text("Rename Document", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Document Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            viewModel.renamePdf(entity, newName)
                            showRenameDialogFor = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialogFor = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    showDeleteConfirmFor?.let { entity ->
        DeleteOptionsDialog(
            itemNames = listOf(entity.title),
            onMoveToRecycleBin = {
                showDeleteConfirmFor = null
                viewModel.deletePdf(entity)
            },
            onDeletePermanently = {
                showDeleteConfirmFor = null
                viewModel.permanentlyDeletePdf(entity)
            },
            onDismiss = { showDeleteConfirmFor = null }
        )
    }

    if (showMultiDeleteConfirmDialog && selectedPaths.isNotEmpty()) {
        val selectedNames = displayedItems
            .filter { it.path in selectedPaths }
            .map { it.title }
            .ifEmpty { selectedPaths.map { File(it).name } }
        DeleteOptionsDialog(
            itemNames = selectedNames,
            onMoveToRecycleBin = {
                showMultiDeleteConfirmDialog = false
                viewModel.deleteSelected()
            },
            onDeletePermanently = {
                showMultiDeleteConfirmDialog = false
                viewModel.permanentlyDeleteSelected()
            },
            onDismiss = { showMultiDeleteConfirmDialog = false }
        )
    }

    transferMode?.let { activeMode ->
        if (transferPaths.isNotEmpty()) {
            MoveOrCopyFolderSheet(
                mode = activeMode,
                selectedCount = transferPaths.size,
                folders = customFolders,
                folderCounts = folderCounts,
                onCreateFolder = { name, color -> viewModel.createFolder(name, color) },
                onConfirm = { targetFolderId, targetFolderName ->
                    val pathsToProcess = transferPaths
                    transferMode = null
                    transferPaths = emptyList()
                    if (activeMode == FolderTransferMode.MOVE) {
                        viewModel.moveDocumentsToFolder(pathsToProcess, targetFolderId, targetFolderName, exitSelection = true)
                    } else {
                        viewModel.copyDocumentsToFolder(pathsToProcess, targetFolderId, targetFolderName, exitSelection = true)
                    }
                },
                onDismiss = {
                    transferMode = null
                    transferPaths = emptyList()
                }
            )
        }
    }

    showPinDialogFor?.let { entity ->
        DocumentPinDialog(
            documentTitle = entity.title,
            isCurrentlyLocked = entity.isLocked,
            savedPassword = entity.password,
            onDismiss = { showPinDialogFor = null },
            onSavePin = { newPin ->
                viewModel.setLockPin(entity, newPin)
                showPinDialogFor = null
            },
            onRemoveLock = {
                viewModel.setLockPin(entity, "")
                showPinDialogFor = null
            }
        )
    }

    showDetailsDialogFor?.let { entity ->
        DocumentDetailsDialog(
            entity = entity,
            onDismiss = { showDetailsDialogFor = null }
        )
    }

    // Document Quick Preview Sheet before opening
    previewEntityForSheet?.let { entity ->
        DocumentQuickPreviewBottomSheet(
            entity = entity,
            onDismissRequest = { previewEntityForSheet = null },
            onOpenDocument = { doc ->
                previewEntityForSheet = null
                onOpenDocument(doc)
            },
            onToggleFavorite = { doc -> viewModel.toggleFavorite(doc) },
            onShareDocument = { doc -> shareDocument(context, doc) }
        )
    }

    if (showSortSheet) {
        SortOptionsBottomSheet(
            currentSortMode = sortMode,
            onSelectSortMode = { selected ->
                viewModel.setSortMode(selected)
                showSortSheet = false
            },
            onDismissRequest = { showSortSheet = false }
        )
    }

    AllSavedBookmarksDialog(
        visible = showAllBookmarksDialog,
        bookmarks = allBookmarks,
        allDocuments = allPdfs,
        onOpenBookmark = { doc, page ->
            viewModel.requestOpenDocumentAtPage(doc, page)
        },
        onDeleteBookmark = { path, page ->
            viewModel.removeBookmark(path, page)
        },
        onDismiss = { showAllBookmarksDialog = false }
    )

    if (showManageLabelsDialog) {
        ManageFoldersAndTagsDialog(
            folders = customFolders,
            tags = customTags,
            onCreateFolder = { name, color -> viewModel.createFolder(name, color) },
            onUpdateFolder = { id, name, color -> viewModel.updateFolder(id, name, color) },
            onDeleteFolder = { id -> viewModel.deleteFolder(id) },
            onCreateTag = { name, color -> viewModel.createTag(name, color) },
            onUpdateTag = { id, name, color -> viewModel.updateTag(id, name, color) },
            onDeleteTag = { id -> viewModel.deleteTag(id) },
            onDismiss = { showManageLabelsDialog = false }
        )
    }

    if (showExternalStorageDialog) {
        AlertDialog(
            onDismissRequest = { showExternalStorageDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Usb,
                        contentDescription = null,
                        tint = BrandPrimary
                    )
                    Text("Pen Drive / External Storage", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "पेनड्राइव या SD कार्ड की फाइलें देखने के लिए एक बार 'Connect Drive / Folder' दबाकर अपनी पेनड्राइव चुनें।",
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                    if (removableVolumes.isNotEmpty()) {
                        Text(
                            text = "Detected Drives:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        removableVolumes.forEach { vol ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFECFDF5),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Storage,
                                        contentDescription = null,
                                        tint = Color(0xFF047857),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${vol.label} • ${if (vol.isMounted) "Mounted" else "Unmounted"}",
                                        fontSize = 12.sp,
                                        color = Color(0xFF065F46)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No USB/SD drive detected automatically right now. You can still pick any external folder below.",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                    }
                    if (connectedExternalTrees.isNotEmpty()) {
                        Text(
                            text = "Connected External Folders:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        connectedExternalTrees.forEach { tree ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF1F5F9),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = tree.label,
                                        fontSize = 12.sp,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            viewModel.removeExternalTree(tree.uriString)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Disconnect folder",
                                            tint = BrandCrimson,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Button(
                        onClick = {
                            showExternalStorageDialog = false
                            externalTreePicker.launch(null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_external_drive_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connect Drive / Folder", fontSize = 13.sp)
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            showExternalStorageDialog = false
                            filePicker.launch(SUPPORTED_DOCUMENT_MIME_TYPES)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Pick Single File from USB", fontSize = 12.5.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExternalStorageDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    assignLabelsForEntity?.let { entity ->
        AssignFolderAndTagsSheet(
            title = entity.title,
            folders = customFolders,
            tags = customTags,
            initialFolderId = documentFolderMap[entity.path],
            initialTagIds = documentTagsMap[entity.path].orEmpty(),
            isBulkMode = false,
            onCreateFolder = { name, color -> viewModel.createFolder(name, color) },
            onCreateTag = { name, color -> viewModel.createTag(name, color) },
            onSave = { folderId, tagIds ->
                viewModel.setDocumentFolder(entity.path, folderId)
                viewModel.setDocumentTags(entity.path, tagIds)
                assignLabelsForEntity = null
            },
            onDismiss = { assignLabelsForEntity = null }
        )
    }

    if (showBulkAssignLabelsSheet && selectedPaths.isNotEmpty()) {
        val count = selectedPaths.size
        AssignFolderAndTagsSheet(
            title = "$count selected document${if (count == 1) "" else "s"}",
            folders = customFolders,
            tags = customTags,
            initialFolderId = null,
            initialTagIds = emptySet(),
            isBulkMode = true,
            onCreateFolder = { name, color -> viewModel.createFolder(name, color) },
            onCreateTag = { name, color -> viewModel.createTag(name, color) },
            onSave = { folderId, tagIds ->
                if (folderId != null) {
                    viewModel.setDocumentsFolder(selectedPaths, folderId)
                }
                tagIds.forEach { tagId ->
                    viewModel.addTagToDocuments(selectedPaths, tagId)
                }
                showBulkAssignLabelsSheet = false
                viewModel.exitMultiSelectMode()
            },
            onDismiss = { showBulkAssignLabelsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortOptionsBottomSheet(
    currentSortMode: SortMode,
    onSelectSortMode: (SortMode) -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .testTag("sort_options_bottom_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Sort Documents",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Active: ${currentSortMode.title}",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }

                if (currentSortMode != SortMode.DATE_DESC) {
                    TextButton(
                        onClick = { onSelectSortMode(SortMode.DATE_DESC) },
                        modifier = Modifier.testTag("reset_sort_button")
                    ) {
                        Text(
                            text = "Reset",
                            color = BrandPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            SortGroup.entries.forEachIndexed { index, group ->
                if (index > 0) {
                    HorizontalDivider(
                        color = WhiteMixBorder,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                Text(
                    text = group.label.uppercase(Locale.ENGLISH),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextTertiary,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                )

                val groupModes = SortMode.entries.filter { it.group == group }
                groupModes.forEach { mode ->
                    val isSelected = mode == currentSortMode
                    val isDescending = mode == SortMode.DATE_DESC ||
                        mode == SortMode.NAME_DESC ||
                        mode == SortMode.SIZE_DESC
                    val groupIcon = when (group) {
                        SortGroup.DATE -> Icons.Default.CalendarToday
                        SortGroup.NAME -> Icons.Default.SortByAlpha
                        SortGroup.SIZE -> Icons.Default.Storage
                    }

                    Surface(
                        onClick = { onSelectSortMode(mode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) BrandPrimaryContainer else Color.Transparent,
                        border = if (isSelected) {
                            androidx.compose.foundation.BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.35f))
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .testTag("sort_option_${mode.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = groupIcon,
                                contentDescription = null,
                                tint = if (isSelected) BrandOnPrimaryContainer else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) BrandOnPrimaryContainer else TextPrimary
                                )
                                Text(
                                    text = mode.subtitle,
                                    fontSize = 11.sp,
                                    color = if (isSelected) BrandOnPrimaryContainer.copy(alpha = 0.8f) else TextSecondary
                                )
                            }

                            Icon(
                                imageVector = if (isDescending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                                contentDescription = if (isDescending) "Descending" else "Ascending",
                                tint = if (isSelected) BrandPrimary else TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )

                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CompactSearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    Surface(
        modifier = modifier
            .height(38.dp)
            .testTag("compact_search_box"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    if (query.isEmpty()) {
                        Text(
                            text = "Search documents by name...",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    innerTextField()
                }
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear",
                        tint = TextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private val threadLocalDateFormat = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
}

private fun formatListDate(timestamp: Long): String {
    return threadLocalDateFormat.get()?.format(Date(timestamp)) ?: ""
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentItemCard(
    entity: PdfEntity,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    assignedFolder: CustomFolderEntity? = null,
    assignedTags: List<CustomTagEntity> = emptyList(),
    onClick: (PdfEntity) -> Unit,
    onToggleSelect: (PdfEntity) -> Unit = {},
    onEnterMultiSelect: (PdfEntity) -> Unit = {},
    onQuickPreview: (PdfEntity) -> Unit,
    onToggleFavorite: (PdfEntity) -> Unit,
    onRename: (PdfEntity) -> Unit,
    onDelete: (PdfEntity) -> Unit,
    onSetPin: (PdfEntity) -> Unit,
    onShowDetails: (PdfEntity) -> Unit = {},
    onAssignLabels: (PdfEntity) -> Unit = {},
    onMoveToFolder: (PdfEntity) -> Unit = {},
    onCopyToFolder: (PdfEntity) -> Unit = {},
    onQuickOrganize: (PdfEntity) -> Unit = {},
    onQuickSplit: (PdfEntity) -> Unit = {},
    onQuickMerge: (PdfEntity) -> Unit = {},
    onQuickConvertToWord: (PdfEntity) -> Unit = {},
    onShare: (PdfEntity) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val formattedSize = remember(entity.sizeBytes) {
        Formatter.formatFileSize(context, entity.sizeBytes)
    }
    val formattedDate = remember(entity.lastModifiedTimestamp) {
        formatListDate(entity.lastModifiedTimestamp)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("document_card_${entity.title}")
            .combinedClickable(
                onClick = {
                    if (isMultiSelectMode) onToggleSelect(entity) else onClick(entity)
                },
                onLongClick = {
                    if (!isMultiSelectMode) menuExpanded = true else onToggleSelect(entity)
                }
            ),
        shape = RoundedCornerShape(10.dp),
        color = if (isMultiSelectMode && isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isMultiSelectMode && isSelected) 1.5.dp else 1.dp,
            color = if (isMultiSelectMode && isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(visible = isMultiSelectMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect(entity) },
                        colors = CheckboxDefaults.colors(checkedColor = BrandPrimary),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("checkbox_${entity.title}")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }

            // First-Page Real Rendered Thumbnail Preview - tap to quick preview, long-press opens menu
            DocumentThumbnailView(
                entity = entity,
                width = 46.dp,
                height = 58.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .combinedClickable(
                        onClick = {
                            if (isMultiSelectMode) onToggleSelect(entity) else onQuickPreview(entity)
                        },
                        onLongClick = {
                            if (!isMultiSelectMode) menuExpanded = true else onToggleSelect(entity)
                        }
                    )
            )

            Spacer(modifier = Modifier.width(12.dp))

            // Details
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entity.title,
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entity.isLocked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = Color(0xFFEA580C),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formattedSize,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = " • ",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formattedDate,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = " • ${entity.folderName}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (assignedFolder != null || assignedTags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        assignedFolder?.let { folder ->
                            val accent = Color(folder.colorHex)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.13f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = folder.name,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        assignedTags.take(2).forEach { tag ->
                            val accent = Color(tag.colorHex)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "#${tag.name}",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                        if (assignedTags.size > 2) {
                            Text(
                                text = "+${assignedTags.size - 2}",
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (!isMultiSelectMode) {
                // Favorite Button
                IconButton(
                    onClick = { onToggleFavorite(entity) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (entity.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (entity.isFavorite) BrandCrimson else TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // More Menu
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Menu",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (menuExpanded) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Select", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    menuExpanded = false
                                    onEnterMultiSelect(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.CheckBox, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("menu_select_${entity.title}")
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            DropdownMenuItem(
                                text = { Text("Move to Folder") },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToFolder(entity)
                                },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("menu_move_folder_${entity.title}")
                            )
                            DropdownMenuItem(
                                text = { Text("Copy to Folder") },
                                onClick = {
                                    menuExpanded = false
                                    onCopyToFolder(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("menu_copy_folder_${entity.title}")
                            )
                            DropdownMenuItem(
                                text = { Text("Folder & Tags") },
                                onClick = {
                                    menuExpanded = false
                                    onAssignLabels(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("menu_folder_tags_${entity.title}")
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Preview") },
                                onClick = {
                                    menuExpanded = false
                                    onQuickPreview(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp)) }
                            )
                            DropdownMenuItem(
                                text = { Text("Details") },
                                onClick = {
                                    menuExpanded = false
                                    onShowDetails(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Info, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("menu_details_${entity.title}")
                            )
                            if (entity.documentType == DocumentType.PDF) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                DropdownMenuItem(
                                    text = { Text("Convert to Word (.docx)") },
                                    onClick = {
                                        menuExpanded = false
                                        onQuickConvertToWord(entity)
                                    },
                                    leadingIcon = { Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("menu_pdf_to_word_${entity.title}")
                                )
                                DropdownMenuItem(
                                    text = { Text("Split PDF (Lossless)") },
                                    onClick = {
                                        menuExpanded = false
                                        onQuickSplit(entity)
                                    },
                                    leadingIcon = { Icon(Icons.Default.CallSplit, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("menu_split_pdf_${entity.title}")
                                )
                                DropdownMenuItem(
                                    text = { Text("Organize Pages") },
                                    onClick = {
                                        menuExpanded = false
                                        onQuickOrganize(entity)
                                    },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("menu_organize_pdf_${entity.title}")
                                )
                                DropdownMenuItem(
                                    text = { Text("Merge with PDF...") },
                                    onClick = {
                                        menuExpanded = false
                                        onQuickMerge(entity)
                                    },
                                    leadingIcon = { Icon(Icons.Default.CallMerge, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("menu_merge_pdf_${entity.title}")
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            }
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = {
                                    menuExpanded = false
                                    onShare(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp)) }
                            )
                            if (entity.documentType != DocumentType.OTHER) {
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    onClick = {
                                        menuExpanded = false
                                        com.example.pdf.PdfPrintHelper.printDocument(context, entity)
                                    },
                                    leadingIcon = { Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp)) }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = {
                                    menuExpanded = false
                                    onRename(entity)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (entity.isLocked) "Change PIN" else "Lock with PIN") },
                                onClick = {
                                    menuExpanded = false
                                    onSetPin(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp)) }
                            )

                            DropdownMenuItem(
                                text = { Text("Delete", color = BrandCrimson) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete(entity)
                                },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = BrandCrimson, modifier = Modifier.size(18.dp)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2-Column Grid Item Card with prominent Cover Page Thumbnail Preview
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentGridItemCard(
    entity: PdfEntity,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    assignedFolder: CustomFolderEntity? = null,
    assignedTags: List<CustomTagEntity> = emptyList(),
    onClick: (PdfEntity) -> Unit,
    onToggleSelect: (PdfEntity) -> Unit = {},
    onEnterMultiSelect: (PdfEntity) -> Unit = {},
    onQuickPreview: (PdfEntity) -> Unit,
    onToggleFavorite: (PdfEntity) -> Unit,
    onRename: (PdfEntity) -> Unit,
    onDelete: (PdfEntity) -> Unit,
    onSetPin: (PdfEntity) -> Unit,
    onShowDetails: (PdfEntity) -> Unit = {},
    onAssignLabels: (PdfEntity) -> Unit = {},
    onMoveToFolder: (PdfEntity) -> Unit = {},
    onCopyToFolder: (PdfEntity) -> Unit = {},
    onQuickOrganize: (PdfEntity) -> Unit = {},
    onQuickSplit: (PdfEntity) -> Unit = {},
    onQuickMerge: (PdfEntity) -> Unit = {},
    onQuickConvertToWord: (PdfEntity) -> Unit = {},
    onShare: (PdfEntity) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val formattedSize = remember(entity.sizeBytes) {
        Formatter.formatFileSize(context, entity.sizeBytes)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("document_grid_card_${entity.title}")
            .combinedClickable(
                onClick = {
                    if (isMultiSelectMode) onToggleSelect(entity) else onClick(entity)
                },
                onLongClick = {
                    if (!isMultiSelectMode) menuExpanded = true else onToggleSelect(entity)
                }
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (isMultiSelectMode && isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isMultiSelectMode && isSelected) 1.5.dp else 1.dp,
            color = if (isMultiSelectMode && isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            // Large Thumbnail Preview - tap to quick preview, long press opens menu
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFF3F4F6))
                    .combinedClickable(
                        onClick = {
                            if (isMultiSelectMode) onToggleSelect(entity) else onQuickPreview(entity)
                        },
                        onLongClick = {
                            if (!isMultiSelectMode) menuExpanded = true else onToggleSelect(entity)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                DocumentThumbnailView(
                    entity = entity,
                    width = 130.dp,
                    height = 145.dp,
                    modifier = Modifier.fillMaxSize()
                )

                if (isMultiSelectMode) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.94f),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect(entity) },
                            colors = CheckboxDefaults.colors(checkedColor = BrandPrimary),
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("grid_checkbox_${entity.title}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Document Title
            Text(
                text = entity.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Meta & Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formattedSize,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!isMultiSelectMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onToggleFavorite(entity) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = if (entity.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (entity.isFavorite) BrandCrimson else TextTertiary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            if (menuExpanded) {
                                DropdownMenu(
                                    expanded = true,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Select", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                                        onClick = {
                                            menuExpanded = false
                                            onEnterMultiSelect(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.CheckBox, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("grid_menu_select_${entity.title}")
                                    )
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                    DropdownMenuItem(
                                        text = { Text("Move to Folder") },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveToFolder(entity)
                                        },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null, modifier = Modifier.size(18.dp)) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copy to Folder") },
                                        onClick = {
                                            menuExpanded = false
                                            onCopyToFolder(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(18.dp)) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Folder & Tags") },
                                        onClick = {
                                            menuExpanded = false
                                            onAssignLabels(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(18.dp)) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Quick Preview") },
                                        onClick = {
                                            menuExpanded = false
                                            onQuickPreview(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp)) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Details") },
                                        onClick = {
                                            menuExpanded = false
                                            onShowDetails(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Info, null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("grid_menu_details_${entity.title}")
                                    )
                                    if (entity.documentType == DocumentType.PDF) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                        DropdownMenuItem(
                                            text = { Text("Convert to Word (.docx)") },
                                            onClick = {
                                                menuExpanded = false
                                                onQuickConvertToWord(entity)
                                            },
                                            leadingIcon = { Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp)) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Split PDF (Lossless)") },
                                            onClick = {
                                                menuExpanded = false
                                                onQuickSplit(entity)
                                            },
                                            leadingIcon = { Icon(Icons.Default.CallSplit, null, modifier = Modifier.size(18.dp)) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Organize Pages") },
                                            onClick = {
                                                menuExpanded = false
                                                onQuickOrganize(entity)
                                            },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, null, modifier = Modifier.size(18.dp)) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Merge with PDF...") },
                                            onClick = {
                                                menuExpanded = false
                                                onQuickMerge(entity)
                                            },
                                            leadingIcon = { Icon(Icons.Default.CallMerge, null, modifier = Modifier.size(18.dp)) }
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Share") },
                                        onClick = {
                                            menuExpanded = false
                                            onShare(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp)) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            menuExpanded = false
                                            onRename(entity)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (entity.isLocked) "Change PIN" else "Lock with PIN") },
                                        onClick = {
                                            menuExpanded = false
                                            onSetPin(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp)) }
                                    )

                                    DropdownMenuItem(
                                        text = { Text("Delete", color = BrandCrimson) },
                                        onClick = {
                                            menuExpanded = false
                                            onDelete(entity)
                                        },
                                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = BrandCrimson, modifier = Modifier.size(18.dp)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val SUPPORTED_DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-word.document.macroEnabled.12",
    "application/vnd.oasis.opendocument.text",
    "application/rtf",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel.sheet.macroEnabled.12",
    "application/vnd.oasis.opendocument.spreadsheet",
    "text/csv",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
    "application/vnd.oasis.opendocument.presentation",
    "text/plain",
    "text/markdown"
)

private fun shareDocument(context: Context, entity: PdfEntity) {
    shareMultipleDocuments(context, listOf(entity))
}

internal fun shareMultipleDocuments(context: Context, entities: List<PdfEntity>) {
    if (entities.isEmpty()) return
    try {
        val uris = ArrayList<Uri>()
        for (entity in entities) {
            val file = File(entity.path)
            val uri = if (file.exists()) {
                FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            } else if (entity.uriString.startsWith("content://")) {
                Uri.parse(entity.uriString)
            } else {
                null
            }
            if (uri != null) uris.add(uri)
        }
        if (uris.isEmpty()) return

        val intent = if (uris.size == 1) {
            val first = entities.first()
            Intent(Intent.ACTION_SEND).apply {
                type = when (first.documentType) {
                    DocumentType.PDF -> "application/pdf"
                    DocumentType.WORD -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    DocumentType.EXCEL -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    DocumentType.PPT -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    DocumentType.TEXT -> "text/plain"
                    DocumentType.OTHER -> "*/*"
                }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val allSameType = entities.map { it.documentType }.distinct().size == 1
            val mimeType = if (allSameType) {
                when (entities.first().documentType) {
                    DocumentType.PDF -> "application/pdf"
                    DocumentType.WORD -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    DocumentType.EXCEL -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    DocumentType.PPT -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    DocumentType.TEXT -> "text/plain"
                    DocumentType.OTHER -> "*/*"
                }
            } else {
                "*/*"
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, if (uris.size == 1) "Share Document" else "Share ${uris.size} Documents"))
    } catch (e: Exception) {
        e.printStackTrace()
    }
}
