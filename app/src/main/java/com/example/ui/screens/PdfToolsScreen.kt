package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobManager
import com.example.ads.NativeAppInstallAdDialog
import com.example.analytics.AppAnalytics
import com.google.android.gms.ads.nativead.NativeAd
import com.example.data.local.AppearanceMode
import com.example.data.local.PdfEntity
import com.example.pdf.PdfToolsHelper
import com.example.pdf.word.PdfToWordOptions
import com.example.pdf.word.PdfToWordResult
import com.example.ui.components.AppUpdateToolsCard
import com.example.ui.components.AppearanceModeDialog
import com.example.ui.components.DocumentPinDialog
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WhiteMixBackground
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixCard
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import com.example.update.AppUpdateManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File

data class ToolItem(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val iconColor: Color,
    val iconBg: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    viewModel: PdfViewModel,
    onNavigateToEditWithFile: (File) -> Unit,
    onNavigateToOrganizeWithFile: (File, String) -> Unit = { _, _ -> },
    onNavigateToRecycleBin: () -> Unit = {},
    onOpenDocumentFile: (File) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val progressMessage by viewModel.progressMessage.collectAsState()
    val progressFraction by viewModel.progressFraction.collectAsState()
    val isWordConversionRunning by viewModel.isWordConversionRunning.collectAsState()
    val isRewardedAdLoading by AdMobManager.isRewardedLoadingFlow.collectAsState()
    val updateState by AppUpdateManager.state.collectAsState()
    val appearanceMode by viewModel.appearanceMode.collectAsState()
    val pendingQuickTool by viewModel.pendingQuickPdfTool.collectAsState()

    LaunchedEffect(Unit) {
        AdMobManager.preloadAds(context.applicationContext)
    }

    var isProUnlocked by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var activeAppInstallAd by remember { mutableStateOf<Pair<NativeAd, () -> Unit>?>(null) }

    var showPdfToJpgDialog by remember { mutableStateOf(false) }
    var selectedPdfForJpg by remember { mutableStateOf<File?>(null) }
    var jpgConversionResult by remember { mutableStateOf<PdfToolsHelper.PdfToJpgResult?>(null) }

    var showPdfToWordDialog by remember { mutableStateOf(false) }
    var selectedPdfForWord by remember { mutableStateOf<File?>(null) }
    var selectedPdfDisplayNameForWord by remember { mutableStateOf("") }
    var wordConversionResult by remember { mutableStateOf<PdfToWordResult?>(null) }
    var pendingWordOptionsForPassword by remember { mutableStateOf<PdfToWordOptions?>(null) }
    var showWordPasswordDialog by remember { mutableStateOf(false) }
    var wordPasswordWrong by remember { mutableStateOf(false) }

    var showImageToPdfDialog by remember { mutableStateOf(false) }
    var selectedImageUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    var showCompressDialog by remember { mutableStateOf(false) }
    var selectedPdfForCompress by remember { mutableStateOf<File?>(null) }

    var showSplitDialog by remember { mutableStateOf(false) }
    var selectedPdfForSplit by remember { mutableStateOf<File?>(null) }
    var selectedPdfDisplayNameForSplit by remember { mutableStateOf("") }
    var splitCompletedResult by remember { mutableStateOf<PdfViewModel.SplitResult?>(null) }

    var showLockDialog by remember { mutableStateOf(false) }
    var selectedUriForLock by remember { mutableStateOf<Uri?>(null) }
    var selectedDocNameForLock by remember { mutableStateOf("") }
    var isDocCurrentlyLocked by remember { mutableStateOf(false) }
    var currentPinForDoc by remember { mutableStateOf("") }

    var showMergeDialog by remember { mutableStateOf(false) }
    var mergeSelectedFiles by remember { mutableStateOf<List<SelectedMergePdf>>(emptyList()) }

    val allPdfsList by viewModel.allPdfs.collectAsState()
    val trashedCount by viewModel.trashedCount.collectAsState()

    LaunchedEffect(pendingQuickTool) {
        when (val req = pendingQuickTool) {
            is PdfViewModel.QuickPdfToolRequest.Split -> {
                viewModel.clearQuickPdfTool()
                val readable = resolveReadablePdfFile(context, req.entity)
                if (readable != null) {
                    selectedPdfForSplit = readable
                    selectedPdfDisplayNameForSplit = req.entity.title
                    showSplitDialog = true
                } else {
                    Toast.makeText(context, "Unable to read this PDF for splitting", Toast.LENGTH_SHORT).show()
                }
            }
            is PdfViewModel.QuickPdfToolRequest.Merge -> {
                viewModel.clearQuickPdfTool()
                val readable = resolveReadablePdfFile(context, req.entity)
                if (readable != null) {
                    val item = SelectedMergePdf(
                        id = "quick_${System.currentTimeMillis()}_${readable.name}",
                        displayName = req.entity.title,
                        tempFile = readable
                    )
                    mergeSelectedFiles = listOf(item)
                    showMergeDialog = true
                } else {
                    Toast.makeText(context, "Unable to read this PDF for merging", Toast.LENGTH_SHORT).show()
                }
            }
            is PdfViewModel.QuickPdfToolRequest.ConvertToWord -> {
                viewModel.clearQuickPdfTool()
                val readable = resolveReadablePdfFile(context, req.entity)
                if (readable != null) {
                    selectedPdfForWord = readable
                    selectedPdfDisplayNameForWord = req.entity.title
                    showPdfToWordDialog = true
                } else {
                    Toast.makeText(context, "Unable to read this PDF for Word conversion", Toast.LENGTH_SHORT).show()
                }
            }
            else -> Unit
        }
    }

    val pdfPickerForLock = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val name = getFileNameFromUri(context, it)
            selectedUriForLock = it
            selectedDocNameForLock = name
            val matchingEntity = allPdfsList.find { entity ->
                entity.title.equals(name, ignoreCase = true) || entity.uriString == it.toString()
            }
            isDocCurrentlyLocked = matchingEntity?.isLocked == true && matchingEntity.password.isNotBlank()
            currentPinForDoc = matchingEntity?.password ?: ""
            showLockDialog = true
        }
    }

    // Pickers
    val pdfPickerForJpg = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val file = copyUriToTempFile(context, it, "temp_for_jpg.pdf")
            if (file != null) {
                selectedPdfForJpg = file
                showPdfToJpgDialog = true
            }
        }
    }

    val pdfPickerForWord = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val displayName = getFileNameFromUri(context, it)
            val file = copyUriToTempFile(context, it, "word_source_${System.currentTimeMillis() % 1000}.pdf")
            if (file != null) {
                selectedPdfForWord = file
                selectedPdfDisplayNameForWord = displayName
                showPdfToWordDialog = true
            } else {
                Toast.makeText(context, "Unable to read selected PDF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            selectedImageUris = uris
            showImageToPdfDialog = true
        }
    }

    val pdfPickerForEdit = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val file = copyUriToTempFile(context, it, "temp_for_edit.pdf")
            if (file != null) {
                onNavigateToEditWithFile(file)
            }
        }
    }

    val pdfPickerForCompress = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val file = copyUriToTempFile(context, it, "temp_for_compress.pdf")
            if (file != null) {
                selectedPdfForCompress = file
                showCompressDialog = true
            }
        }
    }

    val pdfPickerForSplit = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val displayName = getFileNameFromUri(context, it)
            val file = copyUriToTempFile(context, it, "split_source_${System.currentTimeMillis() % 1000}.pdf")
            if (file != null) {
                selectedPdfForSplit = file
                selectedPdfDisplayNameForSplit = displayName
                showSplitDialog = true
            }
        }
    }

    val pdfPickerForOrganize = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val name = getFileNameFromUri(context, it)
            val file = copyUriToTempFile(context, it, "organize_source_${System.currentTimeMillis()}.pdf")
            if (file != null) {
                onNavigateToOrganizeWithFile(file, name)
            }
        }
    }

    val pdfPickerForMerge = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val stamp = System.currentTimeMillis()
            val added = uris.mapIndexedNotNull { idx, uri ->
                val name = getFileNameFromUri(context, uri)
                val temp = copyUriToTempFile(context, uri, "merge_${stamp}_$idx.pdf")
                temp?.let {
                    SelectedMergePdf(
                        id = "${stamp}_${idx}_${it.name}",
                        displayName = name,
                        tempFile = it
                    )
                }
            }
            if (added.isNotEmpty()) {
                mergeSelectedFiles = mergeSelectedFiles + added
                showMergeDialog = true
            }
        }
    }

    val toolsList = remember(trashedCount) {
        listOf(
            ToolItem(
                id = "pdf_to_word",
                title = "PDF to Word",
                description = "Convert PDF to editable .docx with Hindi, tables, images & diagrams",
                icon = Icons.Default.Description,
                iconColor = Color(0xFF1D4ED8),
                iconBg = Color(0xFFDBEAFE)
            ),
            ToolItem(
                id = "merge_pdf",
                title = "Merge PDF",
                description = "Combine multiple PDF documents into one ordered file",
                icon = Icons.Default.CallMerge,
                iconColor = Color(0xFF7C3AED),
                iconBg = Color(0xFFEDE9FE)
            ),
            ToolItem(
                id = "organize_pdf",
                title = "Organize Pages",
                description = "Visually reorder, rotate 90°, or delete pages in a PDF",
                icon = Icons.AutoMirrored.Filled.RotateRight,
                iconColor = Color(0xFF0F766E),
                iconBg = Color(0xFFCCFBF1)
            ),
            ToolItem(
                id = "pdf_to_jpg",
                title = "PDF to JPG",
                description = "Convert PDF document pages into high-resolution JPG images",
                icon = Icons.Default.PhotoLibrary,
                iconColor = Color(0xFF0D9488),
                iconBg = Color(0xFFCCFBF1)
            ),
            ToolItem(
                id = "edit_pdf",
                title = "Edit PDF",
                description = "Draw, sign, highlight, add text, stamps, and watermarks",
                icon = Icons.Default.Edit,
                iconColor = BrandPrimary,
                iconBg = Color(0xFFDBEAFE)
            ),
            ToolItem(
                id = "image_to_pdf",
                title = "Image to PDF",
                description = "Convert photos and gallery images into a formatted PDF document",
                icon = Icons.Default.Image,
                iconColor = Color(0xFF2563EB),
                iconBg = Color(0xFFEFF6FF)
            ),
            ToolItem(
                id = "compress_pdf",
                title = "Compress PDF",
                description = "Reduce PDF file size up to 80% while retaining high clarity",
                icon = Icons.Default.Compress,
                iconColor = Color(0xFFD97706),
                iconBg = Color(0xFFFEF3C7)
            ),
            ToolItem(
                id = "split_pdf",
                title = "Split PDF",
                description = "Extract selected page ranges or sheets into a new PDF",
                icon = Icons.Default.CallSplit,
                iconColor = Color(0xFF0284C7),
                iconBg = Color(0xFFE0F2FE)
            ),
            ToolItem(
                id = "lock_pdf",
                title = "Lock / Unlock",
                description = "Protect your confidential documents with 4-digit PIN security",
                icon = Icons.Default.Lock,
                iconColor = BrandCrimson,
                iconBg = Color(0xFFFEE2E2)
            ),
            ToolItem(
                id = "recycle_bin",
                title = if (trashedCount > 0) "Recycle Bin ($trashedCount)" else "Recycle Bin",
                description = if (trashedCount > 0) {
                    "$trashedCount deleted file${if (trashedCount == 1) "" else "s"} ready to restore (30-day safety)"
                } else {
                    "Recover accidentally deleted documents within 30 days"
                },
                icon = Icons.Default.RestoreFromTrash,
                iconColor = BrandPrimary,
                iconBg = Color(0xFFEFF6FF)
            )
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 860.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.narayani_pdf_logo_1793504887925),
                                    contentDescription = "Narayani Logo",
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "PDF Tools",
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { showAppearanceDialog = true },
                                    modifier = Modifier.testTag("tools_appearance_button")
                                ) {
                                    val themeIcon = when (appearanceMode) {
                                        AppearanceMode.SYSTEM -> Icons.Default.BrightnessAuto
                                        AppearanceMode.LIGHT -> Icons.Default.LightMode
                                        AppearanceMode.DARK -> Icons.Default.DarkMode
                                    }
                                    Icon(
                                        imageVector = themeIcon,
                                        contentDescription = "Appearance Mode",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                // Rewarded Ad trigger to unlock Pro tools
                                if (!isProUnlocked) {
                                    OutlinedButton(
                                        onClick = {
                                            var earned = false
                                            AdMobManager.showRewardedToolUnlock(
                                                activity = activity,
                                                onRewardEarned = {
                                                    earned = true
                                                    isProUnlocked = true
                                                    AppAnalytics.logProToolsUnlocked(context, "rewarded_ad")
                                                    Toast.makeText(context, "Ultra HD & Pro Features Unlocked!", Toast.LENGTH_LONG).show()
                                                },
                                                onClosed = {
                                                    if (!earned) {
                                                        Toast.makeText(
                                                            context,
                                                            "Ad unavailable right now. Please try again shortly.",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            )
                                        },
                                        enabled = !isRewardedAdLoading,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .height(32.dp)
                                            .testTag("tools_unlock_pro_ad_button")
                                    ) {
                                        if (isRewardedAdLoading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 2.dp,
                                                color = Color(0xFFD97706)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Loading Ad...", fontSize = 11.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                                        } else {
                                            Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Unlock Pro (Ad)", fontSize = 11.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFFEF3C7)
                                    ) {
                                        Text(
                                            "PRO Active",
                                            color = Color(0xFFD97706),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp)
            ) {
                items(toolsList, key = { it.id }) { tool ->
                    ToolGridCard(
                        tool = tool,
                        onClick = {
                            AppAnalytics.logToolOpened(context, tool.id)
                            val launchSelectedTool: () -> Unit = {
                                when (tool.id) {
                                    "pdf_to_word" -> pdfPickerForWord.launch(arrayOf("application/pdf"))
                                    "pdf_to_jpg" -> pdfPickerForJpg.launch(arrayOf("application/pdf"))
                                    "merge_pdf" -> pdfPickerForMerge.launch(arrayOf("application/pdf"))
                                    "organize_pdf" -> pdfPickerForOrganize.launch(arrayOf("application/pdf"))
                                    "edit_pdf" -> pdfPickerForEdit.launch(arrayOf("application/pdf"))
                                    "image_to_pdf" -> imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                    "compress_pdf" -> pdfPickerForCompress.launch(arrayOf("application/pdf"))
                                    "split_pdf" -> pdfPickerForSplit.launch(arrayOf("application/pdf"))
                                    "lock_pdf" -> pdfPickerForLock.launch(arrayOf("application/pdf"))
                                    "recycle_bin" -> onNavigateToRecycleBin()
                                }
                            }
                            val readyAppInstallAd = AdMobManager.consumeReadyAppInstallAd(context)
                            if (readyAppInstallAd != null) {
                                activeAppInstallAd = readyAppInstallAd to launchSelectedTool
                            } else {
                                launchSelectedTool()
                            }
                        }
                    )
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "app_update_card") {
                    AppUpdateToolsCard(
                        state = updateState,
                        onCheckUpdate = {
                            AppAnalytics.logCheckUpdateClicked(context)
                            AppUpdateManager.startCheckForUpdates(
                                context = activity ?: context,
                                isManual = true
                            )
                        },
                        onUpdateNow = { release ->
                            AppUpdateManager.startDownloadAndInstall(
                                context = activity ?: context,
                                release = release
                            )
                        },
                        onInstallReady = { readyState ->
                            val targetContext = activity ?: context
                            if (readyState.needsInstallPermission) {
                                AppUpdateManager.openUnknownSourcesSettings(targetContext)
                            } else {
                                AppUpdateManager.launchApkInstaller(targetContext, readyState.apkFile)
                            }
                        },
                        onOpenDownloadingDialog = {
                            AppUpdateManager.startDownloadAndInstall(
                                context = activity ?: context,
                                release = (updateState as? com.example.update.UpdateCheckState.Downloading)?.release
                                    ?: return@AppUpdateToolsCard
                            )
                        },
                        onOpenFallbackUrl = { url ->
                            AppUpdateManager.openDownloadInBrowser(activity ?: context, url)
                        },
                        onShowChangelog = {
                            AppUpdateManager.showDialog()
                        }
                    )
                }
            }

            // Progress overlay
            if (isProcessing) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .padding(24.dp)
                                .widthIn(min = 240.dp, max = 360.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = BrandPrimary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(progressMessage, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                val frac = progressFraction
                                if (isWordConversionRunning && frac != null) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { frac },
                                        color = BrandPrimary,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (isWordConversionRunning) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    TextButton(
                                        onClick = { viewModel.cancelPdfToWord() },
                                        modifier = Modifier.testTag("pdf_to_word_cancel_button")
                                    ) {
                                        Text("Cancel", color = BrandCrimson, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMergeDialog) {
        MergePdfDialog(
            selectedFiles = mergeSelectedFiles,
            onMoveUp = { idx ->
                if (idx > 0 && idx < mergeSelectedFiles.size) {
                    val list = mergeSelectedFiles.toMutableList()
                    val item = list.removeAt(idx)
                    list.add(idx - 1, item)
                    mergeSelectedFiles = list
                }
            },
            onMoveDown = { idx ->
                if (idx >= 0 && idx < mergeSelectedFiles.lastIndex) {
                    val list = mergeSelectedFiles.toMutableList()
                    val item = list.removeAt(idx)
                    list.add(idx + 1, item)
                    mergeSelectedFiles = list
                }
            },
            onRemove = { idx ->
                if (idx in mergeSelectedFiles.indices) {
                    mergeSelectedFiles = mergeSelectedFiles.toMutableList().apply { removeAt(idx) }
                }
            },
            onAddMoreClick = {
                pdfPickerForMerge.launch(arrayOf("application/pdf"))
            },
            onDismiss = {
                showMergeDialog = false
                mergeSelectedFiles = emptyList()
            },
            onConfirmMerge = { outputTitle ->
                val files = mergeSelectedFiles.map { it.tempFile }
                showMergeDialog = false
                mergeSelectedFiles = emptyList()
                viewModel.executeMergePdfs(
                    context = context,
                    pdfFiles = files,
                    title = outputTitle
                ) { success ->
                    if (success) {
                        AdMobManager.showTaskCompletionInterstitial(activity) {}
                    }
                }
            }
        )
    }

    // PDF to JPG Dialog
    if (showPdfToJpgDialog && selectedPdfForJpg != null) {
        var quality by remember { mutableIntStateOf(if (isProUnlocked) 100 else 90) }
        AlertDialog(
            onDismissRequest = { showPdfToJpgDialog = false },
            title = {
                Text(
                    text = "PDF to JPG Converter",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "File: ${selectedPdfForJpg!!.name}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Image Quality: $quality% ${if (quality == 100) "(Ultra HD)" else ""}",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Slider(
                        value = quality.toFloat(),
                        onValueChange = { quality = it.toInt() },
                        valueRange = 50f..100f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Images will be saved to your device Pictures/NarayaniPDF folder.",
                        fontSize = 11.sp,
                        color = TextTertiary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val file = selectedPdfForJpg!!
                        showPdfToJpgDialog = false
                        viewModel.executePdfToJpg(
                            context = context,
                            pdfFile = file,
                            qualityPercent = quality
                        ) { result ->
                            jpgConversionResult = result
                            AppAnalytics.logToolCompleted(context, "pdf_to_jpg", success = result != null)
                            // Interstitial on task completion
                            if (result != null && activity != null) {
                                AdMobManager.showTaskCompletionInterstitial(activity) {}
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Convert to JPG")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPdfToJpgDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // JPG Result Success Dialog
    jpgConversionResult?.let { result ->
        AlertDialog(
            onDismissRequest = { jpgConversionResult = null },
            title = { Text("Conversion Complete! 🎉", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Successfully converted ${result.totalPagesConverted} pages into high-resolution JPG images.",
                        fontSize = 13.sp,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Saved in: ${result.displayLocation}",
                        fontSize = 11.sp,
                        color = TextTertiary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        jpgConversionResult = null
                        val firstUri = result.savedUris.firstOrNull()
                        if (firstUri != null) {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(firstUri, "image/jpeg")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Images saved in ${result.displayLocation}", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, "Images saved in ${result.displayLocation}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("View Image")
                }
            },
            dismissButton = {
                TextButton(onClick = { jpgConversionResult = null }) {
                    Text("Done")
                }
            }
        )
    }

    // Image to PDF Dialog
    if (showImageToPdfDialog && selectedImageUris.isNotEmpty()) {
        var pdfTitle by remember { mutableStateOf("Document_${System.currentTimeMillis() % 10000}") }
        AlertDialog(
            onDismissRequest = { showImageToPdfDialog = false },
            title = { Text("Image to PDF", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Selected: ${selectedImageUris.size} images", fontSize = 13.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pdfTitle,
                        onValueChange = { pdfTitle = it },
                        singleLine = true,
                        label = { Text("Output PDF Name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImageToPdfDialog = false
                        viewModel.executeImagesToPdf(context, selectedImageUris, pdfTitle) { success ->
                            AppAnalytics.logToolCompleted(context, "image_to_pdf", success = success)
                            if (success && activity != null) {
                                AdMobManager.showTaskCompletionInterstitial(activity) {}
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Create PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImageToPdfDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Compress Dialog
    if (showCompressDialog && selectedPdfForCompress != null) {
        var selectedLevel by remember { mutableStateOf(PdfToolsHelper.CompressionLevel.MEDIUM) }
        AlertDialog(
            onDismissRequest = { showCompressDialog = false },
            title = { Text("Compress PDF", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("File: ${selectedPdfForCompress!!.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    PdfToolsHelper.CompressionLevel.entries.forEach { level ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(
                                selected = (level == selectedLevel),
                                onClick = { selectedLevel = level }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(level.label, fontSize = 12.sp)
                            if (level == PdfToolsHelper.CompressionLevel.HIGH && !isProUnlocked) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "(Ad)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFD97706)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val requiresReward = selectedLevel == PdfToolsHelper.CompressionLevel.HIGH && !isProUnlocked
                Button(
                    onClick = {
                        val file = selectedPdfForCompress!!
                        if (requiresReward) {
                            var earned = false
                            AdMobManager.showRewardedToolUnlock(
                                activity = activity,
                                onRewardEarned = {
                                    earned = true
                                    isProUnlocked = true
                                    AppAnalytics.logProToolsUnlocked(context, "high_compress_reward")
                                    showCompressDialog = false
                                    viewModel.executeCompressPdf(file, selectedLevel) { result ->
                                        AppAnalytics.logToolCompleted(context, "compress_pdf", success = result != null)
                                    }
                                },
                                onClosed = {
                                    if (!earned) {
                                        showCompressDialog = false
                                        Toast.makeText(
                                            context,
                                            "Ad unavailable — running High Compression...",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        viewModel.executeCompressPdf(file, selectedLevel) { result ->
                                            AppAnalytics.logToolCompleted(context, "compress_pdf", success = result != null)
                                        }
                                    }
                                }
                            )
                        } else {
                            showCompressDialog = false
                            viewModel.executeCompressPdf(file, selectedLevel) { result ->
                                AppAnalytics.logToolCompleted(context, "compress_pdf", success = result != null)
                                if (result != null) {
                                    AdMobManager.showTaskCompletionInterstitial(activity) {}
                                }
                            }
                        }
                    },
                    enabled = !(requiresReward && isRewardedAdLoading),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    if (requiresReward && isRewardedAdLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Loading Ad...")
                    } else {
                        Text(if (requiresReward) "Watch Ad & Compress" else "Compress")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompressDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Lossless Split PDF Dialog
    if (showSplitDialog && selectedPdfForSplit != null) {
        val file = selectedPdfForSplit!!
        LosslessSplitPdfDialog(
            sourceFile = file,
            displayName = selectedPdfDisplayNameForSplit.ifBlank { file.name },
            onDismiss = { showSplitDialog = false },
            onConfirmSplit = { groups, flattenedPages, separateFiles, baseName ->
                showSplitDialog = false
                viewModel.executeSplitPdfLossless(
                    context = context,
                    sourceFile = file,
                    groups = groups,
                    flattenedPages = flattenedPages,
                    separateFiles = separateFiles,
                    title = baseName
                ) { result ->
                    val ok = result.createdFiles.isNotEmpty()
                    AppAnalytics.logToolCompleted(context, "split_pdf", success = ok)
                    if (ok) {
                        splitCompletedResult = result
                        if (activity != null) {
                            AdMobManager.showTaskCompletionInterstitial(activity) {}
                        }
                    }
                }
            }
        )
    }

    splitCompletedResult?.let { result ->
        SplitCompletedDialog(
            createdFiles = result.createdFiles,
            usedFallback = result.usedFallback,
            onOpenFile = { created ->
                splitCompletedResult = null
                onOpenDocumentFile(created)
            },
            onShareFile = { created ->
                splitCompletedResult = null
                shareGeneratedPdf(context, created)
            },
            onDismiss = { splitCompletedResult = null }
        )
    }

    // PDF to Word (.docx) Dialog
    if (showPdfToWordDialog && selectedPdfForWord != null) {
        val file = selectedPdfForWord!!
        PdfToWordDialog(
            sourceFile = file,
            displayName = selectedPdfDisplayNameForWord.ifBlank { file.name },
            onDismiss = { showPdfToWordDialog = false },
            onConfirmConvert = { options ->
                showPdfToWordDialog = false
                pendingWordOptionsForPassword = options
                wordPasswordWrong = false
                viewModel.executePdfToWord(
                    context = context,
                    sourceFile = file,
                    options = options,
                    onPasswordRequired = { wrong ->
                        wordPasswordWrong = wrong
                        showWordPasswordDialog = true
                    }
                ) { result ->
                    AppAnalytics.logToolCompleted(context, "pdf_to_word", success = result != null)
                    if (result != null) {
                        pendingWordOptionsForPassword = null
                        wordConversionResult = result
                        if (activity != null) {
                            AdMobManager.showTaskCompletionInterstitial(activity) {}
                        }
                    }
                }
            }
        )
    }

    if (showWordPasswordDialog && selectedPdfForWord != null && pendingWordOptionsForPassword != null) {
        val file = selectedPdfForWord!!
        val baseOptions = pendingWordOptionsForPassword!!
        PdfToWordPasswordDialog(
            displayName = selectedPdfDisplayNameForWord.ifBlank { file.name },
            wrongPassword = wordPasswordWrong,
            onDismiss = {
                showWordPasswordDialog = false
                pendingWordOptionsForPassword = null
            },
            onSubmitPassword = { enteredPwd ->
                showWordPasswordDialog = false
                val retryOptions = baseOptions.copy(password = enteredPwd)
                pendingWordOptionsForPassword = retryOptions
                viewModel.executePdfToWord(
                    context = context,
                    sourceFile = file,
                    options = retryOptions,
                    onPasswordRequired = { wrong ->
                        wordPasswordWrong = wrong
                        showWordPasswordDialog = true
                    }
                ) { result ->
                    AppAnalytics.logToolCompleted(context, "pdf_to_word", success = result != null)
                    if (result != null) {
                        pendingWordOptionsForPassword = null
                        wordConversionResult = result
                        if (activity != null) {
                            AdMobManager.showTaskCompletionInterstitial(activity) {}
                        }
                    }
                }
            }
        )
    }

    wordConversionResult?.let { result ->
        PdfToWordCompletedDialog(
            result = result,
            onOpenFile = { created ->
                wordConversionResult = null
                onOpenDocumentFile(created)
            },
            onShareFile = { created ->
                wordConversionResult = null
                shareGeneratedDocx(context, created)
            },
            onDismiss = { wordConversionResult = null }
        )
    }

    if (showAppearanceDialog) {
        AppearanceModeDialog(
            currentMode = appearanceMode,
            onSelectMode = { mode -> viewModel.setAppearanceMode(mode) },
            onDismiss = { showAppearanceDialog = false }
        )
    }

    // Interactive Document PIN Lock / Unlock Dialog
    val lockTargetUri = selectedUriForLock
    if (showLockDialog && lockTargetUri != null) {
        DocumentPinDialog(
            documentTitle = selectedDocNameForLock,
            isCurrentlyLocked = isDocCurrentlyLocked,
            savedPassword = currentPinForDoc,
            onDismiss = { showLockDialog = false },
            onSavePin = { newPin ->
                viewModel.lockOrUnlockPdfByUri(lockTargetUri, newPin) { success ->
                    AppAnalytics.logToolCompleted(context, "lock_unlock", success = success)
                }
                showLockDialog = false
                if (activity != null) {
                    AdMobManager.showTaskCompletionInterstitial(activity) {}
                }
            },
            onRemoveLock = {
                viewModel.lockOrUnlockPdfByUri(lockTargetUri, "") { success ->
                    AppAnalytics.logToolCompleted(context, "lock_unlock", success = success)
                }
                showLockDialog = false
                if (activity != null) {
                    AdMobManager.showTaskCompletionInterstitial(activity) {}
                }
            }
        )
    }

    // On-Demand Rewarded Ad Loading Dialog
    if (isRewardedAdLoading) {
        AlertDialog(
            onDismissRequest = { AdMobManager.cancelPendingRewardedAd() },
            title = {
                Text(
                    text = "Loading Reward Ad...",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = BrandPrimary,
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Preparing your ad to unlock Pro features. It will open automatically in a moment.",
                        fontSize = 13.sp,
                        color = TextSecondary,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { AdMobManager.cancelPendingRewardedAd() }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    activeAppInstallAd?.let { (nativeAd, proceed) ->
        NativeAppInstallAdDialog(
            nativeAd = nativeAd,
            continueLabel = "Continue to Tool",
            onContinue = {
                activeAppInstallAd = null
                proceed()
            }
        )
    }
}

private fun getFileNameFromUri(context: Context, uri: Uri): String {
    var result: String? = null
    if (uri.scheme == "content") {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex)
                    }
                }
            }
        } catch (e: Exception) {}
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result ?: "Document.pdf"
}

private fun copyUriToTempFile(context: Context, uri: Uri, fileName: String): File? {
    return try {
        val destFile = File(context.cacheDir, fileName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            java.io.FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
        destFile
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

private fun shareGeneratedPdf(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to share PDF: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

internal fun resolveReadablePdfFile(context: Context, entity: PdfEntity): File? {
    return try {
        val direct = if (!entity.path.startsWith("content://")) File(entity.path) else null
        if (direct != null && direct.exists() && direct.canRead() && direct.length() > 0L) {
            direct
        } else {
            val uri = Uri.parse(entity.uriString.ifBlank { entity.path })
            val dest = File(context.cacheDir, "tool_source_${System.currentTimeMillis()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                java.io.FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            if (dest.exists() && dest.length() > 0L) dest else null
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

@Composable
fun ToolGridCard(
    tool: ToolItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("tool_card_${tool.id}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 0.5.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(tool.iconBg, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.title,
                    tint = tool.iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = tool.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tool.description,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 14.5.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

