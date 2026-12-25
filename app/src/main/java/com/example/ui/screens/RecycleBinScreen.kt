package com.example.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocumentType
import com.example.data.local.TrashedPdfEntity
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandCrimsonContainer
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Composable
fun RecycleBinScreen(
    viewModel: PdfViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val trashedFiles by viewModel.trashedFiles.collectAsState()
    var showEmptyConfirm by remember { mutableStateOf(false) }
    var confirmPermanentDeleteItem by remember { mutableStateOf<TrashedPdfEntity?>(null) }
    val totalBytes = remember(trashedFiles) { trashedFiles.sumOf { it.sizeBytes } }

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("recycle_bin_screen"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("recycle_bin_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recycle Bin",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (trashedFiles.isEmpty()) {
                                "Deleted files stay safe for 30 days"
                            } else {
                                "${trashedFiles.size} file${if (trashedFiles.size == 1) "" else "s"} • ${Formatter.formatFileSize(context, totalBytes)}"
                            },
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (trashedFiles.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.restoreAllFromTrash() },
                            modifier = Modifier.testTag("recycle_bin_restore_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestoreFromTrash,
                                contentDescription = "Restore All",
                                tint = BrandPrimary
                            )
                        }
                        IconButton(
                            onClick = { showEmptyConfirm = true },
                            modifier = Modifier.testTag("recycle_bin_empty_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Empty Recycle Bin",
                                tint = BrandCrimson
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (trashedFiles.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                        .testTag("recycle_bin_empty_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = BrandPrimaryContainer,
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = BrandPrimary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Recycle Bin is empty",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "When you delete documents, they will be stored safely here for 30 days so you can restore them anytime.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 300.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 860.dp)
                        .testTag("recycle_bin_list"),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(trashedFiles, key = { it.trashId }) { item ->
                        TrashedDocumentCard(
                            item = item,
                            onRestore = { viewModel.restoreFromTrash(item) },
                            onDeleteForever = { confirmPermanentDeleteItem = item }
                        )
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Recycle Bin?", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    "Permanently delete all ${trashedFiles.size} file${if (trashedFiles.size == 1) "" else "s"}? This action cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        viewModel.emptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                    modifier = Modifier.testTag("recycle_bin_confirm_empty_button")
                ) {
                    Text("Empty Bin")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    confirmPermanentDeleteItem?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmPermanentDeleteItem = null },
            title = { Text("Delete Forever?", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text("Permanently remove \"${item.title}\"? You won't be able to restore it later.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmPermanentDeleteItem = null
                        viewModel.permanentlyDeleteFromTrash(item)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandCrimson),
                    modifier = Modifier.testTag("recycle_bin_confirm_delete_forever_button")
                ) {
                    Text("Delete Forever")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPermanentDeleteItem = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private val trashDateFormatter = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM", Locale.ENGLISH)
}

@Composable
private fun TrashedDocumentCard(
    item: TrashedPdfEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val context = LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val daysLeft = remember(item.expiresAtTimestamp, now) {
        val diffMs = (item.expiresAtTimestamp - now).coerceAtLeast(0L)
        TimeUnit.MILLISECONDS.toDays(diffMs).toInt().coerceAtLeast(1)
    }
    val isExpiringSoon = daysLeft <= 3
    val deletedLabel = remember(item.deletedAtTimestamp) {
        trashDateFormatter.get()?.format(Date(item.deletedAtTimestamp)).orEmpty()
    }
    val docType = remember(item.fileType) {
        try { DocumentType.valueOf(item.fileType) } catch (_: Exception) { DocumentType.PDF }
    }
    val (icon, iconColor, iconBg) = when (docType) {
        DocumentType.PDF -> Triple(Icons.Default.PictureAsPdf, BrandCrimson, BrandCrimsonContainer)
        DocumentType.EXCEL -> Triple(Icons.Default.TableChart, Color(0xFF059669), Color(0xFFD1FAE5))
        else -> Triple(Icons.Default.Description, BrandPrimary, BrandPrimaryContainer)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trashed_card_${item.title}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(iconBg, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${Formatter.formatFileSize(context, item.sizeBytes)} • Deleted $deletedLabel",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isExpiringSoon) BrandCrimsonContainer else BrandPrimaryContainer
                ) {
                    Text(
                        text = "$daysLeft day${if (daysLeft == 1) "" else "s"} left",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isExpiringSoon) BrandCrimson else BrandPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
            IconButton(
                onClick = onRestore,
                modifier = Modifier.testTag("restore_trashed_${item.title}")
            ) {
                Icon(
                    imageVector = Icons.Default.RestoreFromTrash,
                    contentDescription = "Restore File",
                    tint = BrandPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(
                onClick = onDeleteForever,
                modifier = Modifier.testTag("delete_forever_trashed_${item.title}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = "Delete Forever",
                    tint = BrandCrimson,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
