package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.pdf.PdfSplitRangeParser
import com.example.pdf.SplitRangeParseResult
import com.example.pdf.word.PdfToWordConverter
import com.example.pdf.word.PdfToWordMode
import com.example.pdf.word.PdfToWordOptions
import com.example.pdf.word.PdfToWordQuality
import com.example.pdf.word.PdfToWordResult
import java.io.File

private val WordBrandBlue = Color(0xFF1D4ED8)

@Composable
fun PdfToWordDialog(
    sourceFile: File,
    displayName: String = sourceFile.name,
    onDismiss: () -> Unit,
    onConfirmConvert: (PdfToWordOptions) -> Unit
) {
    val totalPages by remember(sourceFile) {
        mutableIntStateOf(PdfToWordConverter.getPdfPageCount(sourceFile))
    }

    var mode by remember { mutableStateOf(PdfToWordMode.EDITABLE_HYBRID) }
    var useCustomRange by remember { mutableStateOf(false) }
    var rangeInput by remember(totalPages) { mutableStateOf(if (totalPages > 1) "1-$totalPages" else "1") }
    var outputFileName by remember(displayName) {
        val base = displayName.substringBeforeLast('.').ifBlank { sourceFile.nameWithoutExtension }
        mutableStateOf("${base}_word")
    }
    var convertKrutiDev by remember { mutableStateOf(true) }
    var includeImagesAndDiagrams by remember { mutableStateOf(true) }
    var detectTables by remember { mutableStateOf(true) }
    var ocrFallback by remember { mutableStateOf(true) }
    var includeFooter by remember { mutableStateOf(true) }
    var quality by remember { mutableStateOf(PdfToWordQuality.HIGH) }

    val rangeValidation = remember(useCustomRange, rangeInput, totalPages) {
        if (!useCustomRange) {
            SplitRangeParseResult.Valid(emptyList(), (1..totalPages).toList(), totalPages)
        } else {
            PdfSplitRangeParser.parse(rangeInput, totalPages)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = WordBrandBlue,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Convert PDF to Word (.docx)",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$totalPages page${if (totalPages == 1) "" else "s"} • Real Microsoft Word (.docx) format",
                    fontSize = 11.5.sp,
                    color = WordBrandBlue,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Conversion Mode",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))

                PdfToWordMode.entries.forEach { option ->
                    val selected = (mode == option)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { mode = option }
                            .testTag("pdf_to_word_mode_${option.name.lowercase()}"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) WordBrandBlue.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) WordBrandBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = { mode = option })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = option.subtitle,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Pages to Convert",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WordOptionChip(
                        label = "All Pages ($totalPages)",
                        selected = !useCustomRange,
                        onClick = { useCustomRange = false }
                    )
                    if (totalPages > 1) {
                        WordOptionChip(
                            label = "Custom Range",
                            selected = useCustomRange,
                            onClick = { useCustomRange = true }
                        )
                    }
                }

                if (useCustomRange && totalPages > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = rangeInput,
                        onValueChange = { rangeInput = it },
                        label = { Text("Pages (e.g. 1-3, 5)") },
                        singleLine = true,
                        isError = rangeValidation is SplitRangeParseResult.Error,
                        supportingText = {
                            when (rangeValidation) {
                                is SplitRangeParseResult.Valid -> {
                                    Text("${rangeValidation.flattenedPages.size} page(s) selected")
                                }
                                is SplitRangeParseResult.Error -> {
                                    Text(rangeValidation.message, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_to_word_range_input")
                    )
                }

                if (mode == PdfToWordMode.EXACT_LAYOUT || includeImagesAndDiagrams) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Image & Diagram Clarity",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PdfToWordQuality.entries.forEach { q ->
                            WordOptionChip(
                                label = q.label,
                                selected = quality == q,
                                onClick = { quality = q }
                            )
                        }
                    }
                }

                if (mode != PdfToWordMode.EXACT_LAYOUT) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Formatting & Smart Options",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    WordToggleRow(
                        title = "Include Images & Diagrams",
                        subtitle = "Keep embedded pictures, charts, stamps & vector drawings",
                        checked = includeImagesAndDiagrams,
                        onCheckedChange = { includeImagesAndDiagrams = it }
                    )
                    if (mode == PdfToWordMode.EDITABLE_HYBRID) {
                        WordToggleRow(
                            title = "Detect Tables",
                            subtitle = "Convert aligned columns into bordered Word tables",
                            checked = detectTables,
                            onCheckedChange = { detectTables = it }
                        )
                        WordToggleRow(
                            title = "OCR Scanned Pages",
                            subtitle = "Auto-read Hindi & English text on image-only pages",
                            checked = ocrFallback,
                            onCheckedChange = { ocrFallback = it }
                        )
                    }
                    WordToggleRow(
                        title = "Convert Kruti Dev → Unicode Hindi",
                        subtitle = "Make legacy Hindi fonts readable in Mangal / MS Word",
                        checked = convertKrutiDev,
                        onCheckedChange = { convertKrutiDev = it }
                    )
                    WordToggleRow(
                        title = "Add Page Number Footer",
                        subtitle = "Insert Page X of Y footer at bottom of document",
                        checked = includeFooter,
                        onCheckedChange = { includeFooter = it }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = outputFileName,
                    onValueChange = { outputFileName = it },
                    label = { Text("Output Word File Name") },
                    suffix = { Text(".docx", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_to_word_filename_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = rangeValidation is SplitRangeParseResult.Valid,
                onClick = {
                    val selected = if (useCustomRange) {
                        (rangeValidation as? SplitRangeParseResult.Valid)?.flattenedPages
                    } else {
                        null
                    }
                    onConfirmConvert(
                        PdfToWordOptions(
                            mode = mode,
                            selectedPages = selected,
                            outputFileName = outputFileName.trim(),
                            convertKrutiDevToUnicode = convertKrutiDev,
                            includeImagesAndDiagrams = includeImagesAndDiagrams,
                            detectTables = detectTables,
                            ocrFallbackForScannedPages = ocrFallback,
                            includePageFooter = includeFooter,
                            quality = quality
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = WordBrandBlue),
                modifier = Modifier.testTag("pdf_to_word_confirm_button")
            ) {
                Text("Convert to Word")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun WordOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) WordBrandBlue.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) WordBrandBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        )
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) WordBrandBlue else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun WordToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun PdfToWordCompletedDialog(
    result: PdfToWordResult,
    onOpenFile: (File) -> Unit,
    onShareFile: (File) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = WordBrandBlue,
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                text = "Word Document Ready",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = result.outputFile.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val sizeKb = (result.outputFile.length() / 1024L).coerceAtLeast(1L)
                val sizeLabel = if (sizeKb >= 1024L) String.format("%.2f MB", sizeKb / 1024f) else "$sizeKb KB"
                Text(
                    text = buildString {
                        append("Pages: ${result.pagesConverted} • Size: $sizeLabel")
                        if (result.tablesDetected > 0) append("\nTables preserved: ${result.tablesDetected}")
                        if (result.imagesAndDiagramsCount > 0) append("\nImages / Diagrams: ${result.imagesAndDiagramsCount}")
                        if (result.ocrPagesUsed > 0) append("\nOCR used on ${result.ocrPagesUsed} page${if (result.ocrPagesUsed == 1) "" else "s"}")
                        if (result.failedPages.isNotEmpty()) append("\nSkipped unreadable page(s): ${result.failedPages.joinToString(", ")}")
                        append("\nSaved to: ${result.displayLocation}")
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onOpenFile(result.outputFile) },
                colors = ButtonDefaults.buttonColors(containerColor = WordBrandBlue),
                modifier = Modifier.testTag("pdf_to_word_open_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Open Word")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { onShareFile(result.outputFile) },
                    modifier = Modifier.testTag("pdf_to_word_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Share")
                }
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    )
}

@Composable
fun PdfToWordPasswordDialog(
    displayName: String,
    wrongPassword: Boolean,
    onDismiss: () -> Unit,
    onSubmitPassword: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = WordBrandBlue,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Password Required",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter the password for \"$displayName\" to convert it to Word.",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("PDF Password") },
                    singleLine = true,
                    isError = wrongPassword,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (visible) "Hide password" else "Show password"
                            )
                        }
                    },
                    supportingText = if (wrongPassword) {
                        { Text("Incorrect password. Please try again.", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_to_word_password_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = password.isNotEmpty(),
                onClick = { onSubmitPassword(password) },
                colors = ButtonDefaults.buttonColors(containerColor = WordBrandBlue),
                modifier = Modifier.testTag("pdf_to_word_password_submit_button")
            ) {
                Text("Unlock & Convert")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

fun shareGeneratedDocx(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Word Document"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to share Word file: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
