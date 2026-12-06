package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BookmarkEntity
import com.example.data.local.PdfEntity
import com.example.pdf.text.DocumentSearchUtils
import com.example.pdf.text.TextSearchMatch
import com.example.reader.DocumentTranslator
import com.example.reader.TtsUiState
import com.example.ui.theme.AppFonts
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TtsFloatingMiniPlayer(
    ttsState: TtsUiState,
    onCycleRate: () -> Unit,
    onStop: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = ttsState.isSpeaking || ttsState.isInitializing && ttsState.statusLabel.isNotBlank() || !ttsState.errorMessage.isNullOrBlank()
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("tts_mini_player"),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF0F172A).copy(alpha = 0.95f),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, Color(0xFF334155))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (ttsState.errorMessage != null && !ttsState.isSpeaking) BrandCrimson.copy(alpha = 0.2f) else BrandPrimary.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = "Text to Speech",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val headline = when {
                        ttsState.isSpeaking && ttsState.totalChunks > 1 ->
                            "${ttsState.statusLabel.ifBlank { "Reading Aloud" }} • ${ttsState.currentChunk}/${ttsState.totalChunks}"
                        ttsState.isSpeaking ->
                            ttsState.statusLabel.ifBlank { "Reading Aloud (${ttsState.currentLocale.language.uppercase()})" }
                        ttsState.isInitializing ->
                            ttsState.statusLabel.ifBlank { "Starting speech engine..." }
                        else -> "Speech Engine"
                    }
                    Text(
                        text = headline,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = ttsState.errorMessage ?: "Voice: ${ttsState.currentLocale.displayLanguage}"
                    Text(
                        text = sub,
                        color = if (ttsState.errorMessage != null) Color(0xFFFCA5A5) else Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF1E293B),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCycleRate() }
                        .testTag("tts_speed_button")
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.2g", ttsState.speechRate)}x",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = {
                        if (ttsState.isSpeaking || ttsState.isInitializing) {
                            onStop()
                        } else {
                            onDismissError()
                        }
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("tts_stop_button")
                ) {
                    Icon(
                        imageVector = if (ttsState.isSpeaking || ttsState.isInitializing) Icons.Default.Stop else Icons.Default.Close,
                        contentDescription = "Stop Reading",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TranslationOverlayCard(
    visible: Boolean,
    sourceLanguageCode: String,
    targetLanguageCode: String,
    detectedSourceCode: String?,
    sourceText: String,
    translatedText: String,
    statusMessage: String,
    isTranslating: Boolean,
    errorMessage: String?,
    pageLabel: String,
    onSelectSourceLanguage: (String) -> Unit,
    onSelectTargetLanguage: (String) -> Unit,
    onSwapLanguages: () -> Unit,
    onTranslatePage: () -> Unit,
    onTranslateCustomText: (String) -> Unit,
    onSpeakTranslation: (String, String) -> Unit,
    onCopyTranslation: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    var isMinimized by remember { mutableStateOf(false) }
    var showSourceMenu by remember { mutableStateOf(false) }
    var showTargetMenu by remember { mutableStateOf(false) }
    var showCustomInput by remember { mutableStateOf(false) }
    var customInputText by remember(sourceText) { mutableStateOf(sourceText) }

    val targetFontFamily = when (targetLanguageCode.lowercase()) {
        "hi", "mr" -> AppFonts.SupportedFont.HINDI_NOTO.fontFamily
        else -> AppFonts.SupportedFont.ENGLISH_OPEN_SANS.fontFamily
    }

    Surface(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("translation_overlay"),
        shape = RoundedCornerShape(18.dp),
        color = WhiteMixSurface.copy(alpha = 0.98f),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(BrandPrimaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Translate,
                            contentDescription = "Translation Overlay",
                            tint = BrandPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Translate Overlay • $pageLabel",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = when {
                            isTranslating && statusMessage.isNotBlank() -> statusMessage
                            detectedSourceCode != null ->
                                "Detected: ${DocumentTranslator.displayNameForCode(detectedSourceCode)} → ${DocumentTranslator.displayNameForCode(targetLanguageCode)}"
                            else -> "ML Kit On-Device Translator"
                        }
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = BrandPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { isMinimized = !isMinimized },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isMinimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = if (isMinimized) "Expand Overlay" else "Minimize Overlay",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("translation_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Translation Overlay",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!isMinimized) {
                Spacer(modifier = Modifier.height(8.dp))

                // Language Selection Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Source Dropdown
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = WhiteMixCard,
                            border = BorderStroke(1.dp, WhiteMixBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showSourceMenu = true }
                                .testTag("translation_source_dropdown")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = DocumentTranslator.displayNameForCode(sourceLanguageCode),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextSecondary)
                            }
                        }

                        DropdownMenu(
                            expanded = showSourceMenu,
                            onDismissRequest = { showSourceMenu = false }
                        ) {
                            DocumentTranslator.sourceLanguageOptions.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text("${opt.displayName} (${opt.nativeLabel})", fontSize = 13.sp) },
                                    onClick = {
                                        showSourceMenu = false
                                        onSelectSourceLanguage(opt.code)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onSwapLanguages,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("translation_swap_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = "Swap Languages",
                            tint = BrandPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Target Dropdown
                    Box(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BrandPrimaryContainer.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showTargetMenu = true }
                                .testTag("translation_target_dropdown")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = DocumentTranslator.displayNameForCode(targetLanguageCode),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp), tint = BrandPrimary)
                            }
                        }

                        DropdownMenu(
                            expanded = showTargetMenu,
                            onDismissRequest = { showTargetMenu = false }
                        ) {
                            DocumentTranslator.supportedLanguages.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text("${opt.displayName} (${opt.nativeLabel})", fontSize = 13.sp) },
                                    onClick = {
                                        showTargetMenu = false
                                        onSelectTargetLanguage(opt.code)
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (showCustomInput) {
                    OutlinedTextField(
                        value = customInputText,
                        onValueChange = { customInputText = it },
                        label = { Text("Enter or paste text to translate", fontSize = 11.5.sp) },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showCustomInput = false }) {
                            Text("Cancel", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                showCustomInput = false
                                onTranslateCustomText(customInputText)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                        ) {
                            Text("Translate Text", fontSize = 12.sp)
                        }
                    }
                }

                // Translation Result Surface
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp, max = 220.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = WhiteMixCard,
                    border = BorderStroke(1.dp, WhiteMixBorder)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        when {
                            isTranslating -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.align(Alignment.CenterStart)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = BrandPrimary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = statusMessage.ifBlank { "Preparing translation..." },
                                        fontSize = 12.5.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            !errorMessage.isNullOrBlank() -> {
                                Column {
                                    Text(
                                        text = errorMessage,
                                        fontSize = 12.5.sp,
                                        color = BrandCrimson
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    TextButton(onClick = onTranslatePage) {
                                        Text("Retry Translation", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            translatedText.isNotBlank() -> {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    Text(
                                        text = translatedText,
                                        fontFamily = targetFontFamily,
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        color = TextPrimary
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = "No extractable text found on this section (e.g. scanned image). Tap Edit Text below to paste text, or turn to a text page and tap Refresh.",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Overlay Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = onTranslatePage,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Page", fontSize = 11.5.sp)
                        }
                        OutlinedButton(
                            onClick = { showCustomInput = !showCustomInput },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", fontSize = 11.5.sp)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                if (translatedText.isNotBlank()) {
                                    onSpeakTranslation(translatedText, targetLanguageCode)
                                }
                            },
                            enabled = translatedText.isNotBlank(),
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("translation_listen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Listen Translated Text",
                                tint = if (translatedText.isNotBlank()) Color(0xFF16A34A) else TextTertiary,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (translatedText.isNotBlank()) {
                                    onCopyTranslation(translatedText)
                                }
                            },
                            enabled = translatedText.isNotBlank(),
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("translation_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Translated Text",
                                tint = if (translatedText.isNotBlank()) BrandPrimary else TextTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PdfSearchResultsListOverlay(
    query: String,
    matches: List<TextSearchMatch>,
    currentMatchIndex: Int,
    isExtractingText: Boolean,
    hasAnyExtractedText: Boolean,
    onSelectMatch: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!DocumentSearchUtils.isSearchableQuery(query) && !isExtractingText) return

    var isExpanded by remember(query) { mutableStateOf(matches.size > 1) }

    Surface(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("pdf_search_results_overlay"),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.96f),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            when {
                isExtractingText -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF38BDF8)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Indexing document text for search...",
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }
                }
                matches.isEmpty() -> {
                    Text(
                        text = if (!hasAnyExtractedText) {
                            "No searchable text layer found (this may be a scanned image PDF)."
                        } else {
                            "No matches found for \"${query.trim()}\""
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp
                    )
                }
                else -> {
                    val current = matches.getOrNull(currentMatchIndex)
                    val uniquePageCount = remember(matches) { matches.map { it.pageNumber }.distinct().size }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { isExpanded = !isExpanded }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (current != null) {
                            Text(
                                text = "Page ${current.pageNumber}:",
                                color = Color(0xFF38BDF8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = current.matchSnippet,
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${currentMatchIndex + 1}/${matches.size} (${uniquePageCount}p)",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Search Matches List",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isExpanded) {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = Color(0xFF334155))
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(matches.take(80)) { match ->
                                val idx = matches.indexOf(match)
                                val isActive = idx == currentMatchIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isActive) Color(0xFF1E3A8A).copy(alpha = 0.65f) else Color.Transparent)
                                        .clickable {
                                            onSelectMatch(idx)
                                            isExpanded = false
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF1E293B)
                                    ) {
                                        Text(
                                            text = "P${match.pageNumber}",
                                            color = Color(0xFF38BDF8),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = match.matchSnippet,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 11.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfBookmarksSheet(
    visible: Boolean,
    documentTitle: String,
    currentPage: Int,
    bookmarks: List<BookmarkEntity>,
    onSaveOrUpdateBookmark: (Int, String) -> Unit,
    onDeleteBookmark: (Int) -> Unit,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterQuery by remember { mutableStateOf("") }
    var editingPage by remember { mutableStateOf<Int?>(null) }
    var editingTitle by remember { mutableStateOf("") }

    val currentBookmark = remember(bookmarks, currentPage) {
        bookmarks.firstOrNull { it.pageNumber == currentPage }
    }

    val filteredBookmarks = remember(bookmarks, filterQuery) {
        if (filterQuery.isBlank()) {
            bookmarks
        } else {
            bookmarks.filter { bm ->
                DocumentSearchUtils.containsMultilingual(bm.title, filterQuery) ||
                    "page ${bm.pageNumber}".contains(filterQuery.trim(), ignoreCase = true) ||
                    bm.pageNumber.toString().contains(filterQuery.trim())
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WhiteMixSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("pdf_bookmarks_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Saved Bookmarks (${bookmarks.size})",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = documentTitle,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        editingPage = currentPage
                        editingTitle = currentBookmark?.title ?: "Page $currentPage"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("bookmark_add_current_page_button")
                ) {
                    Icon(
                        imageVector = if (currentBookmark != null) Icons.Default.Edit else Icons.Default.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (currentBookmark != null) "Edit P$currentPage" else "Save P$currentPage",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (bookmarks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Search saved pages or notes...", fontSize = 12.5.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (filteredBookmarks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = WhiteMixCard,
                    border = BorderStroke(1.dp, WhiteMixBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = BrandPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (bookmarks.isEmpty()) {
                                "No pages bookmarked yet"
                            } else {
                                "No matching bookmarks found"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap the Bookmark icon on any page or press Save P$currentPage above to jump back quickly later.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredBookmarks, key = { "${it.pdfPath}_${it.pageNumber}" }) { bm ->
                        val isCurrent = bm.pageNumber == currentPage
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrent) BrandPrimaryContainer.copy(alpha = 0.55f) else WhiteMixCard,
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) BrandPrimary.copy(alpha = 0.5f) else WhiteMixBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onJumpToPage(bm.pageNumber)
                                    onDismiss()
                                }
                                .testTag("bookmark_item_page_${bm.pageNumber}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BrandPrimary
                                ) {
                                    Text(
                                        text = "P${bm.pageNumber}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.title,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Saved ${formatBookmarkDate(bm.timestamp)}",
                                        fontSize = 11.sp,
                                        color = TextTertiary
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        editingPage = bm.pageNumber
                                        editingTitle = bm.title
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Bookmark Note",
                                        tint = BrandPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onDeleteBookmark(bm.pageNumber) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete Bookmark",
                                        tint = BrandCrimson,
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

    val targetEditPage = editingPage
    if (targetEditPage != null) {
        AlertDialog(
            onDismissRequest = { editingPage = null },
            title = { Text("Bookmark Page $targetEditPage", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = editingTitle,
                    onValueChange = { editingTitle = it },
                    label = { Text("Bookmark label / note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveOrUpdateBookmark(targetEditPage, editingTitle.ifBlank { "Page $targetEditPage" })
                        editingPage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPage = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun AllSavedBookmarksDialog(
    visible: Boolean,
    bookmarks: List<BookmarkEntity>,
    allDocuments: List<PdfEntity>,
    onOpenBookmark: (PdfEntity, Int) -> Unit,
    onDeleteBookmark: (String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    var query by remember { mutableStateOf("") }
    val docsByPath = remember(allDocuments) { allDocuments.associateBy { it.path } }

    val resolvedItems = remember(bookmarks, docsByPath, query) {
        bookmarks.mapNotNull { bm ->
            val doc = docsByPath[bm.pdfPath] ?: return@mapNotNull null
            bm to doc
        }.filter { (bm, doc) ->
            if (query.isBlank()) {
                true
            } else {
                DocumentSearchUtils.containsMultilingual(doc.title, query) ||
                    DocumentSearchUtils.containsMultilingual(bm.title, query) ||
                    bm.pageNumber.toString().contains(query.trim())
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("library_bookmarks_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = null,
                tint = BrandCrimson,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Saved PDF Bookmarks (${resolvedItems.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (bookmarks.isNotEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search PDF or bookmark note...", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (resolvedItems.isEmpty()) {
                    Text(
                        text = "No bookmarked PDF pages saved yet. Open any PDF and tap the Bookmark icon to save a page.",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(resolvedItems, key = { "${it.first.pdfPath}_${it.first.pageNumber}" }) { (bm, doc) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = WhiteMixCard,
                                border = BorderStroke(1.dp, WhiteMixBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onOpenBookmark(doc, bm.pageNumber)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BrandPrimaryContainer
                                    ) {
                                        Text(
                                            text = "P${bm.pageNumber}",
                                            color = BrandPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.title,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = bm.title,
                                            fontSize = 11.5.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteBookmark(bm.pdfPath, bm.pageNumber) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete Bookmark",
                                            tint = BrandCrimson,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun formatBookmarkDate(timestamp: Long): String {
    return try {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(timestamp))
    } catch (_: Exception) {
        ""
    }
}
