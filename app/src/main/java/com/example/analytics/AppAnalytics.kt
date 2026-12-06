package com.example.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.example.data.local.DocumentType
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Centralized, privacy-safe wrapper around Google Analytics for Firebase.
 * Logs only coarse app usage metadata (screen names, document formats, tool IDs, outcomes)
 * and never transmits file names, local device paths, or document PINs.
 */
object AppAnalytics {
    private const val TAG = "AppAnalytics"
    private const val MAX_PARAM_LEN = 40

    const val SCREEN_DOCUMENTS = "documents_tab"
    const val SCREEN_RECENT = "recent_tab"
    const val SCREEN_TOOLS = "tools_tab"
    const val SCREEN_PDF_VIEWER = "pdf_viewer"
    const val SCREEN_WORD_VIEWER = "word_viewer"
    const val SCREEN_EXCEL_VIEWER = "excel_viewer"
    const val SCREEN_PPT_VIEWER = "ppt_viewer"
    const val SCREEN_TEXT_VIEWER = "text_viewer"
    const val SCREEN_PDF_EDITOR = "pdf_editor"

    private fun getAnalytics(context: Context): FirebaseAnalytics? {
        return try {
            val appContext = context.applicationContext ?: context
            if (FirebaseApp.getApps(appContext).isEmpty() && FirebaseApp.initializeApp(appContext) == null) {
                return null
            }
            FirebaseAnalytics.getInstance(appContext)
        } catch (t: Throwable) {
            Log.w(TAG, "FirebaseAnalytics unavailable", t)
            null
        }
    }

    fun initialize(context: Context) {
        getAnalytics(context)?.setAnalyticsCollectionEnabled(true)
    }

    fun sanitizeParamValue(raw: String): String {
        val cleaned = raw.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return if (cleaned.isEmpty()) "unknown" else cleaned.take(MAX_PARAM_LEN)
    }

    fun normalizeToolName(rawToolId: String): String {
        return when (sanitizeParamValue(rawToolId)) {
            "lock_pdf", "unlock_pdf", "lock_unlock" -> "lock_unlock"
            else -> sanitizeParamValue(rawToolId)
        }
    }

    fun normalizeDocTypeLabel(docType: DocumentType): String {
        return when (docType) {
            DocumentType.PDF -> "pdf"
            DocumentType.WORD -> "word"
            DocumentType.EXCEL -> "excel"
            DocumentType.PPT -> "ppt"
            DocumentType.TEXT -> "text"
            DocumentType.OTHER -> "other"
        }
    }

    fun logScreenView(context: Context, screenName: String, screenClass: String = "MainActivity") {
        val analytics = getAnalytics(context) ?: return
        try {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, sanitizeParamValue(screenName))
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenClass.take(MAX_PARAM_LEN))
            }
            analytics.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to log screen_view", t)
        }
    }

    fun logDocumentOpened(context: Context, docType: DocumentType) {
        logEvent(
            context = context,
            eventName = "document_opened",
            params = mapOf("doc_type" to normalizeDocTypeLabel(docType))
        )
    }

    fun logDocumentOpenFailed(context: Context, docTypeLabel: String) {
        logEvent(
            context = context,
            eventName = "document_open_failed",
            params = mapOf("doc_type" to docTypeLabel)
        )
    }

    fun logToolOpened(context: Context, toolId: String) {
        logEvent(
            context = context,
            eventName = "tool_opened",
            params = mapOf("tool_name" to normalizeToolName(toolId))
        )
    }

    fun logToolStarted(context: Context, toolId: String) {
        logToolOpened(context, toolId)
    }

    fun logToolCompleted(context: Context, toolId: String, success: Boolean = true) {
        logEvent(
            context = context,
            eventName = "pdf_tool_completed",
            params = mapOf(
                "tool_name" to normalizeToolName(toolId),
                "status" to if (success) "success" else "failed"
            )
        )
    }

    fun logCheckUpdateClicked(context: Context) {
        logEvent(
            context = context,
            eventName = "check_update_clicked",
            params = emptyMap()
        )
    }

    fun logProToolsUnlocked(context: Context, source: String) {
        logEvent(
            context = context,
            eventName = "pro_tools_unlocked",
            params = mapOf("unlock_source" to source)
        )
    }

    fun logNotificationPermissionResult(context: Context, granted: Boolean) {
        logEvent(
            context = context,
            eventName = "notification_permission_result",
            params = mapOf("result" to if (granted) "granted" else "denied")
        )
    }

    fun logNotificationTopicChanged(context: Context, topic: String, enabled: Boolean) {
        logEvent(
            context = context,
            eventName = "notification_topic_changed",
            params = mapOf(
                "topic" to topic,
                "enabled" to if (enabled) "true" else "false"
            )
        )
    }

    fun logNotificationReceived(context: Context, target: String) {
        logEvent(
            context = context,
            eventName = "notification_received",
            params = mapOf("target" to target)
        )
    }

    fun logNotificationOpened(context: Context, target: String) {
        logEvent(
            context = context,
            eventName = "notification_opened",
            params = mapOf("target" to target)
        )
    }

    fun logAppUpdateCheckResult(context: Context, status: String) {
        logEvent(
            context = context,
            eventName = "app_update_check_result",
            params = mapOf("status" to status)
        )
    }

    fun logAppUpdateDownloadStarted(context: Context, versionCode: Long) {
        val analytics = getAnalytics(context) ?: return
        try {
            val bundle = Bundle().apply {
                putLong("target_version_code", versionCode)
            }
            analytics.logEvent("app_update_download_started", bundle)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to log app_update_download_started", t)
        }
    }

    private fun logEvent(context: Context, eventName: String, params: Map<String, String>) {
        val analytics = getAnalytics(context) ?: return
        try {
            val bundle = Bundle().apply {
                params.forEach { (key, value) ->
                    putString(sanitizeParamValue(key), sanitizeParamValue(value))
                }
            }
            analytics.logEvent(sanitizeParamValue(eventName), bundle)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to log event $eventName", t)
        }
    }
}
