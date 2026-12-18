package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixSurface
import com.example.util.KrutiDevConverter

object DocumentClipboardPadStore {
    var scratchpadText by mutableStateOf("")
}

fun copyToClipboard(
    context: Context,
    label: String,
    text: String,
    showToast: Boolean = true
): Boolean {
    if (text.isBlank()) {
        if (showToast) {
            Toast.makeText(context, "Nothing to copy", Toast.LENGTH_SHORT).show()
        }
        return false
    }
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        if (showToast) {
            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        }
        true
    } catch (e: Exception) {
        if (showToast) {
            Toast.makeText(context, "Unable to copy: ${e.message}", Toast.LENGTH_SHORT).show()
        }
        false
    }
}

fun readFromClipboard(context: Context): String? {
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        clip.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

fun sharePlainText(context: Context, subject: String, text: String) {
    if (text.isBlank()) {
        Toast.makeText(context, "No text available to share", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Text"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to share text: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

data class LongPressActionItem(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val icon: ImageVector,
    val tint: Color = BrandPrimary,
    val enabled: Boolean = true,
    val testTag: String = "long_press_action_$id",
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentLongPressSheet(
    title: String,
    subtitle: String? = null,
    previewText: String,
    previewFontFamily: FontFamily? = null,
    isKrutiDevContent: Boolean = false,
    emptyPreviewMessage: String = "No selectable text found here.",
    primaryActions: List<LongPressActionItem>,
    otherActions: List<LongPressActionItem>,
    onPasteAndSearch: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showClipboardPad by remember { mutableStateOf(false) }
    var clipboardSnapshot by remember(title, previewText) {
        mutableStateOf(readFromClipboard(context))
    }
    val effectiveIsKruti = remember(previewText, isKrutiDevContent) {
        previewText.isNotBlank() && (isKrutiDevContent || KrutiDevConverter.isLikelyKrutiDev(previewText))
    }
    val unicodePreviewText = remember(previewText, effectiveIsKruti) {
        if (effectiveIsKruti) KrutiDevConverter.krutiDevToUnicode(previewText) else null
    }
    var showUnicodePreview by remember(previewText, previewFontFamily, effectiveIsKruti) {
        mutableStateOf(effectiveIsKruti && previewFontFamily == null)
    }
    val activePreviewText = if (showUnicodePreview && !unicodePreviewText.isNullOrBlank()) {
        unicodePreviewText
    } else {
        previewText
    }
    val activePreviewFont = if (showUnicodePreview) null else previewFontFamily

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WhiteMixSurface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (showClipboardPad) {
                ClipboardPadView(
                    sourceText = activePreviewText,
                    fontFamily = activePreviewFont,
                    onBack = {
                        clipboardSnapshot = readFromClipboard(context)
                        showClipboardPad = false
                    },
                    onSearchInDocument = onPasteAndSearch?.let { searchCallback ->
                        { query ->
                            onDismiss()
                            searchCallback(query)
                        }
                    },
                    onCloseSheet = onDismiss
                )
            } else {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(BrandPrimary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Quick Actions",
                            tint = BrandPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Clipboard Pad Switch Chip
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                clipboardSnapshot = readFromClipboard(context)
                                if (DocumentClipboardPadStore.scratchpadText.isBlank() && !clipboardSnapshot.isNullOrBlank()) {
                                    DocumentClipboardPadStore.scratchpadText = clipboardSnapshot.orEmpty()
                                }
                                showClipboardPad = true
                            }
                            .testTag("long_press_open_paste_pad_chip"),
                        shape = RoundedCornerShape(10.dp),
                        color = BrandPrimary.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Open Paste Pad",
                                tint = BrandPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Paste Pad",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BrandPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Selectable Text Preview Box (allows partial drag selection + Copy)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 160.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, WhiteMixBorder)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        if (activePreviewText.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    text = activePreviewText,
                                    fontFamily = activePreviewFont ?: FontFamily.Default,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    color = TextPrimary
                                )
                            }
                        } else {
                            Text(
                                text = emptyPreviewMessage,
                                fontSize = 12.5.sp,
                                color = TextTertiary
                            )
                        }
                    }
                }

                if (activePreviewText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Touch & drag on text above to select & copy.",
                            fontSize = 10.5.sp,
                            color = TextTertiary,
                            modifier = Modifier.weight(1f)
                        )
                        if (!unicodePreviewText.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showUnicodePreview = !showUnicodePreview }
                                    .testTag("long_press_toggle_unicode_preview"),
                                shape = RoundedCornerShape(8.dp),
                                color = BrandPrimary.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = if (showUnicodePreview) "View Original" else "View Unicode Hindi",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BrandPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Section 1: Copy & Paste Actions
                Text(
                    text = "Copy & Paste",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))

                val combinedCopyPasteActions = remember(
                    primaryActions,
                    clipboardSnapshot,
                    activePreviewText,
                    unicodePreviewText,
                    onPasteAndSearch
                ) {
                    buildList {
                        addAll(primaryActions)
                        if (!unicodePreviewText.isNullOrBlank()) {
                            add(
                                LongPressActionItem(
                                    id = "copy_unicode_hindi",
                                    label = "Copy Hindi (Unicode)",
                                    subtitle = "Readable in WhatsApp / Notes",
                                    icon = Icons.Default.Translate,
                                    tint = Color(0xFF059669),
                                    testTag = "long_press_copy_unicode"
                                ) {
                                    copyToClipboard(context, "Hindi Text", unicodePreviewText)
                                    onDismiss()
                                }
                            )
                        }
                        if (activePreviewText.isNotBlank()) {
                            add(
                                LongPressActionItem(
                                    id = "add_to_pad",
                                    label = "Add to Paste Pad",
                                    subtitle = "Collect & combine snippets",
                                    icon = Icons.Default.Add,
                                    tint = Color(0xFF0F766E),
                                    testTag = "long_press_add_to_pad"
                                ) {
                                    val existing = DocumentClipboardPadStore.scratchpadText
                                    DocumentClipboardPadStore.scratchpadText = if (existing.isBlank()) {
                                        activePreviewText
                                    } else {
                                        "$existing\n$activePreviewText"
                                    }
                                    Toast.makeText(context, "Added to Paste Pad", Toast.LENGTH_SHORT).show()
                                    showClipboardPad = true
                                }
                            )
                        }
                        if (!clipboardSnapshot.isNullOrBlank() && onPasteAndSearch != null) {
                            val snippet = clipboardSnapshot!!.trim().replace("\n", " ").take(24)
                            add(
                                LongPressActionItem(
                                    id = "paste_and_search",
                                    label = "Paste & Search",
                                    subtitle = "\"$snippet\"",
                                    icon = Icons.Default.ContentPaste,
                                    tint = Color(0xFF7C3AED),
                                    testTag = "long_press_paste_and_search"
                                ) {
                                    val query = clipboardSnapshot!!.trim()
                                    onDismiss()
                                    onPasteAndSearch(query)
                                }
                            )
                        }
                    }
                }

                ActionGrid(actions = combinedCopyPasteActions)

                if (otherActions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = WhiteMixBorder, thickness = 0.7.dp)
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Other Options",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    ActionGrid(actions = otherActions)
                }
            }
        }
    }
}

@Composable
private fun ActionGrid(actions: List<LongPressActionItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    ActionCard(
                        item = item,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ActionCard(
    item: LongPressActionItem,
    modifier: Modifier = Modifier
) {
    val containerColor = if (item.enabled) item.tint.copy(alpha = 0.08f) else Color(0xFFF3F4F6)
    val borderColor = if (item.enabled) item.tint.copy(alpha = 0.22f) else WhiteMixBorder
    val contentTint = if (item.enabled) item.tint else TextTertiary

    Surface(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = item.enabled) { item.onClick() }
            .testTag(item.testTag),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = contentTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.enabled) TextPrimary else TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        fontSize = 10.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipboardPadView(
    sourceText: String,
    fontFamily: FontFamily?,
    onBack: () -> Unit,
    onSearchInDocument: ((String) -> Unit)?,
    onCloseSheet: () -> Unit
) {
    val context = LocalContext.current
    var padText by remember { mutableStateOf(DocumentClipboardPadStore.scratchpadText) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("paste_pad_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Actions",
                tint = TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Clipboard & Paste Pad",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Paste, combine snippets, edit & copy or search",
                fontSize = 11.sp,
                color = TextSecondary
            )
        }
        if (padText.isNotEmpty()) {
            TextButton(
                onClick = {
                    padText = ""
                    DocumentClipboardPadStore.scratchpadText = ""
                },
                modifier = Modifier.testTag("paste_pad_clear_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = "Clear Pad",
                    tint = BrandCrimson,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text("Clear", fontSize = 12.sp, color = BrandCrimson)
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
        value = padText,
        onValueChange = {
            padText = it
            DocumentClipboardPadStore.scratchpadText = it
        },
        placeholder = {
            Text(
                "Tap 'Paste Clipboard' below or type/paste notes here...",
                fontSize = 13.sp
            )
        },
        textStyle = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontSize = 13.5.sp,
            color = TextPrimary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 210.dp)
            .testTag("paste_pad_text_field"),
        shape = RoundedCornerShape(12.dp)
    )

    Spacer(modifier = Modifier.height(10.dp))

    // Paste & Append Buttons Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = {
                val clip = readFromClipboard(context)
                if (clip.isNullOrBlank()) {
                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                } else {
                    padText = if (padText.isBlank()) clip else "$padText\n$clip"
                    DocumentClipboardPadStore.scratchpadText = padText
                    Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("paste_pad_paste_button"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Paste Clipboard", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }

        if (sourceText.isNotBlank()) {
            OutlinedButton(
                onClick = {
                    padText = if (padText.isBlank()) sourceText else "$padText\n$sourceText"
                    DocumentClipboardPadStore.scratchpadText = padText
                    Toast.makeText(context, "Appended selection", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("paste_pad_append_button"),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Add Selected", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Copy, Share & Search Buttons Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = {
                copyToClipboard(context, "Clipboard Pad", padText)
            },
            enabled = padText.isNotBlank(),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("paste_pad_copy_all_button"),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Copy Pad", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }

        OutlinedButton(
            onClick = {
                sharePlainText(context, "Shared Notes", padText)
            },
            enabled = padText.isNotBlank(),
            modifier = Modifier
                .weight(0.85f)
                .heightIn(min = 48.dp)
                .testTag("paste_pad_share_button"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Share", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }

        if (onSearchInDocument != null) {
            OutlinedButton(
                onClick = {
                    val query = padText.trim()
                    if (query.isNotEmpty()) {
                        onSearchInDocument(query)
                    } else {
                        onCloseSheet()
                    }
                },
                enabled = padText.isNotBlank(),
                modifier = Modifier
                    .weight(0.95f)
                    .heightIn(min = 48.dp)
                    .testTag("paste_pad_search_button"),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Find", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
