package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.example.reader.DocumentTranslator
import com.example.reader.OfficeDocumentHelper
import com.example.reader.TextToSpeechHelper
import com.example.reader.WordDocument
import com.example.reader.WordParagraph
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.LazyListFastScrollbar
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.TranslationOverlayCard
import com.example.ui.components.TtsFloatingMiniPlayer
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import com.google.mlkit.nl.translate.TranslateLanguage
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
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

    var showTranslationOverlay by remember(entity.path) { mutableStateOf(false) }
    var translateSourceLang by remember(entity.path) { mutableStateOf(DocumentTranslator.AUTO_DETECT_CODE) }
    var translateTargetLang by remember(entity.path) { mutableStateOf(TranslateLanguage.HINDI) }
    var translateDetectedSource by remember(entity.path) { mutableStateOf<String?>(null) }
    var translateSourceText by remember(entity.path) { mutableStateOf("") }
    var translatedText by remember(entity.path) { mutableStateOf("") }
    var translateStatusMsg by remember(entity.path) { mutableStateOf("") }
    var translateErrorMsg by remember(entity.path) { mutableStateOf<String?>(null) }
    var isTranslating by remember(entity.path) { mutableStateOf(false) }
    var translateJob by remember { mutableStateOf<Job?>(null) }

    BackHandler {
        if (showTranslationOverlay) {
            showTranslationOverlay = false
        } else if (isSearchActive) {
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
                    zoomAnim.animateTo(clampedTarget, tween(240, easing = FastOutSlowInEasing)) {
                        liveZoomScale = value
                    }
                }
                launch {
                    panXAnim.animateTo(targetPanX, tween(240, easing = FastOutSlowInEasing)) {
                        livePanX = value
                    }
                }
                launch {
                    panYAnim.animateTo(targetPanY, tween(240, easing = FastOutSlowInEasing)) {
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

    val ttsHelper = remember { TextToSpeechHelper(context) }
    val ttsState by ttsHelper.state.collectAsState()
    val isTtsActive = ttsState.isSpeaking
    DisposableEffect(Unit) {
        onDispose { ttsHelper.shutdown() }
    }

    val triggerWordTranslation: (String, String, String) -> Unit = { rawText, srcCode, tgtCode ->
        translateJob?.cancel()
        translateSourceText = rawText
        translatedText = ""
        translateErrorMsg = null
        translateDetectedSource = null
        if (rawText.isBlank()) {
            isTranslating = false
            translateStatusMsg = ""
        } else {
            isTranslating = true
            translateStatusMsg = "Detecting language & translating..."
            translateJob = coroutineScope.launch {
                try {
                    val res = DocumentTranslator.translateText(
                        text = rawText,
                        sourceLanguageCode = srcCode,
                        targetLanguageCode = tgtCode,
                        onStatus = { status -> translateStatusMsg = status }
                    )
                    translateDetectedSource = res.detectedSourceCode
                    translatedText = res.translatedText
                } catch (e: Exception) {
                    translateErrorMsg = e.localizedMessage
                        ?: "Translation failed. Check internet if model needs first-time download."
                } finally {
                    isTranslating = false
                    translateStatusMsg = ""
                }
            }
        }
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

    val searchMatchIndices = remember(doc, searchQuery) {
        val loaded = doc
        if (!DocumentSearchUtils.isSearchableQuery(searchQuery) || loaded == null) {
            emptyList()
        } else {
            loaded.paragraphs.mapIndexedNotNull { index, para ->
                if (DocumentSearchUtils.containsMultilingual(para.text, searchQuery)) index else null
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
                            } else if (DocumentSearchUtils.isSearchableQuery(searchQuery)) {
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

                        // Open with external Office app (Word, Docs)
                        IconButton(
                            onClick = {
                                openWordInExternalApp(context, entity)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = "Open with external app",
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Read aloud / Text to Speech
                        IconButton(
                            onClick = {
                                if (isTtsActive) {
                                    ttsHelper.stop()
                                } else {
                                    doc?.let { d ->
                                        val fullText = d.paragraphs
                                            .map { it.text.trim() }
                                            .filter { it.isNotEmpty() }
                                            .joinToString("\n")
                                        ttsHelper.speak(
                                            text = fullText,
                                            label = "Reading ${entity.title}"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("word_tts_button")
                        ) {
                            Icon(
                                imageVector = if (isTtsActive) Icons.Default.Stop else Icons.Default.VolumeUp,
                                contentDescription = "TTS Read Aloud",
                                tint = if (isTtsActive) BrandCrimson else BrandPrimary,
                                modifier = Modifier.size(18.dp)
                            )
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

                        // Translate Overlay Button
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (showTranslationOverlay) {
                                        showTranslationOverlay = false
                                    } else {
                                        showTranslationOverlay = true
                                        val loaded = doc
                                        if (loaded != null) {
                                            val startIdx = wordListState.firstVisibleItemIndex.coerceIn(0, loaded.paragraphs.lastIndex.coerceAtLeast(0))
                                            val sample = loaded.paragraphs
                                                .drop(startIdx)
                                                .map { it.text.trim() }
                                                .filter { it.isNotEmpty() }
                                                .take(25)
                                                .joinToString("\n\n")
                                                .take(3500)
                                            triggerWordTranslation(sample, translateSourceLang, translateTargetLang)
                                        }
                                    }
                                }
                                .testTag("word_translate_button"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (showTranslationOverlay) BrandPrimary else Color(0xFFF3F6FC),
                            border = BorderStroke(
                                1.dp,
                                if (showTranslationOverlay) BrandPrimary else BrandPrimary.copy(alpha = 0.28f)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = "Translate Document",
                                tint = if (showTranslationOverlay) Color.White else BrandPrimary,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .size(16.dp)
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
                    val doubleTapSlopPx = with(density) { 48.dp.toPx() }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                    ) {
                        val viewWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val viewHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

                        val latestWordDoc by rememberUpdatedState(wordDoc)
                        val latestCommittedScale by rememberUpdatedState(committedScale)

                        fun applyWordPanAndScroll(deltaX: Float, deltaY: Float): Pair<Boolean, Boolean> {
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
                                if (abs(leftoverY) > 0.01f) {
                                    consumedList = wordListState.dispatchRawDelta(-leftoverY / visual)
                                }
                                val movedY = abs(absorbedY) > 0.01f || abs(consumedList) > 0.01f
                                movedX to movedY
                            } else {
                                val consumedList = wordListState.dispatchRawDelta(-deltaY / visual)
                                false to (abs(consumedList) > 0.01f)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(viewWidthPx, viewHeightPx) {
                                    var lastTapTime = 0L
                                    var lastTapPosition = Offset.Zero
                                    val doubleTapTimeout = 360L

                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        zoomAnimationJob?.cancel()
                                        panFlingJob?.cancel()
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
                                            addPosition(down.uptimeMillis, down.position)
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
                                                    activeSinglePointerId = p.id
                                                    lastSinglePosition = p.position
                                                    velocityTracker.resetTracking()
                                                    velocityTracker.addPosition(p.uptimeMillis, p.position)
                                                    if (abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f) {
                                                        p.consume()
                                                    }
                                                } else {
                                                    if (p.id != activeSinglePointerId) {
                                                        activeSinglePointerId = p.id
                                                        lastSinglePosition = p.position
                                                        velocityTracker.resetTracking()
                                                    }
                                                    velocityTracker.addPosition(p.uptimeMillis, p.position)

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
                                                    } else if (hasMoved && abs(liveZoomScale / latestCommittedScale - 1f) > 0.02f) {
                                                        val panDelta = if (justStartedMove && !pannedAfterPinch) {
                                                            p.position - downPosition
                                                        } else {
                                                            p.position - lastSinglePosition
                                                        }
                                                        applyWordPanAndScroll(panDelta.x, panDelta.y)
                                                        gestureScale = liveZoomScale
                                                        gesturePanX = livePanX
                                                        gesturePanY = livePanY
                                                        p.consume()
                                                    }
                                                    lastSinglePosition = p.position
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
                                                velocityTracker.calculateVelocity(Velocity(16_000f, 16_000f))
                                            } else {
                                                Velocity.Zero
                                            }
                                            zoomAnimationJob?.cancel()
                                            panFlingJob?.cancel()
                                            zoomAnimationJob = coroutineScope.launch {
                                                if (abs(currentScale - settledScale) > 0.01f) {
                                                    zoomAnim.snapTo(currentScale)
                                                    zoomAnim.animateTo(
                                                        settledScale,
                                                        spring(stiffness = Spring.StiffnessMediumLow)
                                                    ) {
                                                        liveZoomScale = value
                                                    }
                                                }
                                                if (
                                                    !isDoubleTapDragging &&
                                                    hasMoved &&
                                                    (abs(velocity.x) > 80f || abs(velocity.y) > 80f)
                                                ) {
                                                    panFlingJob = launch {
                                                        kotlinx.coroutines.coroutineScope {
                                                            if (abs(velocity.x) > 80f) {
                                                                launch {
                                                                    var prevX = 0f
                                                                    AnimationState(0f, velocity.x).animateDecay(
                                                                        exponentialDecay(frictionMultiplier = 0.85f)
                                                                    ) {
                                                                        val dx = value - prevX
                                                                        prevX = value
                                                                        val (movedX, _) = applyWordPanAndScroll(dx, 0f)
                                                                        if (!movedX) cancelAnimation()
                                                                    }
                                                                }
                                                            }
                                                            if (abs(velocity.y) > 80f) {
                                                                launch {
                                                                    var prevY = 0f
                                                                    AnimationState(0f, velocity.y).animateDecay(
                                                                        exponentialDecay(frictionMultiplier = 0.85f)
                                                                    ) {
                                                                        val dy = value - prevY
                                                                        prevY = value
                                                                        val (_, movedY) = applyWordPanAndScroll(0f, dy)
                                                                        if (!movedY) cancelAnimation()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    panFlingJob?.join()
                                                }
                                                commitWordZoom(settledScale, livePanY)
                                            }
                                        } else if (!longPressFired) {
                                            val releaseTime = SystemClock.uptimeMillis()
                                            if (!hasMoved && (releaseTime - downTime < 300L)) {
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
                                contentType = { _, para -> if (para.isHeading) "heading" else "para" }
                            ) { index, para ->
                                val paraPaddingVertical = if (para.isHeading) {
                                    (8.dp * committedScale).coerceIn(3.dp, 16.dp)
                                } else {
                                    (4.dp * committedScale).coerceIn(2.dp, 10.dp)
                                }
                                val effectiveFontSize = if (para.isHeading) currentHeadingFontSize else currentFontSize
                                val effectiveLineHeight = if (para.isHeading) currentHeadingLineHeight else currentLineHeight
                                val effectiveColor = if (para.isHeading) BrandPrimary else TextPrimary
                                val highlightColor = when {
                                    longPressedParagraphIndex == index -> BrandPrimary.copy(alpha = 0.12f)
                                    isSearchActive && searchMatchIndices.getOrNull(currentMatchPos) == index -> Color(0xFFFEF08A)
                                    isSearchActive && DocumentSearchUtils.isSearchableQuery(searchQuery) &&
                                        DocumentSearchUtils.containsMultilingual(para.text, searchQuery) -> Color(0xFFFEF9C3)
                                    else -> Color.Transparent
                                }
                                val paraModifier = if (highlightColor != Color.Transparent) {
                                    Modifier
                                        .fillMaxWidth()
                                        .background(highlightColor, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 4.dp, vertical = paraPaddingVertical)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = paraPaddingVertical)
                                }

                                if (para.runs.isNotEmpty()) {
                                    val annotated = remember(para, selectedFontOverride) {
                                        buildAnnotatedString {
                                            for (run in para.runs) {
                                                val runFont = selectedFontOverride ?: run.detectedFont
                                                val runWeight = if (para.isHeading || run.isBold) FontWeight.Bold else FontWeight.Normal
                                                val runStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal
                                                withStyle(
                                                    SpanStyle(
                                                        fontFamily = runFont.fontFamily,
                                                        fontWeight = runWeight,
                                                        fontStyle = runStyle
                                                    )
                                                ) {
                                                    append(run.text)
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        text = annotated,
                                        fontSize = effectiveFontSize,
                                        color = effectiveColor,
                                        lineHeight = effectiveLineHeight,
                                        modifier = paraModifier
                                    )
                                } else {
                                    val paraFont = selectedFontOverride ?: para.detectedFont
                                    Text(
                                        text = para.text,
                                        fontFamily = paraFont.fontFamily,
                                        fontSize = effectiveFontSize,
                                        fontWeight = if (para.isHeading || para.isBold) FontWeight.Bold else FontWeight.Normal,
                                        color = effectiveColor,
                                        lineHeight = effectiveLineHeight,
                                        modifier = paraModifier
                                    )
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

                    // Floating Overlays (Zoom pill, Translation Overlay & TTS Mini-Player)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TtsFloatingMiniPlayer(
                            ttsState = ttsState,
                            onCycleRate = {
                                val rates = listOf(0.85f, 1.0f, 1.25f, 1.5f)
                                val idx = rates.indexOfFirst { kotlin.math.abs(it - ttsState.speechRate) < 0.08f }
                                val nextRate = rates[(idx + 1) % rates.size]
                                ttsHelper.setSpeechRate(nextRate)
                            },
                            onStop = { ttsHelper.stop() },
                            onDismissError = { ttsHelper.clearError() }
                        )

                        if (kotlin.math.abs(zoomScale - 1.0f) > 0.05f) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier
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

                    TranslationOverlayCard(
                        visible = showTranslationOverlay,
                        sourceLanguageCode = translateSourceLang,
                        targetLanguageCode = translateTargetLang,
                        detectedSourceCode = translateDetectedSource,
                        sourceText = translateSourceText,
                        translatedText = translatedText,
                        statusMessage = translateStatusMsg,
                        isTranslating = isTranslating,
                        errorMessage = translateErrorMsg,
                        pageLabel = "Paragraph ${wordListState.firstVisibleItemIndex + 1}",
                        onSelectSourceLanguage = { code ->
                            translateSourceLang = code
                            triggerWordTranslation(translateSourceText, code, translateTargetLang)
                        },
                        onSelectTargetLanguage = { code ->
                            translateTargetLang = code
                            triggerWordTranslation(translateSourceText, translateSourceLang, code)
                        },
                        onSwapLanguages = {
                            if (translateSourceLang == DocumentTranslator.AUTO_DETECT_CODE) {
                                val guessedSrc = translateDetectedSource ?: TranslateLanguage.ENGLISH
                                translateSourceLang = translateTargetLang
                                translateTargetLang = guessedSrc
                            } else {
                                val prevSrc = translateSourceLang
                                translateSourceLang = translateTargetLang
                                translateTargetLang = prevSrc
                            }
                            triggerWordTranslation(translateSourceText, translateSourceLang, translateTargetLang)
                        },
                        onTranslatePage = {
                            val startIdx = wordListState.firstVisibleItemIndex.coerceIn(0, wordDoc.paragraphs.lastIndex.coerceAtLeast(0))
                            val sample = wordDoc.paragraphs
                                .drop(startIdx)
                                .map { it.text.trim() }
                                .filter { it.isNotEmpty() }
                                .take(25)
                                .joinToString("\n\n")
                                .take(3500)
                            triggerWordTranslation(sample, translateSourceLang, translateTargetLang)
                        },
                        onTranslateCustomText = { custom ->
                            triggerWordTranslation(custom, translateSourceLang, translateTargetLang)
                        },
                        onSpeakTranslation = { textToRead, langCode ->
                            ttsHelper.speak(
                                text = textToRead,
                                preferredLocale = TextToSpeechHelper.localeForLanguageCode(langCode),
                                label = "Translated (${DocumentTranslator.displayNameForCode(langCode)})"
                            )
                        },
                        onCopyTranslation = { textToCopy ->
                            copyToClipboard(context, "Translated Word Text", textToCopy)
                        },
                        onDismiss = {
                            translateJob?.cancel()
                            showTranslationOverlay = false
                        },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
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
                    id = "word_tts",
                    label = if (isTtsActive) "Stop Reading" else "Read Aloud",
                    subtitle = if (isTtsActive) "Stop audio" else "Speak paragraph",
                    icon = if (isTtsActive) Icons.Default.Stop else Icons.Default.VolumeUp,
                    tint = if (isTtsActive) BrandCrimson else Color(0xFF16A34A),
                    enabled = isTtsActive || activePara.text.isNotBlank(),
                    testTag = "word_long_press_tts"
                ) {
                    if (isTtsActive) {
                        ttsHelper.stop()
                    } else {
                        ttsHelper.speak(
                            text = activePara.text,
                            label = "Paragraph #${paraIndex + 1}"
                        )
                    }
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                },
                LongPressActionItem(
                    id = "word_translate",
                    label = "Translate",
                    subtitle = "ML Kit overlay",
                    icon = Icons.Default.Translate,
                    tint = Color(0xFF7C3AED),
                    enabled = activePara.text.isNotBlank(),
                    testTag = "word_long_press_translate"
                ) {
                    val textToTranslate = activePara.text
                    longPressedParagraph = null
                    longPressedParagraphIndex = null
                    showTranslationOverlay = true
                    triggerWordTranslation(textToTranslate, translateSourceLang, translateTargetLang)
                },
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
