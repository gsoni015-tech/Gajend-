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
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeUp
import com.example.pdf.text.PageTextContent
import com.example.pdf.text.PdfTextExtractor
import com.example.pdf.text.TextSearchMatch
import com.example.reader.TextToSpeechHelper
import com.example.ui.components.DocumentLongPressSheet
import com.example.ui.components.LongPressActionItem
import com.example.ui.components.copyToClipboard
import com.example.ui.components.readFromClipboard
import com.example.ui.components.sharePlainText
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.DisposableEffect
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
import com.example.pdf.PdfPrintHelper
import com.example.pdf.PdfToolsHelper
import com.example.pdf.text.DocumentSearchUtils
import com.example.reader.DocumentTranslator
import com.example.ui.components.ComposePdfViewer
import com.example.ui.components.PdfBookmarksSheet
import com.example.ui.components.PdfSearchResultsListOverlay
import com.example.ui.components.PdfViewerScrollMode
import com.example.ui.components.TranslationOverlayCard
import com.example.ui.components.TtsFloatingMiniPlayer
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import com.example.ui.viewmodel.ReaderThemeMode
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.Job
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    entity: PdfEntity,
    viewModel: PdfViewModel,
    onBack: () -> Unit,
    onNavigateToEdit: (PdfEntity) -> Unit,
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
    var currentPage by remember(entity.path) { mutableIntStateOf(initialPage.coerceAtLeast(1)) }
    var totalPages by remember(entity.path) { mutableIntStateOf(1) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var targetPageToJump by remember(entity.path) {
        mutableStateOf<Int?>(if (initialPage > 1) initialPage else null)
    }

    val coroutineScope = rememberCoroutineScope()
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var allPdfTextMap by remember(entity.path) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var isIndexingPdfText by remember(entity.path) { mutableStateOf(false) }
    var searchMatches by remember { mutableStateOf<List<TextSearchMatch>>(emptyList()) }
    var currentMatchIndex by remember { mutableIntStateOf(0) }

    // Text Extraction, Native TTS & ML Kit Translation State
    val haptic = LocalHapticFeedback.current
    val ttsHelper = remember { TextToSpeechHelper(context) }
    val ttsState by ttsHelper.state.collectAsState()
    val isTtsActive = ttsState.isSpeaking
    DisposableEffect(Unit) {
        onDispose { ttsHelper.shutdown() }
    }

    var showExtractDialog by remember { mutableStateOf(false) }
    var extractedTextContent by remember { mutableStateOf<PageTextContent?>(null) }
    var isExtractingPage by remember { mutableStateOf(false) }

    var showTranslationOverlay by remember { mutableStateOf(false) }
    var translateSourceLang by remember { mutableStateOf(DocumentTranslator.AUTO_DETECT_CODE) }
    var translateTargetLang by remember { mutableStateOf(TranslateLanguage.HINDI) }
    var translateDetectedSource by remember { mutableStateOf<String?>(null) }
    var translateSourceText by remember { mutableStateOf("") }
    var translatedText by remember { mutableStateOf("") }
    var translateStatusMsg by remember { mutableStateOf("") }
    var translateErrorMsg by remember { mutableStateOf<String?>(null) }
    var isTranslating by remember { mutableStateOf(false) }
    var translateJob by remember { mutableStateOf<Job?>(null) }

    var showBookmarksSheet by remember { mutableStateOf(false) }

    LaunchedEffect(file.absolutePath, isSearchActive, showExtractDialog, showTranslationOverlay) {
        if ((isSearchActive || showExtractDialog || showTranslationOverlay) && allPdfTextMap.isEmpty()) {
            isIndexingPdfText = true
            try {
                allPdfTextMap = PdfTextExtractor.extractAllText(file, context, entity.uriString)
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isIndexingPdfText = false
            }
        }
    }

    LaunchedEffect(searchQuery, allPdfTextMap) {
        if (DocumentSearchUtils.isSearchableQuery(searchQuery)) {
            val matches = PdfTextExtractor.search(allPdfTextMap, searchQuery, totalPages)
            searchMatches = matches
            currentMatchIndex = 0
            if (matches.isNotEmpty()) {
                targetPageToJump = matches[0].pageNumber
                currentPage = matches[0].pageNumber
            }
        } else {
            searchMatches = emptyList()
            currentMatchIndex = 0
        }
    }

    val startReadCurrentPageAloud: (Int) -> Unit = { pageNum ->
        if (isTtsActive) {
            ttsHelper.stop()
        } else {
            coroutineScope.launch {
                val pageContent = PdfTextExtractor.extractPageText(
                    file = file,
                    pageIndex = pageNum - 1,
                    totalPages = totalPages,
                    context = context,
                    uriString = entity.uriString
                )
                val fullText = if (pageContent.text.isNotBlank()) {
                    pageContent.text
                } else {
                    allPdfTextMap.ifEmpty {
                        PdfTextExtractor.extractAllText(file, context, entity.uriString).also {
                            allPdfTextMap = it
                        }
                    }.entries.sortedBy { it.key }.joinToString("\n\n") { it.value }
                }
                if (fullText.isBlank()) {
                    Toast.makeText(
                        context,
                        "No readable embedded text found on Page $pageNum (scanned PDF).",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val label = if (pageContent.text.isNotBlank()) "Page $pageNum" else entity.title
                    ttsHelper.speak(fullText, label = label)
                }
            }
        }
    }

    val runTranslationForText: (String, String, String) -> Unit = { rawInput, srcLang, dstLang ->
        translateJob?.cancel()
        translateJob = coroutineScope.launch {
            isTranslating = true
            translateErrorMsg = null
            translateStatusMsg = "Preparing translator..."
            try {
                val res = DocumentTranslator.translateText(
                    text = rawInput,
                    sourceLanguageCode = srcLang,
                    targetLanguageCode = dstLang,
                    onStatus = { status -> translateStatusMsg = status }
                )
                translatedText = res.translatedText
                translateDetectedSource = res.detectedSourceCode
            } catch (e: Exception) {
                translateErrorMsg = e.localizedMessage ?: "Translation failed. Check internet if model needs first-time download."
            } finally {
                isTranslating = false
            }
        }
    }

    val openTranslationForPage: (Int) -> Unit = { pageNum ->
        showTranslationOverlay = true
        coroutineScope.launch {
            val content = PdfTextExtractor.extractPageText(
                file = file,
                pageIndex = pageNum - 1,
                totalPages = totalPages,
                context = context,
                uriString = entity.uriString
            )
            translateSourceText = content.text
            if (content.text.isBlank()) {
                translatedText = ""
                translateDetectedSource = null
                translateErrorMsg = null
                isTranslating = false
            } else {
                runTranslationForText(content.text, translateSourceLang, translateTargetLang)
            }
        }
    }

    val openExtractTextDialog: (Int) -> Unit = { pageNumber ->
        coroutineScope.launch {
            isExtractingPage = true
            try {
                val content = PdfTextExtractor.extractPageText(
                    file = file,
                    pageIndex = pageNumber - 1,
                    totalPages = totalPages,
                    context = context,
                    uriString = entity.uriString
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
        if (showTranslationOverlay) {
            showTranslationOverlay = false
            translateJob?.cancel()
        } else if (showBookmarksSheet) {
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
                                placeholder = { Text("Search any language...", fontSize = 12.sp) },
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
                                Text(
                                    text = "${currentMatchIndex + 1}/${searchMatches.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )

                                IconButton(
                                    onClick = {
                                        if (searchMatches.isNotEmpty()) {
                                            currentMatchIndex = if (currentMatchIndex > 0) currentMatchIndex - 1 else searchMatches.size - 1
                                            val match = searchMatches[currentMatchIndex]
                                            targetPageToJump = match.pageNumber
                                            currentPage = match.pageNumber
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
                                        if (searchMatches.isNotEmpty()) {
                                            currentMatchIndex = (currentMatchIndex + 1) % searchMatches.size
                                            val match = searchMatches[currentMatchIndex]
                                            targetPageToJump = match.pageNumber
                                            currentPage = match.pageNumber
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

                        // Translate Overlay Button
                        IconButton(
                            onClick = {
                                if (showTranslationOverlay) {
                                    showTranslationOverlay = false
                                    translateJob?.cancel()
                                } else {
                                    openTranslationForPage(currentPage)
                                }
                            },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("viewer_translate_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = "Translate Page Overlay",
                                tint = if (showTranslationOverlay) BrandCrimson else BrandPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // Native Text-to-Speech Button
                        IconButton(
                            onClick = { startReadCurrentPageAloud(currentPage) },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("viewer_tts_button")
                        ) {
                            Icon(
                                imageVector = if (isTtsActive) Icons.Default.Stop else Icons.Default.VolumeUp,
                                contentDescription = if (isTtsActive) "Stop Reading" else "Read Aloud",
                                tint = if (isTtsActive) BrandCrimson else Color(0xFF16A34A),
                                modifier = Modifier.size(19.dp)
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
                scrollMode = PdfViewerScrollMode.CONTINUOUS_VERTICAL,
                readerTheme = readerTheme,
                targetPage = targetPageToJump,
                showThumbnailBottomSheet = showThumbnailBottomSheet,
                showThumbnailDrawer = showThumbnailDrawer,
                showThumbnailStrip = showThumbnailStrip,
                isPageLocked = false,
                onCloseThumbnailBottomSheet = { showThumbnailBottomSheet = false },
                onCloseThumbnailDrawer = { showThumbnailDrawer = false },
                onCloseThumbnailStrip = { showThumbnailStrip = false },
                onThumbnailPageSelected = { page ->
                    targetPageToJump = page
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
                }
            )

            // Multilingual Search Results List & Snippet Overlay
            if (isSearchActive) {
                PdfSearchResultsListOverlay(
                    query = searchQuery,
                    matches = searchMatches,
                    currentMatchIndex = currentMatchIndex,
                    isExtractingText = isIndexingPdfText,
                    hasAnyExtractedText = allPdfTextMap.values.any { it.isNotBlank() },
                    onSelectMatch = { idx ->
                        val match = searchMatches.getOrNull(idx) ?: return@PdfSearchResultsListOverlay
                        currentMatchIndex = idx
                        targetPageToJump = match.pageNumber
                        currentPage = match.pageNumber
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // ML Kit Live Translation Overlay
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
                pageLabel = "Page $currentPage",
                onSelectSourceLanguage = { newSrc ->
                    translateSourceLang = newSrc
                    if (translateSourceText.isNotBlank()) {
                        runTranslationForText(translateSourceText, newSrc, translateTargetLang)
                    }
                },
                onSelectTargetLanguage = { newTarget ->
                    translateTargetLang = newTarget
                    if (translateSourceText.isNotBlank()) {
                        runTranslationForText(translateSourceText, translateSourceLang, newTarget)
                    }
                },
                onSwapLanguages = {
                    val prevSource = if (translateSourceLang == DocumentTranslator.AUTO_DETECT_CODE) {
                        translateDetectedSource ?: TranslateLanguage.ENGLISH
                    } else {
                        translateSourceLang
                    }
                    val prevTarget = translateTargetLang
                    translateSourceLang = prevTarget
                    translateTargetLang = prevSource
                    val textToTranslate = translatedText.ifBlank { translateSourceText }
                    if (textToTranslate.isNotBlank()) {
                        translateSourceText = textToTranslate
                        runTranslationForText(textToTranslate, translateSourceLang, translateTargetLang)
                    }
                },
                onTranslatePage = { openTranslationForPage(currentPage) },
                onTranslateCustomText = { custom ->
                    translateSourceText = custom
                    if (custom.isNotBlank()) {
                        runTranslationForText(custom, translateSourceLang, translateTargetLang)
                    }
                },
                onSpeakTranslation = { textToSpeak, langCode ->
                    ttsHelper.speak(
                        text = textToSpeak,
                        preferredLocale = TextToSpeechHelper.localeForLanguageCode(langCode),
                        label = "Translated Page $currentPage"
                    )
                },
                onCopyTranslation = { textToCopy ->
                    copyToClipboard(context, "Translated Page $currentPage", textToCopy)
                },
                onDismiss = {
                    showTranslationOverlay = false
                    translateJob?.cancel()
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // Native Text-to-Speech Mini Player
            TtsFloatingMiniPlayer(
                ttsState = ttsState,
                onCycleRate = {
                    val nextRate = when {
                        ttsState.speechRate < 0.95f -> 1.0f
                        ttsState.speechRate < 1.20f -> 1.25f
                        ttsState.speechRate < 1.45f -> 1.5f
                        else -> 0.85f
                    }
                    ttsHelper.setSpeechRate(nextRate)
                },
                onStop = { ttsHelper.stop() },
                onDismissError = { ttsHelper.clearError() },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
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

    // Long-Press / Extract Text Action Sheet (Copy, Paste Pad, Read Aloud, Bookmark, Edit, Print, Share)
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
                    id = "pdf_tts",
                    label = if (isTtsActive) "Stop Reading" else "Read Page Aloud",
                    subtitle = if (isTtsActive) "Stop voice" else "Listen page",
                    icon = if (isTtsActive) Icons.Default.Stop else Icons.Default.VolumeUp,
                    tint = if (isTtsActive) BrandCrimson else Color(0xFF16A34A),
                    enabled = isTtsActive || content.text.isNotBlank(),
                    testTag = "pdf_long_press_tts"
                ) {
                    if (isTtsActive) {
                        ttsHelper.stop()
                    } else {
                        ttsHelper.speak(content.text, label = "Page ${content.pageNumber}")
                    }
                    showExtractDialog = false
                },
                LongPressActionItem(
                    id = "pdf_translate_overlay",
                    label = "Translate Overlay",
                    subtitle = "ML Kit translator",
                    icon = Icons.Default.Translate,
                    tint = Color(0xFF0284C7),
                    enabled = content.text.isNotBlank(),
                    testTag = "pdf_long_press_translate"
                ) {
                    showExtractDialog = false
                    translateSourceText = content.text
                    showTranslationOverlay = true
                    runTranslationForText(content.text, translateSourceLang, translateTargetLang)
                },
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
