package com.example.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.ImageCompressionHelper
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixSurfaceVariant

private enum class ImageCompressionMode(val title: String) {
    QUALITY_AND_RESIZE("Quality & Size"),
    TARGET_KB("Target KB")
}

@Composable
fun ImageCompressConfigDialog(
    summary: ImageCompressionHelper.SelectedImagesSummary,
    onDismiss: () -> Unit,
    onStartCompress: (ImageCompressionHelper.CompressionConfig) -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(ImageCompressionMode.QUALITY_AND_RESIZE) }
    var selectedPreset by remember {
        mutableStateOf<ImageCompressionHelper.CompressionPreset?>(
            ImageCompressionHelper.CompressionPreset.BALANCED
        )
    }
    var qualityPercent by remember { mutableIntStateOf(70) }
    var resolutionOption by remember {
        mutableStateOf(ImageCompressionHelper.ResolutionOption.FHD_1920)
    }
    var outputFormat by remember {
        mutableStateOf(ImageCompressionHelper.OutputFormat.JPEG)
    }
    var targetKbInput by remember { mutableStateOf("150") }

    val imageCount = summary.items.size
    val firstItem = summary.items.firstOrNull()
    val headerTitle = if (imageCount == 1 && firstItem != null) {
        firstItem.displayName
    } else {
        "$imageCount Images Selected"
    }
    val headerMeta = buildString {
        append(ImageCompressionHelper.formatReadableFileSize(summary.totalSizeBytes))
        if (imageCount == 1 && firstItem != null && firstItem.width > 0 && firstItem.height > 0) {
            append(" • ${firstItem.width}×${firstItem.height}")
        } else if (imageCount > 1) {
            append(" total")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFECFDF5),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Compress,
                            contentDescription = "Compress Image",
                            tint = BrandEmerald,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Compress Image",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Selected image summary card with preview thumbnail
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WhiteMixSurfaceVariant,
                    border = BorderStroke(1.dp, WhiteMixBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val previewBmp = remember(summary.previewBitmap) {
                            summary.previewBitmap?.asImageBitmap()
                        }
                        if (previewBmp != null) {
                            Image(
                                bitmap = previewBmp,
                                contentDescription = "Selected image preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BrandPrimaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = "Selected image",
                                    tint = BrandPrimary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = headerTitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = headerMeta,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Mode Switch (Quality & Size vs Target KB)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageCompressionMode.entries.forEach { itemMode ->
                        val selected = itemMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) BrandPrimaryContainer else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (selected) BrandPrimary else WhiteMixBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    mode = itemMode
                                    if (itemMode == ImageCompressionMode.TARGET_KB &&
                                        outputFormat == ImageCompressionHelper.OutputFormat.PNG
                                    ) {
                                        outputFormat = ImageCompressionHelper.OutputFormat.JPEG
                                    }
                                }
                                .testTag("image_compress_mode_${itemMode.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = itemMode.title,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) BrandPrimary else TextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (mode == ImageCompressionMode.QUALITY_AND_RESIZE) {
                    Text(
                        text = "Compression Preset",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImageCompressionHelper.CompressionPreset.entries.forEach { preset ->
                            val isSelected = selectedPreset == preset
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) Color(0xFFECFDF5) else WhiteMixSurfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) BrandEmerald else WhiteMixBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedPreset = preset
                                        qualityPercent = preset.qualityPercent
                                        resolutionOption = preset.resolutionOption
                                    }
                                    .testTag("image_compress_preset_${preset.name.lowercase()}")
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = preset.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) BrandEmerald else TextPrimary
                                    )
                                    Text(
                                        text = "${preset.qualityPercent}%",
                                        fontSize = 10.sp,
                                        color = if (isSelected) BrandEmerald else TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (outputFormat.supportsQualityControl) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quality",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "$qualityPercent%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrandPrimary
                            )
                        }
                        Slider(
                            value = qualityPercent.toFloat(),
                            onValueChange = {
                                qualityPercent = it.toInt().coerceIn(10, 100)
                                selectedPreset = null
                            },
                            valueRange = 10f..100f,
                            steps = 17,
                            colors = SliderDefaults.colors(
                                thumbColor = BrandPrimary,
                                activeTrackColor = BrandPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("image_compress_quality_slider")
                        )
                    } else {
                        Text(
                            text = "PNG uses lossless encoding; reduce resolution below to shrink file size.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Text(
                        text = "Max Resolution",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImageCompressionHelper.ResolutionOption.entries.forEach { option ->
                            val isSelected = resolutionOption == option
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) BrandPrimaryContainer else WhiteMixSurfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) BrandPrimary else WhiteMixBorder
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        resolutionOption = option
                                        selectedPreset = null
                                    }
                                    .testTag("image_compress_res_${option.name.lowercase()}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = option.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) BrandPrimary else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Target File Size (KB)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(50, 100, 200, 500).forEach { kb ->
                            val selected = targetKbInput.toIntOrNull() == kb
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Color(0xFFECFDF5) else WhiteMixSurfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) BrandEmerald else WhiteMixBorder
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { targetKbInput = kb.toString() }
                                    .testTag("image_compress_kb_chip_$kb")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "$kb KB",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) BrandEmerald else TextPrimary
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = targetKbInput,
                        onValueChange = { input ->
                            if (input.all { it.isDigit() } && input.length <= 5) {
                                targetKbInput = input
                            }
                        },
                        label = { Text("Custom Target Size (KB)") },
                        placeholder = { Text("e.g. 100") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_compress_target_kb_input")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Automatically tunes compression & dimensions to fit under your KB limit.",
                        fontSize = 11.sp,
                        color = TextTertiary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Output Format",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                val availableFormats = if (mode == ImageCompressionMode.TARGET_KB) {
                    listOf(
                        ImageCompressionHelper.OutputFormat.JPEG,
                        ImageCompressionHelper.OutputFormat.WEBP
                    )
                } else {
                    ImageCompressionHelper.OutputFormat.entries
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableFormats.forEach { format ->
                        val selected = outputFormat == format
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) BrandPrimaryContainer else WhiteMixSurfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (selected) BrandPrimary else WhiteMixBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { outputFormat = format }
                                .testTag("image_compress_format_${format.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = format.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) BrandPrimary else TextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Saved to ${ImageCompressionHelper.DISPLAY_LOCATION}",
                    fontSize = 11.sp,
                    color = TextTertiary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetKb = if (mode == ImageCompressionMode.TARGET_KB) {
                        val parsed = targetKbInput.toIntOrNull()
                        if (parsed == null || parsed < 10) {
                            Toast.makeText(
                                context,
                                "Please enter at least 10 KB target size",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@Button
                        }
                        parsed
                    } else null

                    onStartCompress(
                        ImageCompressionHelper.CompressionConfig(
                            format = outputFormat,
                            qualityPercent = qualityPercent,
                            resolutionOption = resolutionOption,
                            targetSizeKb = targetKb
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("image_compress_confirm_button")
            ) {
                Text(
                    text = if (imageCount > 1) "Compress ($imageCount)" else "Compress Image",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ImageCompressResultDialog(
    result: ImageCompressionHelper.ImageCompressionBatchResult,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val firstItem = result.items.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Compression successful",
                    tint = BrandEmerald,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (result.items.size == 1) "Image Compressed!" else "${result.items.size} Images Compressed!",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Before -> After Size Comparison Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFECFDF5),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Before", fontSize = 10.sp, color = TextSecondary)
                                Text(
                                    text = ImageCompressionHelper.formatReadableFileSize(result.totalOriginalBytes),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = "Compressed to",
                                tint = BrandEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(horizontalAlignment = Alignment.End) {
                                Text("After", fontSize = 10.sp, color = TextSecondary)
                                Text(
                                    text = ImageCompressionHelper.formatReadableFileSize(result.totalCompressedBytes),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandEmerald
                                )
                            }
                        }

                        if (result.totalPercentageSaved > 0) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BrandEmerald
                            ) {
                                Text(
                                    text = "Saved ${result.totalPercentageSaved}% space",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val previewBmp = remember(result.previewBitmap) {
                    result.previewBitmap?.asImageBitmap()
                }
                if (previewBmp != null && firstItem != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            bitmap = previewBmp,
                            contentDescription = "Compressed image preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = firstItem.outputFileName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${firstItem.compressedWidth}×${firstItem.compressedHeight} px",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Text(
                    text = "Saved in: ${result.displayLocation}",
                    fontSize = 11.sp,
                    color = TextTertiary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (firstItem != null) {
                                try {
                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(firstItem.savedUri, firstItem.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(viewIntent)
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Saved in ${result.displayLocation}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("image_compress_view_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("View", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val uris = ArrayList(result.items.map { it.savedUri })
                            if (uris.isNotEmpty()) {
                                try {
                                    val shareIntent = if (uris.size == 1) {
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = firstItem?.mimeType ?: "image/*"
                                            putExtra(Intent.EXTRA_STREAM, uris.first())
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    } else {
                                        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "image/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share Compressed Image")
                                    )
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Unable to share image right now",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("image_compress_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("image_compress_done_button")
            ) {
                Text("Done")
            }
        }
    )
}
