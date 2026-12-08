package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.DrawingPoint
import com.example.pdf.DrawingStroke
import com.example.pdf.StampType
import com.example.ui.components.readFromClipboard
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextSecondary

@Composable
internal fun StampAnnotationDialog(
    onDismiss: () -> Unit,
    onApply: (stampType: StampType, customText: String) -> Unit
) {
    var selectedStampType by remember { mutableStateOf(StampType.APPROVED) }
    var customStampText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("editor_stamp_dialog"),
        title = { Text("Official Stamp", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                StampType.entries.forEach { st ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedStampType = st }
                            .padding(vertical = 2.dp)
                    ) {
                        RadioButton(
                            selected = st == selectedStampType,
                            onClick = { selectedStampType = st }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = st.title,
                            color = Color(st.color),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = customStampText,
                    onValueChange = { customStampText = it },
                    label = { Text("Custom Stamp Label (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selectedStampType, customStampText.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
            ) {
                Text("Apply Stamp")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun WatermarkAnnotationDialog(
    hasExistingWatermark: Boolean,
    onDismiss: () -> Unit,
    onApply: (text: String, applyToAllPages: Boolean) -> Unit,
    onRemoveWatermark: () -> Unit
) {
    val context = LocalContext.current
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var applyToAllPages by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Background Watermark", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = watermarkText,
                    onValueChange = { watermarkText = it },
                    label = { Text("Watermark Text") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_watermark_text_field"),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val clip = readFromClipboard(context)
                                if (clip.isNullOrBlank()) {
                                    Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                } else {
                                    watermarkText = clip
                                }
                            },
                            modifier = Modifier.testTag("editor_watermark_paste_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Paste Watermark Text",
                                tint = BrandPrimary
                            )
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = applyToAllPages,
                        onClick = { applyToAllPages = true },
                        label = { Text("All Pages", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = !applyToAllPages,
                        onClick = { applyToAllPages = false },
                        label = { Text("Current Page", fontSize = 11.sp) }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (applyToAllPages) {
                        "Will be placed behind content on all pages."
                    } else {
                        "Will be placed behind content on the current page."
                    },
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = watermarkText.trim()
                    if (trimmed.isNotEmpty()) {
                        onApply(trimmed, applyToAllPages)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
            ) {
                Text("Apply Watermark")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasExistingWatermark) {
                    TextButton(onClick = onRemoveWatermark) {
                        Text("Remove", color = BrandCrimson)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
internal fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onPlaceSignature: (strokes: List<DrawingStroke>) -> Unit
) {
    val completedStrokes = remember { mutableStateListOf<List<DrawingPoint>>() }
    var activePoints by remember { mutableStateOf<List<DrawingPoint>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("editor_signature_dialog"),
        title = { Text("Sign Document", fontWeight = FontWeight.Bold) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .background(Color(0xFFF9FAFB), RoundedCornerShape(8.dp))
                        .border(1.dp, Color.Gray, RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pt ->
                                    activePoints = listOf(
                                        DrawingPoint(
                                            x = (pt.x / size.width).coerceIn(0f, 1f),
                                            y = (pt.y / size.height).coerceIn(0f, 1f)
                                        )
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activePoints = activePoints + DrawingPoint(
                                        x = (change.position.x / size.width).coerceIn(0f, 1f),
                                        y = (change.position.y / size.height).coerceIn(0f, 1f)
                                    )
                                },
                                onDragEnd = {
                                    if (activePoints.size >= 2) {
                                        completedStrokes.add(activePoints)
                                    }
                                    activePoints = emptyList()
                                },
                                onDragCancel = {
                                    activePoints = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        fun drawList(pts: List<DrawingPoint>) {
                            if (pts.size < 2) return
                            val path = Path()
                            path.moveTo(pts.first().x * size.width, pts.first().y * size.height)
                            for (i in 1 until pts.size) {
                                path.lineTo(pts[i].x * size.width, pts[i].y * size.height)
                            }
                            drawPath(path, Color.Black, style = Stroke(width = 3.5f))
                        }
                        completedStrokes.forEach { drawList(it) }
                        drawList(activePoints)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        completedStrokes.clear()
                        activePoints = emptyList()
                    }
                ) {
                    Text("Clear Signature", color = BrandCrimson)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val allStrokes = buildList {
                        completedStrokes.forEach { pts ->
                            add(DrawingStroke(points = pts, color = 0xFF000000, strokeWidth = 3f))
                        }
                        if (activePoints.size >= 2) {
                            add(DrawingStroke(points = activePoints, color = 0xFF000000, strokeWidth = 3f))
                        }
                    }
                    if (allStrokes.isNotEmpty()) {
                        onPlaceSignature(allStrokes)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
            ) {
                Text("Place Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun EditorGoToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onJumpToPage: (zeroBasedPageIndex: Int) -> Unit
) {
    var pageInput by remember(currentPage) { mutableStateOf(currentPage.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("editor_go_to_page_dialog"),
        title = { Text("Go to Page", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { raw ->
                        pageInput = raw.filter { it.isDigit() }.take(5)
                    },
                    label = { Text("Page (1 - $pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = pageInput.toIntOrNull()
                    if (target != null && target in 1..pageCount) {
                        onJumpToPage(target - 1)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
            ) {
                Text("Jump")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
