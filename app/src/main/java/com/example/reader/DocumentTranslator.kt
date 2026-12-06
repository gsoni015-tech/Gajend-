package com.example.reader

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranslationLanguageOption(
    val code: String,
    val displayName: String,
    val nativeLabel: String
)

data class TranslationResult(
    val translatedText: String,
    val detectedSourceCode: String,
    val targetCode: String
)

object DocumentTranslator {
    const val AUTO_DETECT_CODE = "auto"
    const val MAX_TRANSLATION_CHUNK_CHARS = 1200

    val supportedLanguages: List<TranslationLanguageOption> = listOf(
        TranslationLanguageOption(TranslateLanguage.ENGLISH, "English", "English"),
        TranslationLanguageOption(TranslateLanguage.HINDI, "Hindi", "हिन्दी"),
        TranslationLanguageOption(TranslateLanguage.MARATHI, "Marathi", "मराठी"),
        TranslationLanguageOption(TranslateLanguage.GUJARATI, "Gujarati", "ગુજરાતી"),
        TranslationLanguageOption(TranslateLanguage.BENGALI, "Bengali", "বাংলা"),
        TranslationLanguageOption(TranslateLanguage.TAMIL, "Tamil", "தமிழ்"),
        TranslationLanguageOption(TranslateLanguage.TELUGU, "Telugu", "తెలుగు"),
        TranslationLanguageOption(TranslateLanguage.KANNADA, "Kannada", "ಕನ್ನಡ"),
        TranslationLanguageOption(TranslateLanguage.URDU, "Urdu", "اردو"),
        TranslationLanguageOption(TranslateLanguage.SPANISH, "Spanish", "Español"),
        TranslationLanguageOption(TranslateLanguage.FRENCH, "French", "Français"),
        TranslationLanguageOption(TranslateLanguage.GERMAN, "German", "Deutsch"),
        TranslationLanguageOption(TranslateLanguage.ARABIC, "Arabic", "العربية"),
        TranslationLanguageOption(TranslateLanguage.JAPANESE, "Japanese", "日本語"),
        TranslationLanguageOption(TranslateLanguage.CHINESE, "Chinese", "中文")
    )

    val sourceLanguageOptions: List<TranslationLanguageOption> = listOf(
        TranslationLanguageOption(AUTO_DETECT_CODE, "Auto Detect", "Auto")
    ) + supportedLanguages

    private val translatorCache = ConcurrentHashMap<String, Translator>()

    fun displayNameForCode(code: String): String {
        if (code == AUTO_DETECT_CODE) return "Auto Detect"
        return supportedLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }?.displayName
            ?: code.uppercase()
    }

    fun detectLanguageHeuristic(text: String): String {
        var devanagari = 0
        var bengali = 0
        var gujarati = 0
        var tamil = 0
        var telugu = 0
        var kannada = 0
        var arabic = 0
        var japanese = 0
        var chinese = 0
        var latin = 0

        for (ch in text.take(2000)) {
            when (ch.code) {
                in 0x0900..0x097F -> devanagari++
                in 0x0980..0x09FF -> bengali++
                in 0x0A80..0x0AFF -> gujarati++
                in 0x0B80..0x0BFF -> tamil++
                in 0x0C00..0x0C7F -> telugu++
                in 0x0C80..0x0CFF -> kannada++
                in 0x0600..0x06FF -> arabic++
                in 0x3040..0x30FF -> japanese++
                in 0x4E00..0x9FFF -> chinese++
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> latin++
            }
        }

        val bestNonLatin = listOf(
            devanagari to TranslateLanguage.HINDI,
            bengali to TranslateLanguage.BENGALI,
            gujarati to TranslateLanguage.GUJARATI,
            tamil to TranslateLanguage.TAMIL,
            telugu to TranslateLanguage.TELUGU,
            kannada to TranslateLanguage.KANNADA,
            arabic to TranslateLanguage.ARABIC,
            japanese to TranslateLanguage.JAPANESE,
            chinese to TranslateLanguage.CHINESE
        ).maxByOrNull { it.first }

        return if (bestNonLatin != null && bestNonLatin.first >= 2 && bestNonLatin.first * 2 >= latin) {
            bestNonLatin.second
        } else {
            TranslateLanguage.ENGLISH
        }
    }

    suspend fun detectLanguage(text: String): String = withContext(Dispatchers.Default) {
        val sample = text.trim().take(800)
        if (sample.isEmpty()) return@withContext TranslateLanguage.ENGLISH

        val heuristic = detectLanguageHeuristic(sample)
        val identifier = try {
            LanguageIdentification.getClient()
        } catch (_: Throwable) {
            return@withContext heuristic
        }

        try {
            val tag = identifier.identifyLanguage(sample).awaitTask()
            val mlKitLang = TranslateLanguage.fromLanguageTag(tag)
            if (tag == "und" || mlKitLang == null) {
                heuristic
            } else {
                mlKitLang
            }
        } catch (_: Throwable) {
            heuristic
        } finally {
            try {
                identifier.close()
            } catch (_: Exception) {
            }
        }
    }

    fun splitForTranslation(text: String, maxChars: Int = MAX_TRANSLATION_CHUNK_CHARS): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.length <= maxChars) return listOf(cleaned)

        val batches = mutableListOf<String>()
        val paragraphs = cleaned.split(Regex("\\n{2,}"))
        val current = StringBuilder()

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                batches.add(current.toString().trim())
                current.clear()
            }
        }

        for (para in paragraphs) {
            val trimmedPara = para.trim()
            if (trimmedPara.isEmpty()) continue

            if (trimmedPara.length <= maxChars) {
                if (current.isNotEmpty() && current.length + trimmedPara.length + 2 > maxChars) {
                    flushCurrent()
                }
                if (current.isNotEmpty()) current.append("\n\n")
                current.append(trimmedPara)
            } else {
                flushCurrent()
                val subChunks = TextToSpeechHelper.splitTextIntoChunks(trimmedPara, maxChars)
                batches.addAll(subChunks)
            }
        }
        flushCurrent()
        return batches
    }

    suspend fun isModelDownloaded(languageCode: String): Boolean {
        val normalized = TranslateLanguage.fromLanguageTag(languageCode) ?: return false
        return try {
            val model = TranslateRemoteModel.Builder(normalized).build()
            RemoteModelManager.getInstance().isModelDownloaded(model).awaitTask()
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun translateText(
        text: String,
        sourceLanguageCode: String = AUTO_DETECT_CODE,
        targetLanguageCode: String = TranslateLanguage.HINDI,
        onStatus: (String) -> Unit = {}
    ): TranslationResult = withContext(Dispatchers.Default) {
        val cleanInput = text.trim()
        if (cleanInput.isEmpty()) {
            return@withContext TranslationResult(
                translatedText = "",
                detectedSourceCode = if (sourceLanguageCode == AUTO_DETECT_CODE) TranslateLanguage.ENGLISH else sourceLanguageCode,
                targetCode = targetLanguageCode
            )
        }

        val resolvedSource = if (sourceLanguageCode == AUTO_DETECT_CODE) {
            onStatus("Detecting language...")
            detectLanguage(cleanInput)
        } else {
            TranslateLanguage.fromLanguageTag(sourceLanguageCode) ?: TranslateLanguage.ENGLISH
        }

        val resolvedTarget = TranslateLanguage.fromLanguageTag(targetLanguageCode)
            ?: TranslateLanguage.HINDI

        if (resolvedSource == resolvedTarget) {
            return@withContext TranslationResult(
                translatedText = cleanInput,
                detectedSourceCode = resolvedSource,
                targetCode = resolvedTarget
            )
        }

        val translator = getOrCreateTranslator(resolvedSource, resolvedTarget)
        val sourceDownloaded = isModelDownloaded(resolvedSource)
        val targetDownloaded = isModelDownloaded(resolvedTarget)

        if (!sourceDownloaded || !targetDownloaded) {
            onStatus(
                "Downloading offline ${displayNameForCode(resolvedSource)} ↔ ${displayNameForCode(resolvedTarget)} model..."
            )
        } else {
            onStatus("Translating to ${displayNameForCode(resolvedTarget)}...")
        }

        val conditions = DownloadConditions.Builder().build()
        translator.downloadModelIfNeeded(conditions).awaitTask()

        onStatus("Translating to ${displayNameForCode(resolvedTarget)}...")
        val chunks = splitForTranslation(cleanInput)
        val translatedChunks = ArrayList<String>(chunks.size)
        for (chunk in chunks) {
            ensureActive()
            val translated = translator.translate(chunk).awaitTask()
            translatedChunks.add(translated)
        }

        TranslationResult(
            translatedText = translatedChunks.joinToString("\n\n"),
            detectedSourceCode = resolvedSource,
            targetCode = resolvedTarget
        )
    }

    private fun getOrCreateTranslator(source: String, target: String): Translator {
        val key = "${source}_$target"
        return translatorCache.getOrPut(key) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(target)
                .build()
            Translation.getClient(options)
        }
    }

    fun closeAll() {
        translatorCache.values.forEach { client ->
            try {
                client.close()
            } catch (_: Exception) {
            }
        }
        translatorCache.clear()
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
    }
}
