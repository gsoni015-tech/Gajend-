package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.TextFields
import com.example.data.local.DocumentFtsSearchRepository
import com.example.pdf.ocr.OcrLanguageMode
import com.example.pdf.ocr.OcrProgress
import com.example.pdf.ocr.PdfOcrEngine
import com.example.pdf.text.HindiTransliterator
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.text.PageTextContent
import com.example.pdf.text.PageTextLayout
import com.example.pdf.text.PdfTextExtractor
import com.example.pdf.text.TextSearchMatch
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import com.example.ui.components.DeleteOptionsDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.ads.AdMobBannerView
import com.example.ads.AdMobManager
import com.example.data.cache.PdfFastCacheManager
import com.example.data.local.PdfEntity
import com.example.analytics.AppAnalytics
import com.example.pdf.PdfPrintHelper
import com.example.pdf.PdfToolsHelper
import com.example.pdf.text.DocumentSearchUtils
import com.example.pdf.translate.PdfLensTranslator
import com.example.pdf.translate.TranslateLanguageInfo
import com.example.pdf.translate.TranslatedPageOverlay
import com.example.pdf.translate.TranslationUiStatus
import com.example.pdf.word.PdfToWordResult
import com.example.ui.components.ComposePdfViewer
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.PdfBookmarksSheet
import com.example.ui.components.PdfSearchResultsListOverlay
import com.example.ui.components.PdfTranslateFloatingBar
import com.example.ui.components.PdfViewerScrollMode
import com.example.ui.components.TranslateLanguagePickerDialog
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import com.example.ui.viewmodel.ReaderThemeMode
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    entity: PdfEntity,
    viewModel: PdfViewModel,
    onBack: () -> Unit,
    onNavigateToEdit: (PdfEntity) -> Unit,
    onOpenDocumentFile: (File) -> Unit = {},
    modifier: Modifier = Modifier,
    initialPage: Int = 1
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var file by remember(entity.path) {
        mutableStateOf(
            PdfFastCacheManager.getFastReadableFileIfPresent(context, entity) ?: File(entity.path)
        )
    }
    var unlockedFileForText by remember(entity.path) { mutableStateOf<File?>(null) }
    LaunchedEffect(entity.path) {
        val fastFile = PdfFastCacheManager.getOrWarmFastFile(context, entity)
        if (fastFile != null && (!file.exists() || !file.canRead())) {
            file = fastFile
        }
    }

    // Preload interstitial so it is ready when closing the document
    LaunchedEffect(entity.path) {
        AdMobManager.loadInterstitial(context.applicationContext)
    }

    // Interstitial Ad trigger on device Back press with strict 60s cooldown protection
    val handleBackPress: () -> Unit = {
        AdMobManager.showBackPressInterstitial(activity) { onBack() }
    }

    var showThumbnailBottomSheet by remember { mutableStateOf(false) }
    var showThumbnailDrawer by remember { mutableStateOf(false) }
    var showThumbnailStrip by remember { mutableStateOf(false) }

    var readerTheme by remember { mutableStateOf(ReaderThemeMode.LIGHT) }
    var scrollMode by remember(entity.path) { mutableStateOf(PdfViewerScrollMode.CONTINUOUS_VERTICAL) }
    var currentPage by remember(entity.path) { mutableIntStateOf(initialPage.coerceAtLeast(1)) }
    var totalPages by remember(entity.path) { mutableIntStateOf(1) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var targetPageToJump by remember(entity.path) {
        mutableStateOf<Int?>(if (initialPage > 1) initialPage else null)
    }
    var targetPageJumpTrigger by remember(entity.path) { mutableIntStateOf(0) }
    var targetPageScrollFractionY by remember(entity.path) { mutableStateOf<Float?>(null) }

    val coroutineScope = rememberCoroutineScope()
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var allPdfTextMap by remember(entity.path) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var allPdfTextLayoutMap by remember(entity.path) { mutableStateOf<Map<Int, PageTextLayout>>(emptyMap()) }
    var isIndexingPdfText by remember(entity.path) { mutableStateOf(false) }
    var searchMatches by remember { mutableStateOf<List<TextSearchMatch>>(emptyList()) }
    var currentMatchIndex by remember { mutableIntStateOf(0) }

    // Text Extraction State
    val haptic = LocalHapticFeedback.current
    var showExtractDialog by remember { mutableStateOf(false) }
    var extractedTextContent by remember { mutableStateOf<PageTextContent?>(null) }
    var isExtractingPage by remember { mutableStateOf(false) }

    var showBookmarksSheet by remember { mutableStateOf(false) }

    val ftsRepository = remember(context) { DocumentFtsSearchRepository(context) }
    var isRunningOcr by remember(entity.path) { mutableStateOf(false) }
    var ocrProgress by remember(entity.path) { mutableStateOf<OcrProgress?>(null) }

    // Form Filling & Document Verification Dialogs
    var showFormFillDialog by remember { mutableStateOf(false) }
    var showVerificationDialog by remember { mutableStateOf(false) }

    // Google Lens-style Multi-Language In-Place Translate State
    var isTranslateActive by remember(entity.path) { mutableStateOf(false) }
    var translateSourceLang by remember { mutableStateOf(TranslateLanguageInfo.AUTO_TAG) }
    var translateTargetLang by remember { mutableStateOf("hi") }
    var showTranslatedOverlay by remember(entity.path) { mutableStateOf(true) }
    var showSourceLangPicker by remember { mutableStateOf(false) }
    var showTargetLangPicker by remember { mutableStateOf(false) }
    var translateRetryTrigger by remember { mutableIntStateOf(0) }
    var translatedOverlaysByPage by remember(entity.path) {
        mutableStateOf<Map<Int, TranslatedPageOverlay>>(emptyMap())
    }
    var translateStatus by remember(entity.path) {
        mutableStateOf<TranslationUiStatus>(TranslationUiStatus.Idle)
    }

    // Full-document translator: NOT keyed on currentPage so scrolling never cancels remaining pages!
    // Always prioritizes the currently visible page first, then finishes every page (e.g. 5/5).
    val latestCurrentPage by androidx.compose.runtime.rememberUpdatedState(currentPage)
    val latestLayouts by androidx.compose.runtime.rememberUpdatedState(allPdfTextLayoutMap)
    LaunchedEffect(
        isTranslateActive,
        totalPages,
        translateSourceLang,
        translateTargetLang,
        translateRetryTrigger,
        unlockedFileForText
    ) {
        if (!isTranslateActive) return@LaunchedEffect
        val pageTotal = totalPages.coerceAtLeast(1)
        val activeFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
        val activeUri = if (activeFile == unlockedFileForText) null else entity.uriString
        val docKey = "${activeFile.absolutePath}_${activeFile.lastModified()}"

        val startIdx = (latestCurrentPage - 1).coerceIn(0, pageTotal - 1)
        val orderedIndices = buildList {
            add(startIdx)
            for (i in 0 until pageTotal) {
                if (i != startIdx) add(i)
            }
        }

        val pending = orderedIndices.filter { idx ->
            val existing = translatedOverlaysByPage[idx]
            existing == null || !existing.isComplete ||
                existing.targetLangTag != translateTargetLang
        }

        for (pageIdx in pending) {
            val result = PdfLensTranslator.translatePage(
                context = context,
                docCacheKey = docKey,
                file = activeFile,
                uriString = activeUri,
                pageIndex = pageIdx,
                existingLayout = latestLayouts[pageIdx],
                sourceLangTag = translateSourceLang,
                targetLangTag = translateTargetLang,
                onStatus = { status -> translateStatus = status }
            )
            result.onSuccess { overlay ->
                translatedOverlaysByPage = translatedOverlaysByPage + (pageIdx to overlay)
            }
            // Brief pacing between pages so online endpoints never rate-limit pages 4 & 5
            if (pageTotal > 1) {
                kotlinx.coroutines.delay(140L)
            }
        }

        val doneCount = (0 until pageTotal).count { idx ->
            val ov = translatedOverlaysByPage[idx]
            ov != null && ov.isComplete
        }
        val currentOv = translatedOverlaysByPage[(latestCurrentPage - 1).coerceIn(0, pageTotal - 1)]
        if (currentOv != null) {
            translateStatus = TranslationUiStatus.Ready(
                pageNumber = currentOv.pageIndex + 1,
                sourceLangTag = currentOv.sourceLangTag,
                targetLangTag = currentOv.targetLangTag,
                blockCount = currentOv.blocks.size,
                usedOcr = currentOv.usedOcr,
                fromOfflineCache = currentOv.fromOfflineCache,
                missingLinesCount = currentOv.missingLinesCount
            )
        } else if (doneCount == 0 && pageTotal > 0) {
            translateStatus = TranslationUiStatus.Error(
                "No translatable text detected or offline. Tap retry to try again."
            )
        }
    }

    val runDocumentOcr: (Boolean) -> Unit = { scanAll ->
        if (!isRunningOcr) {
            coroutineScope.launch {
                isRunningOcr = true
                ocrProgress = OcrProgress(0, 1, "Preparing OCR (Hindi + English)…")
                try {
                    val activeTextFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
                    val activeUriString = if (activeTextFile == unlockedFileForText) null else entity.uriString
                    val pageLimit = if (scanAll) totalPages else totalPages.coerceAtMost(20)
                    val targetIndices = (0 until pageLimit.coerceAtLeast(1)).toList()
                    val ocrResult = PdfOcrEngine.recognizePdfPagesWithLayouts(
                        context = context,
                        file = activeTextFile,
                        uriString = activeUriString,
                        pageIndices = targetIndices,
                        languageMode = OcrLanguageMode.HINDI_AND_ENGLISH,
                        onProgress = { prog -> ocrProgress = prog }
                    )
                    if (ocrResult.pages.isNotEmpty()) {
                        val mergedText = LinkedHashMap<Int, String>(allPdfTextMap).apply {
                            putAll(ocrResult.pages)
                        }
                        val mergedLayouts = LinkedHashMap<Int, PageTextLayout>(allPdfTextLayoutMap).apply {
                            putAll(ocrResult.layouts)
                        }
                        allPdfTextMap = mergedText
                        allPdfTextLayoutMap = mergedLayouts
                        ftsRepository.indexDocumentPages(
                            documentPath = entity.path,
                            title = entity.title,
                            lastModifiedAt = entity.lastModifiedTimestamp,
                            pages = ocrResult.pages,
                            source = DocumentFtsSearchRepository.SOURCE_OCR
                        )
                        val note = if (ocrResult.usedLatinFallback) {
                            "OCR complete (${ocrResult.pages.size} pages, English fallback — Hindi model downloading)"
                        } else {
                            "OCR complete: ${ocrResult.pages.size} pages indexed with highlights"
                        }
                        Toast.makeText(context, note, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(
                            context,
                            ocrResult.errorMessage
                                ?: "No readable text found. Ensure internet briefly once for Hindi OCR model download.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        "OCR error: ${e.localizedMessage ?: "Please try again"}",
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    isRunningOcr = false
                    ocrProgress = null
                }
            }
        }
    }

    val jumpToMatch: (TextSearchMatch) -> Unit = { match ->
        targetPageToJump = match.pageNumber
        targetPageScrollFractionY = match.highlightRects.firstOrNull()?.centerY
        targetPageJumpTrigger++
        currentPage = match.pageNumber
    }

    val searchHighlightsByPage: Map<Int, List<NormalizedTextRect>> = remember(searchMatches, isSearchActive) {
        if (!isSearchActive || searchMatches.isEmpty()) {
            emptyMap()
        } else {
            val map = HashMap<Int, MutableList<NormalizedTextRect>>()
            for (match in searchMatches) {
                if (match.highlightRects.isNotEmpty()) {
                    map.getOrPut(match.pageIndex) { mutableListOf() }.addAll(match.highlightRects)
                }
            }
            map
        }
    }

    val activeSearchMatch = if (isSearchActive) searchMatches.getOrNull(currentMatchIndex) else null

    LaunchedEffect(file.absolutePath, unlockedFileForText?.absolutePath, isSearchActive, showExtractDialog) {
        if ((isSearchActive || showExtractDialog) && allPdfTextMap.isEmpty()) {
            isIndexingPdfText = true
            try {
                // 1. Instant warm read from persistent SQLite FTS5 store (includes prior OCR pages!)
                val cachedFts = ftsRepository.getIndexedTextMap(entity.path)
                val cachedCount = ftsRepository.getIndexedPageCount(entity.path, entity.lastModifiedTimestamp)
                if (cachedFts.isNotEmpty() && cachedCount > 0) {
                    allPdfTextMap = cachedFts
                }

                // 2. Extract embedded text + bounding-box layout map for precise highlight rectangles
                val activeTextFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
                val activeUriString = if (activeTextFile == unlockedFileForText) null else entity.uriString
                val (textMap, layoutMap) = PdfTextExtractor.extractAllTextWithLayouts(activeTextFile, context, activeUriString)
                val mergedText = if (textMap.isNotEmpty()) {
                    LinkedHashMap<Int, String>(cachedFts).apply { putAll(textMap) }
                } else {
                    cachedFts
                }
                allPdfTextMap = mergedText
                allPdfTextLayoutMap = layoutMap

                if (textMap.isNotEmpty()) {
                    ftsRepository.indexDocumentPages(
                        documentPath = entity.path,
                        title = entity.title,
                        lastModifiedAt = entity.lastModifiedTimestamp,
                        pages = textMap,
                        source = DocumentFtsSearchRepository.SOURCE_EMBEDDED
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isIndexingPdfText = false
            }
        }
    }

    LaunchedEffect(searchQuery, allPdfTextMap, allPdfTextLayoutMap) {
        if (DocumentSearchUtils.isSearchableQuery(searchQuery)) {
            delay(150L)
            val querySnapshot = searchQuery
            val textMapSnapshot = allPdfTextMap
            val layoutMapSnapshot = allPdfTextLayoutMap
            val pagesSnapshot = totalPages
            val matches = withContext(Dispatchers.Default) {
                try {
                    PdfTextExtractor.searchWithBounds(
                        pageTextMap = textMapSnapshot,
                        pageLayoutMap = layoutMapSnapshot,
                        query = querySnapshot,
                        totalPages = pagesSnapshot
                    )
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            searchMatches = matches
            currentMatchIndex = 0
            if (matches.isNotEmpty()) {
                jumpToMatch(matches[0])
            }
        } else {
            searchMatches = emptyList()
            currentMatchIndex = 0
            targetPageScrollFractionY = null
        }
    }

    val openExtractTextDialog: (Int) -> Unit = { pageNumber ->
        coroutineScope.launch {
            isExtractingPage = true
            try {
                val activeTextFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
                val activeUriString = if (activeTextFile == unlockedFileForText) null else entity.uriString
                val content = PdfTextExtractor.extractPageText(
                    file = activeTextFile,
                    pageIndex = pageNumber - 1,
                    totalPages = totalPages,
                    context = context,
                    uriString = activeUriString
                )
                extractedTextContent = content
                showExtractDialog = true
            } catch (e: Exception) {
                Toast.makeText(context, "Could not extract text: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                isExtractingPage = false
            }
        }
    }

    BackHandler {
        if (showBookmarksSheet) {
            showBookmarksSheet = false
        } else if (isSearchActive) {
            isSearchActive = false
            searchQuery = ""
            searchMatches = emptyList()
        } else if (showThumbnailBottomSheet) {
            showThumbnailBottomSheet = false
        } else if (showThumbnailDrawer) {
            showThumbnailDrawer = false
        } else if (showThumbnailStrip) {
            showThumbnailStrip = false
        } else {
            handleBackPress()
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showPdfToWordDialog by remember { mutableStateOf(false) }
    var wordConversionResult by remember { mutableStateOf<PdfToWordResult?>(null) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val isConvertingToWord by viewModel.isProcessing.collectAsState()
    val wordProgressMessage by viewModel.progressMessage.collectAsState()

    val isBookmarked by viewModel.currentBookmarkStatus.collectAsState()
    val currentBookmarks by viewModel.currentBookmarks.collectAsState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = when (readerTheme) {
            ReaderThemeMode.LIGHT -> WhiteMixBackground
            ReaderThemeMode.SEPIA -> Color(0xFFFBF0D9)
            ReaderThemeMode.DARK -> Color(0xFF121212)
        },
        topBar = {
            Surface(
                color = when (readerTheme) {
                    ReaderThemeMode.DARK -> Color(0xFF1E1E1E)
                    else -> WhiteMixSurface
                },
                shadowElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                ) {
                    if (isSearchActive) {
                        // In-PDF Search Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    isSearchActive = false
                                    searchQuery = ""
                                    searchMatches = emptyList()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Search",
                                    tint = if (readerTheme == ReaderThemeMode.DARK) Color.White else TextPrimary
                                )
                            }

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search English or Hindi...", fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .padding(horizontal = 4.dp),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                                shape = RoundedCornerShape(16.dp),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Close, "Clear", modifier = Modifier.size(14.dp))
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
                                                .size(26.dp)
                                                .testTag("pdf_search_paste_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentPaste,
                                                contentDescription = "Paste to Search",
                                                tint = BrandPrimary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            )

                            if (searchMatches.isNotEmpty()) {
                                val safeIdx = currentMatchIndex.coerceIn(0, searchMatches.size - 1)
                                Text(
                                    text = "${safeIdx + 1}/${searchMatches.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )

                                IconButton(
                                    onClick = {
                                        val list = searchMatches
                                        if (list.isNotEmpty()) {
                                            val nextIdx = if (currentMatchIndex > 0) (currentMatchIndex - 1).coerceAtMost(list.lastIndex) else list.lastIndex
                                            currentMatchIndex = nextIdx
                                            list.getOrNull(nextIdx)?.let { jumpToMatch(it) }
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Previous Match",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        val list = searchMatches
                                        if (list.isNotEmpty()) {
                                            val nextIdx = (currentMatchIndex + 1) % list.size
                                            currentMatchIndex = nextIdx
                                            list.getOrNull(nextIdx)?.let { jumpToMatch(it) }
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Next Match",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else if (isIndexingPdfText) {
                                Text(
                                    text = "...",
                                    fontSize = 11.sp,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            } else if (DocumentSearchUtils.isSearchableQuery(searchQuery)) {
                                Text(
                                    text = "0 found",
                                    fontSize = 11.sp,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(horizontal = 4.dp)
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
                            onClick = handleBackPress,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("viewer_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = "Back",
                                tint = if (readerTheme == ReaderThemeMode.DARK) Color.White else TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showGoToPageDialog = true }
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = entity.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (readerTheme == ReaderThemeMode.DARK) Color.White else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Page $currentPage / $totalPages • Tap to Jump",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (readerTheme == ReaderThemeMode.DARK) Color(0xFF90CAF9) else BrandPrimary
                            )
                        }

                        // Search in PDF Button
                        IconButton(
                            onClick = { isSearchActive = true },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("viewer_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search in PDF",
                                tint = BrandPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // Google Lens-Style In-Place Translate Button
                        IconButton(
                            onClick = {
                                if (!isTranslateActive) {
                                    isSearchActive = false
                                    isTranslateActive = true
                                    showTranslatedOverlay = true
                                } else {
                                    isTranslateActive = false
                                }
                            },
                            modifier = Modifier.testTag("viewer_translate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = if (isTranslateActive) "Close Translate" else "Translate document in-place",
                                tint = if (isTranslateActive) BrandCrimson else BrandPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Horizontal / Vertical Slide Toggle Button
                        IconButton(
                            onClick = {
                                val nextMode = if (scrollMode == PdfViewerScrollMode.CONTINUOUS_VERTICAL) {
                                    PdfViewerScrollMode.PAGED_HORIZONTAL
                                } else {
                                    PdfViewerScrollMode.CONTINUOUS_VERTICAL
                                }
                                targetPageToJump = currentPage
                                targetPageScrollFractionY = null
                                targetPageJumpTrigger++
                                scrollMode = nextMode
                                Toast.makeText(
                                    context,
                                    if (nextMode == PdfViewerScrollMode.PAGED_HORIZONTAL) "Horizontal slide mode" else "Vertical scroll mode",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.testTag("viewer_scroll_mode_toggle")
                        ) {
                            Icon(
                                imageVector = if (scrollMode == PdfViewerScrollMode.CONTINUOUS_VERTICAL) {
                                    Icons.Default.SwapHoriz
                                } else {
                                    Icons.Default.SwapVert
                                },
                                contentDescription = if (scrollMode == PdfViewerScrollMode.CONTINUOUS_VERTICAL) {
                                    "Switch to horizontal slide"
                                } else {
                                    "Switch to vertical scroll"
                                },
                                tint = if (scrollMode == PdfViewerScrollMode.PAGED_HORIZONTAL) BrandPrimary else {
                                    if (readerTheme == ReaderThemeMode.DARK) Color.White else TextSecondary
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Bookmark Current Page Button
                        IconButton(
                            onClick = {
                                val snippetTitle = allPdfTextMap[currentPage - 1]
                                    ?.lineSequence()
                                    ?.firstOrNull { it.isNotBlank() }
                                    ?.take(42)
                                    ?.trim()
                                    ?.takeIf { it.length >= 4 }
                                    ?.let { "P$currentPage: $it" }
                                    ?: "Page $currentPage"
                                viewModel.toggleCurrentBookmark(entity.path, currentPage, snippetTitle)
                            },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("viewer_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Bookmark Page",
                                tint = if (isBookmarked) BrandCrimson else TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // More Options & Saved Bookmarks Menu
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("viewer_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More",
                                    tint = if (readerTheme == ReaderThemeMode.DARK) Color.White else TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Saved Bookmarks (${currentBookmarks.size})") },
                                    onClick = {
                                        showMenu = false
                                        showBookmarksSheet = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Bookmarks,
                                            contentDescription = "Saved Bookmarks",
                                            tint = BrandCrimson,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Extract / Copy Page Text") },
                                    onClick = {
                                        showMenu = false
                                        openExtractTextDialog(currentPage)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.TextFields,
                                            contentDescription = "Extract Page Text",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Edit & Annotate") },
                                    onClick = {
                                        showMenu = false
                                        onNavigateToEdit(entity)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit & Annotate",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Fill PDF Form") },
                                    onClick = {
                                        showMenu = false
                                        showFormFillDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Assignment,
                                            contentDescription = "Fill PDF Form",
                                            tint = BrandPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("viewer_fill_form_option")
                                )
                                DropdownMenuItem(
                                    text = { Text("Verify Document") },
                                    onClick = {
                                        showMenu = false
                                        showVerificationDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.VerifiedUser,
                                            contentDescription = "Verify Document",
                                            tint = BrandPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("viewer_verify_document_option")
                                )
                                DropdownMenuItem(
                                    text = { Text("Reading Theme (${readerTheme.title})") },
                                    onClick = {
                                        showMenu = false
                                        showThemeDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (readerTheme) {
                                                ReaderThemeMode.LIGHT -> Icons.Default.DarkMode
                                                ReaderThemeMode.SEPIA -> Icons.Default.Palette
                                                ReaderThemeMode.DARK -> Icons.Default.WbSunny
                                            },
                                            contentDescription = "Reading Theme",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Page Thumbnails (Sheet)") },
                                    onClick = {
                                        showMenu = false
                                        showThumbnailBottomSheet = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.GridView, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Side Thumbnails Drawer") },
                                    onClick = {
                                        showMenu = false
                                        showThumbnailDrawer = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.ViewSidebar, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showThumbnailStrip) "Hide Thumbnail Strip" else "Bottom Filmstrip") },
                                    onClick = {
                                        showMenu = false
                                        showThumbnailStrip = !showThumbnailStrip
                                    },
                                    leadingIcon = { Icon(Icons.Default.ViewAgenda, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Run OCR (Hindi + English)") },
                                    onClick = {
                                        showMenu = false
                                        isSearchActive = true
                                        runDocumentOcr(true)
                                    },
                                    leadingIcon = { Icon(Icons.Default.TextFields, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("viewer_run_ocr_option")
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isTranslateActive) "Hide Translate Overlay" else "Translate Page (Lens Overlay)") },
                                    onClick = {
                                        showMenu = false
                                        if (!isTranslateActive) {
                                            isSearchActive = false
                                            isTranslateActive = true
                                            showTranslatedOverlay = true
                                        } else {
                                            isTranslateActive = false
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Default.Translate, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("viewer_translate_menu_option")
                                )
                                DropdownMenuItem(
                                    text = { Text("Convert to Word (.docx)") },
                                    onClick = {
                                        showMenu = false
                                        AppAnalytics.logToolOpened(context, "pdf_to_word")
                                        showPdfToWordDialog = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.Description, null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("viewer_pdf_to_word_option")
                                )
                                DropdownMenuItem(
                                    text = { Text("Compress PDF") },
                                    onClick = {
                                        showMenu = false
                                        showCompressDialog = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.Compress, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    onClick = {
                                        showMenu = false
                                        com.example.pdf.PdfPrintHelper.printPdf(context, file, entity.uriString, entity.title)
                                    },
                                    leadingIcon = { Icon(Icons.Default.Print, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share Document") },
                                    onClick = {
                                        showMenu = false
                                        sharePdf(context, file)
                                    },
                                    leadingIcon = { Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp)) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Details") },
                                    onClick = {
                                        showMenu = false
                                        showDetailsDialog = true
                                    },
                                    leadingIcon = { Icon(Icons.Default.Info, contentDescription = "File Details", modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.testTag("viewer_details_option")
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Delete File", color = BrandCrimson) },
                                    onClick = {
                                        showMenu = false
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
        }
        },
        bottomBar = {
        Surface(
            color = if (readerTheme == ReaderThemeMode.DARK) Color(0xFF1E1E1E) else WhiteMixSurface,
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
            ComposePdfViewer(
                file = file,
                uriString = entity.uriString,
                documentTitle = entity.title,
                scrollMode = scrollMode,
                readerTheme = readerTheme,
                targetPage = targetPageToJump,
                targetPageJumpTrigger = targetPageJumpTrigger,
                targetPageScrollFractionY = targetPageScrollFractionY,
                searchHighlightsByPage = searchHighlightsByPage,
                activeSearchHighlightPageIndex = activeSearchMatch?.pageIndex,
                activeSearchHighlightRects = activeSearchMatch?.highlightRects.orEmpty(),
                translatedOverlaysByPage = if (isTranslateActive && showTranslatedOverlay) {
                    translatedOverlaysByPage
                } else {
                    emptyMap()
                },
                showThumbnailBottomSheet = showThumbnailBottomSheet,
                showThumbnailDrawer = showThumbnailDrawer,
                showThumbnailStrip = showThumbnailStrip,
                isPageLocked = false,
                onCloseThumbnailBottomSheet = { showThumbnailBottomSheet = false },
                onCloseThumbnailDrawer = { showThumbnailDrawer = false },
                onCloseThumbnailStrip = { showThumbnailStrip = false },
                onThumbnailPageSelected = { page ->
                    targetPageToJump = page
                    targetPageScrollFractionY = null
                    targetPageJumpTrigger++
                    currentPage = page
                },
                onPagePillClick = { showThumbnailBottomSheet = true },
                onPageLongPress = { pageNum ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    openExtractTextDialog(pageNum)
                },
                onPageChanged = { page, total ->
                    currentPage = page
                    totalPages = total
                    viewModel.checkBookmarkStatus(entity.path, page)
                },
                onOpenExternal = {
                    openPdfInExternalApp(context, file, entity.uriString)
                },
                onDecryptedFileReady = { decryptedFile ->
                    if (unlockedFileForText?.absolutePath != decryptedFile?.absolutePath) {
                        unlockedFileForText = decryptedFile
                        if (decryptedFile != null) {
                            allPdfTextMap = emptyMap()
                            allPdfTextLayoutMap = emptyMap()
                        }
                    }
                }
            )

            // Google Lens-Style Floating Multi-Language Translate Bar
            if (isTranslateActive) {
                val completePagesCount = remember(translatedOverlaysByPage, totalPages) {
                    (0 until totalPages.coerceAtLeast(1)).count { idx ->
                        val ov = translatedOverlaysByPage[idx]
                        ov != null && ov.isComplete
                    }
                }
                PdfTranslateFloatingBar(
                    sourceLangTag = translateSourceLang,
                    targetLangTag = translateTargetLang,
                    showTranslated = showTranslatedOverlay,
                    status = translateStatus,
                    translatedPagesCount = completePagesCount,
                    totalPages = totalPages.coerceAtLeast(1),
                    onOpenSourcePicker = { showSourceLangPicker = true },
                    onOpenTargetPicker = { showTargetLangPicker = true },
                    onSwapLanguages = {
                        val effectiveSource = if (translateSourceLang == TranslateLanguageInfo.AUTO_TAG) {
                            (translateStatus as? TranslationUiStatus.Ready)?.sourceLangTag
                                ?: translatedOverlaysByPage[currentPage - 1]?.sourceLangTag
                                ?: "en"
                        } else {
                            translateSourceLang
                        }
                        if (effectiveSource != translateTargetLang) {
                            val newSource = translateTargetLang
                            val newTarget = effectiveSource
                            translateSourceLang = newSource
                            translateTargetLang = newTarget
                            translatedOverlaysByPage = emptyMap()
                            showTranslatedOverlay = true
                        }
                    },
                    onToggleShowTranslated = { showTranslatedOverlay = !showTranslatedOverlay },
                    onRetry = {
                        // Retry only missing/incomplete pages (or restart if none succeeded)
                        val keepComplete = translatedOverlaysByPage.filterValues { it.isComplete }
                        translatedOverlaysByPage = keepComplete
                        translateRetryTrigger++
                    },
                    onClose = {
                        isTranslateActive = false
                        translateStatus = TranslationUiStatus.Idle
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // Multilingual Search Results List & Snippet Overlay
            if (isSearchActive) {
                val crossScriptSummary = remember(searchMatches) {
                    val hindiHits = searchMatches
                        .filter { it.matchKind == com.example.pdf.text.SearchMatchKind.HINDI_UNICODE && it.matchedText.isNotBlank() }
                    val krutiHits = searchMatches
                        .filter { it.matchKind == com.example.pdf.text.SearchMatchKind.KRUTI_DEV && it.matchedText.isNotBlank() }
                    if (hindiHits.isEmpty() && krutiHits.isEmpty()) {
                        null
                    } else {
                        val label = when {
                            hindiHits.isNotEmpty() && krutiHits.isNotEmpty() -> "Matched in Hindi & Kruti Dev:"
                            hindiHits.isNotEmpty() -> "Matched in Hindi:"
                            else -> "Matched in Kruti Dev:"
                        }
                        val terms = (hindiHits + krutiHits)
                            .map { it.matchedText }
                            .distinct()
                            .take(3)
                            .joinToString(", ")
                        label to terms
                    }
                }
                Column(
                    modifier = Modifier.align(Alignment.TopCenter),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (crossScriptSummary != null) {
                        Surface(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            shadowElevation = 2.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = crossScriptSummary.first,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                                Text(
                                    text = crossScriptSummary.second,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    PdfSearchResultsListOverlay(
                        query = searchQuery,
                        matches = searchMatches,
                        currentMatchIndex = currentMatchIndex,
                        isExtractingText = isIndexingPdfText,
                        hasAnyExtractedText = allPdfTextMap.values.any { it.isNotBlank() },
                        onSelectMatch = { idx ->
                            val match = searchMatches.getOrNull(idx) ?: return@PdfSearchResultsListOverlay
                            currentMatchIndex = idx
                            jumpToMatch(match)
                        }
                    )

                    if (isRunningOcr) {
                        Surface(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 3.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = ocrProgress?.let {
                                        "${it.currentPhase} (${it.currentPage}/${it.totalPages})"
                                    } ?: "Running OCR…",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    } else if (!isIndexingPdfText && allPdfTextMap.values.none { it.isNotBlank() }) {
                        Surface(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shadowElevation = 3.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Scanned PDF detected — enable search?",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { runDocumentOcr(false) },
                                    modifier = Modifier.testTag("viewer_enable_ocr_button")
                                ) {
                                    Text("Run OCR", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Saved Page Bookmarks Sheet
    PdfBookmarksSheet(
        visible = showBookmarksSheet,
        documentTitle = entity.title,
        currentPage = currentPage,
        bookmarks = currentBookmarks,
        onSaveOrUpdateBookmark = { page, title ->
            viewModel.saveOrUpdateBookmark(entity.path, page, title)
        },
        onDeleteBookmark = { page ->
            viewModel.removeBookmark(entity.path, page)
        },
        onJumpToPage = { page ->
            targetPageToJump = page
            targetPageScrollFractionY = null
            targetPageJumpTrigger++
            currentPage = page
        },
        onDismiss = { showBookmarksSheet = false }
    )

    // Go to Page Dialog
    if (showGoToPageDialog) {
        var inputPageText by remember { mutableStateOf(currentPage.toString()) }
        var sliderValue by remember { mutableFloatStateOf(currentPage.toFloat()) }

        AlertDialog(
            onDismissRequest = { showGoToPageDialog = false },
            title = {
                Text(
                    text = "Go to Page",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "Total Pages: $totalPages (Current: $currentPage)",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = inputPageText,
                        onValueChange = { newVal ->
                            val filtered = newVal.filter { it.isDigit() }
                            inputPageText = filtered
                            val parsed = filtered.toIntOrNull()
                            if (parsed != null && parsed in 1..totalPages) {
                                sliderValue = parsed.toFloat()
                            }
                        },
                        label = { Text("Page Number (1 - $totalPages)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (totalPages > 1) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Or drag slider to jump:",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Slider(
                            value = sliderValue,
                            onValueChange = {
                                sliderValue = it
                                inputPageText = it.toInt().toString()
                            },
                            valueRange = 1f..totalPages.toFloat(),
                            steps = if (totalPages > 2) totalPages - 2 else 0,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = inputPageText.toIntOrNull() ?: sliderValue.toInt()
                        val clamped = target.coerceIn(1, totalPages)
                        targetPageToJump = clamped
                        targetPageScrollFractionY = null
                        targetPageJumpTrigger++
                        showGoToPageDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Jump to Page")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoToPageDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Theme Dialog
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Reading Theme", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    ReaderThemeMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (mode == readerTheme) BrandPrimary.copy(alpha = 0.1f) else Color.Transparent)
                                .padding(8.dp)
                        ) {
                            RadioButton(
                                selected = (mode == readerTheme),
                                onClick = { readerTheme = mode }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(mode.title, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showThemeDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Apply")
                }
            }
        )
    }

    // Compress Dialog
    if (showCompressDialog) {
        var selectedLevel by remember { mutableStateOf(PdfToolsHelper.CompressionLevel.MEDIUM) }
        AlertDialog(
            onDismissRequest = { showCompressDialog = false },
            title = { Text("Compress PDF", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Select compression level:", fontSize = 13.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(8.dp))
                    PdfToolsHelper.CompressionLevel.entries.forEach { level ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(
                                selected = (level == selectedLevel),
                                onClick = { selectedLevel = level }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(level.label, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompressDialog = false
                        viewModel.executeCompressPdf(file, selectedLevel) {
                            AdMobManager.showTaskCompletionInterstitial(activity) {}
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Compress Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompressDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showPdfToWordDialog) {
        val activeSource = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
        PdfToWordDialog(
            sourceFile = activeSource,
            displayName = entity.title,
            onDismiss = { showPdfToWordDialog = false },
            onConfirmConvert = { options ->
                showPdfToWordDialog = false
                viewModel.executePdfToWord(
                    context = context,
                    sourceFile = activeSource,
                    options = options
                ) { result ->
                    AppAnalytics.logToolCompleted(context, "pdf_to_word", success = result != null)
                    if (result != null) {
                        wordConversionResult = result
                        if (activity != null) {
                            AdMobManager.showTaskCompletionInterstitial(activity) {}
                        }
                    }
                }
            }
        )
    }

    wordConversionResult?.let { result ->
        PdfToWordCompletedDialog(
            result = result,
            onOpenFile = { created ->
                wordConversionResult = null
                onOpenDocumentFile(created)
            },
            onShareFile = { created ->
                wordConversionResult = null
                shareGeneratedDocx(context, created)
            },
            onDismiss = { wordConversionResult = null }
        )
    }

    if (isConvertingToWord && wordProgressMessage.isNotBlank()) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Converting PDF to Word", fontWeight = FontWeight.Bold) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), color = BrandPrimary)
                    Text(wordProgressMessage, fontSize = 13.sp)
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPdfToWord() }) {
                    Text("Cancel", color = BrandCrimson)
                }
            }
        )
    }

    if (showDetailsDialog) {
        DocumentDetailsDialog(
            entity = entity,
            overridePageCount = totalPages.takeIf { it > 0 },
            onDismiss = { showDetailsDialog = false }
        )
    }

    if (showDeleteConfirmDialog) {
        DeleteOptionsDialog(
            itemNames = listOf(entity.title),
            onMoveToRecycleBin = {
                showDeleteConfirmDialog = false
                onBack()
                viewModel.deletePdf(entity)
            },
            onDeletePermanently = {
                showDeleteConfirmDialog = false
                onBack()
                viewModel.permanentlyDeletePdf(entity)
            },
            onDismiss = { showDeleteConfirmDialog = false }
        )
    }

    // Long-Press / Extract Text Action Sheet (Copy, Paste Pad, Bookmark, Search, Edit, Print, Share)
    if (showExtractDialog && extractedTextContent != null) {
        val content = extractedTextContent!!
        val allPagesText = remember(allPdfTextMap) {
            allPdfTextMap.entries
                .sortedBy { it.key }
                .joinToString("\n\n") { it.value }
                .trim()
        }

        DocumentLongPressSheet(
            title = "Page ${content.pageNumber} of $totalPages",
            subtitle = "${content.wordCount} words • ${content.characterCount} chars",
            previewText = content.text,
            isKrutiDevContent = content.isLegacyKrutiDev,
            emptyPreviewMessage = "No extractable text found on this page (may be a scanned image).",
            primaryActions = listOf(
                LongPressActionItem(
                    id = "copy_pdf_page",
                    label = "Copy Page Text",
                    subtitle = "Page ${content.pageNumber}",
                    icon = Icons.Default.ContentCopy,
                    tint = BrandPrimary,
                    enabled = content.text.isNotBlank(),
                    testTag = "pdf_long_press_copy_page"
                ) {
                    copyToClipboard(context, "Page ${content.pageNumber}", content.text)
                    showExtractDialog = false
                },
                LongPressActionItem(
                    id = "copy_pdf_all",
                    label = "Copy Full PDF",
                    subtitle = "$totalPages pages",
                    icon = Icons.Default.SelectAll,
                    tint = Color(0xFF0284C7),
                    enabled = allPagesText.isNotBlank(),
                    testTag = "pdf_long_press_copy_all"
                ) {
                    copyToClipboard(context, entity.title, allPagesText)
                    showExtractDialog = false
                }
            ),
            otherActions = listOf(
                LongPressActionItem(
                    id = "pdf_bookmark_page",
                    label = if (isBookmarked) "Remove Bookmark" else "Bookmark Page",
                    subtitle = "Page $currentPage",
                    icon = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    tint = BrandCrimson,
                    testTag = "pdf_long_press_bookmark"
                ) {
                    viewModel.toggleCurrentBookmark(entity.path, content.pageNumber, "Page ${content.pageNumber}")
                    showExtractDialog = false
                },
                LongPressActionItem(
                    id = "pdf_view_bookmarks",
                    label = "Bookmarks (${currentBookmarks.size})",
                    subtitle = "Saved pages",
                    icon = Icons.Default.Bookmarks,
                    tint = BrandPrimary,
                    testTag = "pdf_long_press_view_bookmarks"
                ) {
                    showExtractDialog = false
                    showBookmarksSheet = true
                },
                LongPressActionItem(
                    id = "pdf_search",
                    label = "Search in PDF",
                    subtitle = "Any language",
                    icon = Icons.Default.Search,
                    tint = BrandPrimary,
                    testTag = "pdf_long_press_search"
                ) {
                    isSearchActive = true
                    showExtractDialog = false
                },
                LongPressActionItem(
                    id = "pdf_annotate_edit",
                    label = "Edit & Annotate",
                    subtitle = "Paste / draw / sign",
                    icon = Icons.Default.Edit,
                    tint = Color(0xFF7C3AED),
                    testTag = "pdf_long_press_edit"
                ) {
                    showExtractDialog = false
                    onNavigateToEdit(entity)
                },
                LongPressActionItem(
                    id = "pdf_share_text",
                    label = "Share Text",
                    subtitle = "Send page text",
                    icon = Icons.Default.Share,
                    tint = Color(0xFFEA580C),
                    enabled = content.text.isNotBlank(),
                    testTag = "pdf_long_press_share_text"
                ) {
                    sharePlainText(context, "Page ${content.pageNumber} from ${entity.title}", content.text)
                    showExtractDialog = false
                },
                LongPressActionItem(
                    id = "pdf_print",
                    label = "Print PDF",
                    subtitle = "Printer / Save",
                    icon = Icons.Default.Print,
                    tint = BrandPrimary,
                    testTag = "pdf_long_press_print"
                ) {
                    showExtractDialog = false
                    PdfPrintHelper.printPdf(context, file, entity.uriString, entity.title)
                }
            ),
            onPasteAndSearch = { query ->
                isSearchActive = true
                searchQuery = query
            },
            onDismiss = { showExtractDialog = false }
        )
    }

    if (showSourceLangPicker) {
        TranslateLanguagePickerDialog(
            title = "Translate From",
            includeAutoDetect = true,
            selectedTag = translateSourceLang,
            onSelect = { lang ->
                showSourceLangPicker = false
                if (lang.tag != translateSourceLang) {
                    translateSourceLang = lang.tag
                    translatedOverlaysByPage = emptyMap()
                    showTranslatedOverlay = true
                }
            },
            onDismiss = { showSourceLangPicker = false }
        )
    }

    if (showTargetLangPicker) {
        TranslateLanguagePickerDialog(
            title = "Translate To",
            includeAutoDetect = false,
            selectedTag = translateTargetLang,
            onSelect = { lang ->
                showTargetLangPicker = false
                if (lang.tag != translateTargetLang) {
                    translateTargetLang = lang.tag
                    translatedOverlaysByPage = emptyMap()
                    showTranslatedOverlay = true
                }
            },
            onDismiss = { showTargetLangPicker = false }
        )
    }

    if (showFormFillDialog) {
        val activeFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
        com.example.ui.components.PdfFormFillDialog(
            file = activeFile,
            onFormSaved = { outFile ->
                showFormFillDialog = false
                viewModel.registerCreatedDocument(outFile, "Filled Form")
            },
            onOpenManualEdit = { onNavigateToEdit(entity) },
            onDismiss = { showFormFillDialog = false }
        )
    }

    if (showVerificationDialog) {
        val activeFile = unlockedFileForText?.takeIf { it.exists() && it.canRead() } ?: file
        com.example.ui.components.PdfVerificationDialog(
            file = activeFile,
            onDismiss = { showVerificationDialog = false }
        )
    }
}

private fun sharePdf(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Document"))
    } catch (e: Exception) {
        Toast.makeText(context, "Error sharing file: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

private fun openPdfInExternalApp(context: Context, file: File, uriString: String?) {
    try {
        val uri = if (file.exists() && file.canRead()) {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        } else if (!uriString.isNullOrBlank()) {
            android.net.Uri.parse(uriString)
        } else {
            Toast.makeText(context, "File not accessible", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF with"))
    } catch (e: Exception) {
        Toast.makeText(context, "No external PDF app found: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
