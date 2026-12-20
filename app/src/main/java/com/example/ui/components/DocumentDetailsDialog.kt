package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val detailsDateFormat = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
}

internal fun formatDocumentTypeLabel(type: DocumentType, title: String, path: String): String {
    val ext = title.substringAfterLast('.', "")
        .ifBlank { path.substringAfterLast('.', "") }
        .trim()
        .uppercase(Locale.ENGLISH)
    val baseLabel = when (type) {
        DocumentType.PDF -> "PDF Document"
        DocumentType.WORD -> "Word Document"
        DocumentType.EXCEL -> "Excel Spreadsheet"
        DocumentType.PPT -> "PowerPoint Presentation"
        DocumentType.TEXT -> "Text File"
        DocumentType.OTHER -> "Document"
    }
    return if (ext.isNotBlank() && ext.length <= 6) "$baseLabel (.$ext)" else baseLabel
}

internal fun formatDetailsTimestamp(timestamp: Long): String {
    if (timestamp <= 0L) return "Unknown"
    return detailsDateFormat.get()?.format(Date(timestamp)).orEmpty().ifBlank { "Unknown" }
}

/**
 * Reusable Material 3 dialog displaying complete file information & metadata
 * from both the file list menus and the in-app document viewer menus.
 */
@Composable
fun DocumentDetailsDialog(
    entity: PdfEntity,
    onDismiss: () -> Unit,
    overridePageCount: Int? = null
) {
    val context = LocalContext.current
    var liveSizeBytes by remember(entity.path) { mutableLongStateOf(entity.sizeBytes) }
    var liveModifiedMs by remember(entity.path) { mutableLongStateOf(entity.lastModifiedTimestamp) }
    var fileExists by remember(entity.path) { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(entity.path) {
        withContext(Dispatchers.IO) {
            try {
                val f = File(entity.path)
                if (f.exists()) {
                    fileExists = true
                    val len = f.length()
                    if (len > 0L) liveSizeBytes = len
                    val mod = f.lastModified()
                    if (mod > 0L) liveModifiedMs = mod
                } else {
                    fileExists = false
                }
            } catch (_: Throwable) {
                fileExists = null
            }
        }
    }

    val formattedSize = remember(liveSizeBytes, context) {
        Formatter.formatFileSize(context, liveSizeBytes.coerceAtLeast(0L))
    }
    val exactBytes = remember(liveSizeBytes) {
        if (liveSizeBytes > 0L) {
            "${NumberFormat.getIntegerInstance(Locale.US).format(liveSizeBytes)} bytes"
        } else {
            null
        }
    }
    val sizeDisplay = if (exactBytes != null) "$formattedSize ($exactBytes)" else formattedSize
    val typeDisplay = remember(entity.documentType, entity.title, entity.path) {
        formatDocumentTypeLabel(entity.documentType, entity.title, entity.path)
    }
    val modifiedDisplay = remember(liveModifiedMs) {
        formatDetailsTimestamp(liveModifiedMs)
    }
    val lastOpenedDisplay = remember(entity.lastOpenedTimestamp) {
        if (entity.lastOpenedTimestamp > 0L) formatDetailsTimestamp(entity.lastOpenedTimestamp) else "Never"
    }
    val displayPages = overridePageCount?.takeIf { it > 0 }
        ?: entity.pageCount.takeIf { it > 0 && entity.documentType == DocumentType.PDF }
    val statusText = remember(entity.isLocked, entity.isFavorite) {
        buildList {
            if (entity.isLocked) add("Locked with PIN") else add("Unlocked")
            if (entity.isFavorite) add("Favorite")
        }.joinToString(" • ")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("document_details_dialog"),
        shape = RoundedCornerShape(18.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BrandPrimaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "File Details",
                        tint = BrandPrimary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "File Details",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = entity.title,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailInfoRow(label = "Name", value = entity.title)
                DetailInfoRow(label = "Type", value = typeDisplay)
                DetailInfoRow(label = "Size", value = sizeDisplay)
                if (displayPages != null) {
                    DetailInfoRow(
                        label = "Pages",
                        value = if (displayPages == 1) "1 page" else "$displayPages pages"
                    )
                }
                DetailInfoRow(label = "Folder", value = entity.folderName.ifBlank { "Documents" })
                DetailInfoRow(label = "Last Modified", value = modifiedDisplay)
                DetailInfoRow(label = "Last Opened", value = lastOpenedDisplay)
                DetailInfoRow(label = "Status", value = statusText)
                if (fileExists == false) {
                    DetailInfoRow(label = "Storage", value = "External / Content URI")
                }

                HorizontalDivider(color = WhiteMixBorder, thickness = 0.8.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Location",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextTertiary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = entity.path,
                            fontSize = 12.sp,
                            color = TextPrimary,
                            lineHeight = 17.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = BrandPrimaryContainer.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            copyPathToClipboard(context, entity.path)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("details_copy_path_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy file path",
                            tint = BrandPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("details_close_button")
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextTertiary
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            color = TextPrimary,
            lineHeight = 18.sp
        )
    }
}

private fun copyPathToClipboard(context: Context, path: String) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("File Path", path))
        Toast.makeText(context, "File path copied", Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        Toast.makeText(context, "Could not copy path", Toast.LENGTH_SHORT).show()
    }
}
