package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.DocumentType
import com.example.data.local.PdfEntity
import com.example.reader.OfficeEditorSerializer
import com.example.ui.theme.BrandCrimson
import com.example.ui.theme.BrandPrimary
import com.example.util.ScriptFontMapper.HindiFontMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/**
 * Protected JS bridge (kept via R8 rules in proguard-rules.pro).
 */
class OfficeEditorJsBridge(
    private val onWordSave: (String) -> Unit,
    private val onSheetSave: (String) -> Unit,
    private val onDirty: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onSaveWord(html: String) {
        mainHandler.post { onWordSave(html) }
    }

    @JavascriptInterface
    fun onSaveSheet(json: String) {
        mainHandler.post { onSheetSave(json) }
    }

    @JavascriptInterface
    fun onDirtyChanged(dirty: Boolean) {
        mainHandler.post { onDirty(dirty) }
    }
}

/**
 * Splits spoken voice input into text chunks and newline commands when the user says
 * "enter", "एंटर", "new line", "नई लाइन", "next line", or "अगली लाइन".
 */
internal fun parseVoiceCommands(spoken: String): List<Pair<String, Boolean>> {
    if (spoken.isBlank()) return emptyList()
    val enterRegex = Regex(
        """(?i)(?:\benter\b|\bnew\s+line\b|\bnext\s+line\b|एंटर|नई\s+लाइन|अगली\s+लाइन)"""
    )
    val result = mutableListOf<Pair<String, Boolean>>()
    var lastIdx = 0
    for (match in enterRegex.findAll(spoken)) {
        val before = spoken.substring(lastIdx, match.range.first).trim()
        result.add(before to true)
        lastIdx = match.range.last + 1
    }
    val tail = spoken.substring(lastIdx).trim()
    if (tail.isNotEmpty()) {
        result.add(tail to false)
    }
    return result
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficeWebEditorScreen(
    entity: PdfEntity,
    onBack: () -> Unit,
    onSaved: (PdfEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val isSheetMode = remember(entity.path, entity.title, entity.documentType) {
        OfficeEditorSerializer.isSpreadsheetEntity(entity)
    }

    var isLoadingDoc by remember(entity.path) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var isDirty by remember { mutableStateOf(false) }
    var webPageReady by remember { mutableStateOf(false) }
    var hasMacros by remember { mutableStateOf(false) }
    var vbaProjectBytes by remember { mutableStateOf<ByteArray?>(null) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var sourceFormatLabel by remember { mutableStateOf(if (isSheetMode) "XLSX" else "DOCX") }
    var initialPayload by remember { mutableStateOf<String?>(null) }

    var hindiFontMode by remember { mutableStateOf(HindiFontMode.AUTO) }
    var showFontMenu by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    // Continuous Voice Typing state
    var isVoiceActive by remember { mutableStateOf(false) }
    var voiceLang by remember { mutableStateOf("hi-IN") }
    var voicePartialText by remember { mutableStateOf("") }
    var speechRecognizerRef by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val htmlAssetContent = remember {
        try {
            context.assets.open("office_editor.html").use {
                String(it.readBytes(), StandardCharsets.UTF_8)
            }
        } catch (_: Throwable) {
            "<html><body><p>Editor template unavailable.</p></body></html>"
        }
    }

    // Load document data off main thread
    LaunchedEffect(entity.path, entity.uriString) {
        isLoadingDoc = true
        if (isSheetMode) {
            val loaded = OfficeEditorSerializer.loadForSheetEditor(context, entity)
            initialPayload = loaded.sheetsJson
            hasMacros = loaded.hasMacros
            vbaProjectBytes = loaded.vbaProjectBytes
            sourceFormatLabel = loaded.sourceFormatLabel
            statusNote = loaded.statusNote
        } else {
            val loaded = OfficeEditorSerializer.loadForWordEditor(context, entity)
            initialPayload = loaded.htmlBody
            hasMacros = loaded.hasMacros
            vbaProjectBytes = loaded.vbaProjectBytes
            sourceFormatLabel = loaded.sourceFormatLabel
            statusNote = loaded.statusNote
        }
        isLoadingDoc = false
    }

    // Push loaded payload into WebView once both page & payload are ready
    LaunchedEffect(webPageReady, initialPayload) {
        val wv = webViewRef ?: return@LaunchedEffect
        val payload = initialPayload ?: return@LaunchedEffect
        if (!webPageReady) return@LaunchedEffect
        val b64 = Base64.encodeToString(payload.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val fn = if (isSheetMode) "initSheetDocument" else "initWordDocument"
        wv.evaluateJavascript("window.$fn('$b64', '${hindiFontMode.id}');", null)
    }

    fun pushVoiceToWebView(spoken: String) {
        val wv = webViewRef ?: return
        val cmds = parseVoiceCommands(spoken)
        if (cmds.isEmpty()) return
        for ((text, isNewLine) in cmds) {
            val quoted = JSONObject.quote(text)
            wv.evaluateJavascript("window.insertVoiceText($quoted, $isNewLine);", null)
        }
    }

    fun stopVoiceTyping() {
        isVoiceActive = false
        voicePartialText = ""
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizerRef?.stopListening()
            speechRecognizerRef?.cancel()
            speechRecognizerRef?.destroy()
        } catch (_: Throwable) {
            // Safe cleanup
        }
        speechRecognizerRef = null
    }

    fun startVoiceCycle() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "Voice recognition is unavailable on this device", Toast.LENGTH_SHORT).show()
            isVoiceActive = false
            return
        }
        try {
            speechRecognizerRef?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizerRef = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    voicePartialText = ""
                    if (isVoiceActive) {
                        val delayMs = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 700L else 280L
                        mainHandler.postDelayed({ if (isVoiceActive) startVoiceCycle() }, delayMs)
                    }
                }
                override fun onResults(results: Bundle?) {
                    voicePartialText = ""
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val top = matches?.firstOrNull().orEmpty()
                    if (top.isNotBlank()) {
                        pushVoiceToWebView(top)
                    }
                    if (isVoiceActive) {
                        mainHandler.postDelayed({ if (isVoiceActive) startVoiceCycle() }, 180L)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    voicePartialText = partial
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLang)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (_: Throwable) {
            isVoiceActive = false
            Toast.makeText(context, "Unable to start voice typing", Toast.LENGTH_SHORT).show()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isVoiceActive = true
            startVoiceCycle()
        } else {
            Toast.makeText(context, "Microphone permission is required for voice typing", Toast.LENGTH_SHORT).show()
        }
    }

    fun toggleVoiceTyping() {
        if (isVoiceActive) {
            stopVoiceTyping()
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                isVoiceActive = true
                startVoiceCycle()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    fun finishSave(result: com.example.reader.EditorSaveResult) {
        isSaving = false
        if (result.success) {
            isDirty = false
            val savedFile = result.savedFile
            val newPath = savedFile?.absolutePath ?: entity.path
            val newTitle = result.savedDisplayName.ifBlank { entity.title }
            val newUri = result.savedUriString?.ifBlank { entity.uriString } ?: entity.uriString
            val updatedEntity = entity.copy(
                path = newPath,
                title = newTitle,
                uriString = newUri,
                sizeBytes = savedFile?.length() ?: entity.sizeBytes,
                lastModifiedTimestamp = savedFile?.lastModified() ?: System.currentTimeMillis(),
                fileType = if (isSheetMode) DocumentType.EXCEL.name else DocumentType.WORD.name
            )
            val msg = if (result.savedAsCopy) {
                "Saved copy: ${updatedEntity.title}"
            } else {
                "Saved successfully"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onSaved(updatedEntity)
        } else {
            Toast.makeText(context, result.errorMessage ?: "Save failed", Toast.LENGTH_LONG).show()
        }
    }

    val jsBridge = remember(entity.path, vbaProjectBytes, isSheetMode) {
        OfficeEditorJsBridge(
            onWordSave = { html ->
                scope.launch {
                    val res = OfficeEditorSerializer.saveWordFromHtml(
                        context = context,
                        entity = entity,
                        htmlBody = html,
                        vbaProjectBytes = vbaProjectBytes
                    )
                    withContext(Dispatchers.Main) { finishSave(res) }
                }
            },
            onSheetSave = { json ->
                scope.launch {
                    val res = OfficeEditorSerializer.saveSheetFromJson(
                        context = context,
                        entity = entity,
                        sheetsJson = json,
                        vbaProjectBytes = vbaProjectBytes
                    )
                    withContext(Dispatchers.Main) { finishSave(res) }
                }
            },
            onDirty = { dirty -> isDirty = dirty }
        )
    }

    fun requestBack() {
        stopVoiceTyping()
        if (isDirty) showDiscardDialog = true else onBack()
    }

    BackHandler { requestBack() }

    DisposableEffect(Unit) {
        onDispose {
            stopVoiceTyping()
            webViewRef?.apply {
                removeJavascriptInterface("OfficeEditorJsBridge")
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { requestBack() },
                            modifier = Modifier.testTag("web_editor_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entity.title.ifBlank { "Document" },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isSheetMode) "Sheet Editor ($sourceFormatLabel)" else "Word Editor ($sourceFormatLabel)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }

                        // Script-aware Hindi font picker (Auto / Kruti Dev / Mangal)
                        Box {
                            Surface(
                                onClick = { showFontMenu = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                color = if (hindiFontMode != HindiFontMode.AUTO) BrandPrimary.copy(alpha = 0.1f) else Color.Transparent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("web_editor_hindi_font_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when (hindiFontMode) {
                                            HindiFontMode.AUTO -> "HI"
                                            HindiFontMode.KRUTI_DEV -> "Kruti"
                                            HindiFontMode.MANGAL -> "Mangal"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hindiFontMode != HindiFontMode.AUTO) BrandPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Choose Hindi font",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showFontMenu,
                                onDismissRequest = { showFontMenu = false }
                            ) {
                                HindiFontMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(mode.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                val sub = when (mode) {
                                                    HindiFontMode.AUTO -> "Keep original Hindi & English scripts"
                                                    HindiFontMode.KRUTI_DEV -> "Hindi → Kruti Dev; English untouched"
                                                    HindiFontMode.MANGAL -> "Hindi → Mangal Unicode; English untouched"
                                                }
                                                Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        },
                                        trailingIcon = {
                                            if (hindiFontMode == mode) {
                                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = BrandPrimary)
                                            }
                                        },
                                        onClick = {
                                            hindiFontMode = mode
                                            showFontMenu = false
                                            webViewRef?.evaluateJavascript("window.setHindiFontMode('${mode.id}');", null)
                                        }
                                    )
                                }
                            }
                        }

                        // Voice Typing Button (cursor-level, "enter"/"एंटर" -> new line)
                        IconButton(
                            onClick = { toggleVoiceTyping() },
                            modifier = Modifier.testTag("web_editor_voice_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (isVoiceActive) BrandCrimson else BrandPrimary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isVoiceActive) Icons.Default.Mic else Icons.Default.MicOff,
                                    contentDescription = if (isVoiceActive) "Stop voice typing" else "Start voice typing",
                                    tint = if (isVoiceActive) Color.White else BrandPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Save Button
                        IconButton(
                            onClick = {
                                if (!isSaving && webPageReady) {
                                    stopVoiceTyping()
                                    isSaving = true
                                    webViewRef?.evaluateJavascript("window.requestSaveExport();", null)
                                }
                            },
                            enabled = !isSaving && !isLoadingDoc,
                            modifier = Modifier.testTag("web_editor_save_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = BrandPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = "Save document",
                                    tint = BrandPrimary
                                )
                            }
                        }
                    }

                    // Active Voice Banner or Macro/Format Notice Strip
                    if (isVoiceActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BrandCrimson.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (voicePartialText.isNotBlank()) {
                                    "Listening: $voicePartialText"
                                } else {
                                    "Listening ($voiceLang)... Say \"enter\" or \"एंटर\" for new line"
                                },
                                fontSize = 11.5.sp,
                                color = BrandCrimson,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    voiceLang = if (voiceLang == "hi-IN") "en-IN" else "hi-IN"
                                    if (isVoiceActive) startVoiceCycle()
                                },
                                modifier = Modifier.testTag("web_editor_voice_lang_toggle")
                            ) {
                                Text(
                                    text = if (voiceLang == "hi-IN") "हिन्दी" else "EN",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandCrimson
                                )
                            }
                        }
                    } else if (hasMacros || !statusNote.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hasMacros) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Macros preserved",
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = statusNote ?: "Macros preserved (not executed)",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isLoadingDoc) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("web_editor_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            builtInZoomControls = true
                            displayZoomControls = false
                            useWideViewPort = true
                            loadWithOverviewMode = false
                            cacheMode = WebSettings.LOAD_NO_CACHE
                        }
                        // No custom long-press popup — direct cursor typing!
                        isLongClickable = true
                        addJavascriptInterface(jsBridge, "OfficeEditorJsBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val path = request?.url?.path ?: return null
                                val fontRes = when (path) {
                                    "/appfonts/kruti_dev_010.ttf" -> R.font.kruti_dev_010
                                    "/appfonts/noto_sans_devanagari.ttf" -> R.font.noto_sans_devanagari
                                    else -> null
                                }
                                if (fontRes != null) {
                                    return try {
                                        val bytes = ctx.resources.openRawResource(fontRes).use { it.readBytes() }
                                        WebResourceResponse(
                                            "font/ttf",
                                            "UTF-8",
                                            200,
                                            "OK",
                                            mapOf("Access-Control-Allow-Origin" to "*"),
                                            ByteArrayInputStream(bytes)
                                        )
                                    } catch (_: Throwable) {
                                        null
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                // Keep navigation strictly inside the local editor template
                                val url = request?.url?.toString().orEmpty()
                                return !url.startsWith("https://appassets.androidplatform.net/")
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                webPageReady = true
                            }
                        }
                        loadDataWithBaseURL(
                            "https://appassets.androidplatform.net/",
                            htmlAssetContent,
                            "text/html",
                            "UTF-8",
                            null
                        )
                        webViewRef = this
                    }
                }
            )
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard unsaved changes?", fontWeight = FontWeight.Bold) },
            text = { Text("You have unsaved edits in this document. Save before leaving to keep your changes.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                    modifier = Modifier.testTag("web_editor_discard_confirm")
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Editing")
                }
            }
        )
    }
}
