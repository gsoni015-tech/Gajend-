package com.example.ui.components

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.analytics.AppAnalytics
import com.example.pdf.ImageCompressionHelper
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.PdfViewModel

@Stable
class ImageCompressController internal constructor(
    private val onLaunchPicker: () -> Unit
) {
    fun launchImagePicker() {
        onLaunchPicker()
    }
}

@Composable
fun rememberImageCompressController(
    viewModel: PdfViewModel,
    showBuiltInProgressDialog: Boolean = true
): ImageCompressController {
    val context = LocalContext.current
    val isProcessing by viewModel.isProcessing.collectAsState()
    val progressMessage by viewModel.progressMessage.collectAsState()
    var isLocalImageJobActive by remember { mutableStateOf(false) }

    var selectedSummary by remember {
        mutableStateOf<ImageCompressionHelper.SelectedImagesSummary?>(null)
    }
    var batchResult by remember {
        mutableStateOf<ImageCompressionHelper.ImageCompressionBatchResult?>(null)
    }
    var isDeletingOriginals by remember { mutableStateOf(false) }
    var originalsDeletedMessage by remember { mutableStateOf<String?>(null) }
    var pendingSystemApproval by remember {
        mutableStateOf<ImageCompressionHelper.DeleteOriginalsOutcome.NeedsSystemApproval?>(null)
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isLocalImageJobActive = true
            viewModel.inspectImagesForCompression(context, uris) { summary ->
                isLocalImageJobActive = false
                selectedSummary = summary
            }
        }
    }

    val deleteApprovalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val pending = pendingSystemApproval
        pendingSystemApproval = null
        if (pending == null) {
            isDeletingOriginals = false
            return@rememberLauncherForActivityResult
        }
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val originalUris = batchResult?.items?.map { it.originalUri }.orEmpty()
            viewModel.finishApprovedOriginalImageDelete(
                context = context,
                pending = pending,
                originalUris = originalUris
            ) { info ->
                isDeletingOriginals = false
                originalsDeletedMessage = info.message
                Toast.makeText(context, info.message, Toast.LENGTH_LONG).show()
            }
        } else {
            isDeletingOriginals = false
            Toast.makeText(
                context,
                "Delete cancelled. Both images are kept.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    if (showBuiltInProgressDialog && isLocalImageJobActive && isProcessing) {
        AlertDialog(
            onDismissRequest = {},
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        color = BrandPrimary,
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = progressMessage.ifBlank { "Compressing image..." },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
            },
            confirmButton = {}
        )
    }

    selectedSummary?.let { summary ->
        ImageCompressConfigDialog(
            summary = summary,
            onDismiss = { selectedSummary = null },
            onStartCompress = { config ->
                val uris = summary.items.map { it.uri }
                selectedSummary = null
                originalsDeletedMessage = null
                isDeletingOriginals = false
                isLocalImageJobActive = true
                viewModel.executeCompressImages(context, uris, config) { result ->
                    isLocalImageJobActive = false
                    batchResult = result
                    AppAnalytics.logToolCompleted(context, "compress_image", success = result != null)
                }
            }
        )
    }

    batchResult?.let { result ->
        ImageCompressResultDialog(
            result = result,
            isDeletingOriginals = isDeletingOriginals,
            originalsDeletedMessage = originalsDeletedMessage,
            onDeleteOriginals = {
                if (isDeletingOriginals) return@ImageCompressResultDialog
                isDeletingOriginals = true
                val originalUris = result.items.map { it.originalUri }
                viewModel.requestDeleteOriginalImages(context, originalUris) { outcome ->
                    when (outcome) {
                        is ImageCompressionHelper.DeleteOriginalsOutcome.DeletedAll -> {
                            isDeletingOriginals = false
                            val msg = if (outcome.deletedCount == 1) {
                                "Original image deleted. Compressed image kept!"
                            } else {
                                "${outcome.deletedCount} original images deleted. Compressed images kept!"
                            }
                            originalsDeletedMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                        is ImageCompressionHelper.DeleteOriginalsOutcome.NeedsSystemApproval -> {
                            pendingSystemApproval = outcome
                            try {
                                deleteApprovalLauncher.launch(
                                    IntentSenderRequest.Builder(outcome.intentSender).build()
                                )
                            } catch (_: Throwable) {
                                pendingSystemApproval = null
                                isDeletingOriginals = false
                                Toast.makeText(
                                    context,
                                    "Compressed image kept. Unable to launch system delete dialog.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        is ImageCompressionHelper.DeleteOriginalsOutcome.CompletedWithInfo -> {
                            isDeletingOriginals = false
                            if (outcome.deletedCount > 0) {
                                originalsDeletedMessage = outcome.message
                            }
                            Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
            onDismiss = {
                batchResult = null
                originalsDeletedMessage = null
                isDeletingOriginals = false
            }
        )
    }

    return remember(imagePickerLauncher) {
        ImageCompressController(
            onLaunchPicker = {
                AppAnalytics.logToolOpened(context, "compress_image")
                imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )
    }
}
