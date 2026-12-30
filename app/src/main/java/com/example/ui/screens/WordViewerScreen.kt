package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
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
import com.example.reader.WordMediaElement
import com.example.reader.WordParagraph
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.WordMediaElementView
import com.example.ui.components.WordReaderTheme
import com.example.ui.components.WordViewMode
import com.example.ui.components.buildWordRunSpanStyle
import com.example.ui.components.copyToClipboard
import com.example.ui.components.formatRunDisplayText
import com.example.ui.components.isVeryDarkColor
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import com.example.ui.components.toTextAlign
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
import java.util.Locale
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
    var loadProgress by remember(entity.path) { mutableFloatStateOf(0f) }
    var isBackgroundStreaming by remember(entity.path) { mutableStateOf(false) }
    var viewMode by remember(entity.path) { mutableStateOf(WordViewMode.READING) }
    var readerTheme by remember(entity.path) { mutableStateOf(WordReaderTheme.LIGHT) }
    var readingFontScale by remember(entity.path) { mutableFloatStateOf(1.0f) }
    var showComments by remember(entity.path) { mutableStateOf(false) }
    var dismissedStatusBanner by remember(entity.path) { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val openHyperlink: (String) -> Unit = { rawUrl ->
        val safeUrl = if (rawUrl.startsWith("http://", true) ||
            rawUrl.startsWith("https://", true) ||
            rawUrl.startsWith("mailto:", true) ||
            rawUrl.startsWith("tel:", true)
        ) rawUrl else "https://$rawUrl"
        try {
            uriHandler.openUri(safeUrl)
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
        }
    }

    val prefs = remember { context.getSharedPreferences("word_viewer_prefs", Context.MODE_PRIVATE) }
    val scrollPrefKey = remember(entity.path) { "scroll_${entity.path.hashCode()}" }
    val scrollOffsetPrefKey = remember(entity.path) { "scroll_off_${entity.path.hashCode()}" }
    var scrollRestored by remember(entity.path) { mutableStateOf(false) }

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

    // Text-to-Speech (read-aloud) lifecycle
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var isTtsReady by remember { mutableStateOf(false) }
    var isTtsSpeaking by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        isTtsSpeaking = false
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isTtsSpeaking = false
                    }
                })
            }
        }
        ttsEngine = engine
        onDispose {
            try {
                engine?.stop()
                engine?.shutdown()
            } catch (_: Exception) {}
            ttsEngine = null
            isTtsSpeaking = false
        }
    }

    // Save reading position on exit
    DisposableEffect(entity.path) {
        onDispose {
            prefs.edit()
                .putInt(scrollPrefKey, wordListState.firstVisibleItemIndex)
                .putInt(scrollOffsetPrefKey, wordListState.firstVisibleItemScrollOffset)
                .apply()
        }
    }

    val toggleTtsReadAloud: () -> Unit = {
        val loaded = doc
        val engine = ttsEngine
        if (isTtsSpeaking) {
            engine?.stop()
            isTtsSpeaking = false
        } else if (loaded != null && engine != null && isTtsReady) {
            val startIdx = wordListState.firstVisibleItemIndex.coerceIn(0, (loaded.paragraphs.size - 1).coerceAtLeast(0))
            val snippet = loaded.paragraphs
                .drop(startIdx)
                .asSequence()
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
                .take(30)
                .joinToString(". ")
                .take(3800)
            if (snippet.isNotBlank()) {
                val hasDevanagari = snippet.any { it in '\u0900'..'\u097F' }
                val targetLocale = if (hasDevanagari) Locale("hi", "IN") else Locale.getDefault()
                val langRes = engine.setLanguage(targetLocale)
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.getDefault())
                }
                isTtsSpeaking = true
                engine.speak(snippet, TextToSpeech.QUEUE_FLUSH, null, "word_reader_tts")
            } else {
                Toast.makeText(context, "No readable text from current position", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Text-to-speech is initializing...", Toast.LENGTH_SHORT).show()
        }
    }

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
        loadProgress = 0.05f
        isBackgroundStreaming = false
        val parsed = when (entity.documentType) {
            DocumentType.PPT -> OfficeDocumentHelper.parsePowerPointDocument(File(entity.path), context, entity.uriString)
            DocumentType.TEXT -> OfficeDocumentHelper.parseTextDocument(File(entity.path), context, entity.uriString)
            else -> OfficeDocumentHelper.parseWordDocumentChunked(
                file = File(entity.path),
                context = context,
                uriString = entity.uriString,
                onProgress = { pct -> loadProgress = pct },
                onFirstChunkReady = { firstChunk ->
                    if (doc == null) {
                        doc = firstChunk
                        isLoading = false
                        isBackgroundStreaming = true
                    }
                }
            )
        }
        doc = parsed
        loadProgress = 1f
        isBackgroundStreaming = false
        isLoading = false
    }

    // Restore last scroll position once full document is loaded
    LaunchedEffect(doc, isBackgroundStreaming) {
        val loaded = doc
        if (loaded != null && !isBackgroundStreaming && !scrollRestored && !isSearchActive) {
            val savedIdx = prefs.getInt(scrollPrefKey, 0)
            val savedOff = prefs.getInt(scrollOffsetPrefKey, 0)
            if (savedIdx in loaded.paragraphs.indices && savedIdx > 0) {
                wordListState.scrollToItem(savedIdx, savedOff.coerceAtLeast(0))
            }
            scrollRestored = true
        }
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
                val textHit = DocumentSearchUtils.containsMultilingual(para.text, searchQuery, assumeKrutiDev = isKrutiActive)
                val tableHit = !textHit && para.mediaElements.any { media ->
                    media is WordMediaElement.TableBlock && tableContainsQuery(media, searchQuery, isKrutiActive)
                }
                if (textHit || tableHit) index else null
            }
        }
    }

    LaunchedEffect(searchMatchIndices) {
        currentMatchPos = 0
        if (searchMatchIndices.isNotEmpty()) {
            wordListState.animateScrollToItem(searchMatchIndices[0])
        }
    }

    val isDarkReader = readerTheme == WordReaderTheme.DARK
    val commentMap = remember(doc?.comments) {
        doc?.comments?.associateBy { it.id } ?: emptyMap()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = readerTheme.background,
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

                    // Reader controls row: Mode, Theme, Font Size, TTS, Comments
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Reading vs Page Layout mode toggle
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    viewMode = if (viewMode == WordViewMode.READING) {
                                        WordViewMode.PAGE_LAYOUT
                                    } else {
                                        WordViewMode.READING
                                    }
                                }
                                .testTag("word_view_mode_toggle"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (viewMode == WordViewMode.PAGE_LAYOUT) BrandPrimary else Color(0xFFF3F6FC),
                            border = BorderStroke(
                                1.dp,
                                if (viewMode == WordViewMode.PAGE_LAYOUT) BrandPrimary else BrandPrimary.copy(alpha = 0.25f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (viewMode == WordViewMode.PAGE_LAYOUT) Icons.Default.Description else Icons.Default.Article,
                                    contentDescription = viewMode.label,
                                    tint = if (viewMode == WordViewMode.PAGE_LAYOUT) Color.White else BrandPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = viewMode.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (viewMode == WordViewMode.PAGE_LAYOUT) Color.White else TextPrimary
                                )
                            }
                        }

                        // Theme cycle chip (Light / Sepia / Dark)
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    readerTheme = when (readerTheme) {
                                        WordReaderTheme.LIGHT -> WordReaderTheme.SEPIA
                                        WordReaderTheme.SEPIA -> WordReaderTheme.DARK
                                        WordReaderTheme.DARK -> WordReaderTheme.LIGHT
                                    }
                                }
                                .testTag("word_theme_cycle_chip"),
                            shape = RoundedCornerShape(8.dp),
                            color = readerTheme.paperSurface,
                            border = BorderStroke(1.dp, readerTheme.border)
                        ) {
                            Text(
                                text = readerTheme.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = readerTheme.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        // Font size controls in Reading Mode
                        if (viewMode == WordViewMode.READING) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF3F6FC),
                                border = BorderStroke(1.dp, WhiteMixBorder)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "A-",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (readingFontScale > 0.76f) BrandPrimary else TextTertiary,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                readingFontScale = (readingFontScale - 0.1f).coerceIn(0.75f, 1.8f)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("word_font_smaller_btn")
                                    )
                                    Text(
                                        text = "${(readingFontScale * 100).roundToInt()}%",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    )
                                    Text(
                                        text = "A+",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (readingFontScale < 1.79f) BrandPrimary else TextTertiary,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                readingFontScale = (readingFontScale + 0.1f).coerceIn(0.75f, 1.8f)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("word_font_larger_btn")
                                    )
                                }
                            }
                        }

                        // Read-aloud TTS button
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { toggleTtsReadAloud() }
                                .testTag("word_tts_button"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isTtsSpeaking) BrandCrimson else Color(0xFFF3F6FC),
                            border = BorderStroke(
                                1.dp,
                                if (isTtsSpeaking) BrandCrimson else BrandPrimary.copy(alpha = 0.25f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = if (isTtsSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = if (isTtsSpeaking) "Stop Reading" else "Read Aloud",
                                    tint = if (isTtsSpeaking) Color.White else BrandPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isTtsSpeaking) "Stop" else "Listen",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isTtsSpeaking) Color.White else TextPrimary
                                )
                            }
                        }

                        // Comments toggle chip (only when document contains comments)
                        val commentCount = doc?.comments?.size ?: 0
                        if (commentCount > 0) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showComments = !showComments }
                                    .testTag("word_comments_toggle"),
                                shape = RoundedCornerShape(8.dp),
                                color = if (showComments) Color(0xFFD97706) else Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Comment,
                                        contentDescription = "Toggle Comments",
                                        tint = if (showComments) Color.White else Color(0xFFB45309),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Comments ($commentCount)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (showComments) Color.White else Color(0xFF92400E)
                                    )
                                }
                            }
                        }
                    }

                    if (isBackgroundStreaming) {
                        LinearProgressIndicator(
                            progress = { loadProgress.coerceIn(0.05f, 1f) },
                            color = BrandPrimary,
                            trackColor = BrandPrimary.copy(alpha = 0.15f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                        )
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = BrandPrimary)
                        Text(
                            text = if (loadProgress > 0.1f) "Loading document… ${(loadProgress * 100).roundToInt()}%" else "Opening document…",
                            fontSize = 12.sp,
                            color = readerTheme.textSecondary
                        )
                    }
                }
            } else {
                doc?.let { wordDoc ->
                    if (wordDoc.isEncrypted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = readerTheme.paperSurface,
                                border = BorderStroke(1.dp, readerTheme.border),
                                shadowElevation = 2.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Protected Document",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "Password-Protected Document",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = readerTheme.textPrimary
                                    )
                                    Text(
                                        text = wordDoc.statusMessage
                                            ?: "This Word file is encrypted. Remove the password in Microsoft Word or open it with an external app.",
                                        fontSize = 13.sp,
                                        color = readerTheme.textSecondary,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Button(
                                        onClick = { openWordInExternalApp(context, entity) },
                                        modifier = Modifier.padding(top = 6.dp)
                                    ) {
                                        Text("Open with External App")
                                    }
                                }
                            }
                        }
                    } else if (wordDoc.isCorrupted || wordDoc.paragraphs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = readerTheme.paperSurface,
                                border = BorderStroke(1.dp, readerTheme.border),
                                shadowElevation = 2.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = "Document Notice",
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = if (wordDoc.isCorrupted) "Unable to Read Document" else "Empty Document",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = readerTheme.textPrimary
                                    )
                                    Text(
                                        text = wordDoc.statusMessage
                                            ?: if (wordDoc.isCorrupted) {
                                                "This file appears damaged or uses an unsupported format."
                                            } else {
                                                "No readable content was found in this document."
                                            },
                                        fontSize = 13.sp,
                                        color = readerTheme.textSecondary,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Button(
                                        onClick = { openWordInExternalApp(context, entity) },
                                        modifier = Modifier.padding(top = 6.dp)
                                    ) {
                                        Text("Open with External App")
                                    }
                                }
                            }
                        }
                    } else {
                    val effectiveTextScale = if (viewMode == WordViewMode.READING) readingFontScale else 1f
                    val currentFontSize = (14f * effectiveTextScale * committedScale).coerceIn(7f, 40f).sp
                    val currentHeadingFontSize = (17f * effectiveTextScale * committedScale).coerceIn(9f, 48f).sp
                    val currentLineHeight = (22f * effectiveTextScale * committedScale).coerceIn(11f, 62f).sp
                    val currentHeadingLineHeight = (24f * effectiveTextScale * committedScale).coerceIn(13f, 66f).sp
                    val pageLayout = wordDoc.pageLayout
                    val pageMarginH = if (viewMode == WordViewMode.PAGE_LAYOUT) {
                        ((pageLayout.marginLeftPt * 0.42f + pageLayout.marginRightPt * 0.42f) / 2f * committedScale)
                            .coerceIn(12f, 52f).dp
                    } else {
                        (18.dp * committedScale).coerceIn(10.dp, 36.dp)
                    }
                    val pageMarginV = if (viewMode == WordViewMode.PAGE_LAYOUT) {
                        (pageLayout.marginTopPt * 0.42f * committedScale).coerceIn(14f, 44f).dp
                    } else {
                        (14.dp * committedScale).coerceIn(8.dp, 28.dp)
                    }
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
                            SelectionContainer(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 820.dp)
                                    .align(Alignment.TopCenter)
                                    .graphicsLayer {
                                        scaleX = visualMultiplier
                                        scaleY = visualMultiplier
                                        translationX = livePanX
                                        translationY = livePanY
                                        transformOrigin = TransformOrigin(0f, 0f)
                                    }
                            ) {
                            LazyColumn(
                                state = wordListState,
                                userScrollEnabled = abs(visualMultiplier - 1f) <= 0.02f,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = if (viewMode == WordViewMode.PAGE_LAYOUT) 8.dp else 0.dp)
                                    .background(if (viewMode == WordViewMode.PAGE_LAYOUT) readerTheme.paperSurface else readerTheme.background),
                                contentPadding = PaddingValues(horizontal = pageMarginH, vertical = pageMarginV)
                            ) {
                                // Limited-preview / multi-column / huge-file notice banner
                                if (!dismissedStatusBanner && (wordDoc.isLimitedPreview || wordDoc.statusMessage != null || pageLayout.columnCount > 1)) {
                                    item(key = "__status_banner__", contentType = "banner") {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isDarkReader) Color(0xFF3B2F12) else Color(0xFFFFFBEB),
                                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                val bannerText = buildList {
                                                    if (wordDoc.isLimitedPreview) add("Limited preview for legacy .doc file")
                                                    if (pageLayout.columnCount > 1) add("${pageLayout.columnCount}-column layout (shown in reading flow)")
                                                    wordDoc.statusMessage?.let { if (it.isNotBlank()) add(it) }
                                                }.joinToString(" • ")
                                                Text(
                                                    text = bannerText,
                                                    fontSize = 11.5.sp,
                                                    color = if (isDarkReader) Color(0xFFFDE68A) else Color(0xFF92400E),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = { dismissedStatusBanner = true },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Dismiss notice",
                                                        tint = if (isDarkReader) Color(0xFFFDE68A) else Color(0xFF92400E),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            itemsIndexed(
                                items = wordDoc.paragraphs,
                                key = { index, _ -> index },
                                contentType = { _, para ->
                                    when {
                                        para.isPageBreak -> "page_break"
                                        para.mediaElements.isNotEmpty() -> "media"
                                        para.isHeading -> "heading"
                                        para.isHeaderOrFooter -> "header_footer"
                                        para.isFootnoteOrEndnote -> "note"
                                        else -> "para"
                                    }
                                }
                            ) { index, para ->
                                val paraPaddingVertical = if (para.isHeading) {
                                    (8.dp * committedScale).coerceIn(3.dp, 16.dp)
                                } else {
                                    (4.dp * committedScale).coerceIn(2.dp, 10.dp)
                                }
                                val hasTableOnly = para.mediaElements.any { it is WordMediaElement.TableBlock }
                                val headingScaleFactor = when (para.headingLevel) {
                                    1 -> 1.48f
                                    2 -> 1.30f
                                    3 -> 1.18f
                                    4 -> 1.09f
                                    in 5..9 -> 1.02f
                                    else -> 1f
                                }
                                val effectiveFontSize = when {
                                    para.headingLevel > 0 -> (14f * headingScaleFactor * effectiveTextScale * committedScale).coerceIn(9f, 48f).sp
                                    para.isHeading -> currentHeadingFontSize
                                    para.isFootnoteOrEndnote || para.isHeaderOrFooter -> (11.5f * effectiveTextScale * committedScale).coerceIn(7f, 28f).sp
                                    else -> currentFontSize
                                }
                                val effectiveLineHeight = (effectiveFontSize.value * para.lineSpacingMultiplier.coerceIn(1.0f, 2.5f) * 1.25f)
                                    .coerceIn(11f, 72f).sp
                                val effectiveColor = when {
                                    para.isHeaderOrFooter || para.isFootnoteOrEndnote -> readerTheme.textSecondary
                                    para.isHeading || para.headingLevel > 0 -> readerTheme.headingColor
                                    else -> readerTheme.textPrimary
                                }
                                val isMatchPara = isSearchActive &&
                                    DocumentSearchUtils.isSearchableQuery(searchQuery) &&
                                    (
                                        (para.text.isNotEmpty() && DocumentSearchUtils.containsMultilingual(para.text, searchQuery, assumeKrutiDev = isKrutiActive)) ||
                                            para.mediaElements.any { it is WordMediaElement.TableBlock && tableContainsQuery(it, searchQuery, isKrutiActive) }
                                        )
                                val rawParaBg = para.bgArgb?.let { Color(it.toInt()) }
                                val safeParaBg = if (rawParaBg != null && isDarkReader && rawParaBg.red > 0.85f && rawParaBg.green > 0.85f && rawParaBg.blue > 0.85f) {
                                    readerTheme.paperSurface
                                } else {
                                    rawParaBg
                                }
                                val highlightColor = when {
                                    longPressedParagraphIndex == index -> BrandPrimary.copy(alpha = 0.14f)
                                    isSearchActive && searchMatchIndices.getOrNull(currentMatchPos) == index -> readerTheme.searchActiveHighlight
                                    isMatchPara -> readerTheme.searchHighlight
                                    safeParaBg != null -> safeParaBg
                                    para.isHeaderOrFooter && viewMode == WordViewMode.PAGE_LAYOUT -> readerTheme.tableHeaderBg.copy(alpha = 0.55f)
                                    else -> Color.Transparent
                                }
                                val topSpace = if (para.spaceBeforeDp > 0f) {
                                    (para.spaceBeforeDp * committedScale).coerceIn(0f, 36f).dp
                                } else paraPaddingVertical
                                val bottomSpace = if (para.spaceAfterDp > 0f) {
                                    (para.spaceAfterDp * committedScale).coerceIn(0f, 32f).dp
                                } else paraPaddingVertical
                                val leftIndent = (para.indentLeftDp * committedScale).coerceIn(0f, 72f).dp
                                val rightIndent = (para.indentRightDp * committedScale).coerceIn(0f, 72f).dp
                                val borders = para.borders
                                val paraBorderModifier = if (borders != null && borders.hasAny) {
                                    Modifier.drawBehind {
                                        borders.top?.let { b ->
                                            val col = Color(b.colorArgb.toInt()).let { if (isDarkReader && isVeryDarkColor(it)) readerTheme.border else it }
                                            drawLine(col, Offset(0f, 0f), Offset(size.width, 0f), b.widthDp.coerceIn(0.6f, 4f).dp.toPx())
                                        }
                                        borders.bottom?.let { b ->
                                            val col = Color(b.colorArgb.toInt()).let { if (isDarkReader && isVeryDarkColor(it)) readerTheme.border else it }
                                            drawLine(col, Offset(0f, size.height), Offset(size.width, size.height), b.widthDp.coerceIn(0.6f, 4f).dp.toPx())
                                        }
                                        borders.left?.let { b ->
                                            val col = Color(b.colorArgb.toInt()).let { if (isDarkReader && isVeryDarkColor(it)) readerTheme.border else it }
                                            drawLine(col, Offset(0f, 0f), Offset(0f, size.height), b.widthDp.coerceIn(0.6f, 4f).dp.toPx())
                                        }
                                        borders.right?.let { b ->
                                            val col = Color(b.colorArgb.toInt()).let { if (isDarkReader && isVeryDarkColor(it)) readerTheme.border else it }
                                            drawLine(col, Offset(size.width, 0f), Offset(size.width, size.height), b.widthDp.coerceIn(0.6f, 4f).dp.toPx())
                                        }
                                    }
                                } else Modifier
                                val paraModifier = if (highlightColor != Color.Transparent) {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = leftIndent, end = rightIndent)
                                        .background(highlightColor, RoundedCornerShape(6.dp))
                                        .then(paraBorderModifier)
                                        .padding(start = 6.dp, end = 6.dp, top = topSpace, bottom = bottomSpace)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = leftIndent, end = rightIndent)
                                        .then(paraBorderModifier)
                                        .padding(start = 4.dp, end = 4.dp, top = topSpace, bottom = bottomSpace)
                                }

                                val paraLayoutDir = if (para.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                val paraTextDir = if (para.isRtl) TextDirection.Rtl else TextDirection.Content
                                val textIndent = when {
                                    para.firstLineIndentDp > 0.5f -> TextIndent(firstLine = (para.firstLineIndentDp * committedScale).coerceIn(0f, 48f).sp)
                                    para.firstLineIndentDp < -0.5f -> TextIndent(
                                        firstLine = 0.sp,
                                        restLine = (abs(para.firstLineIndentDp) * committedScale).coerceIn(0f, 48f).sp
                                    )
                                    else -> TextIndent.None
                                }

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Render inline/anchored/VML images, AutoShapes, charts, tables & page breaks
                                    para.mediaElements.forEach { media ->
                                        WordMediaElementView(
                                            element = media,
                                            scale = committedScale,
                                            selectedFontOverride = selectedFontOverride,
                                            textColor = readerTheme.textPrimary,
                                            secondaryTextColor = readerTheme.textSecondary,
                                            surfaceBg = readerTheme.paperSurface,
                                            headerBg = readerTheme.tableHeaderBg,
                                            linkColor = readerTheme.linkColor,
                                            isDarkTheme = isDarkReader,
                                            searchQuery = if (isSearchActive) searchQuery else "",
                                            isKrutiActive = isKrutiActive,
                                            searchHighlightColor = readerTheme.searchActiveHighlight,
                                            onHyperlinkClick = openHyperlink,
                                            modifier = if (media is WordMediaElement.TableBlock && isMatchPara) {
                                                Modifier.background(highlightColor, RoundedCornerShape(4.dp))
                                            } else Modifier
                                        )
                                    }

                                    // Render text paragraph (skip flattened duplicate text when already shown inside TableBlock)
                                    if (!hasTableOnly && para.text.isNotEmpty()) {
                                        val textAlign = para.align.toTextAlign()
                                        val baseTextStyle = TextStyle(
                                            textDirection = paraTextDir,
                                            textIndent = textIndent
                                        )
                                        CompositionLocalProvider(LocalLayoutDirection provides paraLayoutDir) {
                                            if (para.runs.isNotEmpty()) {
                                                val annotated = remember(para, selectedFontOverride, isSearchActive, searchQuery, isMatchPara, isKrutiActive, committedScale, effectiveTextScale, readerTheme) {
                                                    buildAnnotatedString {
                                                        withStyle(ParagraphStyle(textIndent = textIndent, textDirection = paraTextDir)) {
                                                            for (run in para.runs) {
                                                                val style = buildWordRunSpanStyle(
                                                                    run = run,
                                                                    selectedFontOverride = selectedFontOverride,
                                                                    scale = effectiveTextScale * committedScale,
                                                                    isHeadingOrBold = para.isHeading || para.headingLevel > 0 || run.isBold,
                                                                    defaultColor = effectiveColor,
                                                                    linkColor = readerTheme.linkColor,
                                                                    isDarkTheme = isDarkReader
                                                                )
                                                                val display = formatRunDisplayText(run)
                                                                val url = run.hyperlinkUrl
                                                                if (!url.isNullOrBlank()) {
                                                                    withLink(
                                                                        LinkAnnotation.Clickable(
                                                                            tag = url,
                                                                            styles = TextLinkStyles(style = style)
                                                                        ) {
                                                                            openHyperlink(url)
                                                                        }
                                                                    ) {
                                                                        append(display)
                                                                    }
                                                                } else {
                                                                    withStyle(style) {
                                                                        append(display)
                                                                    }
                                                                }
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
                                                                    SpanStyle(background = readerTheme.searchActiveHighlight),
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
                                                    color = effectiveColor,
                                                    lineHeight = effectiveLineHeight,
                                                    textAlign = textAlign,
                                                    style = baseTextStyle,
                                                    modifier = paraModifier
                                                )
                                            } else {
                                                val paraFont = selectedFontOverride ?: para.detectedFont
                                                if (isMatchPara && isSearchActive) {
                                                    val highlighted = remember(para.text, searchQuery, isKrutiActive, readerTheme) {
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
                                                                    SpanStyle(background = readerTheme.searchActiveHighlight),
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
                                                        fontWeight = if (para.isHeading || para.headingLevel > 0 || para.isBold) FontWeight.Bold else FontWeight.Normal,
                                                        color = effectiveColor,
                                                        lineHeight = effectiveLineHeight,
                                                        textAlign = textAlign,
                                                        style = baseTextStyle,
                                                        modifier = paraModifier
                                                    )
                                                } else {
                                                    Text(
                                                        text = para.text,
                                                        fontFamily = paraFont.fontFamily,
                                                        fontSize = effectiveFontSize,
                                                        fontWeight = if (para.isHeading || para.headingLevel > 0 || para.isBold) FontWeight.Bold else FontWeight.Normal,
                                                        color = effectiveColor,
                                                        lineHeight = effectiveLineHeight,
                                                        textAlign = textAlign,
                                                        style = baseTextStyle,
                                                        modifier = paraModifier
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Inline comment cards when comments toggle is enabled
                                    if (showComments && para.commentIds.isNotEmpty()) {
                                        para.commentIds.mapNotNull { commentMap[it] }.forEach { comment ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isDarkReader) Color(0xFF332911) else Color(0xFFFEF3C7),
                                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = leftIndent + 8.dp, end = 8.dp, bottom = 6.dp)
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Comment,
                                                            contentDescription = "Comment",
                                                            tint = Color(0xFFD97706),
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Text(
                                                            text = comment.author.ifBlank { "Reviewer" },
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isDarkReader) Color(0xFFFDE68A) else Color(0xFF92400E)
                                                        )
                                                        if (comment.date.isNotBlank()) {
                                                            Text(
                                                                text = comment.date.take(10),
                                                                fontSize = 10.sp,
                                                                color = if (isDarkReader) Color(0xFFFCD34D) else Color(0xFFB45309)
                                                            )
                                                        }
                                                    }
                                                    if (comment.text.isNotBlank()) {
                                                        Text(
                                                            text = comment.text,
                                                            fontSize = 11.5.sp,
                                                            color = if (isDarkReader) Color(0xFFFEF3C7) else Color(0xFF78350F),
                                                            modifier = Modifier.padding(top = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Explicit horizontal bottom paragraph border rule (fallback when full borders object is absent)
                                    if (para.borders?.bottom == null && para.borderBottomArgb != null) {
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

private fun tableContainsQuery(
    table: WordMediaElement.TableBlock,
    query: String,
    isKrutiActive: Boolean
): Boolean {
    for (row in table.rows) {
        for (cell in row.cells) {
            if (cell.vMergeContinue) continue
            for (p in cell.paragraphs) {
                if (p.text.isNotEmpty() && DocumentSearchUtils.containsMultilingual(p.text, query, assumeKrutiDev = isKrutiActive)) {
                    return true
                }
                for (media in p.mediaElements) {
                    if (media is WordMediaElement.TableBlock && tableContainsQuery(media, query, isKrutiActive)) {
                        return true
                    }
                }
            }
        }
    }
    return false
}

