package com.example.pdf

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

object ImageCompressionHelper {

    private const val MAX_ORIGINAL_DECODE_DIMENSION = 4096
    private const val PREVIEW_MAX_DIMENSION = 384

    enum class OutputFormat(
        val label: String,
        val extension: String,
        val mimeType: String,
        val supportsQualityControl: Boolean
    ) {
        JPEG("JPG", "jpg", "image/jpeg", true),
        WEBP("WebP", "webp", "image/webp", true),
        PNG("PNG", "png", "image/png", false)
    }

    enum class CompressionPreset(
        val label: String,
        val subtitle: String,
        val qualityPercent: Int,
        val resolutionOption: ResolutionOption
    ) {
        LIGHT("Light", "85% • High detail", 85, ResolutionOption.ORIGINAL),
        BALANCED("Balanced", "70% • Recommended", 70, ResolutionOption.FHD_1920),
        MAXIMUM("Max", "45% • Smallest", 45, ResolutionOption.HD_1280)
    }

    enum class ResolutionOption(
        val label: String,
        val maxDimensionPx: Int?,
        val scaleFactor: Float?
    ) {
        ORIGINAL("Original", null, null),
        FHD_1920("1920px Max", 1920, null),
        HD_1280("1280px Max", 1280, null),
        HALF_50("50% Scale", null, 0.5f)
    }

    data class CompressionConfig(
        val format: OutputFormat = OutputFormat.JPEG,
        val qualityPercent: Int = 70,
        val resolutionOption: ResolutionOption = ResolutionOption.FHD_1920,
        val targetSizeKb: Int? = null
    )

    data class SelectedImageInfo(
        val uri: Uri,
        val displayName: String,
        val sizeBytes: Long,
        val width: Int,
        val height: Int
    )

    data class SelectedImagesSummary(
        val items: List<SelectedImageInfo>,
        val totalSizeBytes: Long,
        val previewBitmap: Bitmap? = null
    )

    data class CompressedImageItem(
        val originalUri: Uri,
        val originalName: String,
        val outputFileName: String,
        val originalSizeBytes: Long,
        val compressedSizeBytes: Long,
        val originalWidth: Int,
        val originalHeight: Int,
        val compressedWidth: Int,
        val compressedHeight: Int,
        val percentageSaved: Int,
        val savedUri: Uri,
        val mimeType: String,
        val originalPreviewBitmap: Bitmap? = null,
        val compressedPreviewBitmap: Bitmap? = null
    )

    data class ImageCompressionBatchResult(
        val items: List<CompressedImageItem>,
        val totalOriginalBytes: Long,
        val totalCompressedBytes: Long,
        val totalPercentageSaved: Int,
        val displayLocation: String,
        val previewBitmap: Bitmap? = null
    )

    sealed class DeleteOriginalsOutcome {
        data class DeletedAll(val deletedCount: Int) : DeleteOriginalsOutcome()
        data class NeedsSystemApproval(
            val intentSender: IntentSender,
            val pendingMediaUris: List<Uri>,
            val alreadyDeletedCount: Int,
            val remainingDocUris: List<Uri>,
            val remainingFiles: List<File>
        ) : DeleteOriginalsOutcome()
        data class CompletedWithInfo(
            val deletedCount: Int,
            val failedCount: Int,
            val message: String
        ) : DeleteOriginalsOutcome()
    }

    const val DISPLAY_LOCATION = "Pictures/NarayaniPDF/Compressed"

    fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun computeTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        resolutionOption: ResolutionOption
    ): Pair<Int, Int> {
        val safeW = srcWidth.coerceAtLeast(1)
        val safeH = srcHeight.coerceAtLeast(1)

        resolutionOption.scaleFactor?.let { factor ->
            val clamped = factor.coerceIn(0.1f, 1.0f)
            return Pair(
                (safeW * clamped).roundToInt().coerceAtLeast(1),
                (safeH * clamped).roundToInt().coerceAtLeast(1)
            )
        }

        val maxDim = resolutionOption.maxDimensionPx ?: return Pair(safeW, safeH)
        val currentMax = max(safeW, safeH)
        if (currentMax <= maxDim) {
            return Pair(safeW, safeH)
        }
        val ratio = maxDim.toFloat() / currentMax.toFloat()
        return Pair(
            (safeW * ratio).roundToInt().coerceAtLeast(1),
            (safeH * ratio).roundToInt().coerceAtLeast(1)
        )
    }

    fun calculateSavedPercentage(originalBytes: Long, compressedBytes: Long): Int {
        if (originalBytes <= 0L) return 0
        val diff = originalBytes - compressedBytes
        if (diff <= 0L) return 0
        return ((diff.toDouble() / originalBytes.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 99)
    }

    fun sanitizeOutputBaseName(rawName: String, fallbackIndex: Int = 1): String {
        val noExt = rawName.substringBeforeLast('.').ifBlank { rawName }
        val sanitized = noExt
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return sanitized.ifBlank { "image_$fallbackIndex" }.take(48)
    }

    fun formatReadableFileSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L)
        return when {
            safeBytes < 1024L -> "$safeBytes B"
            safeBytes < 1024L * 1024L -> {
                val kb = safeBytes / 1024.0
                if (kb >= 100.0) String.format(Locale.US, "%.0f KB", kb)
                else String.format(Locale.US, "%.1f KB", kb)
            }
            else -> String.format(Locale.US, "%.2f MB", safeBytes / (1024.0 * 1024.0))
        }
    }

    suspend fun inspectSelectedImages(
        context: Context,
        uris: List<Uri>
    ): SelectedImagesSummary = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val infos = mutableListOf<SelectedImageInfo>()
        var totalSize = 0L
        var previewBmp: Bitmap? = null

        for ((index, uri) in uris.withIndex()) {
            val (name, queriedSize) = queryDisplayNameAndSize(context, uri, index + 1)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
            } catch (_: Throwable) {}

            val exifRotation = readExifRotationDegrees(context, uri)
            val rawW = bounds.outWidth.coerceAtLeast(0)
            val rawH = bounds.outHeight.coerceAtLeast(0)
            val (orientedW, orientedH) = if (exifRotation == 90 || exifRotation == 270) {
                rawH to rawW
            } else {
                rawW to rawH
            }

            val resolvedSize = if (queriedSize > 0L) {
                queriedSize
            } else {
                measureUriBytes(context, uri)
            }

            totalSize += resolvedSize
            infos.add(
                SelectedImageInfo(
                    uri = uri,
                    displayName = name,
                    sizeBytes = resolvedSize,
                    width = orientedW,
                    height = orientedH
                )
            )

            if (index == 0) {
                previewBmp = decodeSampledOrientedBitmap(
                    context = context,
                    uri = uri,
                    targetMaxWidth = PREVIEW_MAX_DIMENSION,
                    targetMaxHeight = PREVIEW_MAX_DIMENSION,
                    rotationDegrees = exifRotation,
                    preferredConfig = Bitmap.Config.RGB_565
                )
            }
        }

        SelectedImagesSummary(
            items = infos,
            totalSizeBytes = totalSize,
            previewBitmap = previewBmp
        )
    }

    suspend fun compressImages(
        context: Context,
        uris: List<Uri>,
        config: CompressionConfig,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): ImageCompressionBatchResult? = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext null

        val compressedItems = mutableListOf<CompressedImageItem>()
        var totalOriginal = 0L
        var totalCompressed = 0L
        val timestampSuffix = (System.currentTimeMillis() % 100_000L)

        for ((index, uri) in uris.withIndex()) {
            try {
                val (rawName, queriedSize) = queryDisplayNameAndSize(context, uri, index + 1)
                val originalSize = if (queriedSize > 0L) queriedSize else measureUriBytes(context, uri)
                val rotation = readExifRotationDegrees(context, uri)

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                } catch (_: Throwable) {}

                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    onProgress?.invoke(index + 1, uris.size)
                    continue
                }

                val rawOrientedW = if (rotation == 90 || rotation == 270) bounds.outHeight else bounds.outWidth
                val rawOrientedH = if (rotation == 90 || rotation == 270) bounds.outWidth else bounds.outHeight

                val (rawDesiredW, rawDesiredH) = computeTargetDimensions(
                    srcWidth = rawOrientedW,
                    srcHeight = rawOrientedH,
                    resolutionOption = config.resolutionOption
                )

                // Guard ultra-high-resolution camera images (50MP-108MP) from OOM
                val (desiredW, desiredH) = capMaxDimension(
                    width = rawDesiredW,
                    height = rawDesiredH,
                    maxDim = MAX_ORIGINAL_DECODE_DIMENSION
                )

                val formatToUse = if (config.targetSizeKb != null && config.format == OutputFormat.PNG) {
                    OutputFormat.JPEG
                } else {
                    config.format
                }
                val decodeConfig = if (formatToUse == OutputFormat.JPEG) {
                    Bitmap.Config.RGB_565
                } else {
                    Bitmap.Config.ARGB_8888
                }

                val decoded = decodeSampledOrientedBitmap(
                    context = context,
                    uri = uri,
                    targetMaxWidth = desiredW,
                    targetMaxHeight = desiredH,
                    rotationDegrees = rotation,
                    preferredConfig = decodeConfig
                )
                if (decoded == null) {
                    onProgress?.invoke(index + 1, uris.size)
                    continue
                }

                val resized = try {
                    if (decoded.width > desiredW || decoded.height > desiredH) {
                        val ratio = minOf(
                            desiredW.toFloat() / decoded.width.toFloat(),
                            desiredH.toFloat() / decoded.height.toFloat()
                        )
                        val w = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                        val h = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(decoded, w, h, true).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else {
                        decoded
                    }
                } catch (oom: OutOfMemoryError) {
                    System.gc()
                    decoded
                }

                val preparedBitmap = if (
                    formatToUse == OutputFormat.JPEG &&
                    resized.config != Bitmap.Config.RGB_565 &&
                    resized.hasAlpha()
                ) {
                    try {
                        flattenAlphaToWhite(resized).also {
                            if (it !== resized) resized.recycle()
                        }
                    } catch (_: OutOfMemoryError) {
                        System.gc()
                        resized
                    }
                } else {
                    resized
                }

                val originalPreview = decodeSampledOrientedBitmap(
                    context = context,
                    uri = uri,
                    targetMaxWidth = PREVIEW_MAX_DIMENSION,
                    targetMaxHeight = PREVIEW_MAX_DIMENSION,
                    rotationDegrees = rotation,
                    preferredConfig = Bitmap.Config.RGB_565
                )

                val encoded = try {
                    val targetBytes = config.targetSizeKb?.takeIf { it >= 10 }?.toLong()?.times(1024L)
                    if (targetBytes != null) {
                        compressToTargetSize(preparedBitmap, formatToUse, targetBytes)
                    } else {
                        val bytes = encodeBitmapToBytes(preparedBitmap, formatToUse, config.qualityPercent)
                        EncodedImageResult(
                            bytes = bytes,
                            finalWidth = preparedBitmap.width,
                            finalHeight = preparedBitmap.height
                        )
                    }
                } finally {
                    if (!preparedBitmap.isRecycled) {
                        preparedBitmap.recycle()
                    }
                }

                if (encoded.bytes.isEmpty()) {
                    originalPreview?.recycle()
                    onProgress?.invoke(index + 1, uris.size)
                    continue
                }

                // Decode compressed preview directly from the encoded bytes so it's 100% distinct
                // from recycled working bitmaps and shows genuine compressed visual quality.
                val compressedPreview = decodePreviewFromBytes(encoded.bytes, PREVIEW_MAX_DIMENSION)

                val baseName = sanitizeOutputBaseName(rawName, index + 1)
                val outputFileName = "${baseName}_compressed_${timestampSuffix}_${index + 1}.${formatToUse.extension}"

                val savedUri = saveImageToPictures(
                    context = context,
                    bytes = encoded.bytes,
                    fileName = outputFileName,
                    mimeType = formatToUse.mimeType
                )

                if (savedUri != null) {
                    val compressedSize = encoded.bytes.size.toLong()
                    totalOriginal += originalSize
                    totalCompressed += compressedSize
                    compressedItems.add(
                        CompressedImageItem(
                            originalUri = uri,
                            originalName = rawName,
                            outputFileName = outputFileName,
                            originalSizeBytes = originalSize,
                            compressedSizeBytes = compressedSize,
                            originalWidth = rawOrientedW,
                            originalHeight = rawOrientedH,
                            compressedWidth = encoded.finalWidth,
                            compressedHeight = encoded.finalHeight,
                            percentageSaved = calculateSavedPercentage(originalSize, compressedSize),
                            savedUri = savedUri,
                            mimeType = formatToUse.mimeType,
                            originalPreviewBitmap = originalPreview,
                            compressedPreviewBitmap = compressedPreview
                        )
                    )
                } else {
                    originalPreview?.recycle()
                    compressedPreview?.recycle()
                }
            } catch (_: OutOfMemoryError) {
                System.gc()
            } catch (_: Throwable) {
                // Continue gracefully with remaining images
            }

            onProgress?.invoke(index + 1, uris.size)
        }

        if (compressedItems.isEmpty()) {
            return@withContext null
        }

        ImageCompressionBatchResult(
            items = compressedItems,
            totalOriginalBytes = totalOriginal,
            totalCompressedBytes = totalCompressed,
            totalPercentageSaved = calculateSavedPercentage(totalOriginal, totalCompressed),
            displayLocation = DISPLAY_LOCATION,
            previewBitmap = compressedItems.firstOrNull()?.compressedPreviewBitmap
        )
    }

    suspend fun deleteOriginalImages(
        context: Context,
        originalUris: List<Uri>
    ): DeleteOriginalsOutcome = withContext(Dispatchers.IO) {
        if (originalUris.isEmpty()) {
            return@withContext DeleteOriginalsOutcome.CompletedWithInfo(
                deletedCount = 0,
                failedCount = 0,
                message = "No original images found to delete."
            )
        }

        val resolver = context.contentResolver
        val mediaUrisToDelete = mutableListOf<Uri>()
        val documentUrisToDelete = mutableListOf<Uri>()
        val filesToDelete = mutableListOf<File>()
        var unresolvedCount = 0

        for (uri in originalUris.distinct()) {
            val resolvedMediaUri = resolveMediaStoreUri(context, uri)
            when {
                resolvedMediaUri != null -> mediaUrisToDelete.add(resolvedMediaUri)
                uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank() -> {
                    filesToDelete.add(File(uri.path!!))
                }
                DocumentsContract.isDocumentUri(context, uri) -> {
                    documentUrisToDelete.add(uri)
                }
                else -> unresolvedCount++
            }
        }

        var deletedCount = 0
        var failedCount = unresolvedCount

        // API 30+ (Android 11+): MediaStore.createDeleteRequest handles user-approved deletion safely
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mediaUrisToDelete.isNotEmpty()) {
            try {
                val deletePendingIntent = MediaStore.createDeleteRequest(resolver, mediaUrisToDelete)
                return@withContext DeleteOriginalsOutcome.NeedsSystemApproval(
                    intentSender = deletePendingIntent.intentSender,
                    pendingMediaUris = mediaUrisToDelete,
                    alreadyDeletedCount = 0,
                    remainingDocUris = documentUrisToDelete,
                    remainingFiles = filesToDelete
                )
            } catch (_: Throwable) {
                // Fall back to direct ContentResolver deletion below if createDeleteRequest fails
            }
        }

        // API 29 (Android 10) or fallback: direct delete, handling RecoverableSecurityException
        val remainingMediaAfterDirect = mutableListOf<Uri>()
        for (idx in mediaUrisToDelete.indices) {
            val mediaUri = mediaUrisToDelete[idx]
            try {
                val rows = resolver.delete(mediaUri, null, null)
                if (rows > 0) deletedCount++ else failedCount++
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                    remainingMediaAfterDirect.addAll(mediaUrisToDelete.subList(idx, mediaUrisToDelete.size))
                    return@withContext DeleteOriginalsOutcome.NeedsSystemApproval(
                        intentSender = sec.userAction.actionIntent.intentSender,
                        pendingMediaUris = remainingMediaAfterDirect,
                        alreadyDeletedCount = deletedCount,
                        remainingDocUris = documentUrisToDelete,
                        remainingFiles = filesToDelete
                    )
                } else {
                    failedCount++
                }
            } catch (_: Throwable) {
                failedCount++
            }
        }

        val (docDeleted, docFailed) = deleteDocumentsAndFiles(context, documentUrisToDelete, filesToDelete)
        deletedCount += docDeleted
        failedCount += docFailed

        buildDeleteSummaryOutcome(deletedCount, failedCount)
    }

    suspend fun completeDeleteAfterSystemApproval(
        context: Context,
        pending: DeleteOriginalsOutcome.NeedsSystemApproval
    ): DeleteOriginalsOutcome.CompletedWithInfo = withContext(Dispatchers.IO) {
        var deleted = pending.alreadyDeletedCount
        var failed = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // createDeleteRequest already deleted pendingMediaUris on RESULT_OK
            deleted += pending.pendingMediaUris.size
        } else {
            val resolver = context.contentResolver
            for (mediaUri in pending.pendingMediaUris) {
                try {
                    val rows = resolver.delete(mediaUri, null, null)
                    if (rows > 0) deleted++ else failed++
                } catch (_: Throwable) {
                    failed++
                }
            }
        }

        val (docDeleted, docFailed) = deleteDocumentsAndFiles(
            context = context,
            documentUris = pending.remainingDocUris,
            files = pending.remainingFiles
        )
        deleted += docDeleted
        failed += docFailed

        buildDeleteSummaryOutcome(deleted, failed)
    }

    private fun deleteDocumentsAndFiles(
        context: Context,
        documentUris: List<Uri>,
        files: List<File>
    ): Pair<Int, Int> {
        var deleted = 0
        var failed = 0
        val resolver = context.contentResolver

        for (docUri in documentUris) {
            val ok = try {
                DocumentsContract.deleteDocument(resolver, docUri)
            } catch (_: Throwable) {
                try {
                    resolver.delete(docUri, null, null) > 0
                } catch (_: Throwable) {
                    false
                }
            }
            if (ok) deleted++ else failed++
        }

        for (file in files) {
            val ok = try {
                !file.exists() || file.delete()
            } catch (_: Throwable) {
                false
            }
            if (ok) deleted++ else failed++
        }

        return deleted to failed
    }

    private fun buildDeleteSummaryOutcome(
        deletedCount: Int,
        failedCount: Int
    ): DeleteOriginalsOutcome.CompletedWithInfo {
        val message = when {
            deletedCount > 0 && failedCount == 0 ->
                if (deletedCount == 1) "Original image deleted. Compressed image kept!"
                else "$deletedCount original images deleted. Compressed images kept!"
            deletedCount > 0 ->
                "$deletedCount original image(s) deleted; $failedCount could not be removed."
            else ->
                "Compressed image kept. Selected picker item cannot be auto-deleted by Android on this device."
        }
        return DeleteOriginalsOutcome.CompletedWithInfo(
            deletedCount = deletedCount,
            failedCount = failedCount,
            message = message
        )
    }

    private fun resolveMediaStoreUri(context: Context, uri: Uri): Uri? {
        if (uri.authority == MediaStore.AUTHORITY && !uri.path.orEmpty().contains("/picker")) {
            return uri
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                MediaStore.getMediaUri(context, uri)?.let { resolved ->
                    return resolved
                }
            } catch (_: Throwable) {}
        }
        return null
    }

    private data class EncodedImageResult(
        val bytes: ByteArray,
        val finalWidth: Int,
        val finalHeight: Int
    )

    private fun capMaxDimension(width: Int, height: Int, maxDim: Int): Pair<Int, Int> {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val longest = max(safeW, safeH)
        if (longest <= maxDim) return safeW to safeH
        val ratio = maxDim.toFloat() / longest.toFloat()
        return (safeW * ratio).roundToInt().coerceAtLeast(1) to
            (safeH * ratio).roundToInt().coerceAtLeast(1)
    }

    private fun compressToTargetSize(
        bitmap: Bitmap,
        format: OutputFormat,
        targetBytes: Long
    ): EncodedImageResult {
        var workingBitmap = bitmap
        var ownsWorking = false
        var bestBytes: ByteArray? = null
        var bestWidth = bitmap.width
        var bestHeight = bitmap.height

        try {
            for (scaleStep in 0..4) {
                var low = 12
                var high = 95
                var candidateAtStep: ByteArray? = null

                while (low <= high) {
                    val mid = (low + high) / 2
                    val attempt = encodeBitmapToBytes(workingBitmap, format, mid)
                    if (attempt.size <= targetBytes) {
                        candidateAtStep = attempt
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                }

                if (candidateAtStep != null) {
                    return EncodedImageResult(
                        bytes = candidateAtStep,
                        finalWidth = workingBitmap.width,
                        finalHeight = workingBitmap.height
                    )
                }

                val minAtStep = encodeBitmapToBytes(workingBitmap, format, 10)
                if (bestBytes == null || minAtStep.size < bestBytes.size) {
                    bestBytes = minAtStep
                    bestWidth = workingBitmap.width
                    bestHeight = workingBitmap.height
                }

                if (minAtStep.size <= targetBytes) {
                    return EncodedImageResult(
                        bytes = minAtStep,
                        finalWidth = workingBitmap.width,
                        finalHeight = workingBitmap.height
                    )
                }

                val nextW = (workingBitmap.width * 0.75f).roundToInt()
                val nextH = (workingBitmap.height * 0.75f).roundToInt()
                if (nextW < 120 || nextH < 120) break

                val scaledDown = try {
                    Bitmap.createScaledBitmap(workingBitmap, nextW, nextH, true)
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    break
                }
                if (ownsWorking && workingBitmap !== scaledDown) {
                    workingBitmap.recycle()
                }
                workingBitmap = scaledDown
                ownsWorking = true
            }
        } finally {
            if (ownsWorking && workingBitmap !== bitmap && !workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
        }

        val fallbackBytes = bestBytes ?: encodeBitmapToBytes(bitmap, format, 50)
        return EncodedImageResult(
            bytes = fallbackBytes,
            finalWidth = bestWidth,
            finalHeight = bestHeight
        )
    }

    private fun encodeBitmapToBytes(
        bitmap: Bitmap,
        format: OutputFormat,
        qualityPercent: Int
    ): ByteArray {
        val safeQuality = qualityPercent.coerceIn(5, 100)
        val baos = ByteArrayOutputStream()
        val compressFormat = when (format) {
            OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            OutputFormat.PNG -> Bitmap.CompressFormat.PNG
            OutputFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
        }
        bitmap.compress(compressFormat, safeQuality, baos)
        return baos.toByteArray()
    }

    private fun flattenAlphaToWhite(source: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, null)
        return result
    }

    private fun decodePreviewFromBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampledOrientedBitmap(
        context: Context,
        uri: Uri,
        targetMaxWidth: Int,
        targetMaxHeight: Int,
        rotationDegrees: Int,
        preferredConfig: Bitmap.Config = Bitmap.Config.RGB_565
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val (reqRawW, reqRawH) = if (rotationDegrees == 90 || rotationDegrees == 270) {
                targetMaxHeight to targetMaxWidth
            } else {
                targetMaxWidth to targetMaxHeight
            }

            var sampleSize = calculateInSampleSize(
                srcWidth = bounds.outWidth,
                srcHeight = bounds.outHeight,
                reqWidth = reqRawW.coerceAtLeast(1),
                reqHeight = reqRawH.coerceAtLeast(1)
            )

            var decoded: Bitmap? = null
            for (attempt in 0..3) {
                try {
                    val decodeOptions = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = preferredConfig
                    }
                    decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOptions)
                    }
                    if (decoded != null) break
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    sampleSize *= 2
                }
            }
            val safeDecoded = decoded ?: return null

            if (rotationDegrees == 0) {
                safeDecoded
            } else {
                try {
                    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                    val rotated = Bitmap.createBitmap(
                        safeDecoded,
                        0,
                        0,
                        safeDecoded.width,
                        safeDecoded.height,
                        matrix,
                        true
                    )
                    if (rotated !== safeDecoded) safeDecoded.recycle()
                    rotated
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    safeDecoded
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri, index: Int): Pair<String, Long> {
        var name: String? = null
        var size = 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx != -1) name = cursor.getString(nameIdx)
                    if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Throwable) {}

        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
            ?: "image_$index.jpg"
        return (name ?: fallbackName) to size
    }

    private fun measureUriBytes(context: Context, uri: Uri): Long {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                }
                total
            } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    private fun saveImageToPictures(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/NarayaniPDF/Compressed"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return null
            return try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: run {
                    resolver.delete(uri, null, null)
                    return null
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (_: Throwable) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Throwable) {}
                null
            }
        } else {
            val hasLegacyWrite = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val baseDir = if (hasLegacyWrite) {
                @Suppress("DEPRECATION")
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            } else {
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            }
            val outputFolder = File(baseDir, "NarayaniPDF/Compressed").apply { mkdirs() }
            val outFile = File(outputFolder, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
            if (hasLegacyWrite) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
            return try {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    outFile
                )
            } catch (_: Throwable) {
                Uri.fromFile(outFile)
            }
        }
    }
}
