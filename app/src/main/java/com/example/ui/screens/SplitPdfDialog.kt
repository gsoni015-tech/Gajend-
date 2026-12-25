package com.example.ui.screens

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.PdfSplitRangeParser
import com.example.pdf.SplitRangeGroup
import com.example.pdf.SplitRangeParseResult
import java.io.File

@Composable
fun LosslessSplitPdfDialog(
    sourceFile: File,
    displayName: String = sourceFile.name,
    onDismiss: () -> Unit,
    onConfirmSplit: (
        groups: List<SplitRangeGroup>,
        flattenedPages: List<Int>,
        separateFiles: Boolean,
        outputBaseName: String
    ) -> Unit
) {
    val totalPagesCount by remember(sourceFile) {
        mutableIntStateOf(
            try {
                val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(pfd)
                val count = r.pageCount.coerceAtLeast(1)
                r.close()
                pfd.close()
                count
            } catch (_: Exception) {
                1
            }
        )
    }

    var rangeInput by remember(totalPagesCount) {
        mutableStateOf(if (totalPagesCount > 1) "1-${minOf(totalPagesCount, 3)}" else "1")
    }
    var separateFiles by remember { mutableStateOf(false) }
    var outputBaseName by remember(displayName) {
        mutableStateOf("${displayName.substringBeforeLast('.').ifBlank { sourceFile.nameWithoutExtension }}_split")
    }

    val parseResult = remember(rangeInput, totalPagesCount) {
        PdfSplitRangeParser.parse(rangeInput, totalPagesCount)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Split PDF (Lossless)",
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
                    text = "Total Pages: $totalPagesCount • Keeps selectable text & crisp vectors",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = rangeInput,
                    onValueChange = { rangeInput = it },
                    label = { Text("Pages or Ranges") },
                    placeholder = { Text("e.g. 1-3, 5, 8-10") },
                    singleLine = true,
                    isError = parseResult is SplitRangeParseResult.Error,
                    supportingText = {
                        when (parseResult) {
                            is SplitRangeParseResult.Valid -> {
                                val count = parseResult.flattenedPages.size
                                val groupCount = parseResult.groups.size
                                val summary = if (separateFiles) {
                                    "Creates $groupCount PDF file${if (groupCount == 1) "" else "s"} ($count page${if (count == 1) "" else "s"} total)"
                                } else {
                                    "Extracts $count page${if (count == 1) "" else "s"} into 1 PDF"
                                }
                                Text(summary, color = MaterialTheme.colorScheme.primary)
                            }
                            is SplitRangeParseResult.Error -> {
                                Text(parseResult.message, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("split_range_input")
                )

                if (totalPagesCount >= 2) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val mid = (totalPagesCount / 2).coerceAtLeast(1)
                        QuickRangeChip("1-$mid (First half)") { rangeInput = "1-$mid" }
                        QuickRangeChip("${mid + 1}-$totalPagesCount (Second half)") {
                            rangeInput = "${mid + 1}-$totalPagesCount"
                        }
                        if (totalPagesCount >= 4) {
                            QuickRangeChip("Two parts") {
                                rangeInput = "1-$mid, ${mid + 1}-$totalPagesCount"
                                separateFiles = true
                            }
                        }
                        QuickRangeChip("Odd pages") {
                            rangeInput = (1..totalPagesCount step 2).joinToString(", ")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Mode radio options
                SplitModeOptionRow(
                    title = "One combined PDF",
                    subtitle = "Merge selected pages in order",
                    selected = !separateFiles,
                    onClick = { separateFiles = false }
                )
                SplitModeOptionRow(
                    title = "Separate PDF per range",
                    subtitle = "Save each comma-separated range as its own file",
                    selected = separateFiles,
                    onClick = { separateFiles = true }
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = outputBaseName,
                    onValueChange = { outputBaseName = it },
                    label = { Text(if (separateFiles) "Base Filename" else "Output PDF Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("split_output_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parseResult is SplitRangeParseResult.Valid,
                onClick = {
                    val valid = parseResult as? SplitRangeParseResult.Valid ?: return@Button
                    onConfirmSplit(valid.groups, valid.flattenedPages, separateFiles, outputBaseName)
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("split_confirm_button")
            ) {
                Text(if (separateFiles) "Split Files" else "Extract Pages")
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
private fun QuickRangeChip(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun SplitModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SplitCompletedDialog(
    createdFiles: List<File>,
    usedFallback: Boolean,
    onOpenFile: (File) -> Unit,
    onShareFile: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFile = createdFiles.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = if (createdFiles.size == 1) "PDF Ready" else "${createdFiles.size} PDFs Created",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    text = if (createdFiles.size == 1) {
                        firstFile.name
                    } else {
                        createdFiles.take(3).joinToString("\n") { "• ${it.name}" } +
                            if (createdFiles.size > 3) "\n...and ${createdFiles.size - 3} more" else ""
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (usedFallback) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Saved using compatibility mode because the source PDF had non-standard structure.",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onOpenFile(firstFile) },
                modifier = Modifier.testTag("split_result_open_button")
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Open")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { onShareFile(firstFile) },
                    modifier = Modifier.testTag("split_result_share_button")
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
