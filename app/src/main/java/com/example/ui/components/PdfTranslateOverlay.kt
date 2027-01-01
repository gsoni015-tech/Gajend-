package com.example.ui.components

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.translate.PdfLensTranslator
import com.example.pdf.translate.TranslateLanguageInfo
import com.example.pdf.translate.TranslatedOverlayBlock
import com.example.pdf.translate.TranslatedPageOverlay
import com.example.pdf.translate.TranslationUiStatus
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.viewmodel.ReaderThemeMode
import kotlin.math.abs

/**
 * Draws Google Lens–style translated text patches directly inside a PDF page's exact fitted
 * image coordinate frame so pinch-to-zoom, panning, and rotation never cause text drift.
 *
 * All background patches are painted in pass 1 and all text layouts in pass 2 so adjacent
 * translated lines never erase each other.
 */
internal fun DrawScope.drawTranslatedPageOverlay(
    overlay: TranslatedPageOverlay,
    bitmapWidth: Float,
    bitmapHeight: Float,
    readerTheme: ReaderThemeMode,
    devanagariTypeface: Typeface?
) {
    val blocks = overlay.blocks
    if (blocks.isEmpty()) return

    val safeBmpW = bitmapWidth.coerceAtLeast(1f)
    val safeBmpH = bitmapHeight.coerceAtLeast(1f)
    val fitScale = minOf(size.width / safeBmpW, size.height / safeBmpH)
    val drawW = safeBmpW * fitScale
    val drawH = safeBmpH * fitScale
    val offsetX = (size.width - drawW) * 0.5f
    val offsetY = (size.height - drawH) * 0.5f

    val canvas = drawContext.canvas.nativeCanvas
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    val targetIsDevanagari = overlay.targetLangTag in setOf("hi", "mr")

    data class BoxGeometry(
        val block: TranslatedOverlayBlock,
        val rect: RectF
    )

    val padX = (drawW * 0.0028f).coerceIn(1f, 5f)
    val padY = (drawH * 0.0022f).coerceIn(1f, 4.5f)
    val cornerRadius = (drawH * 0.0032f).coerceIn(1.5f, 5f)

    val geometries = ArrayList<BoxGeometry>(blocks.size)
    for (block in blocks) {
        if (!block.rect.isValid()) continue
        val l = (offsetX + block.rect.left * drawW - padX).coerceIn(offsetX, offsetX + drawW)
        val t = (offsetY + block.rect.top * drawH - padY).coerceIn(offsetY, offsetY + drawH)
        val r = (offsetX + block.rect.right * drawW + padX).coerceIn(l + 2f, offsetX + drawW)
        val b = (offsetY + block.rect.bottom * drawH + padY).coerceIn(t + 2f, offsetY + drawH)
        geometries.add(BoxGeometry(block, RectF(l, t, r, b)))
    }

    // Pass 1: Cover original text lines using sampled background colors adapted to reader theme.
    for (geom in geometries) {
        val adaptedBg = adaptColorForTheme(geom.block.backgroundColorArgb, readerTheme)
        bgPaint.color = adaptedBg
        canvas.drawRoundRect(geom.rect, cornerRadius, cornerRadius, bgPaint)
    }

    // Pass 2: Draw crisp, auto-fitted translated text locked precisely inside each original box.
    for (geom in geometries) {
        val block = geom.block
        val text = block.translatedText.trim()
        if (text.isEmpty()) continue

        val boxW = geom.rect.width().coerceAtLeast(8f)
        val boxH = geom.rect.height().coerceAtLeast(6f)
        val adaptedFg = adaptColorForTheme(block.textColorArgb, readerTheme)

        textPaint.color = adaptedFg
        textPaint.typeface = if ((targetIsDevanagari || containsDevanagari(text)) && devanagariTypeface != null) {
            devanagariTypeface
        } else {
            Typeface.DEFAULT
        }

        val alignment = if (block.isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        val fittedLayout = buildAutoFittedLayout(
            text = text,
            paint = textPaint,
            maxWidthPx = boxW.toInt().coerceAtLeast(6),
            maxHeightPx = boxH,
            alignment = alignment,
            isRtl = block.isRtl
        )

        val saveCount = canvas.save()
        canvas.clipRect(
            geom.rect.left - padX * 0.5f,
            geom.rect.top - padY * 0.8f,
            geom.rect.right + padX * 0.5f,
            geom.rect.bottom + padY * 0.8f
        )
        val textTop = geom.rect.top + (boxH - fittedLayout.height) * 0.5f
        canvas.translate(geom.rect.left, textTop)
        fittedLayout.draw(canvas)
        canvas.restoreToCount(saveCount)
    }
}

private fun containsDevanagari(text: String): Boolean {
    for (ch in text) {
        if (ch.code in 0x0900..0x097F) return true
    }
    return false
}

private fun adaptColorForTheme(argb: Int, theme: ReaderThemeMode): Int {
    val r = android.graphics.Color.red(argb)
    val g = android.graphics.Color.green(argb)
    val b = android.graphics.Color.blue(argb)
    return when (theme) {
        ReaderThemeMode.LIGHT -> android.graphics.Color.rgb(r, g, b)
        ReaderThemeMode.SEPIA -> android.graphics.Color.rgb(
            (r * 0.96f).toInt().coerceIn(0, 255),
            (g * 0.90f).toInt().coerceIn(0, 255),
            (b * 0.78f).toInt().coerceIn(0, 255)
        )
        ReaderThemeMode.DARK -> android.graphics.Color.rgb(255 - r, 255 - g, 255 - b)
    }
}

private fun buildAutoFittedLayout(
    text: String,
    paint: TextPaint,
    maxWidthPx: Int,
    maxHeightPx: Float,
    alignment: Layout.Alignment,
    isRtl: Boolean
): StaticLayout {
    val maxTextSize = (maxHeightPx * 0.88f).coerceIn(5f, 96f)
    val minTextSize = (maxHeightPx * 0.34f).coerceIn(4f, maxTextSize)

    fun createLayout(sizePx: Float, maxLines: Int): StaticLayout {
        paint.textSize = sizePx
        val dir = if (isRtl) {
            TextDirectionHeuristics.FIRSTSTRONG_RTL
        } else {
            TextDirectionHeuristics.FIRSTSTRONG_LTR
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidthPx)
            .setAlignment(alignment)
            .setTextDirection(dir)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.94f)
            .setMaxLines(maxLines)
            .build()
    }

    // First try single-line fit (cleanest Google Lens alignment with original line strip).
    var low = minTextSize
    var high = maxTextSize
    var bestSingle: StaticLayout? = null
    repeat(7) {
        val mid = (low + high) * 0.5f
        val candidate = createLayout(mid, 1)
        val fitsWidth = candidate.lineCount == 1 &&
            candidate.getLineMax(0) <= maxWidthPx + 0.5f
        val fitsHeight = candidate.height <= maxHeightPx * 1.08f
        if (fitsWidth && fitsHeight) {
            bestSingle = candidate
            low = mid
        } else {
            high = mid
        }
    }
    if (bestSingle != null && abs(paint.textSize - minTextSize) >= 0f) {
        val chosen = bestSingle!!
        if (paint.textSize >= maxHeightPx * 0.45f || text.length <= 18) {
            return chosen
        }
    }

    // Fallback: allow tight 2-line wrap inside the line box for longer translated phrases.
    low = minTextSize * 0.88f
    high = maxTextSize * 0.82f
    var bestWrapped = createLayout(low, 2)
    repeat(6) {
        val mid = (low + high) * 0.5f
        val candidate = createLayout(mid, 2)
        val fitsH = candidate.height <= maxHeightPx * 1.18f
        val fitsW = (0 until candidate.lineCount).all { candidate.getLineMax(it) <= maxWidthPx + 1f }
        if (fitsH && fitsW) {
            bestWrapped = candidate
            low = mid
        } else {
            high = mid
        }
    }
    return bestWrapped
}

/**
 * Compact Google Lens–style floating bar for live multi-language PDF translation.
 */
@Composable
fun PdfTranslateFloatingBar(
    sourceLangTag: String,
    targetLangTag: String,
    showTranslated: Boolean,
    status: TranslationUiStatus,
    onOpenSourcePicker: () -> Unit,
    onOpenTargetPicker: () -> Unit,
    onSwapLanguages: () -> Unit,
    onToggleShowTranslated: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sourceInfo = remember(sourceLangTag) { PdfLensTranslator.resolveLanguage(sourceLangTag) }
    val targetInfo = remember(targetLangTag) { PdfLensTranslator.resolveLanguage(targetLangTag) }
    val sourceLabel = if (sourceLangTag == TranslateLanguageInfo.AUTO_TAG) {
        val detectedTag = (status as? TranslationUiStatus.Ready)?.sourceLangTag
        if (detectedTag != null) "${PdfLensTranslator.displayNameFor(detectedTag)} (Auto)" else "Auto"
    } else {
        sourceInfo?.englishName ?: sourceLangTag.uppercase()
    }
    val targetLabel = targetInfo?.englishName ?: targetLangTag.uppercase()
    val isBusy = status is TranslationUiStatus.DownloadingModel ||
        status is TranslationUiStatus.RecognizingPage ||
        status is TranslationUiStatus.TranslatingPage

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("pdf_translate_bar"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        shadowElevation = 6.dp,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Translate,
                    contentDescription = "Google Lens style Translate",
                    tint = BrandPrimary,
                    modifier = Modifier
                        .padding(start = 4.dp, end = 2.dp)
                        .size(18.dp)
                )

                // Source Language Selector
                Surface(
                    onClick = onOpenSourcePicker,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("translate_source_lang_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = sourceLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Choose source language",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Swap Languages
                IconButton(
                    onClick = onSwapLanguages,
                    modifier = Modifier.testTag("translate_swap_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Swap languages",
                        tint = BrandPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Target Language Selector
                Surface(
                    onClick = onOpenTargetPicker,
                    shape = RoundedCornerShape(10.dp),
                    color = BrandPrimary.copy(alpha = 0.12f),
                    border = BorderStroke(0.6.dp, BrandPrimary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("translate_target_lang_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = targetLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Choose target language",
                            tint = BrandPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Toggle Original vs Translated overlay
                IconButton(
                    onClick = onToggleShowTranslated,
                    modifier = Modifier.testTag("translate_toggle_overlay_button")
                ) {
                    Icon(
                        imageVector = if (showTranslated) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (showTranslated) "Show original text" else "Show translated text",
                        tint = if (showTranslated) BrandPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Close Translate Mode
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("translate_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close translate overlay",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Compact live status / OCR / download notice strip
            if (status !is TranslationUiStatus.Idle) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = BrandPrimary
                        )
                    }
                    val statusText = when (status) {
                        is TranslationUiStatus.DownloadingModel ->
                            "Downloading ${status.languagePairLabel} offline pack…"
                        is TranslationUiStatus.RecognizingPage ->
                            "Reading scanned text on page ${status.pageNumber} (OCR)…"
                        is TranslationUiStatus.TranslatingPage ->
                            "Translating page ${status.pageNumber} in-place…"
                        is TranslationUiStatus.Ready -> {
                            val srcName = PdfLensTranslator.displayNameFor(status.sourceLangTag)
                            val dstName = PdfLensTranslator.displayNameFor(status.targetLangTag)
                            val modeLabel = if (showTranslated) "Translated" else "Showing original"
                            val ocrSuffix = if (status.usedOcr) " • OCR" else ""
                            "$modeLabel: $srcName → $dstName (${status.blockCount} lines$ocrSuffix)"
                        }
                        is TranslationUiStatus.Error -> status.message
                        TranslationUiStatus.Idle -> ""
                    }
                    Text(
                        text = statusText,
                        fontSize = 11.sp,
                        color = if (status is TranslationUiStatus.Error) {
                            BrandCrimson
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (status is TranslationUiStatus.Error) {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("translate_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Retry translation",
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

/**
 * Searchable multi-language picker supporting 30+ Indian and global languages.
 */
@Composable
fun TranslateLanguagePickerDialog(
    title: String,
    includeAutoDetect: Boolean,
    selectedTag: String,
    onSelect: (TranslateLanguageInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allOptions = remember(includeAutoDetect) {
        if (includeAutoDetect) {
            listOf(PdfLensTranslator.AUTO_LANGUAGE) + PdfLensTranslator.SUPPORTED_LANGUAGES
        } else {
            PdfLensTranslator.SUPPORTED_LANGUAGES
        }
    }
    val filtered = remember(query, allOptions) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allOptions
        else allOptions.filter {
            it.englishName.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.tag.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search language (Hindi, English, Tamil…)", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("translate_lang_search_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(filtered, key = { it.tag }) { lang ->
                        val isSelected = lang.tag == selectedTag
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelect(lang) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("translate_lang_option_${lang.tag}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = lang.nativeName,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) BrandPrimary else MaterialTheme.colorScheme.onSurface
                                )
                                if (lang.nativeName != lang.englishName) {
                                    Text(
                                        text = lang.englishName,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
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
