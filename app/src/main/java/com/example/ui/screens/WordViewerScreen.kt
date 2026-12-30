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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ads.AdMobBannerView
import com.example.ads.AdMobManager
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.pdf.OfficePrintHelper
import com.example.pdf.text.DocumentSearchUtils
import com.example.reader.OfficeDocumentHelper
import com.example.reader.WordDocument
import com.example.reader.WordParagraph
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.WordMediaElementView
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.components.toTextAlign
import androidx.compose.ui.text.style.TextDecoration
import com.example.ui.theme.AppFonts
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixSurface
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordViewerScreen(
    entity: PdfEntity,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: ((PdfEntity) -> Unit)? = null,
    onDeletePermanently: ((PdfEntity) -> Unit)? = null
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

    // Preload interstitial so it is ready when closing the document
    LaunchedEffect(entity.path) {
        AdMobManager.loadInterstitial(context.applicationContext)
    }
    var doc by remember { mutableStateOf<WordDocument?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()
    var committedScale by remember(entity.path) { mutableFloatStateOf(1.0f) }
    var liveZoomScale by remember(entity.path) { mutableFloatStateOf(1.0f) }
    var livePanX by remember(entity.path) { mutableFloatStateOf(0f) }
    var livePanY by remember(entity.path) { mutableFloatStateOf(0f) }
    val zoomAnim = remember(entity.path) { Animatable(1.0f) }
    val panXAnim = remember(entity.path) { Animatable(0f) }
    val panYAnim = remember(entity.path) { Animatable(0f) }
    val zoomScale = liveZoomScale
    val minZoomScale = 0.5f
    val maxZoomScale = 2.5f
    val wordListState = rememberLazyListState()
    var zoomAnimationJob by remember { mutableStateOf<Job?>(null) }
    var panFlingJob by remember { mutableStateOf<Job?>(null) }

    val haptic = LocalHapticFeedback.current
    var longPressedParagraphIndex by remember { mutableStateOf<Int?>(null) }
    var longPressedParagraph by remember { mutableStateOf<WordParagraph?>(null) }

    var isSearchActive by remember(entity.path) { mutableStateOf(false) }
    var searchQuery by remember(entity.path) { mutableStateOf("") }
    var currentMatchPos by remember(entity.path) { mutableIntStateOf(0) }

    BackHandler {
        if (isSearchActive) {
            isSearchActive = false
            searchQuery = ""
            currentMatchPos = 0
        } else {
            handleBack()
        }
    }

    suspend fun commitWordZoom(settledScale: Float, finalPanY: Float) {
        val clamped = settledScale.coerceIn(minZoomScale, maxZoomScale)
        val anchorIndex = wordListState.firstVisibleItemIndex
        val factor = (clamped / committedScale).coerceAtLeast(0.1f)
        val baseOffset = (wordListState.firstVisibleItemScrollOffset * factor)
            .roundToInt()
            .coerceAtLeast(0)
        committedScale = clamped
        liveZoomScale = clamped
        livePanX = 0f
        livePanY = 0f
        zoomAnim.snapTo(clamped)
        panXAnim.snapTo(0f)
        panYAnim.snapTo(0f)
        wordListState.scrollToItem(anchorIndex, baseOffset)
        if (abs(finalPanY) > 0.5f) {
            wordListState.scrollBy(-finalPanY)
        }
    }

    fun animateWordZoomTo(
        target: Float,
        focalScreenPoint: Offset? = null,
        viewWidthPx: Float = 0f,
        viewHeightPx: Float = 0f
    ) {
        val clampedTarget = target.coerceIn(minZoomScale, maxZoomScale)
        zoomAnimationJob?.cancel()
        panFlingJob?.cancel()
        zoomAnimationJob = coroutineScope.launch {
            val startScale = liveZoomScale.coerceAtLeast(0.1f)
            val ratio = clampedTarget / startScale
            val targetVisual = clampedTarget / committedScale
            val targetPanX = if (focalScreenPoint != null && viewWidthPx > 0f && targetVisual > 1.0f) {
                val maxX = ((targetVisual - 1f) * viewWidthPx).coerceAtLeast(0f)
                (focalScreenPoint.x - (focalScreenPoint.x - livePanX) * ratio).coerceIn(-maxX, 0f)
            } else 0f
            val targetPanY = if (focalScreenPoint != null && viewHeightPx > 0f && targetVisual > 1.0f) {
                val maxY = ((targetVisual - 1f) * viewHeightPx).coerceAtLeast(0f)
                (focalScreenPoint.y - (focalScreenPoint.y - livePanY) * ratio).coerceIn(-maxY, 0f)
            } else 0f

            zoomAnim.snapTo(liveZoomScale)
            panXAnim.snapTo(livePanX)
            panYAnim.snapTo(livePanY)
            coroutineScope {
                launch {
                    zoomAnim.animateTo(clampedTarget, tween(160, easing = FastOutSlowInEasing)) {
                        liveZoomScale = value
                    }
                }
                launch {
                    panXAnim.animateTo(targetPanX, tween(160, easing = FastOutSlowInEasing)) {
                        livePanX = value
                    }
                }
                launch {
                    panYAnim.animateTo(targetPanY, tween(160, easing = FastOutSlowInEasing)) {
                        livePanY = value
                    }
                }
            }
            commitWordZoom(clampedTarget, targetPanY)
        }
    }

    // null = Auto-detect per document/paragraph/run; non-null = Manual user override from dropdown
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
        doc = when (entity.documentType) {
            DocumentType.PPT -> OfficeDocumentHelper.parsePowerPointDocument(File(entity.path), context, entity.uriString)
            DocumentType.TEXT -> OfficeDocumentHelper.parseTextDocument(File(entity.path), context, entity.uriString)
            else -> OfficeDocumentHelper.parseWordDocument(File(entity.path), context, entity.uriString)
        }
        isLoading = false
    }

    val detectedPrimaryFont = doc?.primaryDetectedFont ?: AppFonts.SupportedFont.ENGLISH_OPEN_SANS
    val activeFontLabel = if (selectedFontOverride == null) {
        "Auto (${detectedPrimaryFont.displayName.substringBefore(" (")})"
    } else {
        selectedFontOverride!!.displayName.substringBefore(" (")
    }
    val isKrutiActive = (selectedFontOverride == AppFonts.SupportedFont.KRUTI_DEV) ||
            (selectedFontOverride == null && detectedPrimaryFont == AppFonts.SupportedFont.KRUTI_DEV)

    val searchMatchIndices = remember(doc, searchQuery, isKrutiActive) {
        val loaded = doc
        if (!DocumentSearchUtils.isSearchableQuery(searchQuery) || loaded == null) {
            emptyList()
        } else {
            loaded.paragraphs.mapIndexedNotNull { index, para ->
                if (DocumentSearchUtils.containsMultilingual(para.text, searchQuery, assumeKrutiDev = isKrutiActive)) {
                    index
                } else {
                    null
                }
            }
        }
    }

    LaunchedEffect(searchMatchIndices) {
        currentMatchPos = 0
        if (searchMatchIndices.isNotEmpty()) {
            wordListState.animateScrollToItem(searchMatchIndices[0])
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
                                placeholder = {
                                    val targetLabel = when (entity.documentType) {
                                        DocumentType.PPT -> "Search in slides..."
                                        DocumentType.TEXT -> "Search in text..."
                                        else -> "Search in Word..."
                                    }
                                    Text(targetLabel, fontSize = 12.sp)
                                },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 12.5.sp, color = TextPrimary),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("word_search_input"),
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
                                                .testTag("word_search_paste_button")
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
                            if (searchMatchIndices.isNotEmpty()) {
                                Text(
                                    text = "${currentMatchPos + 1}/${searchMatchIndices.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        currentMatchPos = if (currentMatchPos > 0) currentMatchPos - 1 else searchMatchIndices.size - 1
                                        val target = searchMatchIndices[currentMatchPos]
                                        coroutineScope.launch { wordListState.animateScrollToItem(target) }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous Match", tint = BrandPrimary)
                                }
                                IconButton(
                                    onClick = {
                                        currentMatchPos = (currentMatchPos + 1) % searchMatchIndices.size
                                        val target = searchMatchIndices[currentMatchPos]
                                        coroutineScope.launch { wordListState.animateScrollToItem(target) }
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
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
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
                                animateWordZoomTo(liveZoomScale - 0.15f)
                            },
                            modifier = Modifier.size(32.dp)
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
                                    animateWordZoomTo(1.0f)
                                }
                                .padding(horizontal = 2.dp),
                            color = if (kotlin.math.abs(zoomScale - 1.0f) > 0.05f) BrandPrimary.copy(alpha = 0.12f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (kotlin.math.abs(zoomScale - 1.0f) > 0.05f) BrandPrimary else TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        // Zoom In
                        IconButton(
                            onClick = {
                                animateWordZoomTo(liveZoomScale + 0.15f)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = "Zoom In",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Print Word document
                        IconButton(
                            onClick = {
                                val loadedDoc = doc
                                if (loadedDoc != null) {
                                    OfficePrintHelper.printWordDocument(
                                        context = context,
                                        document = loadedDoc,
                                        fontOverride = selectedFontOverride,
                                        jobTitle = entity.title
                                    )
                                } else {
                                    OfficePrintHelper.printWordFile(
                                        context = context,
                                        file = File(entity.path),
                                        uriString = entity.uriString,
                                        documentTitle = entity.title,
                                        fontOverride = selectedFontOverride,
                                        documentType = entity.documentType
                                    )
                                }
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("word_print_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = "Print Word Document",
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
                                    text = { Text("Open with external app") },
                                    onClick = {
                                        showMoreMenu = false
                                        openWordInExternalApp(context, entity)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.OpenInNew,
                                            contentDescription = "Open with external app",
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

                    // Font Auto-Detection & Selection Dropdown Toolbar Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { fontMenuExpanded = true }
                                    .testTag("word_font_dropdown_button"),
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF3F6FC),
                                border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TextFields,
                                        contentDescription = "Select Font",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Font: $activeFontLabel",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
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
                                // 1. Auto-Detect Document Font Option
                                DropdownMenuItem(
                                    modifier = Modifier.testTag("word_font_option_auto"),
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
                                        modifier = Modifier.testTag("word_font_option_${font.id.lowercase()}"),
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

                        Spacer(modifier = Modifier.width(8.dp))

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
                                .testTag("word_kruti_dev_quick_chip"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isKrutiActive) BrandPrimary else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (isKrutiActive) BrandPrimary else WhiteMixBorder
                            )
                        ) {
                            Text(
                                text = if (isKrutiActive) "Kruti Dev 10 ✓" else "Kruti Dev 10",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isKrutiActive) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Search Button
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { isSearchActive = !isSearchActive }
                                .testTag("word_search_toggle_button"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSearchActive) BrandPrimary else Color(0xFFF3F6FC),
                            border = BorderStroke(
                                1.dp,
                                if (isSearchActive) BrandPrimary else BrandPrimary.copy(alpha = 0.28f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search in Document",
                                tint = if (isSearchActive) Color.White else BrandPrimary,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .size(16.dp)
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
                doc?.let { wordDoc ->
                    val currentFontSize = (14f * committedScale).coerceIn(7f, 35f).sp
                    val currentHeadingFontSize = (17f * committedScale).coerceIn(9f, 42f).sp
                    val currentLineHeight = (22f * committedScale).coerceIn(11f, 54f).sp
                    val currentHeadingLineHeight = (24f * committedScale).coerceIn(13f, 58f).sp
                    val currentPadding = (16.dp * committedScale).coerceIn(8.dp, 32.dp)
                    val visualMultiplier = (zoomScale / committedScale).coerceIn(0.2f, 5.0f)

                    val density = LocalDensity.current
                    val touchSlop = LocalViewConfiguration.current.touchSlop
                    val doubleTapSlopPx = with(density) { 28.dp.toPx() }
                    val wordSplineDecay = rememberSplineBasedDecay<Float>()
                    var pendingWordScrollY by remember { mutableFloatStateOf(0f) }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                    ) {
                        val viewWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val viewHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

                        val latestWordDoc by rememberUpdatedState(wordDoc)
                        val latestCommittedScale by rememberUpdatedState(committedScale)

                        fun applyWordPanAndScroll(
                            deltaX: Float,
                            deltaY: Float,
                            isFling: Boolean = false
                        ): Pair<Boolean, Boolean> {
                            val baseCommitted = latestCommittedScale.coerceAtLeast(0.1f)
                            val visual = (liveZoomScale / baseCommitted).coerceAtLeast(0.2f)
                            return if (visual >= 1f) {
                                val maxX = ((visual - 1f) * viewWidthPx).coerceAtLeast(0f)
                                val maxY = ((visual - 1f) * viewHeightPx).coerceAtLeast(0f)
                                val nextX = (livePanX + deltaX).coerceIn(-maxX, 0f)
                                val movedX = abs(nextX - livePanX) > 0.01f
                                livePanX = nextX

                                val targetY = livePanY + deltaY
                                val clampedY = targetY.coerceIn(-maxY, 0f)
                                val absorbedY = clampedY - livePanY
                                livePanY = clampedY
                                val leftoverY = deltaY - absorbedY
                                var consumedList = 0f
                                var keepAlive = false
                                if (abs(leftoverY) > 0.01f) {
                                    val scrollReq = com.example.ui.components.PdfZoomMath.computeScrollRequestPx(
                                        leftoverPanDelta = leftoverY,
                                        currentScale = visual,
                                        isFling = isFling
                                    )
                                    val dir = if (scrollReq > 0f) 1 else -1
                                    if (pendingWordScrollY != 0f && (pendingWordScrollY > 0f) != (scrollReq > 0f)) {
                                        pendingWordScrollY = 0f
                                    }
                                    pendingWordScrollY += scrollReq
                                    consumedList = wordListState.dispatchRawDelta(pendingWordScrollY)
                                    if (abs(consumedList) > 0.001f) {
                                        pendingWordScrollY -= consumedList
                                        if (abs(pendingWordScrollY) < 0.001f) pendingWordScrollY = 0f
                                    } else if (if (dir > 0) wordListState.canScrollForward else wordListState.canScrollBackward) {
                                        keepAlive = true
                                    } else {
                                        pendingWordScrollY = 0f
                                    }
                                }
                                val movedY = abs(absorbedY) > 0.01f || abs(consumedList) > 0.01f || keepAlive
                                movedX to movedY
                            } else {
                                val scrollReq = -deltaY / visual
                                val dir = if (scrollReq > 0f) 1 else -1
                                if (pendingWordScrollY != 0f && (pendingWordScrollY > 0f) != (scrollReq > 0f)) {
                                    pendingWordScrollY = 0f
                                }
                                pendingWordScrollY += scrollReq
                                val consumedList = wordListState.dispatchRawDelta(pendingWordScrollY)
                                var keepAlive = false
                                if (abs(consumedList) > 0.001f) {
                                    pendingWordScrollY -= consumedList
                                    if (abs(pendingWordScrollY) < 0.001f) pendingWordScrollY = 0f
                                } else if (if (dir > 0) wordListState.canScrollForward else wordListState.canScrollBackward) {
                                    keepAlive = true
                                } else {
                                    pendingWordScrollY = 0f
                                }
                                false to (abs(consumedList) > 0.01f || keepAlive)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(viewWidthPx, viewHeightPx) {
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
                                        pendingWordScrollY = 0f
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
                                                    val visualMult = (liveZoomScale / latestCommittedScale).coerceAtLeast(0.1f)
                                                    val localY = (downPosition.y - livePanY) / visualMult
                                                    val visible = wordListState.layoutInfo.visibleItemsInfo
                                                    val hit = visible.firstOrNull { localY >= it.offset && localY <= it.offset + it.size }
                                                        ?: visible.minByOrNull { item ->
                                                            when {
                                                                localY < item.offset -> (item.offset - localY).toFloat()
                                                                localY > item.offset + item.size -> (localY - (item.offset + item.size)).toFloat()
                                                                else -> 0f
                                                            }
                                                        }
                                                    if (hit != null && hit.index in latestWordDoc.paragraphs.indices) {
                                                        longPressFired = true
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        longPressedParagraphIndex = hit.index
                                                        longPressedParagraph = latestWordDoc.paragraphs[hit.index]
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
                                                        .coerceIn(minZoomScale * 0.88f, maxZoomScale * 1.12f)
                                                    val effectiveStep = nextScale / gestureScale
                                                    gestureScale = nextScale

                                                    val nextVisual = (gestureScale / latestCommittedScale).coerceAtLeast(0.2f)
                                                    val rawX = currentCentroid.x - (currentCentroid.x - gesturePanX) * effectiveStep + panDelta.x
                                                    val rawY = currentCentroid.y - (currentCentroid.y - gesturePanY) * effectiveStep + panDelta.y
                                                    if (nextVisual >= 1f) {
                                                        val maxX = (nextVisual - 1f) * viewWidthPx
                                                        val maxY = (nextVisual - 1f) * viewHeightPx
                                                        gesturePanX = rawX.coerceIn(-maxX, 0f)
                                                        gesturePanY = rawY.coerceIn(-maxY, 0f)
                                                    } else {
                                                        val marginX = ((1f - nextVisual) * viewWidthPx) / 2f
                                                        gesturePanX = rawX.coerceIn(-marginX * 0.5f, marginX * 1.5f)
                                                        gesturePanY = rawY.coerceIn(-viewHeightPx * 0.25f, viewHeightPx * 0.25f)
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
                                                    // Seamlessly transition remaining finger into smooth single-finger scroll/pan
                                                    isPinchingCurrently = false
                                                    pannedAfterPinch = true
                                                    hasMoved = true
                                                    pendingWordScrollY = 0f
                                                    activeSinglePointerId = p.id
                                                    lastSinglePosition = p.position
                                                    velocityTracker.resetTracking()
                                                    velocityTracker.addPointerInputChange(p)
                                                    if (abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f || pannedAfterPinch) {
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
                                                                .coerceIn(minZoomScale * 0.88f, maxZoomScale * 1.12f)
                                                            val effectiveStep = nextScale / gestureScale
                                                            gestureScale = nextScale

                                                            val nextVisual = (gestureScale / latestCommittedScale).coerceAtLeast(0.2f)
                                                            val rawX = downPosition.x - (downPosition.x - gesturePanX) * effectiveStep
                                                            val rawY = downPosition.y - (downPosition.y - gesturePanY) * effectiveStep
                                                            if (nextVisual >= 1f) {
                                                                val maxX = (nextVisual - 1f) * viewWidthPx
                                                                val maxY = (nextVisual - 1f) * viewHeightPx
                                                                gesturePanX = rawX.coerceIn(-maxX, 0f)
                                                                gesturePanY = rawY.coerceIn(-maxY, 0f)
                                                            } else {
                                                                val marginX = ((1f - nextVisual) * viewWidthPx) / 2f
                                                                gesturePanX = rawX.coerceIn(-marginX * 0.5f, marginX * 1.5f)
                                                                gesturePanY = rawY.coerceIn(-viewHeightPx * 0.25f, viewHeightPx * 0.25f)
                                                            }

                                                            liveZoomScale = gestureScale
                                                            livePanX = gesturePanX
                                                            livePanY = gesturePanY
                                                        }
                                                        p.consume()
                                                    } else if (
                                                        hasMoved &&
                                                        (abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f || pannedAfterPinch)
                                                    ) {
                                                        val panDelta = p.position - lastSinglePosition
                                                        applyWordPanAndScroll(panDelta.x, panDelta.y)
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

                                        val visualAtEnd = (liveZoomScale / latestCommittedScale).coerceAtLeast(0.2f)
                                        val needsVisualCommit = wasMultiTouchThisGesture ||
                                            isDoubleTapDragging ||
                                            abs(visualAtEnd - 1f) > 0.02f ||
                                            abs(livePanX) > 0.5f ||
                                            abs(livePanY) > 0.5f

                                        if (needsVisualCommit) {
                                            lastTapTime = 0L
                                            val currentScale = liveZoomScale
                                            val settledScale = currentScale.coerceIn(minZoomScale, maxZoomScale)
                                            val velocity = if (hasMoved && !isDoubleTapDragging) {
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
                                                    !isDoubleTapDragging &&
                                                    hasMoved &&
                                                    (abs(boostedVx) > 50f || abs(boostedVy) > 50f)
                                                ) {
                                                    panFlingJob = launch {
                                                        com.example.ui.components.runUnifiedSplineFling(
                                                            decaySpec = wordSplineDecay,
                                                            initialVelocityX = boostedVx,
                                                            initialVelocityY = boostedVy,
                                                            onStep = { dx, dy ->
                                                                applyWordPanAndScroll(dx, dy, isFling = true)
                                                            }
                                                        )
                                                    }
                                                    panFlingJob?.join()
                                                }
                                                commitWordZoom(settledScale, livePanY)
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
                                                    animateWordZoomTo(
                                                        target = target,
                                                        focalScreenPoint = downPosition,
                                                        viewWidthPx = viewWidthPx,
                                                        viewHeightPx = viewHeightPx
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
                        ) {
                            LazyColumn(
                                state = wordListState,
                                userScrollEnabled = abs(visualMultiplier - 1f) <= 0.02f,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 760.dp)
                                    .align(Alignment.TopCenter)
                                    .graphicsLayer {
                                        scaleX = visualMultiplier
                                        scaleY = visualMultiplier
                                        translationX = livePanX
                                        translationY = livePanY
                                        transformOrigin = TransformOrigin(0f, 0f)
                                    },
                                contentPadding = PaddingValues(currentPadding)
                            ) {
                            itemsIndexed(
                                items = wordDoc.paragraphs,
                                key = { index, _ -> index },
                                contentType = { _, para ->
                                    when {
                                        para.isPageBreak -> "page_break"
                                        para.mediaElements.isNotEmpty() -> "media"
                                        para.isHeading -> "heading"
                                        else -> "para"
                                    }
                                }
                            ) { index, para ->
                                val paraPaddingVertical = if (para.isHeading) {
                                    (8.dp * committedScale).coerceIn(3.dp, 16.dp)
                                } else {
                                    (4.dp * committedScale).coerceIn(2.dp, 10.dp)
                                }
                                val hasTableOnly = para.mediaElements.any { it is com.example.reader.WordMediaElement.TableBlock }
                                val effectiveFontSize = if (para.isHeading) currentHeadingFontSize else currentFontSize
                                val effectiveLineHeight = if (para.isHeading) currentHeadingLineHeight else currentLineHeight
                                val effectiveColor = if (para.isHeading) BrandPrimary else TextPrimary
                                val isMatchPara = isSearchActive &&
                                    para.text.isNotEmpty() &&
                                    DocumentSearchUtils.isSearchableQuery(searchQuery) &&
                                    DocumentSearchUtils.containsMultilingual(para.text, searchQuery, assumeKrutiDev = isKrutiActive)
                                val highlightColor = when {
                                    longPressedParagraphIndex == index -> BrandPrimary.copy(alpha = 0.12f)
                                    isSearchActive && searchMatchIndices.getOrNull(currentMatchPos) == index -> Color(0xFFFEF08A)
                                    isMatchPara -> Color(0xFFFEF9C3)
                                    para.bgArgb != null -> Color(para.bgArgb.toInt())
                                    else -> Color.Transparent
                                }
                                val topSpace = if (para.spaceBeforeDp > 0f) {
                                    (para.spaceBeforeDp * committedScale).coerceIn(0f, 32f).dp
                                } else paraPaddingVertical
                                val bottomSpace = if (para.spaceAfterDp > 0f) {
                                    (para.spaceAfterDp * committedScale).coerceIn(0f, 28f).dp
                                } else paraPaddingVertical
                                val leftIndent = (para.indentLeftDp * committedScale).coerceIn(0f, 64f).dp
                                val paraModifier = if (highlightColor != Color.Transparent) {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = leftIndent)
                                        .background(highlightColor, RoundedCornerShape(6.dp))
                                        .padding(start = 4.dp, end = 4.dp, top = topSpace, bottom = bottomSpace)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = leftIndent + 4.dp, end = 4.dp, top = topSpace, bottom = bottomSpace)
                                }

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Render inline/anchored images, AutoShapes, charts, tables & page breaks as-is
                                    para.mediaElements.forEach { media ->
                                        WordMediaElementView(
                                            element = media,
                                            scale = committedScale,
                                            selectedFontOverride = selectedFontOverride,
                                            modifier = if (media is com.example.reader.WordMediaElement.TableBlock && isMatchPara) {
                                                Modifier.background(highlightColor, RoundedCornerShape(4.dp))
                                            } else Modifier
                                        )
                                    }

                                    // Render text paragraph (skip flattened duplicate text when already shown inside TableBlock)
                                    if (!hasTableOnly && para.text.isNotEmpty()) {
                                        val textAlign = para.align.toTextAlign()
                                        if (para.runs.isNotEmpty()) {
                                            val annotated = remember(para, selectedFontOverride, isSearchActive, searchQuery, isMatchPara, isKrutiActive, committedScale) {
                                                buildAnnotatedString {
                                                    for (run in para.runs) {
                                                        val runFont = selectedFontOverride ?: run.detectedFont
                                                        val runWeight = if (para.isHeading || run.isBold) FontWeight.Bold else FontWeight.Normal
                                                        val runStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal
                                                        val runColor = run.textColorArgb?.let { Color(it.toInt()) } ?: Color.Unspecified
                                                        val runBg = run.highlightArgb?.let { Color(it.toInt()) } ?: Color.Unspecified
                                                        val runDec = when {
                                                            run.isUnderline && run.isStrike -> TextDecoration.combine(
                                                                listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                                                            )
                                                            run.isUnderline -> TextDecoration.Underline
                                                            run.isStrike -> TextDecoration.LineThrough
                                                            else -> TextDecoration.None
                                                        }
                                                        val runSize = run.fontSizePt?.let { (it * committedScale).coerceIn(7f, 44f).sp }
                                                            ?: androidx.compose.ui.unit.TextUnit.Unspecified
                                                        withStyle(
                                                            SpanStyle(
                                                                fontFamily = runFont.fontFamily,
                                                                fontWeight = runWeight,
                                                                fontStyle = runStyle,
                                                                color = runColor,
                                                                background = runBg,
                                                                textDecoration = runDec,
                                                                fontSize = runSize
                                                            )
                                                        ) {
                                                            append(run.text)
                                                        }
                                                    }
                                                    if (isMatchPara && isSearchActive) {
                                                        val fullText = toAnnotatedString().text
                                                        var pos = 0
                                                        while (pos < fullText.length) {
                                                            val (mStart, mLen) = DocumentSearchUtils.indexOfMultilingual(
                                                                haystack = fullText,
                                                                needle = searchQuery,
                                                                startIndex = pos,
                                                                assumeKrutiDev = isKrutiActive
                                                            )
                                                            if (mStart < 0 || mLen <= 0) break
                                                            val mEnd = (mStart + mLen).coerceAtMost(fullText.length)
                                                            addStyle(
                                                                SpanStyle(background = Color(0xFFFDE047)),
                                                                start = mStart,
                                                                end = mEnd
                                                            )
                                                            pos = mEnd.coerceAtLeast(pos + 1)
                                                        }
                                                    }
                                                }
                                            }
                                            Text(
                                                text = annotated,
                                                fontSize = effectiveFontSize,
                                                color = if (para.isHeaderOrFooter) TextSecondary else effectiveColor,
                                                lineHeight = effectiveLineHeight,
                                                textAlign = textAlign,
                                                modifier = paraModifier
                                            )
                                        } else {
                                            val paraFont = selectedFontOverride ?: para.detectedFont
                                            if (isMatchPara && isSearchActive) {
                                                val highlighted = remember(para.text, searchQuery, isKrutiActive) {
                                                    buildAnnotatedString {
                                                        append(para.text)
                                                        var pos = 0
                                                        while (pos < para.text.length) {
                                                            val (mStart, mLen) = DocumentSearchUtils.indexOfMultilingual(
                                                                haystack = para.text,
                                                                needle = searchQuery,
                                                                startIndex = pos,
                                                                assumeKrutiDev = isKrutiActive
                                                            )
                                                            if (mStart < 0 || mLen <= 0) break
                                                            val mEnd = (mStart + mLen).coerceAtMost(para.text.length)
                                                            addStyle(
                                                                SpanStyle(background = Color(0xFFFDE047)),
                                                                start = mStart,
                                                                end = mEnd
                                                            )
                                                            pos = mEnd.coerceAtLeast(pos + 1)
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = highlighted,
                                                    fontFamily = paraFont.fontFamily,
                                                    fontSize = effectiveFontSize,
                                                    fontWeight = if (para.isHeading || para.isBold) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (para.isHeaderOrFooter) TextSecondary else effectiveColor,
                                                    lineHeight = effectiveLineHeight,
                                                    textAlign = textAlign,
                                                    modifier = paraModifier
                                                )
                                            } else {
                                                Text(
                                                    text = para.text,
                                                    fontFamily = paraFont.fontFamily,
                                                    fontSize = effectiveFontSize,
                                                    fontWeight = if (para.isHeading || para.isBold) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (para.isHeaderOrFooter) TextSecondary else effectiveColor,
                                                    lineHeight = effectiveLineHeight,
                                                    textAlign = textAlign,
                                                    modifier = paraModifier
                                                )
                                            }
                                        }
                                    }

                                    // Explicit horizontal bottom paragraph border rule
                                    if (para.borderBottomArgb != null) {
                                        HorizontalDivider(
                                            color = Color(para.borderBottomArgb.toInt()),
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            }
                        }

                        // Draggable Fast Scrollbar for large Word documents
                        LazyListFastScrollbar(
                            listState = wordListState,
                            totalItemsCount = wordDoc.paragraphs.size,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            bubbleLabelProvider = { idx, total ->
                                val pct = if (total > 1) ((idx.toFloat() / (total - 1)) * 100).roundToInt() else 100
                                "Para ${idx + 1} / $total • $pct%"
                            },
                            testTag = "word_fast_scrollbar"
                        )
                    }

                    // Floating Zoom Pill
                    if (kotlin.math.abs(zoomScale - 1.0f) > 0.05f) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    animateWordZoomTo(1.0f)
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

    val activePara = longPressedParagraph
    val activeDoc = doc
    if (activePara != null && activeDoc != null) {
        val paraIndex = longPressedParagraphIndex ?: 0
        val paraFont = selectedFontOverride ?: activePara.detectedFont
        val wordCount = activePara.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

        DocumentLongPressSheet(
            title = "Paragraph #${paraIndex + 1} of ${activeDoc.paragraphs.size}",
            subtitle = "$wordCount words • ${activePara.text.length} chars",
            previewText = activePara.text,
            previewFontFamily = paraFont.fontFamily,
            isKrutiDevContent = isKrutiActive || (paraFont == AppFonts.SupportedFont.KRUTI_DEV),
            primaryActions = listOf(
                LongPressActionItem(
                    id = "copy_paragraph",
                    label = "Copy Paragraph",
                    subtitle = "Copy this block",
                    icon = Icons.Default.ContentCopy,
                    tint = BrandPrimary,
                    enabled = activePara.text.isNotBlank(),
                    testTag = "word_long_press_copy_para"
                ) {
                    copyToClipboard(context, "Word Paragraph", activePara.text)
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                },
                LongPressActionItem(
                    id = "copy_all_word",
                    label = "Copy Full Doc",
                    subtitle = "${activeDoc.paragraphs.size} paragraphs",
                    icon = Icons.Default.SelectAll,
                    tint = Color(0xFF0284C7),
                    testTag = "word_long_press_copy_all"
                ) {
                    val allText = activeDoc.paragraphs.joinToString("\n\n") { it.text }
                    copyToClipboard(context, entity.title, allText)
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                }
            ),
            otherActions = listOf(
                LongPressActionItem(
                    id = "word_search",
                    label = "Search in Word",
                    subtitle = "Find keywords",
                    icon = Icons.Default.Search,
                    tint = BrandPrimary,
                    testTag = "word_long_press_search"
                ) {
                    isSearchActive = true
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                },
                LongPressActionItem(
                    id = "word_share_text",
                    label = "Share Text",
                    subtitle = "Send paragraph",
                    icon = Icons.Default.Share,
                    tint = Color(0xFFEA580C),
                    enabled = activePara.text.isNotBlank(),
                    testTag = "word_long_press_share"
                ) {
                    sharePlainText(context, entity.title, activePara.text)
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                },
                LongPressActionItem(
                    id = "word_print",
                    label = "Print Document",
                    subtitle = "Save PDF / Print",
                    icon = Icons.Default.Print,
                    tint = BrandPrimary,
                    testTag = "word_long_press_print"
                ) {
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                    OfficePrintHelper.printWordDocument(
                        context = context,
                        document = activeDoc,
                        fontOverride = selectedFontOverride,
                        jobTitle = entity.title
                    )
                },
                LongPressActionItem(
                    id = "word_open_external",
                    label = "Open in Word/Docs",
                    subtitle = "External app",
                    icon = Icons.Default.OpenInNew,
                    tint = Color(0xFF475569),
                    testTag = "word_long_press_open_external"
                ) {
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                    openWordInExternalApp(context, entity)
                }
            ),
            onPasteAndSearch = { query ->
                isSearchActive = true
                searchQuery = query
                currentMatchPos = 0
            },
            onDismiss = {
                longPressedParagraph = null
                longPressedParagraphIndex = null
            }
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

private fun openWordInExternalApp(context: Context, entity: PdfEntity) {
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

        val lowerTitle = entity.title.lowercase()
        val mime = when {
            lowerTitle.endsWith(".doc") -> "application/msword"
            lowerTitle.endsWith(".rtf") -> "application/rtf"
            lowerTitle.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            lowerTitle.endsWith(".ppsx") -> "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
            lowerTitle.endsWith(".ppt") || lowerTitle.endsWith(".pps") -> "application/vnd.ms-powerpoint"
            lowerTitle.endsWith(".md") -> "text/markdown"
            lowerTitle.endsWith(".txt") || lowerTitle.endsWith(".log") -> "text/plain"
            else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with external app"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to open external app: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
