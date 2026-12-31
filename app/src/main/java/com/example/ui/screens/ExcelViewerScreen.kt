package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.ads.AdMobBannerView
import com.example.ads.AdMobManager
import com.example.data.local.PdfEntity
import com.example.pdf.OfficePrintHelper
import com.example.pdf.text.DocumentSearchUtils
import com.example.reader.ExcelDocument
import com.example.reader.ExcelMergedCell
import com.example.reader.ExcelSheetVisuals
import com.example.reader.ExcelTableData
import com.example.reader.OfficeDocumentHelper
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.ExcelDrawingsOverlay
import com.example.ui.components.ExcelRichGridRow
import com.example.ui.components.HorizontalFastScrollbar
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.theme.AppFonts
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private data class ExcelLongPressSelection(
    val sheetName: String,
    val sheet: ExcelTableData,
    val rowIndex: Int,
    val colIndex: Int,
    val previewText: String,
    val font: AppFonts.SupportedFont
)

private data class ExcelSearchHit(
    val sheetIndex: Int,
    val rowIndex: Int,
    val colIndex: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcelViewerScreen(
    entity: PdfEntity,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: ((PdfEntity) -> Unit)? = null,
    onDeletePermanently: ((PdfEntity) -> Unit)? = null,
    onEdit: ((PdfEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val handleBack: () -> Unit = {
        if (activity != null) {
            AdMobManager.showBackPressInterstitial(activity) { onBack() }
        } else {
            onBack()
        }
    }

    // Preload interstitial so it is ready when closing the spreadsheet
    LaunchedEffect(entity.path) {
        AdMobManager.loadInterstitial(context.applicationContext)
    }

    var excelDoc by remember { mutableStateOf<ExcelDocument?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedSheetIndex by remember { mutableIntStateOf(0) }
    var isListView by remember { mutableStateOf(false) }
    var showPrintOptionsDialog by remember { mutableStateOf(false) }

    val haptic = LocalHapticFeedback.current
    var longPressSelection by remember { mutableStateOf<ExcelLongPressSelection?>(null) }

    var isSearchActive by remember(entity.path) { mutableStateOf(false) }
    var searchQuery by remember(entity.path) { mutableStateOf("") }
    var currentMatchPos by remember(entity.path) { mutableIntStateOf(0) }
    var pendingSearchHitJump by remember(entity.path) { mutableStateOf<ExcelSearchHit?>(null) }

    BackHandler {
        if (isSearchActive) {
            isSearchActive = false
            searchQuery = ""
            currentMatchPos = 0
        } else {
            handleBack()
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var committedScale by remember { mutableFloatStateOf(1.0f) }
    var liveZoomScale by remember { mutableFloatStateOf(1.0f) }
    var livePanX by remember { mutableFloatStateOf(0f) }
    var livePanY by remember { mutableFloatStateOf(0f) }
    val zoomAnim = remember { Animatable(1.0f) }
    val panXAnim = remember { Animatable(0f) }
    val panYAnim = remember { Animatable(0f) }
    val zoomScale = liveZoomScale
    var currentFitPageScale by remember { mutableFloatStateOf(0.5f) }
    var currentMinZoomScale by remember { mutableFloatStateOf(0.12f) }
    val maxZoomScale = 3.0f
    var zoomAnimationJob by remember { mutableStateOf<Job?>(null) }
    var panFlingJob by remember { mutableStateOf<Job?>(null) }

    val horizontalScrollState = rememberScrollState()
    val gridListState = rememberLazyListState()
    val cardListState = rememberLazyListState()
    var pendingCommitScrollX by remember { mutableStateOf<Int?>(null) }
    var lastViewportWidthPx by remember { mutableFloatStateOf(0f) }
    var lastViewportHeightPx by remember { mutableFloatStateOf(0f) }

    suspend fun commitExcelZoom(
        settledScale: Float,
        currentPanX: Float,
        currentPanY: Float,
        resetHorizontalScroll: Boolean = false
    ) {
        val prevCommitted = committedScale.coerceAtLeast(0.05f)
        val ratio = settledScale / prevCommitted
        val targetScrollX = if (resetHorizontalScroll || isListView) {
            0
        } else {
            (horizontalScrollState.value * ratio - currentPanX).roundToInt().coerceAtLeast(0)
        }
        committedScale = settledScale
        liveZoomScale = settledScale
        livePanY = 0f
        zoomAnim.snapTo(settledScale)
        panYAnim.snapTo(0f)
        if (!isListView) {
            if (targetScrollX != horizontalScrollState.value) {
                // Keep horizontal visual position continuous until LaunchedEffect updates horizontalScrollState
                livePanX = -(targetScrollX - horizontalScrollState.value).toFloat()
                panXAnim.snapTo(livePanX)
                pendingCommitScrollX = targetScrollX
            } else {
                livePanX = 0f
                panXAnim.snapTo(0f)
                pendingCommitScrollX = null
            }
            if (abs(currentPanY) > 0.5f) {
                gridListState.scrollBy(-currentPanY)
            }
        } else {
            livePanX = 0f
            panXAnim.snapTo(0f)
            pendingCommitScrollX = null
            if (abs(currentPanY) > 0.5f) {
                cardListState.scrollBy(-currentPanY)
            }
        }
    }

    fun animateExcelZoomTo(
        target: Float,
        focalScreenPoint: Offset? = null,
        viewWidthPx: Float = lastViewportWidthPx,
        viewHeightPx: Float = lastViewportHeightPx,
        resetHorizontalScroll: Boolean = false
    ) {
        zoomAnimationJob?.cancel()
        panFlingJob?.cancel()
        zoomAnimationJob = coroutineScope.launch {
            val startScale = liveZoomScale.coerceAtLeast(0.05f)
            val clampedTarget = target.coerceIn(currentMinZoomScale, maxZoomScale)
            if (abs(startScale - clampedTarget) < 0.005f) {
                commitExcelZoom(clampedTarget, livePanX, livePanY, resetHorizontalScroll)
                return@launch
            }
            val startPanX = livePanX
            val startPanY = livePanY
            val focus = focalScreenPoint ?: Offset(
                (viewWidthPx / 2f).coerceAtLeast(0f),
                (viewHeightPx / 3f).coerceAtLeast(0f)
            )
            val endVisual = (clampedTarget / committedScale).coerceAtLeast(0.15f)
            val factor = clampedTarget / startScale
            val rawEndPanX = if (resetHorizontalScroll) 0f else focus.x - (focus.x - startPanX) * factor
            val rawEndPanY = focus.y - (focus.y - startPanY) * factor
            val (endPanX, endPanY) = if (endVisual >= 1f && viewWidthPx > 0f && viewHeightPx > 0f) {
                val maxX = (endVisual - 1f) * viewWidthPx
                val maxY = (endVisual - 1f) * viewHeightPx
                rawEndPanX.coerceIn(-maxX, 0f) to rawEndPanY.coerceIn(-maxY, 0f)
            } else {
                0f to 0f
            }

            zoomAnim.snapTo(startScale)
            panXAnim.snapTo(startPanX)
            panYAnim.snapTo(startPanY)
            val animSpec = tween<Float>(durationMillis = 160, easing = FastOutSlowInEasing)
            val j1 = launch {
                zoomAnim.animateTo(clampedTarget, animSpec) { liveZoomScale = value }
            }
            val j2 = launch {
                panXAnim.animateTo(endPanX, animSpec) { livePanX = value }
            }
            val j3 = launch {
                panYAnim.animateTo(endPanY, animSpec) { livePanY = value }
            }
            j1.join()
            j2.join()
            j3.join()
            commitExcelZoom(clampedTarget, livePanX, livePanY, resetHorizontalScroll)
        }
    }

    // null = Auto-detect per workbook/cell; non-null = Manual user override from dropdown
    var selectedFontOverride by remember(entity.path) { mutableStateOf<AppFonts.SupportedFont?>(null) }
    var fontMenuExpanded by remember { mutableStateOf(false) }

    val orderedFonts = remember {
        listOf(
            AppFonts.SupportedFont.KRUTI_DEV,
            AppFonts.SupportedFont.HINDI_NOTO,
            AppFonts.SupportedFont.HINDI_TIRO,
            AppFonts.SupportedFont.HINDI_MUKTA,
            AppFonts.SupportedFont.HINDI_HIND,
            AppFonts.SupportedFont.ENGLISH_OPEN_SANS,
            AppFonts.SupportedFont.ENGLISH_NOTO_SERIF,
            AppFonts.SupportedFont.ENGLISH_POPPINS,
            AppFonts.SupportedFont.ENGLISH_ROBOTO,
            AppFonts.SupportedFont.ENGLISH_MONO,
            AppFonts.SupportedFont.SYSTEM_DEFAULT
        )
    }

    LaunchedEffect(entity.path, entity.uriString) {
        isLoading = true
        excelDoc = OfficeDocumentHelper.parseExcelDocument(File(entity.path), context, entity.uriString)
        selectedSheetIndex = 0
        isLoading = false
    }

    val detectedPrimaryFont = excelDoc?.primaryDetectedFont ?: AppFonts.SupportedFont.ENGLISH_OPEN_SANS
    val activeFontLabel = if (selectedFontOverride == null) {
        "Auto (${detectedPrimaryFont.displayName.substringBefore(" (")})"
    } else {
        selectedFontOverride!!.displayName.substringBefore(" (")
    }
    val isKrutiActive = (selectedFontOverride == AppFonts.SupportedFont.KRUTI_DEV) ||
        (selectedFontOverride == null && detectedPrimaryFont == AppFonts.SupportedFont.KRUTI_DEV)
    val isFitPageActive = abs(zoomScale - currentFitPageScale) < 0.04f && currentFitPageScale < 0.96f

    val activeSheetNameAndData = remember(excelDoc, selectedSheetIndex) {
        val doc = excelDoc ?: return@remember null
        val sheetNames = doc.sheets.keys.toList()
        val safeIdx = selectedSheetIndex.coerceIn(0, (sheetNames.size - 1).coerceAtLeast(0))
        val name = sheetNames.getOrNull(safeIdx) ?: return@remember null
        val data = doc.sheets[name] ?: return@remember null
        name to data
    }

    val searchHits = remember(excelDoc, searchQuery, isKrutiActive) {
        val doc = excelDoc
        if (!DocumentSearchUtils.isSearchableQuery(searchQuery) || doc == null) {
            emptyList()
        } else {
            buildList {
                doc.sheets.values.forEachIndexed { sIdx, sheet ->
                    sheet.headers.forEachIndexed { colIdx, header ->
                        val headerIsKruti = isKrutiActive || sheet.headerFonts.getOrNull(colIdx) == AppFonts.SupportedFont.KRUTI_DEV
                        if (DocumentSearchUtils.containsMultilingual(header, searchQuery, assumeKrutiDev = headerIsKruti)) {
                            add(ExcelSearchHit(sheetIndex = sIdx, rowIndex = -1, colIndex = colIdx))
                        }
                    }
                    sheet.rows.forEachIndexed { rowIdx, row ->
                        val rowFonts = sheet.rowFonts.getOrNull(rowIdx)
                        row.forEachIndexed { colIdx, cell ->
                            val cellIsKruti = isKrutiActive || rowFonts?.getOrNull(colIdx) == AppFonts.SupportedFont.KRUTI_DEV
                            if (DocumentSearchUtils.containsMultilingual(cell, searchQuery, assumeKrutiDev = cellIsKruti)) {
                                add(ExcelSearchHit(sheetIndex = sIdx, rowIndex = rowIdx, colIndex = colIdx))
                            }
                        }
                    }
                }
            }
        }
    }

    val scrollToExcelHitInActiveSheet: suspend (ExcelSearchHit) -> Unit = { hit ->
        if (isListView) {
            cardListState.animateScrollToItem(hit.rowIndex.coerceAtLeast(0))
        } else {
            val targetLazyRow = if (hit.rowIndex < 0) 0 else hit.rowIndex + 1
            gridListState.animateScrollToItem(targetLazyRow)
            val cellWidthPx = (130f * committedScale).coerceIn(10f, 390f) * context.resources.displayMetrics.density
            val targetX = (hit.colIndex * cellWidthPx).roundToInt().coerceAtLeast(0)
            horizontalScrollState.animateScrollTo(targetX)
        }
    }

    val jumpToExcelHit: suspend (ExcelSearchHit) -> Unit = { hit ->
        if (hit.sheetIndex != selectedSheetIndex) {
            pendingSearchHitJump = hit
            selectedSheetIndex = hit.sheetIndex
        } else {
            scrollToExcelHitInActiveSheet(hit)
        }
    }

    LaunchedEffect(selectedSheetIndex) {
        zoomAnimationJob?.cancel()
        panFlingJob?.cancel()
        livePanX = 0f
        livePanY = 0f
        panXAnim.snapTo(0f)
        panYAnim.snapTo(0f)
        pendingCommitScrollX = null
        val pendingHit = pendingSearchHitJump
        if (pendingHit != null && pendingHit.sheetIndex == selectedSheetIndex) {
            pendingSearchHitJump = null
            scrollToExcelHitInActiveSheet(pendingHit)
        } else {
            horizontalScrollState.scrollTo(0)
            gridListState.scrollToItem(0)
            cardListState.scrollToItem(0)
        }
    }

    LaunchedEffect(committedScale, pendingCommitScrollX) {
        val targetX = pendingCommitScrollX ?: return@LaunchedEffect
        horizontalScrollState.scrollTo(targetX.coerceAtLeast(0))
        livePanX = 0f
        panXAnim.snapTo(0f)
        pendingCommitScrollX = null
    }

    LaunchedEffect(searchHits) {
        currentMatchPos = 0
        searchHits.firstOrNull()?.let { firstHit ->
            jumpToExcelHit(firstHit)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = WhiteMixBackground,
        topBar = {
            Surface(
                color = WhiteMixSurface,
                shadowElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                ) {
                    if (isSearchActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    isSearchActive = false
                                    searchQuery = ""
                                    currentMatchPos = 0
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close Search", tint = TextPrimary)
                            }
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search in Sheet...", fontSize = 12.sp) },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 12.5.sp, color = TextPrimary),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("excel_search_input"),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                        }
                                    } else {
                                        IconButton(
                                            onClick = {
                                                val clip = readFromClipboard(context)
                                                if (clip.isNullOrBlank()) {
                                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    searchQuery = clip.trim()
                                                }
                                            },
                                            modifier = Modifier
                                                .size(28.dp)
                                                .testTag("excel_search_paste_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentPaste,
                                                contentDescription = "Paste to Search",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            )
                            if (searchHits.isNotEmpty()) {
                                Text(
                                    text = "${currentMatchPos + 1}/${searchHits.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        currentMatchPos = if (currentMatchPos > 0) currentMatchPos - 1 else searchHits.size - 1
                                        val hit = searchHits[currentMatchPos]
                                        coroutineScope.launch { jumpToExcelHit(hit) }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous Match", tint = BrandPrimary)
                                }
                                IconButton(
                                    onClick = {
                                        currentMatchPos = (currentMatchPos + 1) % searchHits.size
                                        val hit = searchHits[currentMatchPos]
                                        coroutineScope.launch { jumpToExcelHit(hit) }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next Match", tint = BrandPrimary)
                                }
                            } else if (!isLoading && DocumentSearchUtils.isSearchableQuery(searchQuery)) {
                                Text(
                                    text = "0",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }
                    } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = handleBack,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = entity.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // Zoom Out
                        IconButton(
                            onClick = {
                                val step = if (liveZoomScale <= 0.6f) 0.1f else 0.2f
                                val target = (liveZoomScale - step).coerceIn(currentMinZoomScale, maxZoomScale)
                                animateExcelZoomTo(target)
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("excel_zoom_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomOut,
                                contentDescription = "Zoom Out",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Zoom Percentage Pill (tap to reset to 100%)
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    animateExcelZoomTo(1.0f)
                                }
                                .padding(horizontal = 2.dp),
                            color = if (abs(zoomScale - 1.0f) > 0.05f) BrandPrimary.copy(alpha = 0.12f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (abs(zoomScale - 1.0f) > 0.05f) BrandPrimary else TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        // Zoom In
                        IconButton(
                            onClick = {
                                val step = if (liveZoomScale < 0.6f) 0.1f else 0.2f
                                val target = (liveZoomScale + step).coerceIn(currentMinZoomScale, maxZoomScale)
                                animateExcelZoomTo(target)
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("excel_zoom_in_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = "Zoom In",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (onEdit != null) {
                            IconButton(
                                onClick = { onEdit(entity) },
                                modifier = Modifier.testTag("excel_edit_webview_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit Spreadsheet",
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Print Excel spreadsheet
                        IconButton(
                            onClick = {
                                val loadedDoc = excelDoc
                                if (loadedDoc != null) {
                                    if (loadedDoc.sheets.size > 1) {
                                        showPrintOptionsDialog = true
                                    } else {
                                        val firstSheet = loadedDoc.sheets.keys.firstOrNull()
                                        OfficePrintHelper.printExcelDocument(
                                            context = context,
                                            document = loadedDoc,
                                            sheetName = firstSheet,
                                            fontOverride = selectedFontOverride,
                                            jobTitle = entity.title
                                        )
                                    }
                                } else {
                                    OfficePrintHelper.printExcelFile(
                                        context = context,
                                        file = File(entity.path),
                                        uriString = entity.uriString,
                                        documentTitle = entity.title,
                                        fontOverride = selectedFontOverride
                                    )
                                }
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("excel_print_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = "Print Spreadsheet",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // View Mode Toggle (Table Grid vs Vertical Card List)
                        IconButton(
                            onClick = { isListView = !isListView },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (isListView) Icons.Default.TableChart else Icons.Default.ViewAgenda,
                                contentDescription = if (isListView) "Switch to Table Grid" else "Switch to Vertical List",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // More options menu (Open external + Delete File)
                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("viewer_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More",
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Open with Excel or Sheets") },
                                    onClick = {
                                        showMoreMenu = false
                                        openExcelInExternalApp(context, entity)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.OpenInNew,
                                            contentDescription = "Open with Excel or Sheets",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Details") },
                                    onClick = {
                                        showMoreMenu = false
                                        showDetailsDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = "File Details",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("viewer_details_option")
                                )
                                if (onDelete != null) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Delete File", color = BrandCrimson) },
                                        onClick = {
                                            showMoreMenu = false
                                            showDeleteConfirmDialog = true
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete File",
                                                tint = BrandCrimson,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("viewer_delete_file_option")
                                    )
                                }
                            }
                        }
                    }
                    }

                    HorizontalDivider(color = WhiteMixBorder, thickness = 0.7.dp)

                    // Font Auto-Detection, Kruti Dev Quick Chip & Fit Full Sheet Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { fontMenuExpanded = true }
                                    .testTag("excel_font_dropdown_button"),
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF3F6FC),
                                border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TextFields,
                                        contentDescription = "Select Font",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Font: $activeFontLabel",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Open Font Menu",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = fontMenuExpanded,
                                onDismissRequest = { fontMenuExpanded = false },
                                modifier = Modifier
                                    .widthIn(min = 240.dp, max = 320.dp)
                                    .heightIn(max = 420.dp)
                            ) {
                                // 1. Auto-Detect Workbook Font Option
                                DropdownMenuItem(
                                    modifier = Modifier.testTag("excel_font_option_auto"),
                                    text = {
                                        Column {
                                            Text(
                                                text = "Auto (Document Font)",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selectedFontOverride == null) BrandPrimary else TextPrimary
                                            )
                                            Text(
                                                text = "Detected: ${detectedPrimaryFont.displayName}",
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = BrandPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        if (selectedFontOverride == null) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedFontOverride = null
                                        fontMenuExpanded = false
                                    }
                                )

                                HorizontalDivider(color = WhiteMixBorder)

                                // 2. All Supported Fonts (Kruti Dev 010 featured first)
                                orderedFonts.forEach { font ->
                                    val isSelected = selectedFontOverride == font
                                    DropdownMenuItem(
                                        modifier = Modifier.testTag("excel_font_option_${font.id.lowercase()}"),
                                        text = {
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = font.displayName,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) BrandPrimary else TextPrimary
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = font.languageCategory,
                                                        fontSize = 10.sp,
                                                        color = TextTertiary
                                                    )
                                                }
                                                Text(
                                                    text = font.sampleText,
                                                    fontFamily = font.fontFamily,
                                                    fontSize = 12.sp,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        },
                                        trailingIcon = {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = BrandPrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            selectedFontOverride = font
                                            fontMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Quick 1-Tap Kruti Dev 010 Toggle Chip
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedFontOverride = if (selectedFontOverride == AppFonts.SupportedFont.KRUTI_DEV) {
                                        null
                                    } else {
                                        AppFonts.SupportedFont.KRUTI_DEV
                                    }
                                }
                                .testTag("excel_kruti_dev_quick_chip"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isKrutiActive) BrandPrimary else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (isKrutiActive) BrandPrimary else WhiteMixBorder
                            )
                        ) {
                            Text(
                                text = if (isKrutiActive) "Kruti 10 ✓" else "Kruti 10",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isKrutiActive) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }

                        // Quick 1-Tap Fit Whole Sheet / Page Overview Chip
                        if (!isListView) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val target = if (isFitPageActive) 1.0f else currentFitPageScale
                                        animateExcelZoomTo(
                                            target = target,
                                            resetHorizontalScroll = !isFitPageActive
                                        )
                                    }
                                    .testTag("excel_fit_page_chip"),
                                shape = RoundedCornerShape(8.dp),
                                color = if (isFitPageActive) BrandPrimary else Color(0xFFF3F6FC),
                                border = BorderStroke(
                                    1.dp,
                                    if (isFitPageActive) BrandPrimary else BrandPrimary.copy(alpha = 0.28f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FitScreen,
                                        contentDescription = "Fit Full Sheet",
                                        tint = if (isFitPageActive) Color.White else BrandPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isFitPageActive) "100%" else "Fit",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isFitPageActive) Color.White else BrandPrimary
                                    )
                                }
                            }
                        }

                        // Search in Sheet Chip
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { isSearchActive = !isSearchActive }
                                .testTag("excel_search_toggle_button"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSearchActive) BrandPrimary else Color(0xFFF3F6FC),
                            border = BorderStroke(
                                1.dp,
                                if (isSearchActive) BrandPrimary else BrandPrimary.copy(alpha = 0.28f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search in Sheet",
                                tint = if (isSearchActive) Color.White else BrandPrimary,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .size(15.dp)
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = WhiteMixSurface,
                shadowElevation = 4.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    AdMobBannerView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 728.dp)
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BrandPrimary)
                }
            } else {
                excelDoc?.let { doc ->
                    val sheetNames = doc.sheets.keys.toList()
                    val safeIndex = selectedSheetIndex.coerceIn(0, (sheetNames.size - 1).coerceAtLeast(0))
                    val currentSheetData = if (sheetNames.isNotEmpty()) doc.sheets[sheetNames[safeIndex]] else null

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Sheet Tabs
                        if (sheetNames.size > 1) {
                            ScrollableTabRow(
                                selectedTabIndex = safeIndex,
                                containerColor = WhiteMixSurface,
                                edgePadding = 8.dp,
                                modifier = Modifier.height(40.dp)
                            ) {
                                sheetNames.forEachIndexed { index, name ->
                                    Tab(
                                        selected = safeIndex == index,
                                        onClick = { selectedSheetIndex = index },
                                        text = {
                                            Text(
                                                text = name,
                                                fontSize = 12.sp,
                                                fontWeight = if (safeIndex == index) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        currentSheetData?.let { sheet ->
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                            ) {
                                val viewportWidthDp = maxWidth.value.coerceAtLeast(240f)
                                val viewportHeightDp = maxHeight.value.coerceAtLeast(300f)
                                val visuals = sheet.visuals
                                val useRichGrid = visuals.hasRichFormatting || visuals.hasDrawings
                                val colCount = maxOf(
                                    sheet.headers.size,
                                    sheet.rows.maxOfOrNull { it.size } ?: 0
                                ).coerceAtLeast(1)

                                val totalContentWidthDp = if (useRichGrid) {
                                    (0 until colCount).fold(0f) { acc, c ->
                                        acc + (visuals.columnWidthsDp[c] ?: visuals.defaultColWidthDp)
                                    }.coerceAtLeast(130f)
                                } else {
                                    colCount * 130f
                                }
                                val fitWidthScale = ((viewportWidthDp - 12f) / totalContentWidthDp)
                                    .coerceIn(0.10f, 1.0f)
                                val totalRows = (sheet.rows.size + 1).coerceAtLeast(1)
                                val fitHeightScale = ((viewportHeightDp - 24f) / (totalRows * 34f))
                                    .coerceIn(0.15f, 1.0f)
                                val fitPageScale = minOf(fitWidthScale, fitHeightScale.coerceAtLeast(0.32f))
                                    .coerceIn(0.10f, 1.0f)
                                val minZoomScale = minOf(0.22f, fitPageScale * 0.85f).coerceAtLeast(0.08f)

                                val density = LocalDensity.current
                                val touchSlop = LocalViewConfiguration.current.touchSlop
                                val doubleTapSlopPx = with(density) { 28.dp.toPx() }
                                val excelSplineDecay = rememberSplineBasedDecay<Float>()
                                var pendingExcelScrollX by remember { mutableFloatStateOf(0f) }
                                var pendingExcelScrollY by remember { mutableFloatStateOf(0f) }
                                val viewportWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                                val viewportHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

                                SideEffect {
                                    currentFitPageScale = fitPageScale
                                    currentMinZoomScale = minZoomScale
                                    lastViewportWidthPx = viewportWidthPx
                                    lastViewportHeightPx = viewportHeightPx
                                }

                                // Layout scales bind strictly to committedScale so pinch/animations run at pure 60/120Hz GPU speed
                                val cellWidth = (130.dp * committedScale).coerceIn(10.dp, 390.dp)
                                val headerFontSize = (12f * committedScale).coerceIn(3.5f, 28f).sp
                                val dataFontSize = (12f * committedScale).coerceIn(3.5f, 28f).sp
                                val cellLineHeight = (15f * committedScale).coerceIn(4.5f, 34f).sp
                                val cellPaddingH = (8.dp * committedScale).coerceIn(1.dp, 18.dp)
                                val cellPaddingV = (7.dp * committedScale).coerceIn(1.dp, 16.dp)
                                val cellMaxLines = when {
                                    committedScale < 0.35f -> 1
                                    committedScale < 0.65f -> 2
                                    else -> Int.MAX_VALUE
                                }
                                val visualMultiplier = (zoomScale / committedScale).coerceIn(0.15f, 5.0f)

                                val cellWidthPx = with(density) { cellWidth.toPx() }.coerceAtLeast(1f)
                                val gridPadPx = if (committedScale < 0.7f) with(density) { 4.dp.toPx() } else 0f
                                val currentSheetName = sheetNames.getOrNull(safeIndex) ?: "Sheet 1"

                                val latestSheet by rememberUpdatedState(sheet)
                                val latestSheetName by rememberUpdatedState(currentSheetName)
                                val latestColCount by rememberUpdatedState(colCount)
                                val latestCellWidthPx by rememberUpdatedState(cellWidthPx)
                                val latestGridPadPx by rememberUpdatedState(gridPadPx)
                                val latestFontOverride by rememberUpdatedState(selectedFontOverride)
                                val latestPrimaryFont by rememberUpdatedState(detectedPrimaryFont)
                                val latestCommittedScale by rememberUpdatedState(committedScale)
                                val latestMinZoomScale by rememberUpdatedState(minZoomScale)
                                val latestMaxZoomScale by rememberUpdatedState(maxZoomScale)

                                fun applyExcel2DPanAndScroll(
                                    deltaX: Float,
                                    deltaY: Float,
                                    isFling: Boolean = false
                                ): Pair<Boolean, Boolean> {
                                    val baseCommitted = latestCommittedScale.coerceAtLeast(0.05f)
                                    val visual = (liveZoomScale / baseCommitted).coerceAtLeast(0.15f)
                                    val activeListState = if (isListView) cardListState else gridListState

                                    fun dispatchH(rawDeltaX: Float): Pair<Float, Boolean> {
                                        val scrollReq = com.example.ui.components.PdfZoomMath.computeScrollRequestPx(
                                            leftoverPanDelta = rawDeltaX,
                                            currentScale = visual,
                                            isFling = isFling
                                        )
                                        val dir = if (scrollReq > 0f) 1 else -1
                                        if (pendingExcelScrollX != 0f && (pendingExcelScrollX > 0f) != (scrollReq > 0f)) {
                                            pendingExcelScrollX = 0f
                                        }
                                        pendingExcelScrollX += scrollReq
                                        val consumed = horizontalScrollState.dispatchRawDelta(pendingExcelScrollX)
                                        return if (abs(consumed) > 0.001f) {
                                            pendingExcelScrollX -= consumed
                                            if (abs(pendingExcelScrollX) < 0.001f) pendingExcelScrollX = 0f
                                            consumed to true
                                        } else {
                                            val canScroll = if (dir > 0) {
                                                horizontalScrollState.value < horizontalScrollState.maxValue
                                            } else {
                                                horizontalScrollState.value > 0
                                            }
                                            if (!canScroll) pendingExcelScrollX = 0f
                                            0f to canScroll
                                        }
                                    }

                                    fun dispatchV(rawDeltaY: Float): Pair<Float, Boolean> {
                                        val scrollReq = com.example.ui.components.PdfZoomMath.computeScrollRequestPx(
                                            leftoverPanDelta = rawDeltaY,
                                            currentScale = visual,
                                            isFling = isFling
                                        )
                                        val dir = if (scrollReq > 0f) 1 else -1
                                        if (pendingExcelScrollY != 0f && (pendingExcelScrollY > 0f) != (scrollReq > 0f)) {
                                            pendingExcelScrollY = 0f
                                        }
                                        pendingExcelScrollY += scrollReq
                                        val consumed = activeListState.dispatchRawDelta(pendingExcelScrollY)
                                        return if (abs(consumed) > 0.001f) {
                                            pendingExcelScrollY -= consumed
                                            if (abs(pendingExcelScrollY) < 0.001f) pendingExcelScrollY = 0f
                                            consumed to true
                                        } else {
                                            val canScroll = if (dir > 0) {
                                                activeListState.canScrollForward
                                            } else {
                                                activeListState.canScrollBackward
                                            }
                                            if (!canScroll) pendingExcelScrollY = 0f
                                            0f to canScroll
                                        }
                                    }

                                    var movedX = false
                                    var movedY = false
                                    if (abs(visual - 1f) > 0.02f && visual >= 1f) {
                                        val maxX = ((visual - 1f) * viewportWidthPx).coerceAtLeast(0f)
                                        val maxY = ((visual - 1f) * viewportHeightPx).coerceAtLeast(0f)

                                        if (!isListView) {
                                            val targetX = livePanX + deltaX
                                            val clampedX = targetX.coerceIn(-maxX, 0f)
                                            val absorbedX = clampedX - livePanX
                                            livePanX = clampedX
                                            val leftoverX = deltaX - absorbedX
                                            var consumedH = 0f
                                            var keepAliveH = false
                                            if (abs(leftoverX) > 0.01f) {
                                                val (cH, kH) = dispatchH(leftoverX)
                                                consumedH = cH
                                                keepAliveH = kH
                                            }
                                            movedX = abs(absorbedX) > 0.01f || abs(consumedH) > 0.01f || keepAliveH
                                        } else {
                                            val nextX = (livePanX + deltaX).coerceIn(-maxX, 0f)
                                            movedX = abs(nextX - livePanX) > 0.01f
                                            livePanX = nextX
                                        }

                                        val targetY = livePanY + deltaY
                                        val clampedY = targetY.coerceIn(-maxY, 0f)
                                        val absorbedY = clampedY - livePanY
                                        livePanY = clampedY
                                        val leftoverY = deltaY - absorbedY
                                        var consumedV = 0f
                                        var keepAliveV = false
                                        if (abs(leftoverY) > 0.01f) {
                                            val (cV, kV) = dispatchV(leftoverY)
                                            consumedV = cV
                                            keepAliveV = kV
                                        }
                                        movedY = abs(absorbedY) > 0.01f || abs(consumedV) > 0.01f || keepAliveV
                                    } else {
                                        if (!isListView && abs(deltaX) > 0.01f) {
                                            val (consumedH, keepAliveH) = dispatchH(deltaX)
                                            movedX = abs(consumedH) > 0.01f || keepAliveH
                                        }
                                        if (abs(deltaY) > 0.01f) {
                                            val (consumedV, keepAliveV) = dispatchV(deltaY)
                                            movedY = abs(consumedV) > 0.01f || keepAliveV
                                        }
                                    }
                                    return movedX to movedY
                                }

                                val gestureModifier = Modifier.pointerInput(
                                    isListView,
                                    viewportWidthPx,
                                    viewportHeightPx
                                ) {
                                    var lastTapTime = 0L
                                    var lastTapPosition = Offset.Zero
                                    val doubleTapTimeout = 280L

                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        zoomAnimationJob?.cancel()
                                        panFlingJob?.cancel()
                                        pendingExcelScrollX = 0f
                                        pendingExcelScrollY = 0f
                                        val downTime = SystemClock.uptimeMillis()
                                        val downPosition = down.position
                                        var activeSinglePointerId: PointerId = down.id
                                        var lastSinglePosition = down.position
                                        var wasMultiTouchThisGesture = false
                                        var isPinchingCurrently = false
                                        var pannedAfterPinch = false
                                        var hasMoved = false
                                        var longPressFired = false
                                        val velocityTracker = VelocityTracker().apply {
                                            addPointerInputChange(down)
                                        }
                                        val isPotentialDoubleTap = lastTapTime > 0L &&
                                            (downTime - lastTapTime) in 0L..doubleTapTimeout &&
                                            (downPosition - lastTapPosition).getDistance() < doubleTapSlopPx
                                        var isDoubleTapDragging = false
                                        var prevQuickZoomY = downPosition.y
                                        var prevDist = 0f
                                        var prevCentroid = Offset.Zero
                                        var gestureScale = liveZoomScale
                                        var gesturePanX = livePanX
                                        var gesturePanY = livePanY

                                        val longPressJob = if (!isPotentialDoubleTap) {
                                            coroutineScope.launch {
                                                delay(450)
                                                if (!wasMultiTouchThisGesture && !hasMoved && !isDoubleTapDragging) {
                                                    val s = latestSheet
                                                    val sName = latestSheetName
                                                    val visualMult = (liveZoomScale / latestCommittedScale).coerceAtLeast(0.1f)
                                                    val localX = (downPosition.x - livePanX) / visualMult
                                                    val localY = (downPosition.y - livePanY) / visualMult

                                                    if (isListView) {
                                                        val visibleCards = cardListState.layoutInfo.visibleItemsInfo
                                                        val hit = visibleCards
                                                            .firstOrNull { localY >= it.offset && localY <= it.offset + it.size }
                                                            ?: visibleCards.minByOrNull { item ->
                                                                when {
                                                                    localY < item.offset -> (item.offset - localY).toFloat()
                                                                    localY > item.offset + item.size -> (localY - (item.offset + item.size)).toFloat()
                                                                    else -> 0f
                                                                }
                                                            }
                                                        val rIdx = hit?.index ?: -1
                                                        if (rIdx in s.rows.indices) {
                                                            longPressFired = true
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            val rowCells = s.rows[rIdx]
                                                            val rowFonts = s.rowFonts.getOrNull(rIdx)
                                                            val rowFormatted = rowCells.mapIndexed { cIdx, v ->
                                                                val h = s.headers.getOrNull(cIdx) ?: "Col ${excelColLabel(cIdx)}"
                                                                "$h: $v"
                                                            }.joinToString("\n")
                                                            val rowFont = latestFontOverride
                                                                ?: rowFonts?.firstOrNull()
                                                                ?: latestPrimaryFont
                                                            longPressSelection = ExcelLongPressSelection(
                                                                sheetName = sName,
                                                                sheet = s,
                                                                rowIndex = rIdx,
                                                                colIndex = -1,
                                                                previewText = rowFormatted,
                                                                font = rowFont
                                                            )
                                                        }
                                                    } else {
                                                        val adjY = localY - latestGridPadPx
                                                        val visibleGrid = gridListState.layoutInfo.visibleItemsInfo
                                                        val hit = visibleGrid
                                                            .firstOrNull { adjY >= it.offset && adjY <= it.offset + it.size }
                                                            ?: visibleGrid.minByOrNull { item ->
                                                                when {
                                                                    adjY < item.offset -> (item.offset - adjY).toFloat()
                                                                    adjY > item.offset + item.size -> (adjY - (item.offset + item.size)).toFloat()
                                                                    else -> 0f
                                                                }
                                                            }
                                                        if (hit != null) {
                                                            val rIdx = if (hit.index == 0) -1 else hit.index - 1
                                                            if (rIdx in -1 until s.rows.size) {
                                                                val contentX = (localX + horizontalScrollState.value - latestGridPadPx).coerceAtLeast(0f)
                                                                val cIdx = (contentX / latestCellWidthPx).toInt().coerceIn(0, latestColCount - 1)
                                                                longPressFired = true
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                val text = if (rIdx < 0) {
                                                                    s.headers.getOrNull(cIdx).orEmpty()
                                                                } else {
                                                                    s.rows.getOrNull(rIdx)?.getOrNull(cIdx).orEmpty()
                                                                }
                                                                val font = latestFontOverride
                                                                    ?: (if (rIdx < 0) s.headerFonts.getOrNull(cIdx) else s.rowFonts.getOrNull(rIdx)?.getOrNull(cIdx))
                                                                    ?: latestPrimaryFont
                                                                longPressSelection = ExcelLongPressSelection(
                                                                    sheetName = sName,
                                                                    sheet = s,
                                                                    rowIndex = rIdx,
                                                                    colIndex = cIdx,
                                                                    previewText = text,
                                                                    font = font
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            null
                                        }

                                        do {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val changes = event.changes
                                            var pressedCount = 0
                                            var firstPressed: PointerInputChange? = null
                                            var secondPressed: PointerInputChange? = null
                                            for (i in changes.indices) {
                                                val c = changes[i]
                                                if (c.pressed) {
                                                    if (pressedCount == 0) firstPressed = c
                                                    else if (pressedCount == 1) secondPressed = c
                                                    pressedCount++
                                                }
                                            }

                                            if (pressedCount >= 2 && firstPressed != null && secondPressed != null) {
                                                if (!isPinchingCurrently) {
                                                    wasMultiTouchThisGesture = true
                                                    isPinchingCurrently = true
                                                    isDoubleTapDragging = false
                                                    longPressJob?.cancel()
                                                    zoomAnimationJob?.cancel()
                                                    panFlingJob?.cancel()
                                                    gestureScale = liveZoomScale
                                                    gesturePanX = livePanX
                                                    gesturePanY = livePanY
                                                }
                                                val p0 = firstPressed.position
                                                val p1 = secondPressed.position
                                                val currentDist = (p0 - p1).getDistance()
                                                val currentCentroid = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)

                                                if (prevDist > 1f && currentDist > 1f) {
                                                    val zoomStep = currentDist / prevDist
                                                    val panDelta = if (prevCentroid != Offset.Zero) {
                                                        currentCentroid - prevCentroid
                                                    } else {
                                                        Offset.Zero
                                                    }
                                                    val nextScale = (gestureScale * zoomStep)
                                                        .coerceIn(latestMinZoomScale * 0.88f, latestMaxZoomScale * 1.12f)
                                                    val effectiveStep = nextScale / gestureScale
                                                    gestureScale = nextScale

                                                    val nextVisual = (gestureScale / latestCommittedScale).coerceAtLeast(0.15f)
                                                    val rawX = currentCentroid.x - (currentCentroid.x - gesturePanX) * effectiveStep + panDelta.x
                                                    val rawY = currentCentroid.y - (currentCentroid.y - gesturePanY) * effectiveStep + panDelta.y
                                                    if (nextVisual >= 1f) {
                                                        val maxX = (nextVisual - 1f) * viewportWidthPx
                                                        val maxY = (nextVisual - 1f) * viewportHeightPx
                                                        gesturePanX = rawX.coerceIn(-maxX, 0f)
                                                        gesturePanY = rawY.coerceIn(-maxY, 0f)
                                                    } else {
                                                        val marginX = ((1f - nextVisual) * viewportWidthPx) / 2f
                                                        gesturePanX = rawX.coerceIn(-marginX * 0.5f, marginX * 1.5f)
                                                        gesturePanY = rawY.coerceIn(-viewportHeightPx * 0.25f, viewportHeightPx * 0.25f)
                                                    }

                                                    liveZoomScale = gestureScale
                                                    livePanX = gesturePanX
                                                    livePanY = gesturePanY
                                                }
                                                prevDist = currentDist
                                                prevCentroid = currentCentroid
                                                for (i in changes.indices) changes[i].consume()
                                            } else if (pressedCount == 1 && firstPressed != null) {
                                                prevDist = 0f
                                                prevCentroid = Offset.Zero
                                                val p = firstPressed
                                                if (isPinchingCurrently) {
                                                    // Seamlessly hand off remaining finger to 2D pan/scroll
                                                    isPinchingCurrently = false
                                                    pannedAfterPinch = true
                                                    hasMoved = true
                                                    pendingExcelScrollX = 0f
                                                    pendingExcelScrollY = 0f
                                                    activeSinglePointerId = p.id
                                                    lastSinglePosition = p.position
                                                    velocityTracker.resetTracking()
                                                    velocityTracker.addPointerInputChange(p)
                                                    if (!isListView || abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f || pannedAfterPinch) {
                                                        p.consume()
                                                    }
                                                } else {
                                                    if (p.id != activeSinglePointerId) {
                                                        activeSinglePointerId = p.id
                                                        lastSinglePosition = p.position
                                                        velocityTracker.resetTracking()
                                                    }
                                                    velocityTracker.addPointerInputChange(p)

                                                    var justStartedMove = false
                                                    if (!hasMoved && (p.position - downPosition).getDistance() > touchSlop) {
                                                        hasMoved = true
                                                        justStartedMove = true
                                                        longPressJob?.cancel()
                                                        if (isPotentialDoubleTap && !wasMultiTouchThisGesture) {
                                                            isDoubleTapDragging = true
                                                            lastTapTime = 0L
                                                            prevQuickZoomY = p.position.y
                                                            zoomAnimationJob?.cancel()
                                                            panFlingJob?.cancel()
                                                            gestureScale = liveZoomScale
                                                            gesturePanX = livePanX
                                                            gesturePanY = livePanY
                                                        }
                                                    }
                                                    if (isDoubleTapDragging) {
                                                        val dy = p.position.y - prevQuickZoomY
                                                        prevQuickZoomY = p.position.y
                                                        if (abs(dy) > 0.01f) {
                                                            val deltaDp = dy / density.density.coerceAtLeast(0.5f)
                                                            val zoomStep = exp(deltaDp * 0.0075f)
                                                            val nextScale = (gestureScale * zoomStep)
                                                                .coerceIn(latestMinZoomScale * 0.88f, latestMaxZoomScale * 1.12f)
                                                            val effectiveStep = nextScale / gestureScale
                                                            gestureScale = nextScale

                                                            val nextVisual = (gestureScale / latestCommittedScale).coerceAtLeast(0.15f)
                                                            val rawX = downPosition.x - (downPosition.x - gesturePanX) * effectiveStep
                                                            val rawY = downPosition.y - (downPosition.y - gesturePanY) * effectiveStep
                                                            if (nextVisual >= 1f) {
                                                                val maxX = (nextVisual - 1f) * viewportWidthPx
                                                                val maxY = (nextVisual - 1f) * viewportHeightPx
                                                                gesturePanX = rawX.coerceIn(-maxX, 0f)
                                                                gesturePanY = rawY.coerceIn(-maxY, 0f)
                                                            } else {
                                                                val marginX = ((1f - nextVisual) * viewportWidthPx) / 2f
                                                                gesturePanX = rawX.coerceIn(-marginX * 0.5f, marginX * 1.5f)
                                                                gesturePanY = rawY.coerceIn(-viewportHeightPx * 0.25f, viewportHeightPx * 0.25f)
                                                            }

                                                            liveZoomScale = gestureScale
                                                            livePanX = gesturePanX
                                                            livePanY = gesturePanY
                                                        }
                                                        p.consume()
                                                    } else if (
                                                        hasMoved &&
                                                        (!isListView || abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f || pannedAfterPinch)
                                                    ) {
                                                        // Grid View always drives simultaneous X+Y scroll without single-axis lock;
                                                        // Card List View delegates pan+scroll here whenever visual zoom is active.
                                                        val panDelta = p.position - lastSinglePosition
                                                        applyExcel2DPanAndScroll(panDelta.x, panDelta.y)
                                                        gestureScale = liveZoomScale
                                                        gesturePanX = livePanX
                                                        gesturePanY = livePanY
                                                        p.consume()
                                                    }
                                                    lastSinglePosition = p.position
                                                }
                                            }
                                            if (pressedCount == 0) {
                                                for (i in changes.indices) {
                                                    if (changes[i].id == activeSinglePointerId) {
                                                        velocityTracker.addPointerInputChange(changes[i])
                                                    }
                                                }
                                            }
                                        } while (changes.any { it.pressed })

                                        longPressJob?.cancel()

                                        val visualAtEnd = (liveZoomScale / latestCommittedScale).coerceAtLeast(0.15f)
                                        val needsVisualCommit = wasMultiTouchThisGesture ||
                                            isDoubleTapDragging ||
                                            abs(visualAtEnd - 1f) > 0.02f ||
                                            abs(livePanX) > 0.5f ||
                                            abs(livePanY) > 0.5f
                                        val shouldFling2D = !isDoubleTapDragging &&
                                            hasMoved &&
                                            (!isListView || needsVisualCommit)

                                        if (needsVisualCommit || shouldFling2D) {
                                            if (wasMultiTouchThisGesture || isDoubleTapDragging || isPotentialDoubleTap) {
                                                lastTapTime = 0L
                                            }
                                            val currentScale = liveZoomScale
                                            val settledScale = currentScale.coerceIn(latestMinZoomScale, latestMaxZoomScale)
                                            val velocity = if (shouldFling2D) {
                                                velocityTracker.calculateVelocity(
                                                    Velocity(
                                                        com.example.ui.components.PdfZoomMath.ZOOM_FLING_MAX_VELOCITY,
                                                        com.example.ui.components.PdfZoomMath.ZOOM_FLING_MAX_VELOCITY
                                                    )
                                                )
                                            } else {
                                                Velocity.Zero
                                            }
                                            val boostedVx = com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(
                                                velocity.x,
                                                visualAtEnd
                                            )
                                            val boostedVy = com.example.ui.components.PdfZoomMath.computeZoomFlingVelocity(
                                                velocity.y,
                                                visualAtEnd
                                            )
                                            zoomAnimationJob?.cancel()
                                            panFlingJob?.cancel()
                                            zoomAnimationJob = coroutineScope.launch {
                                                if (abs(currentScale - settledScale) > 0.01f) {
                                                    zoomAnim.snapTo(currentScale)
                                                    zoomAnim.animateTo(
                                                        settledScale,
                                                        spring(stiffness = Spring.StiffnessMedium)
                                                    ) {
                                                        liveZoomScale = value
                                                    }
                                                }
                                                if (
                                                    shouldFling2D &&
                                                    (abs(boostedVx) > 50f || abs(boostedVy) > 50f)
                                                ) {
                                                    panFlingJob = launch {
                                                        com.example.ui.components.runUnifiedSplineFling(
                                                            decaySpec = excelSplineDecay,
                                                            initialVelocityX = if (!isListView) boostedVx else 0f,
                                                            initialVelocityY = boostedVy,
                                                            onStep = { dx, dy ->
                                                                applyExcel2DPanAndScroll(dx, dy, isFling = true)
                                                            }
                                                        )
                                                    }
                                                    panFlingJob?.join()
                                                }
                                                if (
                                                    needsVisualCommit ||
                                                    abs(settledScale - latestCommittedScale) > 0.01f ||
                                                    abs(livePanX) > 0.5f ||
                                                    abs(livePanY) > 0.5f
                                                ) {
                                                    commitExcelZoom(settledScale, livePanX, livePanY)
                                                }
                                            }
                                        } else if (!longPressFired) {
                                            val releaseTime = SystemClock.uptimeMillis()
                                            if (!hasMoved && (releaseTime - downTime < 240L)) {
                                                if (isPotentialDoubleTap) {
                                                    lastTapTime = 0L
                                                    val current = liveZoomScale
                                                    val target = when {
                                                        current > 1.25f -> 1.0f
                                                        current < 0.85f -> 1.0f
                                                        else -> 1.85f
                                                    }
                                                    animateExcelZoomTo(
                                                        target = target,
                                                        focalScreenPoint = downPosition,
                                                        viewWidthPx = viewportWidthPx,
                                                        viewHeightPx = viewportHeightPx
                                                    )
                                                } else {
                                                    lastTapTime = releaseTime
                                                    lastTapPosition = downPosition
                                                }
                                            } else if (isPotentialDoubleTap) {
                                                lastTapTime = 0L
                                            }
                                        }
                                    }
                                }

                                if (isListView) {
                                    // Vertical Card List View for mobile reading
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(gestureModifier)
                                    ) {
                                        LazyColumn(
                                            state = cardListState,
                                            userScrollEnabled = abs(visualMultiplier - 1f) <= 0.02f,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = visualMultiplier
                                                    scaleY = visualMultiplier
                                                    translationX = livePanX
                                                    translationY = livePanY
                                                    transformOrigin = TransformOrigin(0f, 0f)
                                                },
                                            contentPadding = PaddingValues((12.dp * committedScale).coerceIn(4.dp, 20.dp)),
                                            verticalArrangement = Arrangement.spacedBy((8.dp * committedScale).coerceIn(3.dp, 16.dp))
                                        ) {
                                            itemsIndexed(
                                                items = sheet.rows,
                                                key = { index, _ -> index },
                                                contentType = { _, _ -> "excel_list_card" }
                                            ) { rowIndex, rowCells ->
                                                val rowFonts = sheet.rowFonts.getOrNull(rowIndex)
                                                val isRowSearchMatch = isSearchActive &&
                                                    DocumentSearchUtils.isSearchableQuery(searchQuery) &&
                                                    rowCells.withIndex().any { (cIdx, cellVal) ->
                                                        val cellKruti = isKrutiActive || rowFonts?.getOrNull(cIdx) == AppFonts.SupportedFont.KRUTI_DEV
                                                        DocumentSearchUtils.containsMultilingual(cellVal, searchQuery, assumeKrutiDev = cellKruti)
                                                    }
                                                val currentHit = searchHits.getOrNull(currentMatchPos)
                                                val isActiveRowHit = isSearchActive &&
                                                    currentHit != null &&
                                                    currentHit.sheetIndex == selectedSheetIndex &&
                                                    currentHit.rowIndex == rowIndex
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = when {
                                                        isActiveRowHit -> Color(0xFFFEF08A)
                                                        isRowSearchMatch -> Color(0xFFFEF9C3)
                                                        else -> WhiteMixCard
                                                    },
                                                    border = BorderStroke(1.dp, WhiteMixBorder)
                                                ) {
                                                    Column(modifier = Modifier.padding((12.dp * committedScale).coerceIn(4.dp, 18.dp))) {
                                                        Text(
                                                            text = "Row #${rowIndex + 1}",
                                                            fontSize = (11f * committedScale).coerceIn(6f, 22f).sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = BrandPrimary
                                                        )
                                                        Spacer(modifier = Modifier.height(4.dp))
                                                        rowCells.forEachIndexed { colIndex, cellVal ->
                                                            val headerName = sheet.headers.getOrNull(colIndex)
                                                                ?: "Column ${excelColLabel(colIndex)}"
                                                            val headerFont = selectedFontOverride
                                                                ?: sheet.headerFonts.getOrNull(colIndex)
                                                                ?: detectedPrimaryFont
                                                            val cellFont = selectedFontOverride
                                                                ?: rowFonts?.getOrNull(colIndex)
                                                                ?: detectedPrimaryFont
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(vertical = 2.dp),
                                                                horizontalArrangement = Arrangement.SpaceBetween
                                                            ) {
                                                                Text(
                                                                    text = headerName,
                                                                    fontFamily = headerFont.fontFamily,
                                                                    fontSize = (11f * committedScale).coerceIn(6f, 22f).sp,
                                                                    color = TextSecondary,
                                                                    modifier = Modifier.weight(1f)
                                                                )
                                                                Text(
                                                                    text = cellVal,
                                                                    fontFamily = cellFont.fontFamily,
                                                                    fontSize = (12f * committedScale).coerceIn(6f, 24f).sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = TextPrimary,
                                                                    modifier = Modifier.weight(1.5f)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // Horizontal & Vertical Table Grid with single-pass Canvas gridlines & zero per-cell gesture nodes
                                    val activeHit = if (isSearchActive) searchHits.getOrNull(currentMatchPos) else null
                                    val trimmedQuery = if (isSearchActive) searchQuery.trim() else ""
                                    val activeSelection = longPressSelection
                                    val gridModifier = Modifier.drawBehind {
                                        val strokePx = 0.7.dp.toPx()
                                        for (c in 1..colCount) {
                                            val x = c * cellWidthPx
                                            drawLine(
                                                color = WhiteMixBorder,
                                                start = Offset(x, 0f),
                                                end = Offset(x, size.height),
                                                strokeWidth = strokePx
                                            )
                                        }
                                        drawLine(
                                            color = WhiteMixBorder,
                                            start = Offset(0f, size.height),
                                            end = Offset(size.width, size.height),
                                            strokeWidth = strokePx
                                        )
                                    }

                                    // Precompute merged cell lookups once per sheet
                                    val mergedLookup = remember(visuals) {
                                        buildMap<Long, ExcelMergedCell> {
                                            for (m in visuals.mergedCells) {
                                                put(ExcelSheetVisuals.cellKey(m.startRow, m.startCol), m)
                                            }
                                        }
                                    }
                                    val coveredCells = remember(visuals) {
                                        buildSet<Long> {
                                            for (m in visuals.mergedCells) {
                                                for (r in m.startRow..m.endRow) {
                                                    for (c in m.startCol..m.endCol) {
                                                        if (r != m.startRow || c != m.startCol) {
                                                            add(ExcelSheetVisuals.cellKey(r, c))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Compute cumulative scroll Y offset locked to exact deterministic row heights for drawings overlay
                                    val drawingScrollYPx = if (visuals.hasDrawings) {
                                        val firstIdx = gridListState.firstVisibleItemIndex
                                        var yDp = 0f
                                        for (r in 0 until firstIdx) {
                                            yDp += (visuals.rowHeightsDp[r] ?: visuals.defaultRowHeightDp) * committedScale
                                        }
                                        with(density) { yDp.dp.toPx() } + gridListState.firstVisibleItemScrollOffset.toFloat()
                                    } else 0f

                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(gestureModifier)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = visualMultiplier
                                                    scaleY = visualMultiplier
                                                    translationX = livePanX
                                                    translationY = livePanY
                                                    transformOrigin = TransformOrigin(0f, 0f)
                                                }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .horizontalScroll(horizontalScrollState, enabled = false)
                                            ) {
                                                LazyColumn(
                                                    state = gridListState,
                                                    userScrollEnabled = false,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(
                                                            horizontal = if (committedScale < 0.7f) 4.dp else 0.dp,
                                                            vertical = if (committedScale < 0.7f) 4.dp else 0.dp
                                                        )
                                                ) {
                                                    // Header Row (worksheet row 0)
                                                    item(key = -1, contentType = "excel_header") {
                                                        if (useRichGrid) {
                                                            ExcelRichGridRow(
                                                                wsRowIndex = 0,
                                                                cells = sheet.headers,
                                                                cellFonts = sheet.headerFonts,
                                                                colCount = colCount,
                                                                visuals = visuals,
                                                                mergedLookup = mergedLookup,
                                                                coveredCells = coveredCells,
                                                                scale = committedScale,
                                                                defaultColWidthDp = visuals.defaultColWidthDp,
                                                                defaultRowHeightDp = visuals.defaultRowHeightDp,
                                                                selectedFontOverride = selectedFontOverride,
                                                                detectedPrimaryFont = detectedPrimaryFont,
                                                                isKrutiActive = isKrutiActive,
                                                                trimmedQuery = trimmedQuery,
                                                                activeSelectedCol = if (activeSelection?.rowIndex == -1) activeSelection.colIndex else null,
                                                                activeHitCol = if (activeHit != null && activeHit.sheetIndex == selectedSheetIndex && activeHit.rowIndex == -1) activeHit.colIndex else null
                                                            )
                                                        } else {
                                                            Row(
                                                                modifier = Modifier
                                                                    .background(Color(0xFFF3F4F6))
                                                                    .then(gridModifier)
                                                            ) {
                                                                for (colIdx in 0 until colCount) {
                                                                    val header = sheet.headers.getOrNull(colIdx) ?: ""
                                                                    val headerFont = selectedFontOverride
                                                                        ?: sheet.headerFonts.getOrNull(colIdx)
                                                                        ?: detectedPrimaryFont
                                                                    val headerKruti = isKrutiActive || headerFont == AppFonts.SupportedFont.KRUTI_DEV
                                                                    val isSelectedCell = activeSelection?.rowIndex == -1 && activeSelection.colIndex == colIdx
                                                                    val isActiveHitCell = activeHit != null &&
                                                                        activeHit.sheetIndex == selectedSheetIndex &&
                                                                        activeHit.rowIndex == -1 &&
                                                                        activeHit.colIndex == colIdx
                                                                    val isMatchCell = DocumentSearchUtils.isSearchableQuery(trimmedQuery) &&
                                                                        DocumentSearchUtils.containsMultilingual(header, trimmedQuery, assumeKrutiDev = headerKruti)
                                                                    val cellBg = when {
                                                                        isSelectedCell -> BrandPrimary.copy(alpha = 0.16f)
                                                                        isActiveHitCell -> Color(0xFFFEF08A)
                                                                        isMatchCell -> Color(0xFFFEF9C3)
                                                                        else -> Color.Transparent
                                                                    }
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .width(cellWidth)
                                                                            .let { if (cellBg != Color.Transparent) it.background(cellBg) else it }
                                                                            .padding(
                                                                                horizontal = cellPaddingH,
                                                                                vertical = cellPaddingV + (1.dp * committedScale).coerceAtLeast(0.5.dp)
                                                                            )
                                                                    ) {
                                                                        Text(
                                                                            text = header,
                                                                            fontFamily = headerFont.fontFamily,
                                                                            fontSize = headerFontSize,
                                                                            lineHeight = cellLineHeight,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = TextPrimary,
                                                                            maxLines = cellMaxLines,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }

                                                    // Data Rows (worksheet rows 1..N)
                                                    itemsIndexed(
                                                        items = sheet.rows,
                                                        key = { index, _ -> index },
                                                        contentType = { _, _ -> "excel_grid_row" }
                                                    ) { rowIndex, row ->
                                                        val rowFonts = sheet.rowFonts.getOrNull(rowIndex)
                                                        if (useRichGrid) {
                                                            ExcelRichGridRow(
                                                                wsRowIndex = rowIndex + 1,
                                                                cells = row,
                                                                cellFonts = rowFonts,
                                                                colCount = colCount,
                                                                visuals = visuals,
                                                                mergedLookup = mergedLookup,
                                                                coveredCells = coveredCells,
                                                                scale = committedScale,
                                                                defaultColWidthDp = visuals.defaultColWidthDp,
                                                                defaultRowHeightDp = visuals.defaultRowHeightDp,
                                                                selectedFontOverride = selectedFontOverride,
                                                                detectedPrimaryFont = detectedPrimaryFont,
                                                                isKrutiActive = isKrutiActive,
                                                                trimmedQuery = trimmedQuery,
                                                                activeSelectedCol = if (activeSelection?.rowIndex == rowIndex) activeSelection.colIndex else null,
                                                                activeHitCol = if (activeHit != null && activeHit.sheetIndex == selectedSheetIndex && activeHit.rowIndex == rowIndex) activeHit.colIndex else null
                                                            )
                                                        } else {
                                                            Row(
                                                                modifier = Modifier
                                                                    .background(
                                                                        if (rowIndex % 2 == 0) WhiteMixSurface else Color(0xFFFAFAFA)
                                                                    )
                                                                    .then(gridModifier)
                                                            ) {
                                                                for (colIdx in 0 until colCount) {
                                                                    val cell = row.getOrNull(colIdx) ?: ""
                                                                    val cellFont = selectedFontOverride
                                                                        ?: rowFonts?.getOrNull(colIdx)
                                                                        ?: detectedPrimaryFont
                                                                    val cellKruti = isKrutiActive || cellFont == AppFonts.SupportedFont.KRUTI_DEV
                                                                    val isSelectedCell = activeSelection?.rowIndex == rowIndex && activeSelection.colIndex == colIdx
                                                                    val isActiveHitCell = activeHit != null &&
                                                                        activeHit.sheetIndex == selectedSheetIndex &&
                                                                        activeHit.rowIndex == rowIndex &&
                                                                        activeHit.colIndex == colIdx
                                                                    val isMatchCell = DocumentSearchUtils.isSearchableQuery(trimmedQuery) &&
                                                                        DocumentSearchUtils.containsMultilingual(cell, trimmedQuery, assumeKrutiDev = cellKruti)
                                                                    val cellBg = when {
                                                                        isSelectedCell -> BrandPrimary.copy(alpha = 0.16f)
                                                                        isActiveHitCell -> Color(0xFFFEF08A)
                                                                        isMatchCell -> Color(0xFFFEF9C3)
                                                                        else -> Color.Transparent
                                                                    }
                                                                    Box(
                                                                        modifier = Modifier
                                                                            .width(cellWidth)
                                                                            .let { if (cellBg != Color.Transparent) it.background(cellBg) else it }
                                                                            .padding(
                                                                                horizontal = cellPaddingH,
                                                                                vertical = cellPaddingV
                                                                            )
                                                                    ) {
                                                                        Text(
                                                                            text = cell,
                                                                            fontFamily = cellFont.fontFamily,
                                                                            fontSize = dataFontSize,
                                                                            lineHeight = cellLineHeight,
                                                                            color = TextPrimary,
                                                                            maxLines = cellMaxLines,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Cell-locked overlay for embedded Excel images, AutoShapes, textboxes & charts
                                            if (visuals.hasDrawings) {
                                                ExcelDrawingsOverlay(
                                                    visuals = visuals,
                                                    scale = committedScale,
                                                    scrollOffsetXPx = horizontalScrollState.value.toFloat(),
                                                    scrollOffsetYPx = drawingScrollYPx,
                                                    defaultColWidthDp = visuals.defaultColWidthDp,
                                                    defaultRowHeightDp = visuals.defaultRowHeightDp,
                                                    gridPadPx = gridPadPx,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }

                                        // Subtle badge indicating how many drawings/charts/images are shown on this sheet
                                        if (visuals.hasDrawings) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = BrandPrimary.copy(alpha = 0.90f),
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 8.dp, end = 10.dp)
                                            ) {
                                                Text(
                                                    text = "Drawings (${visuals.drawings.size})",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Vertical Fast Scrollbar for large Excel sheets (Grid or Card List)
                                LazyListFastScrollbar(
                                    listState = if (isListView) cardListState else gridListState,
                                    totalItemsCount = if (isListView) sheet.rows.size else sheet.rows.size + 1,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(bottom = if (isListView) 0.dp else 22.dp),
                                    bubbleLabelProvider = { idx, total ->
                                        if (isListView) {
                                            "Row ${idx + 1} / $total"
                                        } else {
                                            val rowNum = idx.coerceAtLeast(1)
                                            "Row $rowNum / ${(total - 1).coerceAtLeast(1)}"
                                        }
                                    },
                                    testTag = "excel_vertical_fast_scrollbar"
                                )

                                // Horizontal Fast Scrollbar for wide multi-column Excel grids
                                if (!isListView) {
                                    HorizontalFastScrollbar(
                                        scrollState = horizontalScrollState,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 2.dp),
                                        labelProvider = { fraction ->
                                            val colIndex = (fraction * (colCount - 1)).roundToInt().coerceIn(0, colCount - 1)
                                            "Col ${colIndex + 1} / $colCount"
                                        },
                                        testTag = "excel_horizontal_fast_scrollbar"
                                    )
                                }
                            }
                        }
                    }

                    // Floating Reset Zoom Pill when scaled
                    if (abs(zoomScale - 1.0f) > 0.05f) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = if (isListView) 20.dp else 34.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    animateExcelZoomTo(1.0f)
                                },
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.8f),
                            shadowElevation = 4.dp
                        ) {
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}% • Tap to Reset",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    val loadedExcelDoc = excelDoc
    if (showPrintOptionsDialog && loadedExcelDoc != null) {
        val sheetNames = loadedExcelDoc.sheets.keys.toList()
        val safeIndex = selectedSheetIndex.coerceIn(0, (sheetNames.size - 1).coerceAtLeast(0))
        val currentSheetName = sheetNames.getOrNull(safeIndex) ?: "Sheet 1"

        AlertDialog(
            onDismissRequest = { showPrintOptionsDialog = false },
            title = {
                Text(
                    text = "Print Spreadsheet",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This workbook has ${sheetNames.size} sheets. Choose what you want to print:",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            showPrintOptionsDialog = false
                            OfficePrintHelper.printExcelDocument(
                                context = context,
                                document = loadedExcelDoc,
                                sheetName = currentSheetName,
                                fontOverride = selectedFontOverride,
                                jobTitle = entity.title
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("excel_print_current_sheet_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                    ) {
                        Text(
                            text = "Print Current Sheet ($currentSheetName)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showPrintOptionsDialog = false
                            OfficePrintHelper.printExcelDocument(
                                context = context,
                                document = loadedExcelDoc,
                                sheetName = null,
                                fontOverride = selectedFontOverride,
                                jobTitle = entity.title
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("excel_print_all_sheets_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Print All Sheets (${sheetNames.size} sheets)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandPrimary
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPrintOptionsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    val sel = longPressSelection
    if (sel != null) {
        val colLabel = if (sel.colIndex >= 0) excelColLabel(sel.colIndex) else null
        val headerName = if (sel.colIndex >= 0) sel.sheet.headers.getOrNull(sel.colIndex) else null
        val titleText = when {
            sel.rowIndex < 0 && colLabel != null -> "Header Column $colLabel"
            colLabel != null -> "Cell $colLabel${sel.rowIndex + 2}"
            else -> "Row #${sel.rowIndex + 1}"
        }
        val subtitleText = buildString {
            append(sel.sheetName)
            if (!headerName.isNullOrBlank() && sel.rowIndex >= 0) {
                append(" • $headerName")
            }
        }

        val rowValuesText = if (sel.rowIndex < 0) {
            sel.sheet.headers.joinToString("\t")
        } else {
            sel.sheet.rows.getOrNull(sel.rowIndex)?.joinToString("\t").orEmpty()
        }

        val columnValuesText = if (sel.colIndex >= 0) {
            buildList {
                sel.sheet.headers.getOrNull(sel.colIndex)?.let { add(it) }
                sel.sheet.rows.forEach { r -> add(r.getOrNull(sel.colIndex).orEmpty()) }
            }.joinToString("\n")
        } else ""

        val fullSheetText = buildString {
            if (sel.sheet.headers.isNotEmpty()) {
                append(sel.sheet.headers.joinToString("\t"))
                append("\n")
            }
            sel.sheet.rows.forEachIndexed { idx, r ->
                append(r.joinToString("\t"))
                if (idx < sel.sheet.rows.lastIndex) append("\n")
            }
        }

        val primaryCopyActions = buildList {
            if (sel.colIndex >= 0) {
                add(
                    LongPressActionItem(
                        id = "copy_cell",
                        label = "Copy Cell",
                        subtitle = "Copy value only",
                        icon = Icons.Default.ContentCopy,
                        tint = BrandPrimary,
                        enabled = sel.previewText.isNotBlank(),
                        testTag = "excel_long_press_copy_cell"
                    ) {
                        copyToClipboard(context, titleText, sel.previewText)
                        longPressSelection = null
                    }
                )
            }
            add(
                LongPressActionItem(
                    id = "copy_row",
                    label = "Copy Row",
                    subtitle = "Tab-separated row",
                    icon = Icons.Default.TableRows,
                    tint = Color(0xFF0284C7),
                    enabled = rowValuesText.isNotBlank(),
                    testTag = "excel_long_press_copy_row"
                ) {
                    copyToClipboard(context, "Excel Row", rowValuesText)
                    longPressSelection = null
                }
            )
            if (sel.colIndex >= 0) {
                add(
                    LongPressActionItem(
                        id = "copy_column",
                        label = "Copy Column",
                        subtitle = "Col ${colLabel ?: ""} (${sel.sheet.rows.size + 1} cells)",
                        icon = Icons.Default.ViewColumn,
                        tint = Color(0xFF0D9488),
                        enabled = columnValuesText.isNotBlank(),
                        testTag = "excel_long_press_copy_col"
                    ) {
                        copyToClipboard(context, "Excel Column", columnValuesText)
                        longPressSelection = null
                    }
                )
            }
            add(
                LongPressActionItem(
                    id = "copy_sheet",
                    label = "Copy Sheet",
                    subtitle = "All ${sel.sheet.rows.size} rows",
                    icon = Icons.Default.SelectAll,
                    tint = Color(0xFF4F46E5),
                    enabled = fullSheetText.isNotBlank(),
                    testTag = "excel_long_press_copy_sheet"
                ) {
                    copyToClipboard(context, sel.sheetName, fullSheetText)
                    longPressSelection = null
                }
            )
        }

        DocumentLongPressSheet(
            title = titleText,
            subtitle = subtitleText,
            previewText = sel.previewText,
            previewFontFamily = sel.font.fontFamily,
            isKrutiDevContent = isKrutiActive || (sel.font == AppFonts.SupportedFont.KRUTI_DEV),
            emptyPreviewMessage = "This cell is empty.",
            primaryActions = primaryCopyActions,
            otherActions = listOf(
                LongPressActionItem(
                    id = "excel_search",
                    label = "Search Sheet",
                    subtitle = "Find cell / text",
                    icon = Icons.Default.Search,
                    tint = BrandPrimary,
                    testTag = "excel_long_press_search"
                ) {
                    isSearchActive = true
                    longPressSelection = null
                },
                LongPressActionItem(
                    id = "excel_share_text",
                    label = "Share Selection",
                    subtitle = "Send text / row",
                    icon = Icons.Default.Share,
                    tint = Color(0xFFEA580C),
                    enabled = sel.previewText.isNotBlank() || rowValuesText.isNotBlank(),
                    testTag = "excel_long_press_share"
                ) {
                    val toShare = sel.previewText.ifBlank { rowValuesText }
                    sharePlainText(context, "${entity.title} • $titleText", toShare)
                    longPressSelection = null
                },
                LongPressActionItem(
                    id = "excel_print_sheet",
                    label = "Print Sheet",
                    subtitle = sel.sheetName,
                    icon = Icons.Default.Print,
                    tint = BrandPrimary,
                    testTag = "excel_long_press_print"
                ) {
                    val doc = excelDoc
                    val targetSheet = sel.sheetName
                    longPressSelection = null
                    if (doc != null) {
                        OfficePrintHelper.printExcelDocument(
                            context = context,
                            document = doc,
                            sheetName = targetSheet,
                            fontOverride = selectedFontOverride,
                            jobTitle = entity.title
                        )
                    }
                },
                LongPressActionItem(
                    id = "excel_open_external",
                    label = "Open in Excel/Sheets",
                    subtitle = "External app",
                    icon = Icons.Default.OpenInNew,
                    tint = Color(0xFF475569),
                    testTag = "excel_long_press_open_external"
                ) {
                    longPressSelection = null
                    openExcelInExternalApp(context, entity)
                }
            ),
            onPasteAndSearch = { query ->
                isSearchActive = true
                searchQuery = query
                currentMatchPos = 0
            },
            onDismiss = { longPressSelection = null }
        )
    }

    if (showDetailsDialog) {
        DocumentDetailsDialog(
            entity = entity,
            onDismiss = { showDetailsDialog = false }
        )
    }

    if (showDeleteConfirmDialog && onDelete != null) {
        com.example.ui.components.DeleteOptionsDialog(
            itemNames = listOf(entity.title),
            onMoveToRecycleBin = {
                showDeleteConfirmDialog = false
                onDelete(entity)
            },
            onDeletePermanently = {
                showDeleteConfirmDialog = false
                if (onDeletePermanently != null) {
                    onDeletePermanently(entity)
                } else {
                    onDelete(entity)
                }
            },
            onDismiss = { showDeleteConfirmDialog = false }
        )
    }
}

private fun excelColLabel(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.append(('A' + (n % 26)))
        n = (n / 26) - 1
    }
    return sb.reverse().toString()
}

private fun openExcelInExternalApp(context: Context, entity: PdfEntity) {
    try {
        val file = File(entity.path)
        val uri: Uri? = if (file.exists() && file.length() > 0) {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        } else if (!entity.uriString.isNullOrBlank()) {
            Uri.parse(entity.uriString)
        } else {
            null
        }

        if (uri == null) {
            Toast.makeText(context, "File path not found", Toast.LENGTH_SHORT).show()
            return
        }

        val mime = when {
            entity.title.endsWith(".csv", ignoreCase = true) -> "text/csv"
            entity.title.endsWith(".xls", ignoreCase = true) -> "application/vnd.ms-excel"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with Excel or Sheets"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to open external app: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
