package com.example

import android.Manifest
import android.app.Activity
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.notifications.NotificationTarget
import com.example.notifications.PushNotificationManager
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.NotificationRationaleDialog
import com.example.ui.screens.ExcelViewerScreen
import com.example.ui.screens.FileListScreen
import com.example.ui.screens.PdfEditorScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.RecentFilesScreen
import com.example.ui.screens.WordViewerScreen
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryContainer
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixBorder
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.viewmodel.PdfViewModel
import com.example.update.AppUpdateManager
import com.example.util.PermissionUtils
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

enum class MainNavTab(val title: String, val icon: ImageVector) {
    FILES("Documents", Icons.Default.Description),
    RECENT("Recent Files", Icons.Default.History),
    TOOLS("Tools", Icons.Default.Build)
}

sealed class AppScreen {
    object Main : AppScreen()
    data class Viewer(val entity: PdfEntity, val initialPage: Int = 1) : AppScreen()
    data class Editor(val file: File) : AppScreen()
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
    private val pendingNotificationTarget = MutableStateFlow<NotificationTarget?>(null)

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
            PushNotificationManager.initialize(this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "PushNotificationManager initialization failed", t)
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

        // Handle external Intent if opened with document or notification deep link
        handleIncomingIntent(intent)

        setContent {
            MyApplicationTheme {
                MainAppContent(
                    viewModel = viewModel,
                    pendingNotificationTargetFlow = pendingNotificationTarget,
                    onClearNotificationTarget = { pendingNotificationTarget.value = null }
                )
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
        try {
            PushNotificationManager.refreshPermissionState(this, this)
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "PushNotificationManager resume failed", t)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return

        val rawNotifTarget = intent.getStringExtra(PushNotificationManager.EXTRA_NOTIFICATION_TARGET)
            ?: intent.getStringExtra("target_tab")
            ?: intent.getStringExtra("notification_target")
        val rawNotifAction = intent.getStringExtra("action")
        val fcmMessageId = intent.getStringExtra("google.message_id")
            ?: intent.getStringExtra("gcm.message_id")
        if (!rawNotifTarget.isNullOrBlank() || !rawNotifAction.isNullOrBlank()) {
            pendingNotificationTarget.value = PushNotificationManager.parseNotificationTarget(
                rawTarget = rawNotifTarget,
                rawAction = rawNotifAction
            )
        } else if (!fcmMessageId.isNullOrBlank()) {
            AppAnalytics.logNotificationOpened(this, "general")
        }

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
    viewModel: PdfViewModel,
    pendingNotificationTargetFlow: MutableStateFlow<NotificationTarget?> = remember { MutableStateFlow(null) },
    onClearNotificationTarget: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Main) }
    var selectedNavTab by remember { mutableStateOf(MainNavTab.FILES) }
    val pendingOpenDocument by viewModel.pendingOpenDocument.collectAsState()
    val pendingNotifTarget by pendingNotificationTargetFlow.collectAsState()
    val updateState by AppUpdateManager.state.collectAsState()
    val isUpdateDialogVisible by AppUpdateManager.dialogVisible.collectAsState()
    var showNotificationRationale by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        PushNotificationManager.onPermissionResult(context, granted, activity)
    }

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
        try {
            if (PushNotificationManager.shouldShowFirstLaunchRationale(context)) {
                showNotificationRationale = true
            }
        } catch (t: Throwable) {
            Log.w(MAIN_ACTIVITY_TAG, "Notification rationale check failed", t)
        }
    }

    LaunchedEffect(pendingNotifTarget) {
        val target = pendingNotifTarget ?: return@LaunchedEffect
        AppAnalytics.logNotificationOpened(context, target.wireValue)
        currentScreen = AppScreen.Main
        when (target) {
            NotificationTarget.DOCUMENTS -> selectedNavTab = MainNavTab.FILES
            NotificationTarget.RECENT -> selectedNavTab = MainNavTab.RECENT
            NotificationTarget.TOOLS -> selectedNavTab = MainNavTab.TOOLS
            NotificationTarget.UPDATE_CHECK -> {
                selectedNavTab = MainNavTab.TOOLS
                AppUpdateManager.startCheckForUpdates(activity ?: context, isManual = true)
            }
        }
        onClearNotificationTarget()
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
        }
        AppAnalytics.logScreenView(context, screenName)
    }

    BackHandler(enabled = currentScreen is AppScreen.Main && selectedNavTab != MainNavTab.FILES) {
        selectedNavTab = MainNavTab.FILES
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
                                currentScreen = AppScreen.Editor(File(entity.path))
                            },
                            initialPage = screen.initialPage
                        )
                    }
                    DocumentType.WORD, DocumentType.PPT, DocumentType.TEXT -> {
                        WordViewerScreen(
                            entity = screen.entity,
                            onBack = { currentScreen = AppScreen.Main }
                        )
                    }
                    DocumentType.EXCEL -> {
                        ExcelViewerScreen(
                            entity = screen.entity,
                            onBack = { currentScreen = AppScreen.Main }
                        )
                    }
                    else -> {
                        PdfViewerScreen(
                            entity = screen.entity,
                            viewModel = viewModel,
                            onBack = { currentScreen = AppScreen.Main },
                            onNavigateToEdit = { entity ->
                                currentScreen = AppScreen.Editor(File(entity.path))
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
                onBack = { currentScreen = AppScreen.Main }
            )
        }

        is AppScreen.Main -> {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AdMobBannerView(modifier = Modifier.fillMaxWidth().widthIn(max = 728.dp))

                        Spacer(modifier = Modifier.height(6.dp))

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
                    Text("This document is protected with a security PIN.", fontSize = 13.sp, color = TextSecondary)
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

    NotificationRationaleDialog(
        visible = showNotificationRationale,
        onAllow = {
            showNotificationRationale = false
            PushNotificationManager.markPermissionAsked(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                PushNotificationManager.onPermissionResult(context, true, activity)
            }
        },
        onDismiss = {
            showNotificationRationale = false
            PushNotificationManager.markPermissionAsked(context)
            AppAnalytics.logNotificationPermissionResult(context, false)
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
        color = WhiteMixSurface,
        shadowElevation = 4.dp,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, WhiteMixBorder),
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
                    .defaultMinSize(minHeight = 58.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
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
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 3.dp, vertical = 4.dp)
                            .testTag("nav_tab_${tab.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) BrandPrimaryContainer else Color.Transparent)
                                .padding(horizontal = 14.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = if (isSelected) BrandPrimary else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.title,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) BrandPrimary else TextSecondary
                        )
                    }
                }
            }
        }
    }
}
