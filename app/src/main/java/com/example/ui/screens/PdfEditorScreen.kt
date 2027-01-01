package com.example.ui.screens

import android.app.Activity
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobManager
import com.example.analytics.AppAnalytics
import com.example.pdf.PageEditState
import com.example.pdf.PdfEditorHelper
import com.example.pdf.SignatureAnnotation
import com.example.pdf.StampAnnotation
import com.example.pdf.TextAnnotation
import com.example.pdf.WatermarkConfig
import com.example.pdf.render.PdfRenderEngine
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.PdfPageNavigationPill
import com.example.ui.components.PdfZoomMath
import com.example.ui.components.SmoothZoomableBox
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

enum class EditorToolMode {
    VIEW, EDIT_WORD, DRAW, HIGHLIGHT, TEXT, SIGNATURE, STAMP, WATERMARK
}

private data class EditorHistorySnapshot(
    val pages: Map<Int, PageEditState>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditorScreen(
    file: File,
    viewModel: PdfViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialPage: Int = 1
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val activity = context as? Activity

    var activeTool by remember { mutableStateOf(EditorToolMode.EDIT_WORD) }
    var selectedColor by remember { mutableStateOf(0xFF1E3A8A) }
    var selectedHighlightColor by remember { mutableStateOf(0xFFFFEE58) }
    var strokeWidth by remember { mutableFloatStateOf(5f) }

    var renderEngine by remember { mutableStateOf<PdfRenderEngine?>(null) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPageIndex by remember { mutableIntStateOf((initialPage - 1).coerceAtLeast(0)) }
    var isLoadingDocument by remember { mutableStateOf(true) }
    var loadErrorMessage by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val pageEditStates = remember { mutableStateMapOf<Int, PageEditState>() }
    var selectedAnnotationId by remember { mutableStateOf<String?>(null) }

    // Text dialog state: adding at (pageIdx, xPercent, yPercent) or editing (pageIdx, TextAnnotation)
    var pendingTextTarget by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var editingTextTarget by remember { mutableStateOf<Pair<Int, TextAnnotation>?>(null) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showStampDialog by remember { mutableStateOf(false) }
    var showWatermarkDialog by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showFormFillDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    // Direct On-Screen Inline Word Editing with Auto-Reflow (MS Word style — no popup box!)
    var editableLinesByPage by remember(file.absolutePath) {
        mutableStateOf<Map<Int, List<com.example.pdf.edit.EditablePdfLine>>>(emptyMap())
    }
    var activeDirectEdit by remember { mutableStateOf<ActiveDirectInlineEdit?>(null) }

    LaunchedEffect(file.absolutePath) {
        val (_, layouts) = com.example.pdf.text.PdfTextExtractor.extractAllTextWithLayouts(file, context)
        if (layouts.isNotEmpty()) {
            editableLinesByPage = layouts.mapValues { (_, layout) ->
                com.example.pdf.edit.PdfInlineReflowEngine.buildEditableLines(layout)
            }
        }
    }

    DisposableEffect(file.absolutePath) {
        isLoadingDocument = true
        loadErrorMessage = null
        pageCount = 0
        try {
            if (!file.exists() || !file.canRead() || file.length() <= 0L) {
                loadErrorMessage = "This PDF file could not be found or read."
            } else {
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(descriptor)
                val engine = PdfRenderEngine(pdfRenderer)
                pfd = descriptor
                renderer = pdfRenderer
                renderEngine = engine
                pageCount = pdfRenderer.pageCount
                if (pdfRenderer.pageCount <= 0) {
                    loadErrorMessage = "This PDF has no editable pages."
                } else {
                    engine.prefetchSurroundingPages(0)
                }
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
            loadErrorMessage = "This PDF is password-protected or locked and cannot be edited."
        } catch (e: Exception) {
            e.printStackTrace()
            loadErrorMessage = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Unable to open this PDF for editing."
        } finally {
            isLoadingDocument = false
        }
        onDispose {
            runCatching { renderEngine?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            renderEngine = null
            renderer = null
            pfd = null
        }
    }

    LaunchedEffect(listState, pageCount, renderEngine) {
        if (pageCount <= 0) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: listState.firstVisibleItemIndex
        }
            .distinctUntilChanged()
            .collect { centeredIndex ->
                val safeIdx = centeredIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                currentPageIndex = safeIdx
                renderEngine?.prefetchSurroundingPages(safeIdx)
            }
    }

    val undoStack = remember { mutableStateListOf<EditorHistorySnapshot>() }
    val redoStack = remember { mutableStateListOf<EditorHistorySnapshot>() }

    fun getOrCreatePageState(pageIdx: Int): PageEditState =
        pageEditStates[pageIdx] ?: PageEditState(
            pageId = "page_$pageIdx",
            originalPageIndex = pageIdx
        )

    fun recordHistoryState() {
        undoStack.add(EditorHistorySnapshot(pageEditStates.toMap()))
        if (undoStack.size > 50) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }

    fun applySnapshot(snapshot: EditorHistorySnapshot) {
        pageEditStates.clear()
        pageEditStates.putAll(snapshot.pages)
        selectedAnnotationId = null
    }

    LaunchedEffect(file.absolutePath) {
        AdMobManager.loadInterstitial(context.applicationContext)
    }

    LaunchedEffect(file.absolutePath, pageCount) {
        if (pageCount > 0 && initialPage > 1) {
            val targetIdx = (initialPage - 1).coerceIn(0, pageCount - 1)
            currentPageIndex = targetIdx
            listState.scrollToItem(targetIdx)
        }
    }

    fun commitDirectEdit() {
        val editing = activeDirectEdit ?: return
        val existingEdit = pageEditStates[editing.pageIndex]?.inlineTextEdits?.firstOrNull { it.id == editing.line.id }
        val changedFromOriginal = editing.draftText.trim() != editing.line.text.trim()
        val changedFromExisting = existingEdit != null && (
            editing.draftText.trim() != existingEdit.editedLineText.trim() ||
                editing.isBold != existingEdit.isBold ||
                editing.textColorArgb != existingEdit.textColorArgb ||
                editing.renderAsKrutiDev != existingEdit.renderAsKrutiDev
            )
        if (changedFromExisting || (existingEdit == null && changedFromOriginal)) {
            recordHistoryState()
            val newEdit = com.example.pdf.edit.PdfInlineReflowEngine.createInlineEdit(
                id = editing.line.id,
                line = editing.line,
                editedText = editing.draftText,
                bitmap = editing.bitmap,
                isBold = editing.isBold,
                overrideTextColorArgb = editing.textColorArgb,
                renderAsKrutiDev = editing.renderAsKrutiDev
            )
            val state = getOrCreatePageState(editing.pageIndex)
            val updated = state.inlineTextEdits.filterNot { it.id == editing.line.id } + newEdit
            pageEditStates[editing.pageIndex] = state.copy(inlineTextEdits = updated)
        }
        activeDirectEdit = null
    }

    val handleBack: () -> Unit = {
        if (activeDirectEdit != null) {
            keyboardController?.hide()
            commitDirectEdit()
        } else if (activity != null) {
            AdMobManager.showBackPressInterstitial(activity) { onBack() }
        } else {
            onBack()
        }
    }

    BackHandler { handleBack() }

    fun undo() {
        commitDirectEdit()
        if (undoStack.isNotEmpty()) {
            val previous = undoStack.removeAt(undoStack.lastIndex)
            redoStack.add(EditorHistorySnapshot(pageEditStates.toMap()))
            applySnapshot(previous)
            Toast.makeText(context, "Action Undone", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Nothing to undo", Toast.LENGTH_SHORT).show()
        }
    }

    fun redo() {
        commitDirectEdit()
        if (redoStack.isNotEmpty()) {
            val next = redoStack.removeAt(redoStack.lastIndex)
            undoStack.add(EditorHistorySnapshot(pageEditStates.toMap()))
            applySnapshot(next)
            Toast.makeText(context, "Action Redone", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Nothing to redo", Toast.LENGTH_SHORT).show()
        }
    }

    val isDrawingTool = activeTool == EditorToolMode.DRAW || activeTool == EditorToolMode.HIGHLIGHT

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = WhiteMixBackground,
        topBar = {
            Surface(color = WhiteMixSurface, shadowElevation = 1.dp) {
                Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            IconButton(
                                onClick = handleBack,
                                modifier = Modifier.size(36.dp).testTag("editor_back_button")
                            ) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Edit: ${file.nameWithoutExtension}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (pageCount > 1) {
                                Text(
                                    text = "${currentPageIndex + 1}/$pageCount",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showGoToPageDialog = true }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }

                            IconButton(
                                onClick = { undo() },
                                modifier = Modifier.size(36.dp).testTag("editor_undo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Undo",
                                    tint = if (undoStack.isNotEmpty()) BrandPrimary else TextSecondary.copy(alpha = 0.5f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { redo() },
                                modifier = Modifier.size(36.dp).testTag("editor_redo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = "Redo",
                                    tint = if (redoStack.isNotEmpty()) BrandPrimary else TextSecondary.copy(alpha = 0.5f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    recordHistoryState()
                                    val current = getOrCreatePageState(currentPageIndex)
                                    pageEditStates[currentPageIndex] = current.copy(
                                        rotationDegrees = (current.rotationDegrees + 90) % 360
                                    )
                                },
                                modifier = Modifier.size(36.dp).testTag("editor_rotate_button")
                            ) {
                                Icon(
                                    Icons.Default.RotateRight,
                                    contentDescription = "Rotate",
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    commitDirectEdit()
                                    isSaving = true
                                    val outDir = File(context.filesDir, "NarayaniDocuments").apply { mkdirs() }
                                    val outFile = File(outDir, "${file.nameWithoutExtension}_edited.pdf")
                                    coroutineScope.launch {
                                        val saveResult = PdfEditorHelper.saveEditedPdfLossless(
                                            context = context,
                                            originalFile = file,
                                            pagesEditState = pageEditStates.toMap(),
                                            outputFile = outFile
                                        )
                                        isSaving = false
                                        AppAnalytics.logToolCompleted(context, "edit_pdf", success = saveResult.success)
                                        if (saveResult.success) {
                                            val msg = if (saveResult.isLosslessVector) {
                                                "Saved losslessly (vector text preserved): ${outFile.name}"
                                            } else {
                                                "Saved successfully: ${outFile.name}"
                                            }
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            viewModel.registerCreatedDocument(outFile, "Edited")
                                            if (activity != null) {
                                                AdMobManager.showTaskCompletionInterstitial(activity) { onBack() }
                                            } else {
                                                onBack()
                                            }
                                        } else {
                                            Toast.makeText(
                                                context,
                                                saveResult.errorMessage ?: "Error saving document",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.size(36.dp).testTag("editor_save_button")
                            ) {
                                Icon(
                                    Icons.Default.Save,
                                    contentDescription = "Save",
                                    tint = BrandCrimson,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding().imePadding()) {
                val currentEditing = activeDirectEdit
                if (currentEditing != null) {
                    DirectTypingMiniToolbar(
                        editing = currentEditing,
                        onToggleBold = {
                            activeDirectEdit = currentEditing.copy(isBold = !currentEditing.isBold)
                        },
                        onSelectColor = { argb ->
                            activeDirectEdit = currentEditing.copy(textColorArgb = argb)
                        },
                        onToggleKrutiDev = {
                            activeDirectEdit = currentEditing.copy(renderAsKrutiDev = !currentEditing.renderAsKrutiDev)
                        },
                        onClearLine = {
                            activeDirectEdit = currentEditing.copy(draftText = "")
                        },
                        onDone = {
                            keyboardController?.hide()
                            commitDirectEdit()
                        }
                    )
                } else if (activeTool == EditorToolMode.DRAW) {
                    EditorDrawOptionsBar(
                        selectedColor = selectedColor,
                        onSelectColor = { selectedColor = it },
                        strokeWidth = strokeWidth,
                        onSelectStrokeWidth = { strokeWidth = it },
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        onUndo = { undo() },
                        onRedo = { redo() }
                    )
                } else if (activeTool == EditorToolMode.HIGHLIGHT) {
                    EditorHighlightOptionsBar(
                        selectedHighlightColor = selectedHighlightColor,
                        onSelectColor = { selectedHighlightColor = it },
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        onUndo = { undo() },
                        onRedo = { redo() }
                    )
                }

                Surface(
                    color = WhiteMixSurface,
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.dp, WhiteMixBorder)
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            EditorToolButton(
                                icon = Icons.AutoMirrored.Filled.Undo,
                                label = "Undo",
                                isActive = false,
                                isEnabled = undoStack.isNotEmpty(),
                                onClick = { undo() }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.AutoMirrored.Filled.Redo,
                                label = "Redo",
                                isActive = false,
                                isEnabled = redoStack.isNotEmpty(),
                                onClick = { redo() }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.AutoFixHigh,
                                label = "Edit Word",
                                isActive = activeTool == EditorToolMode.EDIT_WORD,
                                testTag = "editor_tool_edit_word",
                                onClick = {
                                    commitDirectEdit()
                                    selectedAnnotationId = null
                                    activeTool = if (activeTool == EditorToolMode.EDIT_WORD) {
                                        EditorToolMode.VIEW
                                    } else {
                                        EditorToolMode.EDIT_WORD
                                    }
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.Assignment,
                                label = "Fill Form",
                                isActive = showFormFillDialog,
                                testTag = "editor_tool_fill_form",
                                onClick = {
                                    commitDirectEdit()
                                    selectedAnnotationId = null
                                    showFormFillDialog = true
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.Draw,
                                label = "Draw",
                                isActive = activeTool == EditorToolMode.DRAW,
                                onClick = {
                                    commitDirectEdit()
                                    selectedAnnotationId = null
                                    activeTool = if (activeTool == EditorToolMode.DRAW) EditorToolMode.VIEW else EditorToolMode.DRAW
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.Highlight,
                                label = "Highlight",
                                isActive = activeTool == EditorToolMode.HIGHLIGHT,
                                onClick = {
                                    commitDirectEdit()
                                    selectedAnnotationId = null
                                    activeTool = if (activeTool == EditorToolMode.HIGHLIGHT) EditorToolMode.VIEW else EditorToolMode.HIGHLIGHT
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.TextFields,
                                label = "Text",
                                isActive = activeTool == EditorToolMode.TEXT,
                                testTag = "editor_tool_text",
                                onClick = {
                                    commitDirectEdit()
                                    val existingCount = getOrCreatePageState(currentPageIndex).textAnnotations.size
                                    val stagger = (existingCount % 5) * 0.06f
                                    pendingTextTarget = Triple(
                                        currentPageIndex,
                                        (0.14f + stagger * 0.6f).coerceIn(0.08f, 0.55f),
                                        (0.22f + stagger).coerceIn(0.10f, 0.72f)
                                    )
                                    activeTool = EditorToolMode.TEXT
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.Create,
                                label = "Signature",
                                isActive = activeTool == EditorToolMode.SIGNATURE,
                                onClick = {
                                    commitDirectEdit()
                                    activeTool = EditorToolMode.SIGNATURE
                                    showSignatureDialog = true
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.Verified,
                                label = "Stamp",
                                isActive = activeTool == EditorToolMode.STAMP,
                                onClick = {
                                    commitDirectEdit()
                                    activeTool = EditorToolMode.STAMP
                                    showStampDialog = true
                                }
                            )
                        }
                        item {
                            EditorToolButton(
                                icon = Icons.Default.FormatColorFill,
                                label = "Watermark",
                                isActive = activeTool == EditorToolMode.WATERMARK,
                                onClick = {
                                    commitDirectEdit()
                                    activeTool = EditorToolMode.WATERMARK
                                    showWatermarkDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            val engine = renderEngine
            if (isLoadingDocument) {
                CircularProgressIndicator(color = BrandPrimary)
            } else if (engine == null || pageCount <= 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = loadErrorMessage ?: "Unable to open this PDF for editing.",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = handleBack,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                        modifier = Modifier.testTag("editor_error_back_button")
                    ) {
                        Text("Go Back")
                    }
                }
            } else {
                SmoothZoomableBox(
                    modifier = Modifier.fillMaxSize(),
                    minScale = PdfZoomMath.DEFAULT_MIN_SCALE,
                    maxScale = PdfZoomMath.DEFAULT_MAX_SCALE,
                    doubleTapScale = PdfZoomMath.DEFAULT_DOUBLE_TAP_SCALE,
                    enableDoubleTapZoom = !isDrawingTool,
                    enableSingleFingerPan = !isDrawingTool,
                    allowChildDragPassthrough = true,
                    onScrollVerticalDelta = { rawDeltaPx ->
                        listState.dispatchRawDelta(rawDeltaPx)
                    },
                    canScrollVertical = { direction ->
                        if (direction > 0) listState.canScrollForward else listState.canScrollBackward
                    }
                ) { currentScale ->
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = !isDrawingTool && currentScale <= PdfZoomMath.DEFAULT_MIN_SCALE + PdfZoomMath.ZOOM_ACTIVE_EPSILON,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("editor_pages_list"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(top = 10.dp, bottom = 72.dp)
                    ) {
                        items(
                            count = pageCount,
                            key = { it },
                            contentType = { "editable_pdf_page" }
                        ) { pageIdx ->
                            EditablePdfPageCard(
                                renderEngine = engine,
                                pageIndex = pageIdx,
                                pageState = pageEditStates[pageIdx],
                                activeTool = activeTool,
                                selectedColor = selectedColor,
                                selectedHighlightColor = selectedHighlightColor,
                                strokeWidth = strokeWidth,
                                selectedAnnotationId = selectedAnnotationId,
                                onSelectAnnotation = { selectedAnnotationId = it },
                                onActivatePage = { currentPageIndex = it },
                                onTapPageForText = { tappedPage, xPct, yPct ->
                                    pendingTextTarget = Triple(tappedPage, xPct, yPct)
                                },
                                onCommitStroke = { targetPage, stroke ->
                                    recordHistoryState()
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(strokes = state.strokes + stroke)
                                },
                                onRecordHistory = { recordHistoryState() },
                                onMoveTextAnnotation = { targetPage, id, newX, newY ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        textAnnotations = state.textAnnotations.map {
                                            if (it.id == id) it.copy(xPercent = newX, yPercent = newY) else it
                                        }
                                    )
                                },
                                onResizeTextAnnotation = { targetPage, id, newFontSizePt ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        textAnnotations = state.textAnnotations.map {
                                            if (it.id == id) it.copy(fontSizePt = newFontSizePt) else it
                                        }
                                    )
                                },
                                onEditTextAnnotation = { targetPage, ann ->
                                    editingTextTarget = targetPage to ann
                                },
                                onDeleteTextAnnotation = { targetPage, id ->
                                    recordHistoryState()
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        textAnnotations = state.textAnnotations.filterNot { it.id == id }
                                    )
                                    if (selectedAnnotationId == id) selectedAnnotationId = null
                                },
                                onMoveStampAnnotation = { targetPage, id, newX, newY ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        stampAnnotations = state.stampAnnotations.map {
                                            if (it.id == id) it.copy(xPercent = newX, yPercent = newY) else it
                                        }
                                    )
                                },
                                onResizeStampAnnotation = { targetPage, id, newScale ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        stampAnnotations = state.stampAnnotations.map {
                                            if (it.id == id) it.copy(scale = newScale) else it
                                        }
                                    )
                                },
                                onDeleteStampAnnotation = { targetPage, id ->
                                    recordHistoryState()
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        stampAnnotations = state.stampAnnotations.filterNot { it.id == id }
                                    )
                                    if (selectedAnnotationId == id) selectedAnnotationId = null
                                },
                                onMoveSignatureAnnotation = { targetPage, id, newX, newY ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        signatureAnnotations = state.signatureAnnotations.map {
                                            if (it.id == id) it.copy(xPercent = newX, yPercent = newY) else it
                                        }
                                    )
                                },
                                onResizeSignatureAnnotation = { targetPage, id, newScale ->
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        signatureAnnotations = state.signatureAnnotations.map {
                                            if (it.id == id) it.copy(scale = newScale) else it
                                        }
                                    )
                                },
                                onDeleteSignatureAnnotation = { targetPage, id ->
                                    recordHistoryState()
                                    val state = getOrCreatePageState(targetPage)
                                    pageEditStates[targetPage] = state.copy(
                                        signatureAnnotations = state.signatureAnnotations.filterNot { it.id == id }
                                    )
                                    if (selectedAnnotationId == id) selectedAnnotationId = null
                                },
                                editableLines = editableLinesByPage[pageIdx].orEmpty(),
                                onTapEditableLine = { targetPage, line, bmp ->
                                    if (activeDirectEdit?.pageIndex == targetPage && activeDirectEdit?.line?.id == line.id) {
                                        return@EditablePdfPageCard
                                    }
                                    commitDirectEdit()
                                    val existingEdit = pageEditStates[targetPage]?.inlineTextEdits?.firstOrNull { it.id == line.id }
                                    val (sampledBg, sampledFg) = com.example.pdf.translate.PdfLensTranslator.sampleSegmentColors(bmp, line.lineRect)
                                    activeDirectEdit = ActiveDirectInlineEdit(
                                        pageIndex = targetPage,
                                        line = line,
                                        bitmap = bmp,
                                        draftText = existingEdit?.editedLineText ?: line.text,
                                        backgroundColorArgb = existingEdit?.backgroundColorArgb ?: sampledBg,
                                        textColorArgb = existingEdit?.textColorArgb ?: sampledFg,
                                        isBold = existingEdit?.isBold ?: false,
                                        renderAsKrutiDev = existingEdit?.renderAsKrutiDev ?: line.isKrutiDev
                                    )
                                },
                                activeDirectEdit = activeDirectEdit,
                                onDirectEditTextChange = { updatedText ->
                                    activeDirectEdit = activeDirectEdit?.copy(draftText = updatedText)
                                },
                                onCommitDirectEdit = {
                                    keyboardController?.hide()
                                    commitDirectEdit()
                                }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }

                LazyListFastScrollbar(
                    listState = listState,
                    totalItemsCount = pageCount,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(bottom = 52.dp),
                    bubbleLabelProvider = { idx, total -> "Page ${idx + 1} / $total" },
                    testTag = "editor_fast_scrollbar"
                )

                if (pageCount > 1) {
                    PdfPageNavigationPill(
                        currentPage = currentPageIndex + 1,
                        pageCount = pageCount,
                        onPrevPage = {
                            if (currentPageIndex > 0) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem((currentPageIndex - 1).coerceAtLeast(0))
                                }
                            }
                        },
                        onNextPage = {
                            if (currentPageIndex < pageCount - 1) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem((currentPageIndex + 1).coerceAtMost(pageCount - 1))
                                }
                            }
                        },
                        onPillClick = { showGoToPageDialog = true },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                    )
                }

                if (activeTool == EditorToolMode.TEXT || activeTool == EditorToolMode.EDIT_WORD) {
                    val hintMsg = if (activeTool == EditorToolMode.EDIT_WORD) {
                        if (editableLinesByPage.isEmpty()) {
                            "No embedded text lines yet (scanned PDF) — tap Text tool to write anywhere"
                        } else {
                            "Tap any blue-outlined line to type directly on the page"
                        }
                    } else {
                        "Tap anywhere on a page to place text • Drag any box to move"
                    }
                    Surface(
                        color = BrandPrimary.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .testTag("editor_text_tool_hint")
                    ) {
                        Text(
                            text = hintMsg,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (isSaving) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }
        }
    }

    if (showFormFillDialog) {
        com.example.ui.components.PdfFormFillDialog(
            file = file,
            onFormSaved = { outFile ->
                showFormFillDialog = false
                viewModel.registerCreatedDocument(outFile, "Filled Form")
            },
            onOpenManualEdit = {
                activeTool = if (editableLinesByPage.isNotEmpty()) EditorToolMode.EDIT_WORD else EditorToolMode.TEXT
            },
            onDismiss = { showFormFillDialog = false }
        )
    }

    pendingTextTarget?.let { (targetPage, xPct, yPct) ->
        TextAnnotationDialog(
            initialAnnotation = null,
            defaultColor = selectedColor,
            onDismiss = {
                pendingTextTarget = null
                activeTool = EditorToolMode.VIEW
            },
            onSave = { text, color, fontSizePt, bgColor, isBold, fontId ->
                recordHistoryState()
                val newAnn = TextAnnotation(
                    id = "text_${System.currentTimeMillis()}",
                    text = text,
                    xPercent = xPct,
                    yPercent = yPct,
                    color = color,
                    fontSizePt = fontSizePt,
                    backgroundColor = bgColor,
                    isBold = isBold,
                    fontFamilyId = fontId
                )
                val current = getOrCreatePageState(targetPage)
                pageEditStates[targetPage] = current.copy(
                    textAnnotations = current.textAnnotations + newAnn
                )
                selectedAnnotationId = newAnn.id
                pendingTextTarget = null
                activeTool = EditorToolMode.VIEW
            }
        )
    }

    editingTextTarget?.let { (targetPage, existingAnn) ->
        TextAnnotationDialog(
            initialAnnotation = existingAnn,
            defaultColor = existingAnn.color,
            onDismiss = { editingTextTarget = null },
            onSave = { text, color, fontSizePt, bgColor, isBold, fontId ->
                recordHistoryState()
                val current = getOrCreatePageState(targetPage)
                pageEditStates[targetPage] = current.copy(
                    textAnnotations = current.textAnnotations.map {
                        if (it.id == existingAnn.id) {
                            it.copy(
                                text = text,
                                color = color,
                                fontSizePt = fontSizePt,
                                backgroundColor = bgColor,
                                isBold = isBold,
                                fontFamilyId = fontId
                            )
                        } else {
                            it
                        }
                    }
                )
                editingTextTarget = null
            },
            onDelete = {
                recordHistoryState()
                val current = getOrCreatePageState(targetPage)
                pageEditStates[targetPage] = current.copy(
                    textAnnotations = current.textAnnotations.filterNot { it.id == existingAnn.id }
                )
                if (selectedAnnotationId == existingAnn.id) selectedAnnotationId = null
                editingTextTarget = null
            }
        )
    }

    if (showStampDialog) {
        StampAnnotationDialog(
            onDismiss = {
                showStampDialog = false
                activeTool = EditorToolMode.VIEW
            },
            onApply = { stampType, customText ->
                recordHistoryState()
                val newStamp = StampAnnotation(
                    id = "stamp_${System.currentTimeMillis()}",
                    stampType = stampType,
                    customText = customText,
                    xPercent = 0.28f,
                    yPercent = 0.36f
                )
                val current = getOrCreatePageState(currentPageIndex)
                pageEditStates[currentPageIndex] = current.copy(
                    stampAnnotations = current.stampAnnotations + newStamp
                )
                selectedAnnotationId = newStamp.id
                showStampDialog = false
                activeTool = EditorToolMode.VIEW
            }
        )
    }

    if (showWatermarkDialog) {
        WatermarkAnnotationDialog(
            hasExistingWatermark = pageEditStates[currentPageIndex]?.watermark != null,
            onDismiss = {
                showWatermarkDialog = false
                activeTool = EditorToolMode.VIEW
            },
            onApply = { text, applyToAllPages ->
                recordHistoryState()
                val config = WatermarkConfig(text = text)
                val targetPages = if (applyToAllPages) (0 until pageCount) else (currentPageIndex..currentPageIndex)
                for (p in targetPages) {
                    val current = getOrCreatePageState(p)
                    pageEditStates[p] = current.copy(watermark = config)
                }
                showWatermarkDialog = false
                activeTool = EditorToolMode.VIEW
            },
            onRemoveWatermark = {
                recordHistoryState()
                for (p in 0 until pageCount) {
                    pageEditStates[p]?.let { state ->
                        pageEditStates[p] = state.copy(watermark = null)
                    }
                }
                showWatermarkDialog = false
                activeTool = EditorToolMode.VIEW
            }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            onDismiss = {
                showSignatureDialog = false
                activeTool = EditorToolMode.VIEW
            },
            onPlaceSignature = { strokes ->
                recordHistoryState()
                val sig = SignatureAnnotation(
                    id = "sig_${System.currentTimeMillis()}",
                    strokes = strokes,
                    xPercent = 0.2f,
                    yPercent = 0.58f
                )
                val current = getOrCreatePageState(currentPageIndex)
                pageEditStates[currentPageIndex] = current.copy(
                    signatureAnnotations = current.signatureAnnotations + sig
                )
                selectedAnnotationId = sig.id
                showSignatureDialog = false
                activeTool = EditorToolMode.VIEW
            }
        )
    }

    if (showGoToPageDialog && pageCount > 1) {
        EditorGoToPageDialog(
            currentPage = currentPageIndex + 1,
            pageCount = pageCount,
            onDismiss = { showGoToPageDialog = false },
            onJumpToPage = { zeroBasedIdx ->
                showGoToPageDialog = false
                coroutineScope.launch {
                    listState.scrollToItem(zeroBasedIdx)
                }
            }
        )
    }
}

@Composable
private fun EditorDrawOptionsBar(
    selectedColor: Long,
    onSelectColor: (Long) -> Unit,
    strokeWidth: Float,
    onSelectStrokeWidth: (Float) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    Surface(
        color = WhiteMixSurface,
        border = BorderStroke(1.dp, WhiteMixBorder),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(0xFF1E3A8A, 0xFFDC2626, 0xFF16A34A, 0xFF000000, 0xFFD97706, 0xFF7C3AED).forEach { colorVal ->
                    val isSelected = selectedColor == colorVal
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(colorVal))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) BrandCrimson else Color.LightGray,
                                shape = CircleShape
                            )
                            .clickable { onSelectColor(colorVal) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(3f, 6f, 10f).forEach { w ->
                    val isSel = strokeWidth == w
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSel) BrandPrimary.copy(alpha = 0.15f) else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (isSel) BrandPrimary else Color.LightGray,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onSelectStrokeWidth(w) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(w.dp)
                                .background(Color(selectedColor), RoundedCornerShape(2.dp))
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(onClick = onUndo, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) BrandPrimary else TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onRedo, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) BrandPrimary else TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorHighlightOptionsBar(
    selectedHighlightColor: Long,
    onSelectColor: (Long) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    Surface(
        color = WhiteMixSurface,
        border = BorderStroke(1.dp, WhiteMixBorder),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(0xFFFFEE58, 0xFF86EFAC, 0xFFF472B6, 0xFF67E8F9).forEach { colorVal ->
                    val isSelected = selectedHighlightColor == colorVal
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(colorVal))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) BrandCrimson else Color.LightGray,
                                shape = CircleShape
                            )
                            .clickable { onSelectColor(colorVal) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Highlight",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSecondary,
                    modifier = Modifier.padding(end = 4.dp)
                )
                IconButton(onClick = onUndo, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) BrandPrimary else TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onRedo, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) BrandPrimary else TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorToolButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean = false,
    isEnabled: Boolean = true,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val tint = when {
        isActive -> BrandPrimary
        isEnabled -> TextPrimary
        else -> TextSecondary.copy(alpha = 0.35f)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontSize = 9.sp,
            color = tint,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun DirectTypingMiniToolbar(
    editing: ActiveDirectInlineEdit,
    onToggleBold: () -> Unit,
    onSelectColor: (Int) -> Unit,
    onToggleKrutiDev: () -> Unit,
    onClearLine: () -> Unit,
    onDone: () -> Unit
) {
    val palette = listOf(
        0xFF111827.toInt(),
        0xFF1E3A8A.toInt(),
        0xFFB91C1C.toInt(),
        0xFF0F766E.toInt()
    )

    Surface(
        color = WhiteMixSurface,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, WhiteMixBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("direct_typing_mini_toolbar")
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleBold,
                        modifier = Modifier.testTag("direct_edit_bold_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (editing.isBold) BrandPrimary.copy(alpha = 0.14f) else Color.Transparent)
                                .border(
                                    width = if (editing.isBold) 1.dp else 0.dp,
                                    color = if (editing.isBold) BrandPrimary else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FormatBold,
                                contentDescription = "Bold",
                                tint = if (editing.isBold) BrandPrimary else TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    palette.forEachIndexed { idx, argb ->
                        val isSelected = editing.textColorArgb == argb
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onSelectColor(argb) }
                                .testTag("direct_edit_color_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 22.dp else 18.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) BrandPrimary else Color(0xFFCBD5E1),
                                        shape = CircleShape
                                    )
                            )
                        }
                    }

                    if (editing.line.isKrutiDev) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onToggleKrutiDev() }
                                .testTag("direct_edit_kruti_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (editing.renderAsKrutiDev) BrandPrimary else Color(0xFFE2E8F0))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "KD",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (editing.renderAsKrutiDev) Color.White else TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearLine,
                        modifier = Modifier.testTag("direct_edit_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Clear line",
                            tint = BrandCrimson,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onDone)
                            .padding(end = 4.dp)
                            .testTag("direct_edit_done_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BrandPrimary)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Done",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Done",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

