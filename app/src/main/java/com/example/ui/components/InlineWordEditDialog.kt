package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.edit.EditablePdfLine
import com.example.pdf.edit.PdfInlineReflowEngine
import com.example.ui.theme.BrandPrimary

/**
 * Interactive inline PDF word/line editor dialog with automatic word reflow preview so
 * added or replaced characters shift neighboring words cleanly without overlapping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InlineWordEditDialog(
    line: EditablePdfLine,
    initialText: String = line.text,
    initialBold: Boolean = false,
    initialTextColorArgb: Int = 0xFF111827.toInt(),
    initialRenderAsKruti: Boolean = line.isKrutiDev,
    onApply: (editedText: String, isBold: Boolean, textColorArgb: Int, renderAsKrutiDev: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var workingLineText by remember(line.id, initialText) { mutableStateOf(initialText) }
    var selectedWordIndex by remember(line.id) { mutableIntStateOf(-1) }
    var singleWordDraft by remember(line.id) { mutableStateOf("") }
    var isBold by remember(line.id) { mutableStateOf(initialBold) }
    var selectedColor by remember(line.id) { mutableStateOf(initialTextColorArgb) }
    var renderAsKruti by remember(line.id) { mutableStateOf(initialRenderAsKruti) }

    val wordTokens = remember(workingLineText) {
        workingLineText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    val colorChoices = remember {
        listOf(
            0xFF111827.toInt(), // Ink Black
            0xFF1E3A8A.toInt(), // Royal Blue
            0xFFB91C1C.toInt(), // Deep Red
            0xFF0F766E.toInt()  // Forest Teal
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = BrandPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Edit Word / Line (Auto-Reflow)",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (line.isKrutiDev) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BrandPrimary.copy(alpha = 0.08f),
                        border = BorderStroke(0.6.dp, BrandPrimary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Kruti Dev text auto-decoded to readable Hindi for clean editing.",
                            fontSize = 11.sp,
                            color = BrandPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Text(
                    text = "Tap a word to edit it directly, or edit the full line below:",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Word chips for instant 1-tap word selection
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    wordTokens.forEachIndexed { idx, token ->
                        val isSelected = selectedWordIndex == idx
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (isSelected) {
                                    selectedWordIndex = -1
                                    singleWordDraft = ""
                                } else {
                                    selectedWordIndex = idx
                                    singleWordDraft = token
                                }
                            },
                            label = {
                                Text(
                                    text = token,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("inline_edit_word_chip_$idx")
                        )
                    }
                }

                // Selected single-word replacement box
                if (selectedWordIndex in wordTokens.indices) {
                    OutlinedTextField(
                        value = singleWordDraft,
                        onValueChange = { updated ->
                            singleWordDraft = updated
                            workingLineText = PdfInlineReflowEngine.replaceWordWithReflow(
                                originalLine = workingLineText,
                                wordIndex = selectedWordIndex,
                                replacement = updated
                            )
                        },
                        label = { Text("Replace \"${wordTokens[selectedWordIndex]}\"") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inline_edit_single_word_input")
                    )
                } else {
                    OutlinedTextField(
                        value = workingLineText,
                        onValueChange = { workingLineText = it },
                        label = { Text("Full Line Text (auto-shifts words)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inline_edit_full_line_input")
                    )
                }

                // Live Auto-Reflow Preview
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "PREVIEW (NO OVERLAP)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 0.6.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = workingLineText.ifBlank { "(Line will be erased cleanly)" },
                            fontSize = 14.sp,
                            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                            color = Color(selectedColor),
                            lineHeight = 19.sp
                        )
                    }
                }

                // Style & color controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FilterChip(
                        selected = isBold,
                        onClick = { isBold = !isBold },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FormatBold,
                                contentDescription = "Bold",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Bold", fontSize = 12.sp) }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        colorChoices.forEach { argb ->
                            val isChosen = selectedColor == argb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (isChosen) 2.5.dp else 1.dp,
                                        color = if (isChosen) BrandPrimary else Color.LightGray,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = argb }
                            ) {
                                if (isChosen) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected color",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (line.isKrutiDev) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save in Kruti Dev 010 font",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Off = clean Unicode Hindi (recommended)",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = renderAsKruti,
                            onCheckedChange = { renderAsKruti = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(workingLineText.trim(), isBold, selectedColor, renderAsKruti) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier.testTag("inline_edit_apply_button")
            ) {
                Text("Apply Edit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
