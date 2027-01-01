package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pdf.PdfDecryptHelper
import com.example.pdf.PdfDecryptResult
import com.example.pdf.PdfPasswordHints
import com.example.pdf.render.PdfAnnotShape
import com.example.pdf.render.PdfAnnotationOverlay
import com.example.pdf.render.PdfRenderEngine
import com.example.pdf.render.PdfTileDescriptor
import com.example.pdf.render.PdfTileMath
import com.example.pdf.render.TileKey
import com.example.pdf.render.drawPdfAnnotationShapes
import com.example.pdf.text.NormalizedTextRect
import com.example.pdf.translate.TranslatedPageOverlay
import com.example.ui.viewmodel.ReaderThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

enum class PdfViewerScrollMode {
    CONTINUOUS_VERTICAL,
    PAGED_HORIZONTAL
}

sealed interface PdfOpenError {
    data class PasswordRequired(val wrongPassword: Boolean = false) : PdfOpenError
    data class Failed(val message: String) : PdfOpenError
}

/**
 * High-performance 120Hz Ultra-Smooth Jetpack Compose PDF Viewer.
 *
 * Implements:
 * 1. Asynchronous Background Rendering (Dispatchers.IO) with Mutex serialization.
 * 2. Smart Double-Buffered LruCache with dynamic memory allocation.
 * 3. Proactive Bidirectional Prefetching (±4 pages around active viewport).
 * 4. Zero-Jank Aspect Ratio preservation preventing LazyColumn layout shifts.
 * 5. Smooth multi-touch Pinch-to-Zoom (1.0x to 4.0x) with bounds clamping.
 * 6. High-speed Animated Double-Tap Zoom-In (2.5x) and Double-Tap Zoom-Out (1.0x).
 * 7. Quick 1-tap "Reset Zoom" floating pill indicator when magnified.
 */
@Composable
fun ComposePdfViewer(
    file: File,
    modifier: Modifier = Modifier,
    uriString: String? = null,
    scrollMode: PdfViewerScrollMode = PdfViewerScrollMode.CONTINUOUS_VERTICAL,
    readerTheme: ReaderThemeMode = ReaderThemeMode.LIGHT,
    targetPage: Int? = null,
    targetPageJumpTrigger: Int = 0,
    targetPageScrollFractionY: Float? = null,
    searchHighlightsByPage: Map<Int, List<NormalizedTextRect>> = emptyMap(),
    activeSearchHighlightPageIndex: Int? = null,
    activeSearchHighlightRects: List<NormalizedTextRect> = emptyList(),
    translatedOverlaysByPage: Map<Int, TranslatedPageOverlay> = emptyMap(),
    showThumbnailBottomSheet: Boolean = false,
    showThumbnailDrawer: Boolean = false,
    showThumbnailStrip: Boolean = false,
    isPageLocked: Boolean = false,
    onCloseThumbnailBottomSheet: () -> Unit = {},
    onCloseThumbnailDrawer: () -> Unit = {},
    onCloseThumbnailStrip: () -> Unit = {},
    onThumbnailPageSelected: (Int) -> Unit = {},
    onPagePillClick: () -> Unit = {},
    onPageLongPress: (Int) -> Unit = {},
    onPageChanged: (Int, Int) -> Unit = { _, _ -> },
    onOpenExternal: (() -> Unit)? = null,
    onDecryptedFileReady: ((File?) -> Unit)? = null,
    documentTitle: String? = null
) {
    val context = LocalContext.current
    var pageCount by remember { mutableIntStateOf(0) }
    var renderEngine by remember { mutableStateOf<PdfRenderEngine?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var activeTempFile by remember { mutableStateOf<File?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isUnlocking by remember { mutableStateOf(false) }
    var openError by remember { mutableStateOf<PdfOpenError?>(null) }
    var submittedPassword by remember(file, uriString) { mutableStateOf<String?>(null) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var activePageNumber by remember(file, uriString) { mutableIntStateOf((targetPage ?: 1).coerceAtLeast(1)) }
    var pageAnnotationsMap by remember(file, uriString, submittedPassword, reloadTrigger) {
        mutableStateOf<Map<Int, List<PdfAnnotShape>>>(emptyMap())
    }

    val latestOnDecryptedFileReady by rememberUpdatedState(onDecryptedFileReady)

    DisposableEffect(file, uriString, submittedPassword, reloadTrigger) {
        onDispose {
            try { renderEngine?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            renderEngine = null
            pfd = null
            val tempToDelete = activeTempFile
            activeTempFile = null
            if (tempToDelete != null) {
                PdfDecryptHelper.deleteTempFileSafely(tempToDelete)
                try {
                    if (tempToDelete.name.startsWith("temp_view_") && tempToDelete.exists()) {
                        tempToDelete.delete()
                    }
                } catch (_: Exception) {}
                latestOnDecryptedFileReady?.invoke(null)
            }
        }
    }

    LaunchedEffect(file, uriString, submittedPassword, reloadTrigger) {
        isLoading = true
        isUnlocking = !submittedPassword.isNullOrEmpty()
        openError = null
        var tempFileToClean: File? = null
        var decryptedTempFile: File? = null
        var openedDescriptor: ParcelFileDescriptor? = null
        var openedEngine: PdfRenderEngine? = null
        var errorResult: PdfOpenError? = null

        val passwordAttempt = submittedPassword

        suspend fun openViaPdfBox(passwordToUse: String): Boolean {
            return when (val result = PdfDecryptHelper.decryptToTempFile(context, file, uriString, passwordToUse)) {
                is PdfDecryptResult.Success -> {
                    val unlockedFile = result.decryptedFile
                    decryptedTempFile = unlockedFile
                    val unlockedPfd = ParcelFileDescriptor.open(unlockedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    openedDescriptor = unlockedPfd
                    val renderer = PdfRenderer(unlockedPfd)
                    val engine = PdfRenderEngine(renderer, ownsRenderer = true)
                    if (engine.pageCount <= 0) {
                        engine.close()
                        unlockedPfd.close()
                        openedDescriptor = null
                        errorResult = PdfOpenError.Failed("This PDF contains no readable pages.")
                        false
                    } else {
                        openedEngine = engine
                        true
                    }
                }
                is PdfDecryptResult.InvalidPassword -> {
                    errorResult = PdfOpenError.PasswordRequired(wrongPassword = passwordToUse.isNotEmpty())
                    false
                }
                is PdfDecryptResult.Error -> {
                    errorResult = if (passwordToUse.isEmpty()) {
                        PdfOpenError.PasswordRequired(wrongPassword = false)
                    } else {
                        PdfOpenError.Failed(result.message)
                    }
                    false
                }
            }
        }

        try {
            withContext(Dispatchers.IO) {
                try {
                    if (!passwordAttempt.isNullOrEmpty() && Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        openViaPdfBox(passwordAttempt)
                        return@withContext
                    }

                    val descriptor: ParcelFileDescriptor? = if (file.exists() && file.canRead()) {
                        try {
                            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                        } catch (_: Exception) {
                            null
                        }
                    } else if (!uriString.isNullOrBlank()) {
                        try {
                            context.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        try {
                            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                        } catch (_: Exception) {
                            null
                        }
                    } ?: run {
                        val uriToTry = if (!uriString.isNullOrBlank()) Uri.parse(uriString) else Uri.fromFile(file)
                        try {
                            val cacheTemp = File(context.cacheDir, "temp_view_${System.currentTimeMillis()}.pdf")
                            context.contentResolver.openInputStream(uriToTry)?.use { input ->
                                cacheTemp.outputStream().use { output -> input.copyTo(output) }
                            }
                            if (cacheTemp.exists() && cacheTemp.length() > 0) {
                                tempFileToClean = cacheTemp
                                ParcelFileDescriptor.open(cacheTemp, ParcelFileDescriptor.MODE_READ_ONLY)
                            } else {
                                try { cacheTemp.delete() } catch (_: Exception) {}
                                null
                            }
                        } catch (_: Exception) {
                            null
                        }
                    }

                    if (descriptor == null) {
                        if (!passwordAttempt.isNullOrEmpty()) {
                            openViaPdfBox(passwordAttempt)
                        } else {
                            errorResult = PdfOpenError.Failed(
                                "This file could not be read. It may have been moved, deleted, or restricted by the source app."
                            )
                        }
                    } else {
                        openedDescriptor = descriptor
                        val pdfRenderer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && !passwordAttempt.isNullOrEmpty()) {
                            val params = LoadParams.Builder().setPassword(passwordAttempt).build()
                            PdfRenderer(descriptor, params)
                        } else {
                            PdfRenderer(descriptor)
                        }
                        val engine = PdfRenderEngine(pdfRenderer, ownsRenderer = true)
                        if (engine.pageCount <= 0) {
                            engine.close()
                            openedDescriptor?.close()
                            openedDescriptor = null
                            errorResult = PdfOpenError.Failed("This PDF contains no readable pages.")
                        } else {
                            openedEngine = engine
                        }
                    }
                } catch (_: SecurityException) {
                    try { openedDescriptor?.close() } catch (_: Exception) {}
                    openedDescriptor = null
                    if (passwordAttempt.isNullOrEmpty()) {
                        // Some bank statements use an empty user password (owner-restricted PDF).
                        // Try unlocking silently with PdfBox before prompting the user.
                        openViaPdfBox("")
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        errorResult = PdfOpenError.PasswordRequired(wrongPassword = true)
                    } else {
                        openViaPdfBox(passwordAttempt)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    try { openedDescriptor?.close() } catch (_: Exception) {}
                    openedDescriptor = null
                    val rawMsg = t.message.orEmpty()
                    val looksPassword = rawMsg.contains("password", ignoreCase = true) ||
                        rawMsg.contains("encrypted", ignoreCase = true)
                    if (!passwordAttempt.isNullOrEmpty()) {
                        // Fallback to PdfBox for PDFs with encryption variants native PdfRenderer rejects
                        openViaPdfBox(passwordAttempt)
                    } else if (looksPassword) {
                        openViaPdfBox("")
                    } else {
                        errorResult = PdfOpenError.Failed(
                            rawMsg.ifBlank { "Unable to open this PDF. It may be corrupted or use an unsupported format." }
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            PdfDecryptHelper.deleteTempFileSafely(decryptedTempFile)
            try { tempFileToClean?.delete() } catch (_: Exception) {}
            try { openedEngine?.close() } catch (_: Exception) {}
            try { openedDescriptor?.close() } catch (_: Exception) {}
            throw ce
        }

        if (openedEngine != null && openedDescriptor != null) {
            if (decryptedTempFile != null) {
                try { tempFileToClean?.delete() } catch (_: Exception) {}
                activeTempFile = decryptedTempFile
                latestOnDecryptedFileReady?.invoke(decryptedTempFile)
            } else {
                activeTempFile = tempFileToClean
                latestOnDecryptedFileReady?.invoke(null)
            }
            pfd = openedDescriptor
            renderEngine = openedEngine
            pageCount = openedEngine!!.pageCount
            isLoading = false
            isUnlocking = false
            openError = null
        } else {
            PdfDecryptHelper.deleteTempFileSafely(decryptedTempFile)
            try { tempFileToClean?.delete() } catch (_: Exception) {}
            renderEngine = null
            pfd = null
            activeTempFile = null
            pageCount = 0
            openError = errorResult ?: PdfOpenError.Failed("Unable to open this PDF file.")
            isLoading = false
            isUnlocking = false
        }
    }

    LaunchedEffect(renderEngine, activeTempFile, file, uriString, submittedPassword) {
        if (renderEngine == null) {
            pageAnnotationsMap = emptyMap()
            return@LaunchedEffect
        }
        val sourceFile = activeTempFile ?: file
        val passwordToUse = if (activeTempFile != null) null else submittedPassword
        pageAnnotationsMap = PdfAnnotationOverlay.loadDocumentAnnotations(
            file = sourceFile,
            context = context,
            uriString = uriString,
            password = passwordToUse
        )
    }

    if (isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                if (isUnlocking) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Unlocking PDF...",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    val currentError = openError
    if (currentError != null || renderEngine == null || pageCount == 0) {
        val matchedPasswordHints = remember(documentTitle, file.name, uriString) {
            PdfPasswordHints.detectHints(
                documentTitle = documentTitle,
                fileName = file.name,
                uriString = uriString
            )
        }
        PdfOpenErrorStateView(
            error = currentError ?: PdfOpenError.Failed("Unable to open this PDF file."),
            matchedHints = matchedPasswordHints,
            onSubmitPassword = { pw -> submittedPassword = pw },
            onRetry = {
                submittedPassword = null
                reloadTrigger++
            },
            onOpenExternal = onOpenExternal,
            modifier = modifier.fillMaxSize()
        )
        return
    }

    val colorFilter = when (readerTheme) {
        ReaderThemeMode.LIGHT -> null
        ReaderThemeMode.SEPIA -> {
            val matrix = ColorMatrix().apply {
                setToScale(0.96f, 0.90f, 0.78f, 1f)
            }
            ColorFilter.colorMatrix(matrix)
        }
        ReaderThemeMode.DARK -> {
            val matrix = ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            ColorFilter.colorMatrix(matrix)
        }
    }

    val handlePageChanged: (Int, Int) -> Unit = { page, total ->
        activePageNumber = page
        onPageChanged(page, total)
    }

    val isDarkTheme = readerTheme == ReaderThemeMode.DARK

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (scrollMode == PdfViewerScrollMode.CONTINUOUS_VERTICAL) {
            ContinuousVerticalViewer(
                renderEngine = renderEngine!!,
                pageCount = pageCount,
                colorFilter = colorFilter,
                isDarkTheme = isDarkTheme,
                initialPage = activePageNumber,
                targetPage = targetPage,
                targetPageJumpTrigger = targetPageJumpTrigger,
                targetPageScrollFractionY = targetPageScrollFractionY,
                searchHighlightsByPage = searchHighlightsByPage,
                activeSearchHighlightPageIndex = activeSearchHighlightPageIndex,
                activeSearchHighlightRects = activeSearchHighlightRects,
                translatedOverlaysByPage = translatedOverlaysByPage,
                readerTheme = readerTheme,
                pageAnnotationsMap = pageAnnotationsMap,
                isPageLocked = isPageLocked,
                onPageLongPress = onPageLongPress,
                onPagePillClick = onPagePillClick,
                onPageChanged = handlePageChanged
            )
        } else {
            PagedHorizontalViewer(
                renderEngine = renderEngine!!,
                pageCount = pageCount,
                colorFilter = colorFilter,
                isDarkTheme = isDarkTheme,
                initialPage = activePageNumber,
                targetPage = targetPage,
                targetPageJumpTrigger = targetPageJumpTrigger,
                searchHighlightsByPage = searchHighlightsByPage,
                activeSearchHighlightPageIndex = activeSearchHighlightPageIndex,
                activeSearchHighlightRects = activeSearchHighlightRects,
                translatedOverlaysByPage = translatedOverlaysByPage,
                readerTheme = readerTheme,
                pageAnnotationsMap = pageAnnotationsMap,
                isPageLocked = isPageLocked,
                onPageLongPress = onPageLongPress,
                onPagePillClick = onPagePillClick,
                onPageChanged = handlePageChanged
            )
        }

        // Floating Bottom Thumbnail Filmstrip
        PdfThumbnailBottomStrip(
            renderEngine = renderEngine!!,
            pageCount = pageCount,
            currentPage = activePageNumber,
            isVisible = showThumbnailStrip,
            colorFilter = colorFilter,
            onSelectPage = onThumbnailPageSelected,
            onClose = onCloseThumbnailStrip,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Slide-in Side Drawer Scrim Overlay
        AnimatedVisibility(
            visible = showThumbnailDrawer,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(onClick = onCloseThumbnailDrawer)
            )
        }

        // Slide-in Side Drawer Sheet
        AnimatedVisibility(
            visible = showThumbnailDrawer,
            enter = slideInHorizontally { -it },
            exit = slideOutHorizontally { -it },
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            PdfThumbnailSideDrawer(
                renderEngine = renderEngine!!,
                pageCount = pageCount,
                currentPage = activePageNumber,
                colorFilter = colorFilter,
                onSelectPage = { page ->
                    onThumbnailPageSelected(page)
                    onCloseThumbnailDrawer()
                },
                onClose = onCloseThumbnailDrawer
            )
        }

        // Modal Bottom Sheet with Low-Res Page Thumbnails Grid
        if (showThumbnailBottomSheet && renderEngine != null) {
            PdfThumbnailBottomSheet(
                renderEngine = renderEngine!!,
                pageCount = pageCount,
                currentPage = activePageNumber,
                colorFilter = colorFilter,
                onSelectPage = { page ->
                    onThumbnailPageSelected(page)
                    onCloseThumbnailBottomSheet()
                },
                onDismissRequest = onCloseThumbnailBottomSheet
            )
        }
    }
}

internal data class VerticalPanScrollResult(
    val newOffsetY: Float,
    val leftoverPanDeltaY: Float
)

internal object PdfZoomMath {
    const val DEFAULT_MIN_SCALE = 1.0f
    const val DEFAULT_MAX_SCALE = 4.0f
    const val DEFAULT_DOUBLE_TAP_SCALE = 2.5f
    const val PINCH_ELASTIC_MIN_RATIO = 0.90f
    const val PINCH_ELASTIC_MAX_RATIO = 1.08f
    const val ZOOM_ACTIVE_EPSILON = 0.02f
    const val QUICK_ZOOM_SENSITIVITY_PER_DP = 0.0075f
    const val ZOOM_DRAG_SCALE_DAMPING = 0.10f
    const val ZOOM_FLING_SCALE_DAMPING = 0.04f
    const val ZOOM_FLING_VELOCITY_BOOST_PER_SCALE = 0.65f
    const val ZOOM_FLING_FRICTION_MULTIPLIER = 0.30f
    const val ZOOM_FLING_MAX_VELOCITY = 28_000f

    fun computeScrollRequestPx(
        leftoverPanDelta: Float,
        currentScale: Float,
        isFling: Boolean = false
    ): Float {
        if (currentScale > 1.0f) {
            val damping = if (isFling) ZOOM_FLING_SCALE_DAMPING else ZOOM_DRAG_SCALE_DAMPING
            val divisor = 1f + (currentScale - 1f) * damping
            return -leftoverPanDelta / divisor
        }
        return -leftoverPanDelta / currentScale.coerceAtLeast(0.5f)
    }

    fun computeZoomFlingVelocity(
        rawVelocityPxPerSec: Float,
        currentScale: Float
    ): Float {
        val boost = 1f + (currentScale - 1f).coerceAtLeast(0f) * ZOOM_FLING_VELOCITY_BOOST_PER_SCALE
        return (rawVelocityPxPerSec * boost).coerceIn(-ZOOM_FLING_MAX_VELOCITY, ZOOM_FLING_MAX_VELOCITY)
    }

    fun computeQuickZoomScale(
        currentScale: Float,
        verticalDeltaPx: Float,
        densityPxPerDp: Float,
        minScale: Float = DEFAULT_MIN_SCALE,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): Float {
        val safeDensity = densityPxPerDp.coerceAtLeast(0.5f)
        val deltaDp = verticalDeltaPx / safeDensity
        val factor = exp(deltaDp * QUICK_ZOOM_SENSITIVITY_PER_DP)
        return clampScaleDuringPinch(currentScale * factor, minScale, maxScale)
    }

    fun clampScaleResting(
        scale: Float,
        minScale: Float = DEFAULT_MIN_SCALE,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): Float = scale.coerceIn(minScale, maxScale)

    fun clampScaleDuringPinch(
        scale: Float,
        minScale: Float = DEFAULT_MIN_SCALE,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): Float = scale.coerceIn(minScale * PINCH_ELASTIC_MIN_RATIO, maxScale * PINCH_ELASTIC_MAX_RATIO)

    fun maxPanOffset(scale: Float, viewportSpan: Float): Float =
        (((scale - 1f).coerceAtLeast(0f)) * viewportSpan.coerceAtLeast(1f)) / 2f

    fun clampOffsets(
        scale: Float,
        viewWidth: Float,
        viewHeight: Float,
        rawX: Float,
        rawY: Float,
        isPageLocked: Boolean = false
    ): Pair<Float, Float> {
        if (scale <= 1.0f) {
            return 0f to 0f
        }
        val maxY = maxPanOffset(scale, viewHeight)
        if (isPageLocked || scale <= 1.0f + ZOOM_ACTIVE_EPSILON) {
            return 0f to rawY.coerceIn(-maxY, maxY)
        }
        val maxX = maxPanOffset(scale, viewWidth)
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    fun computePinchFocalOffsets(
        oldScale: Float,
        newScale: Float,
        oldX: Float,
        oldY: Float,
        prevCentroidX: Float,
        prevCentroidY: Float,
        currCentroidX: Float,
        currCentroidY: Float,
        viewWidth: Float,
        viewHeight: Float,
        isPageLocked: Boolean = false
    ): Pair<Float, Float> {
        if (newScale <= 1.0f || oldScale <= 0f) {
            return 0f to 0f
        }
        val halfW = viewWidth / 2f
        val halfH = viewHeight / 2f
        val cPrevX = prevCentroidX - halfW
        val cPrevY = prevCentroidY - halfH
        val cCurrX = currCentroidX - halfW
        val cCurrY = currCentroidY - halfH
        val ratio = newScale / oldScale
        val rawX = if (isPageLocked) 0f else cCurrX - (cPrevX - oldX) * ratio
        val rawY = cCurrY - (cPrevY - oldY) * ratio
        return clampOffsets(newScale, viewWidth, viewHeight, rawX, rawY, isPageLocked)
    }

    fun computeDoubleTapTargetOffsets(
        targetScale: Float,
        tapX: Float,
        tapY: Float,
        viewWidth: Float,
        viewHeight: Float,
        isPageLocked: Boolean = false
    ): Pair<Float, Float> {
        if (targetScale <= 1.0f) return 0f to 0f
        val pX = tapX - viewWidth / 2f
        val pY = tapY - viewHeight / 2f
        val rawX = if (isPageLocked) 0f else pX * (1f - targetScale)
        val rawY = pY * (1f - targetScale)
        return clampOffsets(targetScale, viewWidth, viewHeight, rawX, rawY, isPageLocked)
    }

    fun splitVerticalPanAndScroll(
        currentOffsetY: Float,
        panDeltaY: Float,
        maxY: Float
    ): VerticalPanScrollResult {
        val clampedMaxY = maxY.coerceAtLeast(0f)
        val targetOffsetY = currentOffsetY + panDeltaY
        val clampedOffsetY = targetOffsetY.coerceIn(-clampedMaxY, clampedMaxY)
        val absorbedY = clampedOffsetY - currentOffsetY
        val leftoverY = panDeltaY - absorbedY
        return VerticalPanScrollResult(clampedOffsetY, leftoverY)
    }
}

/**
 * Single hardware-vsync-locked 2D fling runner powered by Android's native spline-based decay.
 * Advances both X and Y inside one [withFrameNanos] callback per frame so 120Hz displays get
 * silky-smooth 8.3ms pacing with zero dual-coroutine contention or premature cancellation.
 */
internal suspend fun runUnifiedSplineFling(
    decaySpec: DecayAnimationSpec<Float>,
    initialVelocityX: Float,
    initialVelocityY: Float,
    minVelocityThreshold: Float = 40f,
    onStep: (deltaX: Float, deltaY: Float) -> Pair<Boolean, Boolean>
) {
    val activeXInit = if (abs(initialVelocityX) > minVelocityThreshold) initialVelocityX else 0f
    val activeYInit = if (abs(initialVelocityY) > minVelocityThreshold) initialVelocityY else 0f
    if (activeXInit == 0f && activeYInit == 0f) return

    val vectorized = decaySpec.vectorize(Float.VectorConverter)
    val zeroVec = AnimationVector1D(0f)
    val velVecX = AnimationVector1D(activeXInit)
    val velVecY = AnimationVector1D(activeYInit)

    val durationX = if (activeXInit != 0f) vectorized.getDurationNanos(zeroVec, velVecX) else 0L
    val durationY = if (activeYInit != 0f) vectorized.getDurationNanos(zeroVec, velVecY) else 0L
    if (durationX <= 0L && durationY <= 0L) return

    var keepX = durationX > 0L
    var keepY = durationY > 0L
    var prevX = 0f
    var prevY = 0f
    var startNanos = -1L

    while (keepX || keepY) {
        val frameNanos = withFrameNanos { it }
        if (startNanos < 0L) {
            startNanos = frameNanos
            continue
        }
        val elapsedNanos = (frameNanos - startNanos).coerceAtLeast(0L)

        var dx = 0f
        if (keepX) {
            val valX = vectorized.getValueFromNanos(elapsedNanos.coerceAtMost(durationX), zeroVec, velVecX).value
            dx = valX - prevX
            prevX = valX
            if (elapsedNanos >= durationX) keepX = false
        }

        var dy = 0f
        if (keepY) {
            val valY = vectorized.getValueFromNanos(elapsedNanos.coerceAtMost(durationY), zeroVec, velVecY).value
            dy = valY - prevY
            prevY = valY
            if (elapsedNanos >= durationY) keepY = false
        }

        if (abs(dx) > 0.0001f || abs(dy) > 0.0001f) {
            val (movedX, movedY) = onStep(dx, dy)
            if (dx != 0f && !movedX) keepX = false
            if (dy != 0f && !movedY) keepY = false
        }
    }
}

/**
 * SmoothZoomableBox provides:
 * 1. Multi-touch smooth pinch-to-zoom (1.0x minScale fit-to-width up to 4.0x maxScale) with
 *    exact center-relative focal point tracking and subtle elastic pinch bounce back to 1.0x.
 * 2. Instant double-tap to zoom in (2.5x) centered directly on the tapped area, or zoom out (1.0x).
 * 3. Full panning + seamless continuous vertical page scroll delegation when zoomed in so users
 *    can navigate across all previous/next pages without zooming back out.
 * 4. Optional horizontal edge-swipe delegation for paged horizontal viewers when zoomed in.
 * 5. Full native passthrough at 1.0x so lists and pagers scroll at 120Hz.
 * 6. Floating "Tap to Reset" badge when magnified.
 */
@Composable
fun SmoothZoomableBox(
    modifier: Modifier = Modifier,
    minScale: Float = PdfZoomMath.DEFAULT_MIN_SCALE,
    maxScale: Float = PdfZoomMath.DEFAULT_MAX_SCALE,
    doubleTapScale: Float = PdfZoomMath.DEFAULT_DOUBLE_TAP_SCALE,
    isPageLocked: Boolean = false,
    enableDoubleTapZoom: Boolean = true,
    enableSingleFingerPan: Boolean = true,
    allowChildDragPassthrough: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onLongPressAtContentY: ((contentY: Float) -> Unit)? = null,
    onScrollVerticalDelta: ((rawDeltaPx: Float) -> Float)? = null,
    canScrollVertical: ((direction: Int) -> Boolean)? = null,
    onHorizontalEdgeSwipe: ((direction: Int) -> Boolean)? = null,
    content: @Composable BoxScope.(currentScale: Float) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val splineDecay = rememberSplineBasedDecay<Float>()
    val effectiveMinScale = minScale.coerceAtLeast(1.0f)
    val effectiveMaxScale = maxScale.coerceAtLeast(effectiveMinScale)
    val effectiveDoubleTapScale = doubleTapScale.coerceIn(effectiveMinScale, effectiveMaxScale)
    val doubleTapSlopPx = remember(density) { with(density) { 28.dp.toPx() } }
    val edgeSwipeThresholdPx = remember(density) { with(density) { 44.dp.toPx() } }
    val currentIsPageLocked by rememberUpdatedState(isPageLocked)
    val currentEnableDoubleTapZoom by rememberUpdatedState(enableDoubleTapZoom)
    val currentEnableSingleFingerPan by rememberUpdatedState(enableSingleFingerPan)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnLongPressAtContentY by rememberUpdatedState(onLongPressAtContentY)
    val currentOnScrollVerticalDelta by rememberUpdatedState(onScrollVerticalDelta)
    val currentCanScrollVertical by rememberUpdatedState(canScrollVertical)
    val currentOnHorizontalEdgeSwipe by rememberUpdatedState(onHorizontalEdgeSwipe)

    var scaleState by remember { mutableFloatStateOf(effectiveMinScale) }
    var offsetXState by remember { mutableFloatStateOf(0f) }
    var offsetYState by remember { mutableFloatStateOf(0f) }
    val pendingVerticalScrollBox = remember { FloatArray(1) }
    var activeAnimJob by remember { mutableStateOf<Job?>(null) }

    val isZoomed by remember(effectiveMinScale) {
        derivedStateOf { scaleState > effectiveMinScale + 0.04f }
    }

    fun animateScaleAndOffsets(
        targetScale: Float,
        targetX: Float,
        targetY: Float,
        useTween: Boolean = false
    ) {
        activeAnimJob?.cancel()
        val startScale = scaleState
        val startX = offsetXState
        val startY = offsetYState
        activeAnimJob = coroutineScope.launch {
            val anim = androidx.compose.animation.core.Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = if (useTween) {
                    tween(160, easing = FastOutSlowInEasing)
                } else {
                    spring(stiffness = Spring.StiffnessMedium)
                }
            ) {
                val fraction = value
                scaleState = startScale + (targetScale - startScale) * fraction
                offsetXState = startX + (targetX - startX) * fraction
                offsetYState = startY + (targetY - startY) * fraction
            }
            scaleState = targetScale
            offsetXState = targetX
            offsetYState = targetY
        }
    }

    LaunchedEffect(isPageLocked) {
        if (isPageLocked && offsetXState != 0f) {
            animateScaleAndOffsets(
                targetScale = PdfZoomMath.clampScaleResting(scaleState, effectiveMinScale, effectiveMaxScale),
                targetX = 0f,
                targetY = offsetYState
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clipToBounds()
            .testTag("pdf_zoomable_container")
    ) {
        val viewWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewHeight = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        fun applyVerticalPanAndScroll(panDeltaY: Float, isFling: Boolean = false): Boolean {
            val currentScale = scaleState.coerceAtLeast(1.0f)
            val maxY = PdfZoomMath.maxPanOffset(currentScale, viewHeight)
            val split = PdfZoomMath.splitVerticalPanAndScroll(offsetYState, panDeltaY, maxY)
            offsetYState = split.newOffsetY
            val absorbedByOffset = abs(split.leftoverPanDeltaY - panDeltaY) > 0.005f
            var consumedByList = 0f
            var keepAlive = false
            val scrollCallback = currentOnScrollVerticalDelta
            val canScrollCallback = currentCanScrollVertical
            if (abs(split.leftoverPanDeltaY) > 0.005f && scrollCallback != null) {
                // Dragging finger UP (leftoverPanDeltaY < 0) scrolls LazyColumn forward (+delta)
                val scrollRequest = PdfZoomMath.computeScrollRequestPx(
                    leftoverPanDelta = split.leftoverPanDeltaY,
                    currentScale = currentScale,
                    isFling = isFling
                )
                val direction = if (scrollRequest > 0f) 1 else -1
                if (canScrollCallback != null && !canScrollCallback.invoke(direction)) {
                    pendingVerticalScrollBox[0] = 0f
                    return absorbedByOffset
                }
                if (pendingVerticalScrollBox[0] != 0f && (pendingVerticalScrollBox[0] > 0f) != (scrollRequest > 0f)) {
                    pendingVerticalScrollBox[0] = 0f
                }
                val totalToDispatch = pendingVerticalScrollBox[0] + scrollRequest
                consumedByList = scrollCallback.invoke(totalToDispatch)
                val remaining = totalToDispatch - consumedByList
                if (abs(consumedByList) > 0.001f) {
                    pendingVerticalScrollBox[0] = if (abs(remaining) in 0.001f..24f) remaining else 0f
                } else if (canScrollCallback == null || canScrollCallback.invoke(direction)) {
                    // Preserve sub-pixel 120Hz deltas so flings never terminate early before crossing a pixel boundary
                    pendingVerticalScrollBox[0] = totalToDispatch.coerceIn(-48f, 48f)
                    keepAlive = true
                } else {
                    pendingVerticalScrollBox[0] = 0f
                }
            } else if (abs(split.leftoverPanDeltaY) <= 0.005f) {
                pendingVerticalScrollBox[0] = 0f
            }
            return absorbedByOffset || abs(consumedByList) > 0.001f || keepAlive
        }

        val eventPass = if (allowChildDragPassthrough) PointerEventPass.Main else PointerEventPass.Initial

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewWidth, viewHeight, effectiveMinScale, effectiveMaxScale, allowChildDragPassthrough) {
                    var lastTapTime = 0L
                    var lastTapPosition = Offset.Zero
                    val doubleTapTimeout = 280L

                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = eventPass
                        )
                        activeAnimJob?.cancel()
                        pendingVerticalScrollBox[0] = 0f
                        val downTime = down.uptimeMillis
                        var releaseTime = downTime
                        val downPosition = down.position
                        var activeSinglePointerId: PointerId = down.id
                        var lastSinglePosition = down.position
                        var wasMultiTouchThisGesture = false
                        var isPinchingCurrently = false
                        var pannedAfterPinch = false
                        var hasMoved = false
                        var childConsumedSingleFinger = allowChildDragPassthrough && down.isConsumed
                        var horizontalEdgeOverscroll = 0f
                        val velocityTracker = VelocityTracker().apply {
                            addPointerInputChange(down)
                        }

                        val isPotentialDoubleTap = currentEnableDoubleTapZoom &&
                            !childConsumedSingleFinger &&
                            lastTapTime > 0L &&
                            (downTime - lastTapTime) in 0L..doubleTapTimeout &&
                            (downPosition - lastTapPosition).getDistance() < doubleTapSlopPx
                        var isDoubleTapDragging = false
                        var prevQuickZoomY = downPosition.y
                        var longPressFired = false

                        val longPressJob = if (!isPotentialDoubleTap && !childConsumedSingleFinger && (currentOnLongPress != null || currentOnLongPressAtContentY != null)) {
                            coroutineScope.launch {
                                delay(450)
                                if (!wasMultiTouchThisGesture && !hasMoved && !isDoubleTapDragging && !childConsumedSingleFinger) {
                                    longPressFired = true
                                    val contentY = (downPosition.y - offsetYState - viewHeight / 2f) / scaleState.coerceAtLeast(0.5f) + viewHeight / 2f
                                    currentOnLongPressAtContentY?.invoke(contentY)
                                    currentOnLongPress?.invoke()
                                }
                            }
                        } else {
                            null
                        }

                        var prevDist = 0f
                        var prevCentroid = Offset.Zero

                        do {
                            val event = awaitPointerEvent(pass = eventPass)
                            val changes = event.changes
                            var pressedCount = 0
                            var firstPressed: PointerInputChange? = null
                            var secondPressed: PointerInputChange? = null
                            for (i in changes.indices) {
                                val c = changes[i]
                                if (c.uptimeMillis > releaseTime) releaseTime = c.uptimeMillis
                                if (c.pressed) {
                                    if (pressedCount == 0) firstPressed = c
                                    else if (pressedCount == 1) secondPressed = c
                                    pressedCount++
                                }
                            }

                            if (pressedCount >= 2 && firstPressed != null && secondPressed != null) {
                                wasMultiTouchThisGesture = true
                                isPinchingCurrently = true
                                isDoubleTapDragging = false
                                childConsumedSingleFinger = false
                                longPressJob?.cancel()
                                val p0 = firstPressed.position
                                val p1 = secondPressed.position
                                val currentDist = (p0 - p1).getDistance()
                                val currentCentroid = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)

                                if (prevDist > 1f && currentDist > 1f) {
                                    val zoomFactor = currentDist / prevDist
                                    val oldScale = scaleState
                                    val newScale = PdfZoomMath.clampScaleDuringPinch(
                                        oldScale * zoomFactor,
                                        effectiveMinScale,
                                        effectiveMaxScale
                                    )
                                    val (clampedX, clampedY) = PdfZoomMath.computePinchFocalOffsets(
                                        oldScale = oldScale,
                                        newScale = newScale,
                                        oldX = offsetXState,
                                        oldY = offsetYState,
                                        prevCentroidX = prevCentroid.x,
                                        prevCentroidY = prevCentroid.y,
                                        currCentroidX = currentCentroid.x,
                                        currCentroidY = currentCentroid.y,
                                        viewWidth = viewWidth,
                                        viewHeight = viewHeight,
                                        isPageLocked = currentIsPageLocked
                                    )
                                    scaleState = newScale
                                    offsetXState = clampedX
                                    offsetYState = clampedY
                                    for (i in changes.indices) changes[i].consume()
                                }
                                prevDist = currentDist
                                prevCentroid = currentCentroid
                            } else if (pressedCount == 1 && firstPressed != null) {
                                prevDist = 0f
                                val p = firstPressed
                                if (allowChildDragPassthrough && p.isConsumed) {
                                    childConsumedSingleFinger = true
                                    longPressJob?.cancel()
                                }
                                if (isPinchingCurrently) {
                                    // Seamlessly hand off remaining finger to single-finger panning/scrolling
                                    isPinchingCurrently = false
                                    pannedAfterPinch = true
                                    hasMoved = true
                                    pendingVerticalScrollBox[0] = 0f
                                    activeSinglePointerId = p.id
                                    lastSinglePosition = p.position
                                    velocityTracker.resetTracking()
                                    velocityTracker.addPointerInputChange(p)
                                    if (
                                        currentEnableSingleFingerPan &&
                                        (scaleState > effectiveMinScale + PdfZoomMath.ZOOM_ACTIVE_EPSILON ||
                                            currentOnScrollVerticalDelta != null)
                                    ) {
                                        p.consume()
                                    }
                                } else {
                                    if (p.id != activeSinglePointerId) {
                                        activeSinglePointerId = p.id
                                        lastSinglePosition = p.position
                                        velocityTracker.resetTracking()
                                    }
                                    velocityTracker.addPointerInputChange(p)

                                    val distFromDown = (p.position - downPosition).getDistance()
                                    val isZoomPanActive = scaleState > effectiveMinScale + PdfZoomMath.ZOOM_ACTIVE_EPSILON
                                    val effectiveTouchSlop = if (isZoomPanActive) {
                                        viewConfiguration.touchSlop * 0.55f
                                    } else {
                                        viewConfiguration.touchSlop
                                    }
                                    var justStartedMove = false
                                    if (!hasMoved && distFromDown > effectiveTouchSlop) {
                                        hasMoved = true
                                        justStartedMove = true
                                        longPressJob?.cancel()
                                        if (isPotentialDoubleTap && !wasMultiTouchThisGesture && !childConsumedSingleFinger) {
                                            isDoubleTapDragging = true
                                            lastTapTime = 0L
                                            prevQuickZoomY = p.position.y
                                        }
                                    }
                                    val shouldContinueVerticalScrollAfterPinch = pannedAfterPinch &&
                                        currentOnScrollVerticalDelta != null

                                    if (isDoubleTapDragging) {
                                        val dy = p.position.y - prevQuickZoomY
                                        prevQuickZoomY = p.position.y
                                        if (abs(dy) > 0.01f) {
                                            val oldScale = scaleState
                                            val newScale = PdfZoomMath.computeQuickZoomScale(
                                                currentScale = oldScale,
                                                verticalDeltaPx = dy,
                                                densityPxPerDp = density.density,
                                                minScale = effectiveMinScale,
                                                maxScale = effectiveMaxScale
                                            )
                                            val (clampedX, clampedY) = PdfZoomMath.computePinchFocalOffsets(
                                                oldScale = oldScale,
                                                newScale = newScale,
                                                oldX = offsetXState,
                                                oldY = offsetYState,
                                                prevCentroidX = downPosition.x,
                                                prevCentroidY = downPosition.y,
                                                currCentroidX = downPosition.x,
                                                currCentroidY = downPosition.y,
                                                viewWidth = viewWidth,
                                                viewHeight = viewHeight,
                                                isPageLocked = currentIsPageLocked
                                            )
                                            scaleState = newScale
                                            offsetXState = clampedX
                                            offsetYState = clampedY
                                        }
                                        p.consume()
                                    } else if (
                                        !childConsumedSingleFinger &&
                                        currentEnableSingleFingerPan &&
                                        hasMoved &&
                                        (isZoomPanActive || shouldContinueVerticalScrollAfterPinch)
                                    ) {
                                        // Use incremental per-event delta to avoid a sudden touch-slop snap on frame 1
                                        val panDelta = p.position - lastSinglePosition

                                        if (isZoomPanActive && !currentIsPageLocked) {
                                            val maxX = PdfZoomMath.maxPanOffset(scaleState, viewWidth)
                                            val nextX = offsetXState + panDelta.x
                                            val clampedX = nextX.coerceIn(-maxX, maxX)
                                            val leftoverX = nextX - clampedX
                                            offsetXState = clampedX

                                            if (currentOnHorizontalEdgeSwipe != null && abs(panDelta.x) > abs(panDelta.y) && abs(leftoverX) > 0.1f) {
                                                horizontalEdgeOverscroll += leftoverX
                                            } else if (abs(panDelta.y) > abs(panDelta.x) * 1.5f) {
                                                horizontalEdgeOverscroll = 0f
                                            }
                                        } else {
                                            offsetXState = 0f
                                        }

                                        applyVerticalPanAndScroll(panDelta.y)
                                        p.consume()
                                    }
                                    lastSinglePosition = p.position
                                }
                            } else if (allowChildDragPassthrough && changes.any { it.isConsumed }) {
                                childConsumedSingleFinger = true
                                longPressJob?.cancel()
                            }
                            if (pressedCount == 0) {
                                for (i in changes.indices) {
                                    if (changes[i].id == activeSinglePointerId) {
                                        velocityTracker.addPointerInputChange(changes[i])
                                    }
                                }
                            }
                        } while (changes.any { it.pressed })

                        longPressJob?.cancel()

                        if (
                            currentEnableDoubleTapZoom &&
                            !longPressFired &&
                            !childConsumedSingleFinger &&
                            !wasMultiTouchThisGesture &&
                            !isDoubleTapDragging &&
                            !hasMoved &&
                            (releaseTime - downTime < 240L)
                        ) {
                            if (isPotentialDoubleTap) {
                                lastTapTime = 0L
                                if (scaleState > effectiveMinScale + 0.06f) {
                                    animateScaleAndOffsets(
                                        targetScale = effectiveMinScale,
                                        targetX = 0f,
                                        targetY = 0f,
                                        useTween = true
                                    )
                                } else {
                                    val (targetX, targetY) = PdfZoomMath.computeDoubleTapTargetOffsets(
                                        targetScale = effectiveDoubleTapScale,
                                        tapX = downPosition.x,
                                        tapY = downPosition.y,
                                        viewWidth = viewWidth,
                                        viewHeight = viewHeight,
                                        isPageLocked = currentIsPageLocked
                                    )
                                    animateScaleAndOffsets(
                                        targetScale = effectiveDoubleTapScale,
                                        targetX = targetX,
                                        targetY = targetY,
                                        useTween = true
                                    )
                                }
                            } else {
                                lastTapTime = releaseTime
                                lastTapPosition = downPosition
                            }
                        } else {
                            if (!currentEnableDoubleTapZoom || childConsumedSingleFinger || isDoubleTapDragging || isPotentialDoubleTap || wasMultiTouchThisGesture) {
                                lastTapTime = 0L
                            }
                            val restingScale = PdfZoomMath.clampScaleResting(
                                scaleState,
                                effectiveMinScale,
                                effectiveMaxScale
                            )
                            if (scaleState < effectiveMinScale) {
                                animateScaleAndOffsets(effectiveMinScale, 0f, 0f)
                            } else if (scaleState > effectiveMaxScale) {
                                val (cx, cy) = PdfZoomMath.clampOffsets(
                                    restingScale,
                                    viewWidth,
                                    viewHeight,
                                    offsetXState,
                                    offsetYState,
                                    currentIsPageLocked
                                )
                                animateScaleAndOffsets(restingScale, cx, cy)
                            } else {
                                val (cx, cy) = PdfZoomMath.clampOffsets(
                                    scaleState,
                                    viewWidth,
                                    viewHeight,
                                    offsetXState,
                                    offsetYState,
                                    currentIsPageLocked
                                )
                                if (cx != offsetXState || cy != offsetYState) {
                                    offsetXState = cx
                                    offsetYState = cy
                                }

                                val switchedPage = if (
                                    !isPinchingCurrently &&
                                    !isDoubleTapDragging &&
                                    !childConsumedSingleFinger &&
                                    currentOnHorizontalEdgeSwipe != null &&
                                    abs(horizontalEdgeOverscroll) > edgeSwipeThresholdPx
                                ) {
                                    // Swiping left (overscroll < 0) goes forward (+1); swiping right goes back (-1)
                                    val direction = if (horizontalEdgeOverscroll < 0f) 1 else -1
                                    val turned = currentOnHorizontalEdgeSwipe?.invoke(direction) == true
                                    if (turned) {
                                        val edgeX = PdfZoomMath.maxPanOffset(scaleState, viewWidth)
                                        val targetEdgeX = if (direction > 0) edgeX else -edgeX
                                        animateScaleAndOffsets(scaleState, targetEdgeX, offsetYState, useTween = true)
                                    }
                                    turned
                                } else {
                                    false
                                }

                                val canZoomFling = scaleState > effectiveMinScale + PdfZoomMath.ZOOM_ACTIVE_EPSILON
                                val canPostPinchScrollFling = pannedAfterPinch && currentOnScrollVerticalDelta != null
                                if (
                                    !switchedPage &&
                                    !isPinchingCurrently &&
                                    !isDoubleTapDragging &&
                                    !childConsumedSingleFinger &&
                                    currentEnableSingleFingerPan &&
                                    hasMoved &&
                                    (canZoomFling || canPostPinchScrollFling)
                                ) {
                                    val velocity = velocityTracker.calculateVelocity(
                                        Velocity(PdfZoomMath.ZOOM_FLING_MAX_VELOCITY, PdfZoomMath.ZOOM_FLING_MAX_VELOCITY)
                                    )
                                    val vx = if (!canZoomFling || currentIsPageLocked) {
                                        0f
                                    } else {
                                        PdfZoomMath.computeZoomFlingVelocity(velocity.x, scaleState)
                                    }
                                    val vy = PdfZoomMath.computeZoomFlingVelocity(velocity.y, scaleState)
                                    val maxX = PdfZoomMath.maxPanOffset(scaleState, viewWidth)
                                    val maxY = PdfZoomMath.maxPanOffset(scaleState, viewHeight)
                                    val canFlingX = canZoomFling && !currentIsPageLocked && abs(vx) > 50f && maxX > 0.5f
                                    val canFlingY = abs(vy) > 50f && (maxY > 0.5f || currentOnScrollVerticalDelta != null)
                                    if (canFlingX || canFlingY) {
                                        activeAnimJob = coroutineScope.launch {
                                            runUnifiedSplineFling(
                                                decaySpec = splineDecay,
                                                initialVelocityX = if (canFlingX) vx else 0f,
                                                initialVelocityY = if (canFlingY) vy else 0f,
                                                onStep = { deltaX, deltaY ->
                                                    val movedX = if (deltaX != 0f) {
                                                        val curMaxX = PdfZoomMath.maxPanOffset(scaleState, viewWidth)
                                                        val nextX = (offsetXState + deltaX).coerceIn(-curMaxX, curMaxX)
                                                        val didMoveX = abs(nextX - offsetXState) > 0.005f
                                                        offsetXState = nextX
                                                        didMoveX
                                                    } else {
                                                        false
                                                    }
                                                    val movedY = if (deltaY != 0f) {
                                                        applyVerticalPanAndScroll(deltaY, isFling = true)
                                                    } else {
                                                        false
                                                    }
                                                    movedX to movedY
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .graphicsLayer {
                    scaleX = scaleState
                    scaleY = scaleState
                    translationX = if (isPageLocked) 0f else offsetXState
                    translationY = offsetYState
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
        ) {
            content(scaleState)
        }

        // Quick 1-Tap Reset Zoom Badge when Magnified
        if (isZoomed) {
            val percentage = (scaleState * 100).roundToInt()
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("pdf_reset_zoom_badge")
                    .clickable {
                        animateScaleAndOffsets(
                            targetScale = effectiveMinScale,
                            targetX = 0f,
                            targetY = 0f,
                            useTween = true
                        )
                    },
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.82f),
                shadowElevation = 4.dp
            ) {
                Text(
                    text = "$percentage% • Reset",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun ContinuousVerticalViewer(
    renderEngine: PdfRenderEngine,
    pageCount: Int,
    colorFilter: ColorFilter?,
    isDarkTheme: Boolean = false,
    initialPage: Int = 1,
    targetPage: Int? = null,
    targetPageJumpTrigger: Int = 0,
    targetPageScrollFractionY: Float? = null,
    searchHighlightsByPage: Map<Int, List<NormalizedTextRect>> = emptyMap(),
    activeSearchHighlightPageIndex: Int? = null,
    activeSearchHighlightRects: List<NormalizedTextRect> = emptyList(),
    translatedOverlaysByPage: Map<Int, TranslatedPageOverlay> = emptyMap(),
    readerTheme: ReaderThemeMode = ReaderThemeMode.LIGHT,
    pageAnnotationsMap: Map<Int, List<PdfAnnotShape>> = emptyMap(),
    isPageLocked: Boolean = false,
    onPageLongPress: (Int) -> Unit = {},
    onPagePillClick: () -> Unit = {},
    onPageChanged: (Int, Int) -> Unit
) {
    val startIndex = (initialPage - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(targetPage, targetPageJumpTrigger) {
        if (targetPage != null && targetPage in 1..pageCount) {
            val pageIdx = targetPage - 1
            listState.scrollToItem(pageIdx)
            val focusFracY = targetPageScrollFractionY
            if (focusFracY != null && focusFracY > 0.08f) {
                // Wait one layout pass so the target page height is known, then center the matched word
                androidx.compose.runtime.withFrameNanos { }
                val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == pageIdx }
                if (itemInfo != null && itemInfo.size > 0) {
                    val viewportH = listState.layoutInfo.viewportSize.height
                    val wordY = (itemInfo.size * focusFracY).roundToInt()
                    val desiredOffset = (wordY - (viewportH * 0.34f).roundToInt())
                        .coerceIn(0, (itemInfo.size - viewportH / 3).coerceAtLeast(0))
                    listState.scrollToItem(pageIdx, desiredOffset)
                }
            }
        }
    }

    var displayPageNumber by remember { mutableIntStateOf(1) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIndex ->
                val currentPage = (firstIndex + 1).coerceIn(1, pageCount)
                displayPageNumber = currentPage
                onPageChanged(currentPage, pageCount)
                renderEngine.prefetchSurroundingPages(firstIndex)
            }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SmoothZoomableBox(
            modifier = Modifier.fillMaxSize(),
            minScale = PdfZoomMath.DEFAULT_MIN_SCALE,
            maxScale = PdfZoomMath.DEFAULT_MAX_SCALE,
            doubleTapScale = PdfZoomMath.DEFAULT_DOUBLE_TAP_SCALE,
            isPageLocked = isPageLocked,
            onLongPressAtContentY = { localY ->
                val visible = listState.layoutInfo.visibleItemsInfo
                val hitItem = visible.firstOrNull { localY >= it.offset && localY <= it.offset + it.size }
                    ?: visible.minByOrNull { item ->
                        when {
                            localY < item.offset -> (item.offset - localY).toFloat()
                            localY > item.offset + item.size -> (localY - (item.offset + item.size)).toFloat()
                            else -> 0f
                        }
                    }
                val pageNum = ((hitItem?.index ?: (displayPageNumber - 1)) + 1).coerceIn(1, pageCount)
                onPageLongPress(pageNum)
            },
            onScrollVerticalDelta = { rawDeltaPx ->
                listState.dispatchRawDelta(rawDeltaPx)
            },
            canScrollVertical = { direction ->
                if (direction > 0) listState.canScrollForward else listState.canScrollBackward
            }
        ) { currentScale ->
            LazyColumn(
                state = listState,
                userScrollEnabled = currentScale <= PdfZoomMath.DEFAULT_MIN_SCALE + PdfZoomMath.ZOOM_ACTIVE_EPSILON,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pdf_continuous_list"),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(top = 8.dp, bottom = 68.dp)
            ) {
                items(
                    count = pageCount,
                    key = { it },
                    contentType = { "pdf_page" }
                ) { index ->
                    val pageActiveRects = if (activeSearchHighlightPageIndex == index) {
                        activeSearchHighlightRects
                    } else {
                        emptyList()
                    }
                    PdfPageItem(
                        renderEngine = renderEngine,
                        pageIndex = index,
                        colorFilter = colorFilter,
                        isDarkTheme = isDarkTheme,
                        zoomScale = currentScale,
                        highlightRects = searchHighlightsByPage[index].orEmpty(),
                        activeHighlightRects = pageActiveRects,
                        activePulseKey = if (pageActiveRects.isNotEmpty()) targetPageJumpTrigger else 0,
                        annotations = pageAnnotationsMap[index].orEmpty(),
                        translatedOverlay = translatedOverlaysByPage[index],
                        readerTheme = readerTheme
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        // Draggable Fast Scrollbar for large multi-page PDFs
        LazyListFastScrollbar(
            listState = listState,
            totalItemsCount = pageCount,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(bottom = 52.dp),
            bubbleLabelProvider = { idx, total -> "Page ${idx + 1} / $total" },
            testTag = "pdf_fast_scrollbar"
        )

        // Fixed unscaled floating Page Navigation Pill at bottom center
        PdfPageNavigationPill(
            currentPage = displayPageNumber,
            pageCount = pageCount,
            onPrevPage = {
                if (displayPageNumber > 1) {
                    coroutineScope.launch {
                        listState.animateScrollToItem((displayPageNumber - 2).coerceAtLeast(0))
                    }
                }
            },
            onNextPage = {
                if (displayPageNumber < pageCount) {
                    coroutineScope.launch {
                        listState.animateScrollToItem(displayPageNumber.coerceAtMost(pageCount - 1))
                    }
                }
            },
            onPillClick = onPagePillClick,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun PagedHorizontalViewer(
    renderEngine: PdfRenderEngine,
    pageCount: Int,
    colorFilter: ColorFilter?,
    isDarkTheme: Boolean = false,
    initialPage: Int = 1,
    targetPage: Int? = null,
    targetPageJumpTrigger: Int = 0,
    searchHighlightsByPage: Map<Int, List<NormalizedTextRect>> = emptyMap(),
    activeSearchHighlightPageIndex: Int? = null,
    activeSearchHighlightRects: List<NormalizedTextRect> = emptyList(),
    translatedOverlaysByPage: Map<Int, TranslatedPageOverlay> = emptyMap(),
    readerTheme: ReaderThemeMode = ReaderThemeMode.LIGHT,
    pageAnnotationsMap: Map<Int, List<PdfAnnotShape>> = emptyMap(),
    isPageLocked: Boolean = false,
    onPageLongPress: (Int) -> Unit = {},
    onPagePillClick: () -> Unit = {},
    onPageChanged: (Int, Int) -> Unit
) {
    val startPage = (initialPage - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { pageCount })
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(targetPage, targetPageJumpTrigger) {
        if (targetPage != null && targetPage in 1..pageCount) {
            pagerState.scrollToPage(targetPage - 1)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                onPageChanged(page + 1, pageCount)
                renderEngine.prefetchSurroundingPages(page)
            }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SmoothZoomableBox(
            modifier = Modifier.fillMaxSize(),
            minScale = PdfZoomMath.DEFAULT_MIN_SCALE,
            maxScale = PdfZoomMath.DEFAULT_MAX_SCALE,
            doubleTapScale = PdfZoomMath.DEFAULT_DOUBLE_TAP_SCALE,
            isPageLocked = isPageLocked,
            onLongPress = { onPageLongPress(pagerState.currentPage + 1) },
            onHorizontalEdgeSwipe = { direction ->
                val targetIndex = pagerState.currentPage + direction
                if (targetIndex in 0 until pageCount) {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(targetIndex)
                    }
                    true
                } else {
                    false
                }
            }
        ) { currentScale ->
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isPageLocked && currentScale <= PdfZoomMath.DEFAULT_MIN_SCALE + PdfZoomMath.ZOOM_ACTIVE_EPSILON,
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val pageActiveRects = if (activeSearchHighlightPageIndex == pageIndex) {
                        activeSearchHighlightRects
                    } else {
                        emptyList()
                    }
                    PdfPageItem(
                        renderEngine = renderEngine,
                        pageIndex = pageIndex,
                        colorFilter = colorFilter,
                        isDarkTheme = isDarkTheme,
                        zoomScale = currentScale,
                        highlightRects = searchHighlightsByPage[pageIndex].orEmpty(),
                        activeHighlightRects = pageActiveRects,
                        activePulseKey = if (pageActiveRects.isNotEmpty()) targetPageJumpTrigger else 0,
                        annotations = pageAnnotationsMap[pageIndex].orEmpty(),
                        translatedOverlay = translatedOverlaysByPage[pageIndex],
                        readerTheme = readerTheme
                    )
                }
            }
        }

        val currentPageNumber = pagerState.currentPage + 1
        PdfPageNavigationPill(
            currentPage = currentPageNumber,
            pageCount = pageCount,
            onPrevPage = {
                if (pagerState.currentPage > 0) {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(pagerState.currentPage - 1)
                    }
                }
            },
            onNextPage = {
                if (pagerState.currentPage < pageCount - 1) {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }
            },
            onPillClick = onPagePillClick,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        )
    }
}

@Composable
internal fun PdfPageNavigationPill(
    currentPage: Int,
    pageCount: Int,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onPillClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.82f),
        shadowElevation = 4.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (pageCount > 1) {
                IconButton(
                    onClick = onPrevPage,
                    enabled = currentPage > 1,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pdf_prev_page_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous page",
                        tint = if (currentPage > 1) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onPillClick)
                    .testTag("pdf_page_indicator_pill")
                    .padding(horizontal = if (pageCount > 1) 8.dp else 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Page $currentPage of $pageCount",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (pageCount > 1) {
                IconButton(
                    onClick = onNextPage,
                    enabled = currentPage < pageCount,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pdf_next_page_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next page",
                        tint = if (currentPage < pageCount) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }
            }
        }
    }
}

@Composable
fun PdfPageItem(
    renderEngine: PdfRenderEngine,
    pageIndex: Int,
    colorFilter: ColorFilter?,
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = false,
    zoomScale: Float = 1f,
    highlightRects: List<NormalizedTextRect> = emptyList(),
    activeHighlightRects: List<NormalizedTextRect> = emptyList(),
    activePulseKey: Int = 0,
    annotations: List<PdfAnnotShape> = emptyList(),
    translatedOverlay: TranslatedPageOverlay? = null,
    readerTheme: ReaderThemeMode = ReaderThemeMode.LIGHT
) {
    var bitmap by remember(renderEngine, pageIndex) {
        mutableStateOf(
            renderEngine.cache.getHighRes(pageIndex) ?: renderEngine.cache.getLowRes(pageIndex)
        )
    }
    var isHighRes by remember(renderEngine, pageIndex) {
        mutableStateOf(renderEngine.cache.getHighRes(pageIndex) != null)
    }
    var pageRatio by remember(renderEngine, pageIndex) {
        mutableFloatStateOf(renderEngine.cache.getAspectRatio(pageIndex))
    }

    val zoomBucket = remember(zoomScale) { PdfTileMath.resolveZoomBucket(zoomScale) }
    var renderedTiles by remember(renderEngine, pageIndex) {
        mutableStateOf<List<Pair<PdfTileDescriptor, Bitmap>>>(emptyList())
    }

    LaunchedEffect(renderEngine, pageIndex) {
        if (!isHighRes) {
            if (bitmap == null) {
                val quick = renderEngine.getOrRenderQuickPreview(pageIndex)
                if (quick != null) {
                    bitmap = quick
                    pageRatio = renderEngine.cache.getAspectRatio(pageIndex)
                }
            }
            val hd = renderEngine.getOrRenderPage(pageIndex)
            if (hd != null) {
                bitmap = hd
                isHighRes = true
                pageRatio = renderEngine.cache.getAspectRatio(pageIndex)
            }
        }
    }

    // Razor-sharp viewport tile overlay when zoomed beyond base HD resolution
    LaunchedEffect(renderEngine, pageIndex, zoomBucket, pageRatio) {
        if (zoomBucket <= 1) {
            if (renderedTiles.isNotEmpty()) renderedTiles = emptyList()
            return@LaunchedEffect
        }
        delay(65L)
        val descriptors = PdfTileMath.computeVisibleTiles(
            pageIndex = pageIndex,
            zoomBucket = zoomBucket,
            aspectRatio = pageRatio,
            maxTiles = 16
        )
        val loaded = ArrayList<Pair<PdfTileDescriptor, Bitmap>>(descriptors.size)
        for (descriptor in descriptors) {
            val tileBmp = renderEngine.getOrRenderTile(descriptor) ?: continue
            loaded.add(descriptor to tileBmp)
            // Progressive center-outward tile sharpening
            renderedTiles = loaded.toList()
        }
    }

    val pulseProgress = remember { Animatable(0f) }
    LaunchedEffect(activeHighlightRects, activePulseKey) {
        if (activeHighlightRects.isNotEmpty()) {
            pulseProgress.snapTo(1f)
            pulseProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
            )
        } else {
            pulseProgress.snapTo(0f)
        }
    }

    val hasHighlights = highlightRects.isNotEmpty() || activeHighlightRects.isNotEmpty()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .padding(horizontal = 10.dp)
            .aspectRatio(pageRatio) // Locked aspect ratio prevents LazyColumn relayout jank
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .border(0.6.dp, Color(0xFFE2E8F0), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null) {
            val imageBitmap = remember(currentBitmap) { currentBitmap.asImageBitmap() }
            val layerModifier = if (hasHighlights && !isDarkTheme) {
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            } else {
                Modifier.fillMaxSize()
            }
            Box(modifier = layerModifier) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "Page ${pageIndex + 1}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    colorFilter = colorFilter
                )

                // Sharp zoom tile overlay aligned precisely inside page bounds
                if (zoomBucket > 1 && renderedTiles.isNotEmpty()) {
                    val tileMapSnapshot = renderedTiles
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pageW = size.width
                        val pageH = size.height
                        for ((desc, tileBmp) in tileMapSnapshot) {
                            if (tileBmp.isRecycled) continue
                            val dstLeft = (desc.normLeft * pageW).roundToInt()
                            val dstTop = (desc.normTop * pageH).roundToInt()
                            val dstRight = (desc.normRight * pageW).roundToInt()
                            val dstBottom = (desc.normBottom * pageH).roundToInt()
                            val dstW = (dstRight - dstLeft).coerceAtLeast(1)
                            val dstH = (dstBottom - dstTop).coerceAtLeast(1)
                            drawImage(
                                image = tileBmp.asImageBitmap(),
                                dstOffset = androidx.compose.ui.unit.IntOffset(dstLeft, dstTop),
                                dstSize = androidx.compose.ui.unit.IntSize(dstW, dstH),
                                colorFilter = colorFilter
                            )
                        }
                    }
                }

                // Crisp ISO 32000 vector annotation overlay (Ink, Shapes, Lines, Stamps, FreeText, etc.)
                if (annotations.isNotEmpty()) {
                    val skipNativeTypes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawPdfAnnotationShapes(
                            shapes = annotations,
                            skipNativeRenderedTypes = skipNativeTypes,
                            isDarkTheme = isDarkTheme
                        )
                    }
                }

                if (hasHighlights) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val bmpW = imageBitmap.width.toFloat().coerceAtLeast(1f)
                        val bmpH = imageBitmap.height.toFloat().coerceAtLeast(1f)
                        val scale = minOf(size.width / bmpW, size.height / bmpH)
                        val drawW = bmpW * scale
                        val drawH = bmpH * scale
                        val offsetX = (size.width - drawW) * 0.5f
                        val offsetY = (size.height - drawH) * 0.5f

                        val padX = (drawW * 0.0045f).coerceIn(2f, 8f)
                        val padY = (drawH * 0.0022f).coerceIn(1.5f, 6f)
                        val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        val activeStrokePx = 2.dp.toPx()
                        val passiveStrokePx = 1.dp.toPx()
                        val pulse = pulseProgress.value

                        fun toCanvasRect(norm: NormalizedTextRect, extraPad: Float = 0f): Pair<Offset, Size> {
                            val l = (offsetX + norm.left * drawW - padX - extraPad).coerceIn(offsetX, offsetX + drawW)
                            val t = (offsetY + norm.top * drawH - padY - extraPad).coerceIn(offsetY, offsetY + drawH)
                            val r = (offsetX + norm.right * drawW + padX + extraPad).coerceIn(l, offsetX + drawW)
                            val b = (offsetY + norm.bottom * drawH + padY + extraPad).coerceIn(t, offsetY + drawH)
                            return Offset(l, t) to Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f))
                        }

                        // 1. All other matches on this page: soft highlighter fill behind dark text
                        for (rect in highlightRects) {
                            if (!rect.isValid()) continue
                            val (pos, boxSize) = toCanvasRect(rect)
                            drawRoundRect(
                                color = if (isDarkTheme) {
                                    Color(0xFFFDE047).copy(alpha = 0.24f)
                                } else {
                                    Color(0xFFFEF08A)
                                },
                                topLeft = pos,
                                size = boxSize,
                                cornerRadius = corner,
                                blendMode = if (isDarkTheme) BlendMode.SrcOver else BlendMode.Multiply
                            )
                            drawRoundRect(
                                color = if (isDarkTheme) {
                                    Color(0xFFFDE047).copy(alpha = 0.5f)
                                } else {
                                    Color(0xFFEAB308).copy(alpha = 0.45f)
                                },
                                topLeft = pos,
                                size = boxSize,
                                cornerRadius = corner,
                                style = Stroke(width = passiveStrokePx)
                            )
                        }

                        // 2. Active selected match: vibrant amber highlight + crisp bounding box + subtle pulse ring
                        for (rect in activeHighlightRects) {
                            if (!rect.isValid()) continue
                            val (pos, boxSize) = toCanvasRect(rect)
                            if (pulse > 0.01f) {
                                val expand = pulse * 6.dp.toPx()
                                val (ringPos, ringSize) = toCanvasRect(rect, extraPad = expand)
                                drawRoundRect(
                                    color = if (isDarkTheme) {
                                        Color(0xFF38BDF8).copy(alpha = pulse * 0.7f)
                                    } else {
                                        Color(0xFFEA580C).copy(alpha = pulse * 0.55f)
                                    },
                                    topLeft = ringPos,
                                    size = ringSize,
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                            drawRoundRect(
                                color = if (isDarkTheme) {
                                    Color(0xFF38BDF8).copy(alpha = 0.36f)
                                } else {
                                    Color(0xFFFCD34D)
                                },
                                topLeft = pos,
                                size = boxSize,
                                cornerRadius = corner,
                                blendMode = if (isDarkTheme) BlendMode.SrcOver else BlendMode.Multiply
                            )
                            drawRoundRect(
                                color = if (isDarkTheme) Color(0xFF38BDF8) else Color(0xFFEA580C),
                                topLeft = pos,
                                size = boxSize,
                                cornerRadius = corner,
                                style = Stroke(width = activeStrokePx)
                            )
                        }
                    }
                }
            }
            if (translatedOverlay != null && translatedOverlay.blocks.isNotEmpty()) {
                val pageContext = LocalContext.current
                val devanagariTypeface = remember(pageContext) {
                    runCatching {
                        androidx.core.content.res.ResourcesCompat.getFont(
                            pageContext,
                            com.example.R.font.noto_sans_devanagari
                        )
                    }.getOrNull()
                }
                val krutiDevTypeface = remember(pageContext) {
                    runCatching {
                        androidx.core.content.res.ResourcesCompat.getFont(
                            pageContext,
                            com.example.R.font.kruti_dev_010
                        )
                    }.getOrNull()
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawTranslatedPageOverlay(
                        overlay = translatedOverlay,
                        bitmapWidth = imageBitmap.width.toFloat(),
                        bitmapHeight = imageBitmap.height.toFloat(),
                        readerTheme = readerTheme,
                        devanagariTypeface = devanagariTypeface,
                        krutiDevTypeface = krutiDevTypeface
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF9FAFB)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun PdfOpenErrorStateView(
    error: PdfOpenError,
    matchedHints: List<com.example.pdf.PdfPasswordHint> = emptyList(),
    onSubmitPassword: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenExternal: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var password by remember(error) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("pdf_open_error_state"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (error) {
                    is PdfOpenError.PasswordRequired -> {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Password protected PDF",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Password-Protected PDF",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (matchedHints.isNotEmpty()) {
                                "Enter the PDF password to unlock this document."
                            } else {
                                "Enter the PDF password to unlock and view this file (such as Aadhaar cards or bank statements)."
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )

                        if (matchedHints.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            PdfPasswordMatchedHintsCard(hints = matchedHints)
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("PDF Password") },
                            singleLine = true,
                            isError = error.wrongPassword,
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showPassword = !showPassword },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (password.isNotEmpty()) {
                                        onSubmitPassword(password)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pdf_password_input")
                        )
                        if (error.wrongPassword) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Incorrect password. Please check the hint and try again.",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { if (password.isNotEmpty()) onSubmitPassword(password) },
                            enabled = password.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("pdf_unlock_button")
                        ) {
                            Text("Unlock & Open PDF")
                        }

                        if (onOpenExternal != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onOpenExternal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdf_open_external_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open in External App")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        PdfCommonPasswordHintsSection(hasMatchedHint = matchedHints.isNotEmpty())
                    }

                    is PdfOpenError.Failed -> {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Unable to open PDF",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Could Not Open PDF",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = error.message,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("pdf_retry_open_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Retry")
                        }
                        if (onOpenExternal != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenExternal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("pdf_open_external_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open in External App")
                            }
                        }
                    }
                }
            }
        }
    }
}

