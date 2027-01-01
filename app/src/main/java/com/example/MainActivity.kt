package com.example

import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ads.AdMobBannerView
import com.example.ads.AdMobManager
import com.example.analytics.AppAnalytics
import com.example.data.cache.PdfFastCacheManager
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.pdf.render.PdfPageCache
import com.example.pdf.text.PdfTextExtractor
import com.example.pdf.thumbnail.PdfDocumentThumbnailLoader
import com.example.ui.components.AppUpdateDialog
import com.example.ui.screens.ExcelViewerScreen
import com.example.ui.screens.FileListScreen
import com.example.ui.screens.PdfEditorScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.RecentFilesScreen
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.example.ui.screens.OfficeWebEditorScreen
import com.example.ui.screens.PdfOrganizerScreen
import com.example.ui.screens.RecycleBinScreen
import com.example.ui.screens.WordViewerScreen
import com.example.ui.theme.BrandCrimson
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.ui.screens.resolveReadablePdfFile
import com.example.data.local.AppearanceMode
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.PdfViewModel
import com.example.update.AppUpdateManager
import com.example.util.PermissionUtils
import com.google.firebase.FirebaseApp
import java.io.File

enum class MainNavTab(val title: String, val icon: ImageVector) {
    FILES("Documents", Icons.Default.Description),
    RECENT("Recent Files", Icons.Default.History),
    TOOLS("Tools", Icons.Default.Build)
}

sealed class AppScreen {
    object Main : AppScreen()
    data class Viewer(val entity: PdfEntity, val initialPage: Int = 1) : AppScreen()
    data class Editor(val file: File, val initialPage: Int = 1) : AppScreen()
    data class WebOfficeEditor(val entity: PdfEntity) : AppScreen()
    data class Organizer(val file: File, val displayName: String) : AppScreen()
    object RecycleBin : AppScreen()
}

private const val MAIN_ACTIVITY_TAG = "MainActivity"

private fun isFirebaseReady(context: Context): Boolean {
    return try {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            true
        } else {
            FirebaseApp.initializeApp(appContext) != null
        }
    } catch (t: Throwable) {
        Log.w(MAIN_ACTIVITY_TAG, "Firebase initialization unavailable", t)
        false
    }
}

class MainActivity : ComponentActivity() {
    private val viewModel: PdfViewModel by viewModels()

    private fun configureHighRefreshRate() {
        try {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager?.defaultDisplay
            } ?: return
            val currentMode = activeDisplay.mode ?: return
            val bestMode = activeDisplay.supportedModes
                ?.filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                ?.maxByOrNull { it.refreshRate }
                ?: currentMode
            val layoutParams = window.attributes
            var changed = false
            if (layoutParams.preferredDisplayModeId != bestMode.modeId) {
                layoutParams.preferredDisplayModeId = bestMode.modeId
                changed = true
            }
            if (layoutParams.preferredRefreshRate != bestMode.refreshRate) {
                layoutParams.preferredRefreshRate = bestMode.refreshRate
                changed = true
            }
            if (changed) {
                window.attributes = layoutParams
            }
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "Unable to configure high refresh rate display mode", t)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        configureHighRefreshRate()

        isFirebaseReady(this)
        try {
            AppAnalytics.initialize(this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AppAnalytics initialization failed", t)
        }
        try {
            AdMobManager.initialize(this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AdMobManager initialization failed", t)
        }
        try {
            AppUpdateManager.bindActivity(this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AppUpdateManager bindActivity failed", t)
        }

        // Handle external Intent if opened with a document
        handleIncomingIntent(intent)

        setContent {
            val appearanceMode by viewModel.appearanceMode.collectAsState()
            val useDarkTheme = when (appearanceMode) {
                AppearanceMode.SYSTEM -> isSystemInDarkTheme()
                AppearanceMode.LIGHT -> false
                AppearanceMode.DARK -> true
            }
            MyApplicationTheme(darkTheme = useDarkTheme) {
                MainAppContent(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        try {
            AdMobManager.onAppResumed(this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AdMobManager onAppResumed failed", t)
        }
        try {
            AppUpdateManager.bindActivity(this)
            if (AppUpdateManager.isDirectApkUpdateEnabled()) {
                AppUpdateManager.refreshInstallPermissionState(this)
            }
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AppUpdateManager resume failed", t)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        PdfPageCache.trimAll(level)
        PdfDocumentThumbnailLoader.trimMemory(level)
        PdfTextExtractor.trimMemory(level)
        AdMobManager.onTrimMemory(level)
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        @Suppress("DEPRECATION")
        super.onLowMemory()
        @Suppress("DEPRECATION")
        val critical = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        PdfPageCache.trimAll(critical)
        PdfDocumentThumbnailLoader.trimMemory(critical)
        PdfTextExtractor.trimMemory(critical)
        AdMobManager.onTrimMemory(critical)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return

        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> null
        }

        if (uri != null) {
            val mimeType = intent.type
            viewModel.importPdfAndOpen(
                uri = uri,
                hintMimeType = mimeType,
                onFailed = {
                    AppAnalytics.logDocumentOpenFailed(this, mimeType ?: "unknown")
                    Toast.makeText(this, "Unable to open selected document", Toast.LENGTH_SHORT).show()
                }
            ) { openedEntity ->
                viewModel.requestOpenDocument(openedEntity)
            }
        }
    }
}

@Composable
fun MainAppContent(
    viewModel: PdfViewModel
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Main) }
    var selectedNavTab by remember { mutableStateOf(MainNavTab.FILES) }
    val pendingOpenDocument by viewModel.pendingOpenDocument.collectAsState()
    val updateState by AppUpdateManager.state.collectAsState()
    val isUpdateDialogVisible by AppUpdateManager.dialogVisible.collectAsState()

    LaunchedEffect(Unit) {
        try {
            PdfFastCacheManager.refreshStats(context.applicationContext)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "PdfFastCacheManager refreshStats failed", t)
        }
        try {
            AppUpdateManager.startCheckForUpdates(activity ?: context, isManual = false)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "App update check failed on launch", t)
        }
    }

    LaunchedEffect(currentScreen, selectedNavTab) {
        val screenName = when (val screen = currentScreen) {
            is AppScreen.Main -> when (selectedNavTab) {
                MainNavTab.FILES -> AppAnalytics.SCREEN_DOCUMENTS
                MainNavTab.RECENT -> AppAnalytics.SCREEN_RECENT
                MainNavTab.TOOLS -> AppAnalytics.SCREEN_TOOLS
            }
            is AppScreen.Viewer -> when (screen.entity.documentType) {
                DocumentType.PDF -> AppAnalytics.SCREEN_PDF_VIEWER
                DocumentType.WORD -> AppAnalytics.SCREEN_WORD_VIEWER
                DocumentType.EXCEL -> AppAnalytics.SCREEN_EXCEL_VIEWER
                DocumentType.PPT -> AppAnalytics.SCREEN_PPT_VIEWER
                DocumentType.TEXT -> AppAnalytics.SCREEN_TEXT_VIEWER
                DocumentType.OTHER -> AppAnalytics.SCREEN_PDF_VIEWER
            }
            is AppScreen.Editor -> AppAnalytics.SCREEN_PDF_EDITOR
            is AppScreen.WebOfficeEditor -> "office_web_editor"
            is AppScreen.Organizer -> "pdf_organizer"
            is AppScreen.RecycleBin -> "recycle_bin"
        }
        AppAnalytics.logScreenView(context, screenName)
    }

    BackHandler(enabled = currentScreen is AppScreen.Main && selectedNavTab != MainNavTab.FILES) {
        selectedNavTab = MainNavTab.FILES
    }

    val pendingQuickTool by viewModel.pendingQuickPdfTool.collectAsState()
    LaunchedEffect(pendingQuickTool) {
        when (val req = pendingQuickTool) {
            is PdfViewModel.QuickPdfToolRequest.Organize -> {
                viewModel.clearQuickPdfTool()
                val source = resolveReadablePdfFile(context, req.entity)
                if (source != null) {
                    currentScreen = AppScreen.Organizer(source, req.entity.title)
                } else {
                    Toast.makeText(context, "Unable to read this PDF for organizing", Toast.LENGTH_SHORT).show()
                }
            }
            is PdfViewModel.QuickPdfToolRequest.Split,
            is PdfViewModel.QuickPdfToolRequest.Merge,
            is PdfViewModel.QuickPdfToolRequest.ConvertToWord -> {
                currentScreen = AppScreen.Main
                selectedNavTab = MainNavTab.TOOLS
            }
            null -> Unit
        }
    }

    var pendingLockEntity by remember { mutableStateOf<PdfEntity?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }

    fun openWithInterstitialCheck(entity: PdfEntity) {
        AppAnalytics.logDocumentOpened(context, entity.documentType)
        val targetPage = viewModel.consumePendingInitialPage() ?: 1
        try {
            AdMobManager.showOpenDocumentInterstitial(activity) {
                viewModel.openPdf(entity)
                currentScreen = AppScreen.Viewer(entity, initialPage = targetPage)
            }
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "AdMobManager interstitial failed, opening document directly", t)
            viewModel.openPdf(entity)
            currentScreen = AppScreen.Viewer(entity, initialPage = targetPage)
        }
    }

    fun checkAndOpenDocument(entity: PdfEntity) {
        if (entity.isLocked && entity.password.isNotBlank()) {
            pendingLockEntity = entity
            pinInput = ""
            pinError = false
        } else {
            openWithInterstitialCheck(entity)
        }
    }

    LaunchedEffect(pendingOpenDocument) {
        pendingOpenDocument?.let { entity ->
            viewModel.clearPendingOpenDocument()
            checkAndOpenDocument(entity)
        }
    }

    when (val screen = currentScreen) {
        is AppScreen.Viewer -> {
            key(screen.entity.path, screen.initialPage, screen.entity.lastModifiedTimestamp) {
                when (screen.entity.documentType) {
                    DocumentType.PDF -> {
                        PdfViewerScreen(
                            entity = screen.entity,
                            viewModel = viewModel,
                            onBack = { currentScreen = AppScreen.Main },
                            onNavigateToEdit = { entity ->
                                val resolved = resolveReadablePdfFile(context, entity)
                                if (resolved != null && resolved.exists() && resolved.length() > 0L) {
                                    currentScreen = AppScreen.Editor(resolved)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Unable to open this PDF for editing",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onNavigateToEditAtPage = { entity, pageNum ->
                                val resolved = resolveReadablePdfFile(context, entity)
                                if (resolved != null && resolved.exists() && resolved.length() > 0L) {
                                    currentScreen = AppScreen.Editor(resolved, initialPage = pageNum)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Unable to open this PDF for editing",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onOpenDocumentFile = { file ->
                                val outEntity = PdfEntity(
                                    path = file.absolutePath,
                                    title = file.name,
                                    uriString = Uri.fromFile(file).toString(),
                                    sizeBytes = file.length(),
                                    lastModifiedTimestamp = file.lastModified(),
                                    folderName = "Converted Word"
                                )
                                checkAndOpenDocument(outEntity)
                            },
                            initialPage = screen.initialPage
                        )
                    }
                    DocumentType.WORD, DocumentType.TEXT -> {
                        OfficeWebEditorScreen(
                            entity = screen.entity,
                            onBack = { currentScreen = AppScreen.Main },
                            onSaved = { updated ->
                                currentScreen = AppScreen.Viewer(updated)
                            }
                        )
                    }
                    DocumentType.PPT -> {
                        WordViewerScreen(
                            entity = screen.entity,
                            onBack = { currentScreen = AppScreen.Main },
                            onDelete = { entityToDelete ->
                                currentScreen = AppScreen.Main
                                viewModel.deletePdf(entityToDelete)
                            },
                            onDeletePermanently = { entityToDelete ->
                                currentScreen = AppScreen.Main
                                viewModel.permanentlyDeletePdf(entityToDelete)
                            },
                            onEdit = null
                        )
                    }
                    DocumentType.EXCEL -> {
                        ExcelViewerScreen(
                            entity = screen.entity,
                            onBack = { currentScreen = AppScreen.Main },
                            onDelete = { entityToDelete ->
                                currentScreen = AppScreen.Main
                                viewModel.deletePdf(entityToDelete)
                            },
                            onDeletePermanently = { entityToDelete ->
                                currentScreen = AppScreen.Main
                                viewModel.permanentlyDeletePdf(entityToDelete)
                            },
                            onEdit = { entityToEdit ->
                                currentScreen = AppScreen.WebOfficeEditor(entityToEdit)
                            }
                        )
                    }
                    else -> {
                        PdfViewerScreen(
                            entity = screen.entity,
                            viewModel = viewModel,
                            onBack = { currentScreen = AppScreen.Main },
                            onNavigateToEdit = { entity ->
                                val resolved = resolveReadablePdfFile(context, entity)
                                if (resolved != null && resolved.exists() && resolved.length() > 0L) {
                                    currentScreen = AppScreen.Editor(resolved)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Unable to open this PDF for editing",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onNavigateToEditAtPage = { entity, pageNum ->
                                val resolved = resolveReadablePdfFile(context, entity)
                                if (resolved != null && resolved.exists() && resolved.length() > 0L) {
                                    currentScreen = AppScreen.Editor(resolved, initialPage = pageNum)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Unable to open this PDF for editing",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onOpenDocumentFile = { file ->
                                val outEntity = PdfEntity(
                                    path = file.absolutePath,
                                    title = file.name,
                                    uriString = Uri.fromFile(file).toString(),
                                    sizeBytes = file.length(),
                                    lastModifiedTimestamp = file.lastModified(),
                                    folderName = "Converted Word"
                                )
                                checkAndOpenDocument(outEntity)
                            },
                            initialPage = screen.initialPage
                        )
                    }
                }
            }
        }

        is AppScreen.Editor -> {
            PdfEditorScreen(
                file = screen.file,
                viewModel = viewModel,
                onBack = { currentScreen = AppScreen.Main },
                initialPage = screen.initialPage
            )
        }

        is AppScreen.WebOfficeEditor -> {
            val isExcel = screen.entity.documentType == DocumentType.EXCEL
            OfficeWebEditorScreen(
                entity = screen.entity,
                onBack = {
                    currentScreen = if (isExcel) AppScreen.Viewer(screen.entity) else AppScreen.Main
                },
                onSaved = { updated ->
                    currentScreen = AppScreen.Viewer(updated)
                }
            )
        }

        is AppScreen.Organizer -> {
            PdfOrganizerScreen(
                sourceFile = screen.file,
                displayName = screen.displayName,
                viewModel = viewModel,
                onBack = { currentScreen = AppScreen.Main }
            )
        }

        is AppScreen.RecycleBin -> {
            RecycleBinScreen(
                viewModel = viewModel,
                onBack = { currentScreen = AppScreen.Main }
            )
        }

        is AppScreen.Main -> {
            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(viewModel) {
                viewModel.trashUndoEvents.collect { event ->
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = "UNDO",
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoTrashBatch(event.trashIds)
                    }
                }
            }
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AdMobBannerView(modifier = Modifier.fillMaxWidth().widthIn(max = 728.dp))

                        MainBottomNavigationBar(
                            selectedNavTab = selectedNavTab,
                            onSelectTab = { selectedNavTab = it }
                        )
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = padding.calculateBottomPadding()),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 860.dp)
                    ) {
                        when (selectedNavTab) {
                            MainNavTab.FILES -> {
                                FileListScreen(
                                    viewModel = viewModel,
                                    onOpenDocument = { checkAndOpenDocument(it) }
                                )
                            }
                            MainNavTab.RECENT -> {
                                RecentFilesScreen(
                                    viewModel = viewModel,
                                    onOpenDocument = { checkAndOpenDocument(it) },
                                    onNavigateToDocuments = { selectedNavTab = MainNavTab.FILES }
                                )
                            }
                            MainNavTab.TOOLS -> {
                                PdfToolsScreen(
                                    viewModel = viewModel,
                                    onNavigateToEditWithFile = { file ->
                                        currentScreen = AppScreen.Editor(file)
                                    },
                                    onNavigateToOrganizeWithFile = { file, name ->
                                        currentScreen = AppScreen.Organizer(file, name)
                                    },
                                    onNavigateToRecycleBin = {
                                        currentScreen = AppScreen.RecycleBin
                                    },
                                    onOpenDocumentFile = { file ->
                                        val entity = PdfEntity(
                                            path = file.absolutePath,
                                            title = file.name,
                                            uriString = Uri.fromFile(file).toString(),
                                            sizeBytes = file.length(),
                                            lastModifiedTimestamp = file.lastModified(),
                                            folderName = "Split Pages"
                                        )
                                        checkAndOpenDocument(entity)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Unlock PIN Dialog
    pendingLockEntity?.let { entity ->
        var showUnlockPin by remember(entity.path) { mutableStateOf(false) }
        val maxUnlockLength = maxOf(16, entity.password.length)
        val unlockKeyboardType = if (entity.password.all { it.isDigit() }) {
            KeyboardType.NumberPassword
        } else {
            KeyboardType.Password
        }
        fun attemptUnlock() {
            if (pinInput == entity.password) {
                val toOpen = entity
                pendingLockEntity = null
                openWithInterstitialCheck(toOpen)
            } else {
                pinError = true
            }
        }
        AlertDialog(
            onDismissRequest = { pendingLockEntity = null },
            title = { Text("Enter Document PIN", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Text("This document is protected with a security PIN.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= maxUnlockLength) pinInput = it
                            pinError = false
                        },
                        singleLine = true,
                        isError = pinError,
                        label = { Text("4-6 Digit PIN") },
                        visualTransformation = if (showUnlockPin) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showUnlockPin = !showUnlockPin }) {
                                Icon(
                                    imageVector = if (showUnlockPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showUnlockPin) R.string.doc_lock_toggle_hide else R.string.doc_lock_toggle_show
                                    )
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = unlockKeyboardType,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { attemptUnlock() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("document_unlock_pin_input")
                    )
                    if (pinError) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Incorrect PIN! Please try again.", color = BrandCrimson, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { attemptUnlock() },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    modifier = Modifier.testTag("document_unlock_confirm_button")
                ) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLockEntity = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // In-App Update Prompt & APK Installer Dialog
    AppUpdateDialog(
        state = updateState,
        visible = isUpdateDialogVisible,
        onStartDownload = { release ->
            AppUpdateManager.startDownloadAndInstall(activity ?: context, release)
        },
        onInstallApk = { readyState ->
            AppUpdateManager.launchApkInstaller(activity ?: context, readyState.apkFile)
        },
        onOpenInstallPermission = {
            AppUpdateManager.openUnknownSourcesSettings(activity ?: context)
        },
        onOpenInBrowser = { url ->
            AppUpdateManager.openDownloadInBrowser(activity ?: context, url)
        },
        onDismiss = {
            AppUpdateManager.dismissDialog()
        },
        onRetryCheck = {
            try {
                AppAnalytics.logCheckUpdateClicked(context)
                AppUpdateManager.startCheckForUpdates(activity ?: context, isManual = true)
            } catch (t: Throwable) {
                Log.w(MAIN_ACTIVITY_TAG, "Manual update check failed", t)
            }
        }
    )
}

@Composable
fun MainBottomNavigationBar(
    selectedNavTab: MainNavTab,
    onSelectTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("main_bottom_navigation_bar")
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainNavTab.entries.forEach { tab ->
                    val isSelected = tab == selectedNavTab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 2.dp, vertical = 2.dp)
                            .testTag("nav_tab_${tab.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = tab.title,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
