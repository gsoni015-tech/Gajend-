package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobManager
import com.example.pdf.OrganizerPageItem
import com.example.pdf.PdfPageOrganizerHelper
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandOnPrimaryContainer
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import java.io.File

@Composable
fun PdfOrganizerScreen(
    sourceFile: File,
    displayName: String,
    viewModel: PdfViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isProcessing by viewModel.isProcessing.collectAsState()
    val progressMessage by viewModel.progressMessage.collectAsState()

    var isLoadingPages by remember { mutableStateOf(true) }
    var originalCount by remember { mutableStateOf(0) }
    var pages by remember { mutableStateOf<List<OrganizerPageItem>>(emptyList()) }
    var deletedHistory by remember { mutableStateOf<List<Pair<Int, OrganizerPageItem>>>(emptyList()) }
    var showSaveDialog by remember { mutableStateOf(false) }

    val thumbnailCache = remember(sourceFile.absolutePath) { mutableStateMapOf<Int, Bitmap>() }

    DisposableEffect(sourceFile.absolutePath) {
        onDispose {
            thumbnailCache.values.forEach { bmp ->
                try { if (!bmp.isRecycled) bmp.recycle() } catch (_: Exception) {}
            }
            thumbnailCache.clear()
        }
    }

    LaunchedEffect(sourceFile.absolutePath) {
        isLoadingPages = true
        val count = PdfPageOrganizerHelper.getPageCount(sourceFile)
        originalCount = count
        pages = List(count) { idx ->
            OrganizerPageItem(id = idx.toLong(), originalPageIndex = idx, addedRotationDegrees = 0)
        }
        deletedHistory = emptyList()
        isLoadingPages = false
    }

    BackHandler(onBack = onBack)

    fun movePage(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
        val mutable = pages.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        pages = mutable
    }

    fun rotatePage(index: Int) {
        if (index !in pages.indices) return
        pages = pages.mapIndexed { i, item ->
            if (i == index) {
                item.copy(addedRotationDegrees = (item.addedRotationDegrees + 90) % 360)
            } else {
                item
            }
        }
    }

    fun removePage(index: Int) {
        if (pages.size <= 1 || index !in pages.indices) return
        val removed = pages[index]
        deletedHistory = deletedHistory + (index to removed)
        pages = pages.toMutableList().apply { removeAt(index) }
    }

    fun undoLastDelete() {
        val last = deletedHistory.lastOrNull() ?: return
        deletedHistory = deletedHistory.dropLast(1)
        val insertIndex = last.first.coerceIn(0, pages.size)
        pages = pages.toMutableList().apply { add(insertIndex, last.second) }
    }

    fun resetAll() {
        pages = List(originalCount) { idx ->
            OrganizerPageItem(id = idx.toLong(), originalPageIndex = idx, addedRotationDegrees = 0)
        }
        deletedHistory = emptyList()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("pdf_organizer_screen"),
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
                        modifier = Modifier.testTag("organizer_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Organize Pages",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$displayName • ${pages.size} page${if (pages.size == 1) "" else "s"}",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (deletedHistory.isNotEmpty()) {
                        IconButton(
                            onClick = { undoLastDelete() },
                            modifier = Modifier.testTag("organizer_undo_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Undo,
                                contentDescription = "Undo Delete",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { resetAll() },
                        enabled = originalCount > 0,
                        modifier = Modifier.testTag("organizer_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = "Reset Pages",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showSaveDialog = true },
                        enabled = pages.isNotEmpty() && !isLoadingPages && !isProcessing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("organizer_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Save Organized PDF (${pages.size} pages)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                isLoadingPages -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = BrandPrimary)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Loading PDF pages...", color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
                pages.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Unable to read pages from this PDF.",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 860.dp)
                            .testTag("organizer_pages_grid"),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(pages, key = { _, item -> item.id }) { index, item ->
                            LaunchedEffect(item.originalPageIndex) {
                                if (!thumbnailCache.containsKey(item.originalPageIndex)) {
                                    val bmp = PdfPageOrganizerHelper.renderPageThumbnail(
                                        sourceFile = sourceFile,
                                        pageIndex = item.originalPageIndex
                                    )
                                    if (bmp != null) {
                                        thumbnailCache[item.originalPageIndex] = bmp
                                    }
                                }
                            }
                            OrganizerPageCard(
                                displayNumber = index + 1,
                                item = item,
                                thumbnail = thumbnailCache[item.originalPageIndex],
                                canMoveLeft = index > 0,
                                canMoveRight = index < pages.lastIndex,
                                canDelete = pages.size > 1,
                                onMoveLeft = { movePage(index, index - 1) },
                                onMoveRight = { movePage(index, index + 1) },
                                onRotate = { rotatePage(index) },
                                onDelete = { removePage(index) }
                            )
                        }
                    }
                }
            }

            if (isProcessing) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WhiteMixSurface,
                            shadowElevation = 8.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = BrandPrimary)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(progressMessage, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        val baseName = remember(displayName) {
            displayName.substringBeforeLast(".").ifBlank { "Document" } + "_organized"
        }
        var outputTitle by remember { mutableStateOf(baseName) }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Organized PDF", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Text(
                        text = "Saves a new PDF with your custom page order, rotations, and removals.",
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = outputTitle,
                        onValueChange = { outputTitle = it },
                        label = { Text("Output File Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("organizer_output_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveDialog = false
                        viewModel.executeOrganizePdf(
                            context = context,
                            sourceFile = sourceFile,
                            pages = pages,
                            title = outputTitle.trim().ifBlank { baseName }
                        ) { success ->
                            if (success) {
                                AdMobManager.showTaskCompletionInterstitial(activity) {
                                    onBack()
                                }
                            }
                        }
                    },
                    enabled = outputTitle.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    modifier = Modifier.testTag("organizer_confirm_save_button")
                ) {
                    Text("Save PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun OrganizerPageCard(
    displayNumber: Int,
    item: OrganizerPageItem,
    thumbnail: Bitmap?,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    canDelete: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("organizer_page_card_$displayNumber"),
        shape = RoundedCornerShape(12.dp),
        color = WhiteMixCard,
        border = BorderStroke(1.dp, WhiteMixBorder),
        shadowElevation = 0.5.dp
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFF3F4F6)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null && !thumbnail.isRecycled) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Page $displayNumber preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                            .graphicsLayer {
                                rotationZ = item.addedRotationDegrees.toFloat()
                            }
                    )
                } else {
                    CircularProgressIndicator(
                        color = BrandPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BrandPrimaryContainer,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    val movedSuffix = if (item.originalPageIndex + 1 != displayNumber) {
                        " (p.${item.originalPageIndex + 1})"
                    } else ""
                    Text(
                        text = "#$displayNumber$movedSuffix",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrandOnPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                if (item.addedRotationDegrees != 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFFEF3C7),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = "${item.addedRotationDegrees}°",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD97706),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMoveLeft,
                    enabled = canMoveLeft,
                    modifier = Modifier.weight(1f).testTag("organizer_move_left_$displayNumber")
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "Move Earlier",
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onRotate,
                    modifier = Modifier.weight(1f).testTag("organizer_rotate_$displayNumber")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.RotateRight,
                        contentDescription = "Rotate 90 Degrees",
                        tint = BrandPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onMoveRight,
                    enabled = canMoveRight,
                    modifier = Modifier.weight(1f).testTag("organizer_move_right_$displayNumber")
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Move Later",
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    enabled = canDelete,
                    modifier = Modifier.weight(1f).testTag("organizer_delete_$displayNumber")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Remove Page",
                        tint = if (canDelete) BrandCrimson else Color.LightGray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
