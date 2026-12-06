package com.example.reader

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class TtsUiState(
    val isReady: Boolean = false,
    val isInitializing: Boolean = true,
    val isSpeaking: Boolean = false,
    val currentLocale: Locale = Locale.ENGLISH,
    val speechRate: Float = 1.0f,
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val statusLabel: String = "",
    val errorMessage: String? = null
)

class TextToSpeechHelper(context: Context) : TextToSpeech.OnInitListener {

    private data class PendingSpeakRequest(
        val text: String,
        val locale: Locale?,
        val label: String
    )

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = try {
        TextToSpeech(appContext, this)
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to create TextToSpeech engine", t)
        null
    }

    private var isInitialized = false
    private var pendingRequest: PendingSpeakRequest? = null
    private val sessionCounter = AtomicLong(0L)
    private var activeSessionId = 0L
    private var activeTotalChunks = 0

    private val _state = MutableStateFlow(
        TtsUiState(
            isReady = false,
            isInitializing = tts != null,
            errorMessage = if (tts == null) "Text-to-Speech engine is unavailable on this device." else null
        )
    )
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isInitialized = true
            tts?.setSpeechRate(_state.value.speechRate)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    val parsed = parseUtteranceId(utteranceId) ?: return
                    if (parsed.first != activeSessionId) return
                    _state.value = _state.value.copy(
                        isSpeaking = true,
                        currentChunk = parsed.second + 1,
                        totalChunks = activeTotalChunks,
                        errorMessage = null
                    )
                }

                override fun onDone(utteranceId: String?) {
                    val parsed = parseUtteranceId(utteranceId) ?: return
                    if (parsed.first != activeSessionId) return
                    if (parsed.second + 1 >= activeTotalChunks) {
                        _state.value = _state.value.copy(
                            isSpeaking = false,
                            currentChunk = 0,
                            totalChunks = 0
                        )
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    val parsed = parseUtteranceId(utteranceId)
                    if (parsed != null && parsed.first != activeSessionId) return
                    _state.value = _state.value.copy(
                        isSpeaking = false,
                        currentChunk = 0,
                        totalChunks = 0,
                        errorMessage = "Unable to play speech audio on this device."
                    )
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    val parsed = parseUtteranceId(utteranceId)
                    if (parsed != null && parsed.first != activeSessionId) return
                    _state.value = _state.value.copy(
                        isSpeaking = false,
                        currentChunk = 0,
                        totalChunks = 0,
                        errorMessage = "Text-to-Speech playback failed (code $errorCode)."
                    )
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    val parsed = parseUtteranceId(utteranceId)
                    if (parsed != null && parsed.first != activeSessionId) return
                    _state.value = _state.value.copy(
                        isSpeaking = false,
                        currentChunk = 0,
                        totalChunks = 0
                    )
                }
            })

            val defaultResult = tts?.setLanguage(Locale.ENGLISH)
            val resolvedDefault = if (
                defaultResult == TextToSpeech.LANG_MISSING_DATA ||
                defaultResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Locale.getDefault()
            } else {
                Locale.ENGLISH
            }

            _state.value = _state.value.copy(
                isReady = true,
                isInitializing = false,
                currentLocale = resolvedDefault,
                errorMessage = null
            )

            pendingRequest?.let { pending ->
                pendingRequest = null
                speak(pending.text, pending.locale, pending.label)
            }
        } else {
            isInitialized = false
            pendingRequest = null
            _state.value = _state.value.copy(
                isReady = false,
                isInitializing = false,
                isSpeaking = false,
                errorMessage = "Text-to-Speech initialization failed. Please check device TTS settings."
            )
        }
    }

    fun speak(
        text: String,
        preferredLocale: Locale? = null,
        label: String = ""
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            _state.value = _state.value.copy(
                isSpeaking = false,
                errorMessage = "No readable text found on this page."
            )
            return
        }

        val engine = tts
        if (engine == null) {
            _state.value = _state.value.copy(
                isSpeaking = false,
                errorMessage = "Text-to-Speech engine is unavailable on this device."
            )
            return
        }

        if (!isInitialized) {
            pendingRequest = PendingSpeakRequest(cleanText, preferredLocale, label)
            _state.value = _state.value.copy(
                isInitializing = true,
                statusLabel = label.ifBlank { "Initializing speech..." },
                errorMessage = null
            )
            return
        }

        val targetLocale = preferredLocale ?: detectLocaleForText(cleanText)
        val langSupport = engine.setLanguage(targetLocale)
        var warning: String? = null
        val appliedLocale = if (
            langSupport == TextToSpeech.LANG_MISSING_DATA ||
            langSupport == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            val fallbackLocale = Locale.ENGLISH
            val fallbackSupport = engine.setLanguage(fallbackLocale)
            if (targetLocale.language != fallbackLocale.language) {
                warning = "${targetLocale.displayLanguage} voice data is not installed; using ${fallbackLocale.displayLanguage}."
            }
            if (
                fallbackSupport == TextToSpeech.LANG_MISSING_DATA ||
                fallbackSupport == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                Locale.getDefault()
            } else {
                fallbackLocale
            }
        } else {
            targetLocale
        }

        val chunks = splitTextIntoChunks(cleanText, MAX_UTTERANCE_CHARS)
        if (chunks.isEmpty()) return

        val sessionId = sessionCounter.incrementAndGet()
        activeSessionId = sessionId
        activeTotalChunks = chunks.size

        engine.stop()
        engine.setSpeechRate(_state.value.speechRate)

        _state.value = _state.value.copy(
            isSpeaking = true,
            currentLocale = appliedLocale,
            currentChunk = 1,
            totalChunks = chunks.size,
            statusLabel = label,
            errorMessage = warning
        )

        chunks.forEachIndexed { idx, chunk ->
            val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = buildUtteranceId(sessionId, idx)
            engine.speak(chunk, queueMode, null, utteranceId)
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 2.0f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
    }

    fun stop() {
        pendingRequest = null
        activeSessionId = sessionCounter.incrementAndGet()
        activeTotalChunks = 0
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _state.value = _state.value.copy(
            isSpeaking = false,
            currentChunk = 0,
            totalChunks = 0,
            statusLabel = ""
        )
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun shutdown() {
        pendingRequest = null
        activeSessionId = sessionCounter.incrementAndGet()
        isInitialized = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        _state.value = _state.value.copy(
            isReady = false,
            isSpeaking = false,
            currentChunk = 0,
            totalChunks = 0
        )
    }

    companion object {
        private const val TAG = "TextToSpeechHelper"
        const val MAX_UTTERANCE_CHARS = 1500

        private fun buildUtteranceId(sessionId: Long, chunkIndex: Int): String =
            "narayani_tts_${sessionId}_$chunkIndex"

        private fun parseUtteranceId(utteranceId: String?): Pair<Long, Int>? {
            if (utteranceId == null || !utteranceId.startsWith("narayani_tts_")) return null
            val parts = utteranceId.removePrefix("narayani_tts_").split('_')
            if (parts.size != 2) return null
            val session = parts[0].toLongOrNull() ?: return null
            val index = parts[1].toIntOrNull() ?: return null
            return session to index
        }

        fun detectLocaleForText(text: String): Locale {
            var devanagariCount = 0
            var bengaliCount = 0
            var tamilCount = 0
            var teluguCount = 0
            var gujaratiCount = 0
            var kannadaCount = 0
            var arabicCount = 0
            var japaneseCount = 0
            var chineseCount = 0
            var latinCount = 0

            for (ch in text.take(2000)) {
                when (ch.code) {
                    in 0x0900..0x097F -> devanagariCount++
                    in 0x0980..0x09FF -> bengaliCount++
                    in 0x0B80..0x0BFF -> tamilCount++
                    in 0x0C00..0x0C7F -> teluguCount++
                    in 0x0A80..0x0AFF -> gujaratiCount++
                    in 0x0C80..0x0CFF -> kannadaCount++
                    in 0x0600..0x06FF -> arabicCount++
                    in 0x3040..0x30FF -> japaneseCount++
                    in 0x4E00..0x9FFF -> chineseCount++
                    in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> latinCount++
                }
            }

            val topIndic = listOf(
                devanagariCount to Locale("hi", "IN"),
                bengaliCount to Locale("bn", "IN"),
                tamilCount to Locale("ta", "IN"),
                teluguCount to Locale("te", "IN"),
                gujaratiCount to Locale("gu", "IN"),
                kannadaCount to Locale("kn", "IN"),
                arabicCount to Locale("ur", "PK"),
                japaneseCount to Locale.JAPANESE,
                chineseCount to Locale.CHINESE
            ).maxByOrNull { it.first }

            return if (topIndic != null && topIndic.first >= 3 && topIndic.first * 2 >= latinCount) {
                topIndic.second
            } else {
                Locale.ENGLISH
            }
        }

        fun localeForLanguageCode(languageCode: String): Locale {
            return when (languageCode.lowercase()) {
                "hi" -> Locale("hi", "IN")
                "mr" -> Locale("mr", "IN")
                "gu" -> Locale("gu", "IN")
                "ta" -> Locale("ta", "IN")
                "te" -> Locale("te", "IN")
                "bn" -> Locale("bn", "IN")
                "kn" -> Locale("kn", "IN")
                "ur" -> Locale("ur", "PK")
                "es" -> Locale("es", "ES")
                "fr" -> Locale.FRENCH
                "de" -> Locale.GERMAN
                "ar" -> Locale("ar", "SA")
                "ja" -> Locale.JAPANESE
                "zh" -> Locale.CHINESE
                else -> Locale.ENGLISH
            }
        }

        fun splitTextIntoChunks(text: String, maxChunkLength: Int = MAX_UTTERANCE_CHARS): List<String> {
            val normalized = text.trim()
            if (normalized.isEmpty()) return emptyList()
            val safeMax = maxChunkLength.coerceAtLeast(100)
            if (normalized.length <= safeMax) return listOf(normalized)

            val chunks = mutableListOf<String>()
            var start = 0
            while (start < normalized.length) {
                val endLimit = (start + safeMax).coerceAtMost(normalized.length)
                if (endLimit == normalized.length) {
                    val tail = normalized.substring(start).trim()
                    if (tail.isNotEmpty()) chunks.add(tail)
                    break
                }

                val slice = normalized.substring(start, endLimit)
                val breakIndex = listOf(
                    slice.lastIndexOf("\n\n"),
                    slice.lastIndexOf('\n'),
                    slice.lastIndexOf("। "),
                    slice.lastIndexOf(". "),
                    slice.lastIndexOf("! "),
                    slice.lastIndexOf("? "),
                    slice.lastIndexOf(' ')
                ).firstOrNull { it > safeMax / 3 } ?: -1

                val splitEnd = if (breakIndex > 0) start + breakIndex + 1 else endLimit
                val part = normalized.substring(start, splitEnd).trim()
                if (part.isNotEmpty()) chunks.add(part)
                start = splitEnd
                while (start < normalized.length && normalized[start].isWhitespace()) {
                    start++
                }
            }
            return chunks
        }
    }
}
