package com.example.pdf

import android.content.ContentValues
import android.content.Context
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
        val mimeType: String
    )

    data class ImageCompressionBatchResult(
        val items: List<CompressedImageItem>,
        val totalOriginalBytes: Long,
        val totalCompressedBytes: Long,
        val totalPercentageSaved: Int,
        val displayLocation: String,
        val previewBitmap: Bitmap? = null
    )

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
            } catch (_: Exception) {}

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
                    targetMaxWidth = 512,
                    targetMaxHeight = 512,
                    rotationDegrees = exifRotation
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
        var firstPreview: Bitmap? = null
        val timestampSuffix = (System.currentTimeMillis() % 100_000L)

        for ((index, uri) in uris.withIndex()) {
            val (rawName, queriedSize) = queryDisplayNameAndSize(context, uri, index + 1)
            val originalSize = if (queriedSize > 0L) queriedSize else measureUriBytes(context, uri)
            val rotation = readExifRotationDegrees(context, uri)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
            } catch (_: Exception) {}

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                onProgress?.invoke(index + 1, uris.size)
                continue
            }

            val rawOrientedW = if (rotation == 90 || rotation == 270) bounds.outHeight else bounds.outWidth
            val rawOrientedH = if (rotation == 90 || rotation == 270) bounds.outWidth else bounds.outHeight

            val (desiredW, desiredH) = computeTargetDimensions(
                srcWidth = rawOrientedW,
                srcHeight = rawOrientedH,
                resolutionOption = config.resolutionOption
            )

            val decoded = decodeSampledOrientedBitmap(
                context = context,
                uri = uri,
                targetMaxWidth = desiredW,
                targetMaxHeight = desiredH,
                rotationDegrees = rotation
            )
            if (decoded == null) {
                onProgress?.invoke(index + 1, uris.size)
                continue
            }

            val resized = if (decoded.width > desiredW || decoded.height > desiredH) {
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

            val formatToUse = if (config.targetSizeKb != null && config.format == OutputFormat.PNG) {
                OutputFormat.JPEG
            } else {
                config.format
            }

            val preparedBitmap = if (formatToUse == OutputFormat.JPEG && resized.hasAlpha()) {
                flattenAlphaToWhite(resized).also {
                    if (it !== resized) resized.recycle()
                }
            } else {
                resized
            }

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
                // Keep a tiny copy for the result preview if first item, otherwise recycle immediately
                if (index == 0) {
                    firstPreview = createThumbnailCopy(preparedBitmap, 512)
                }
                preparedBitmap.recycle()
            }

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
                        mimeType = formatToUse.mimeType
                    )
                )
            }

            onProgress?.invoke(index + 1, uris.size)
        }

        if (compressedItems.isEmpty()) {
            firstPreview?.recycle()
            return@withContext null
        }

        ImageCompressionBatchResult(
            items = compressedItems,
            totalOriginalBytes = totalOriginal,
            totalCompressedBytes = totalCompressed,
            totalPercentageSaved = calculateSavedPercentage(totalOriginal, totalCompressed),
            displayLocation = DISPLAY_LOCATION,
            previewBitmap = firstPreview
        )
    }

    private data class EncodedImageResult(
        val bytes: ByteArray,
        val finalWidth: Int,
        val finalHeight: Int
    )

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

                // Step down dimensions by 25% if even quality=10 exceeds targetBytes
                val nextW = (workingBitmap.width * 0.75f).roundToInt()
                val nextH = (workingBitmap.height * 0.75f).roundToInt()
                if (nextW < 120 || nextH < 120) break

                val scaledDown = Bitmap.createScaledBitmap(workingBitmap, nextW, nextH, true)
                if (ownsWorking && workingBitmap !== scaledDown) {
                    workingBitmap.recycle()
                }
                workingBitmap = scaledDown
                ownsWorking = true
            }
        } finally {
            if (ownsWorking && workingBitmap !== bitmap) {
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

    private fun createThumbnailCopy(source: Bitmap, maxDim: Int): Bitmap? {
        return try {
            val scale = minOf(
                maxDim.toFloat() / source.width.toFloat(),
                maxDim.toFloat() / source.height.toFloat(),
                1f
            )
            val w = (source.width * scale).roundToInt().coerceAtLeast(1)
            val h = (source.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, w, h, true)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSampledOrientedBitmap(
        context: Context,
        uri: Uri,
        targetMaxWidth: Int,
        targetMaxHeight: Int,
        rotationDegrees: Int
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

            val sampleSize = calculateInSampleSize(
                srcWidth = bounds.outWidth,
                srcHeight = bounds.outHeight,
                reqWidth = reqRawW.coerceAtLeast(1),
                reqHeight = reqRawH.coerceAtLeast(1)
            )
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            if (rotationDegrees == 0) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                val rotated = Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    matrix,
                    true
                )
                if (rotated !== decoded) decoded.recycle()
                rotated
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
        } catch (_: Exception) {}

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
        } catch (_: Exception) {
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
            } catch (e: Exception) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {}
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
            } catch (_: Exception) {
                Uri.fromFile(outFile)
            }
        }
    }
}
