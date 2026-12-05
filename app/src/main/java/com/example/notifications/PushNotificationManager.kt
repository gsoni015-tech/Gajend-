package com.example.notifications

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.MainActivity
import com.example.R
import com.example.analytics.AppAnalytics
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.notificationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "notification_preferences"
)

enum class NotificationTarget(val wireValue: String) {
    DOCUMENTS("documents"),
    RECENT("recent"),
    TOOLS("tools"),
    UPDATE_CHECK("update_check")
}

data class NotificationUiState(
    val notificationsEnabled: Boolean = true,
    val shouldShowSystemSettingsHint: Boolean = false,
    val hasAskedPermission: Boolean = false,
    val hasLaunchedSystemPrompt: Boolean = false,
    val updatesTopicEnabled: Boolean = true,
    val tipsTopicEnabled: Boolean = true,
    val fcmTokenAvailable: Boolean = false
)

object PushNotificationManager {
    private const val TAG = "PushNotificationManager"

    const val TOPIC_APP_UPDATES = "app_updates"
    const val TOPIC_FEATURE_TIPS = "feature_tips"
    const val EXTRA_NOTIFICATION_TARGET = "extra_notification_target"

    private val KEY_HAS_ASKED_PERMISSION = booleanPreferencesKey("has_asked_notification_permission")
    private val KEY_HAS_LAUNCHED_SYSTEM_PROMPT = booleanPreferencesKey("has_launched_notification_system_prompt")
    private val KEY_UPDATES_TOPIC = booleanPreferencesKey("topic_app_updates")
    private val KEY_TIPS_TOPIC = booleanPreferencesKey("topic_feature_tips")
    private val KEY_FCM_TOKEN = stringPreferencesKey("fcm_token")

    private val managerScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val _uiState = MutableStateFlow(NotificationUiState())
    val uiState: StateFlow<NotificationUiState> = _uiState.asStateFlow()

    @Volatile
    private var initialized = false

    fun parseNotificationTarget(rawTarget: String?, rawAction: String? = null): NotificationTarget {
        val candidate = (rawTarget ?: rawAction).orEmpty().trim().lowercase()
        return when (candidate) {
            "update", "updates", "update_check", "app_update" -> NotificationTarget.UPDATE_CHECK
            "tools", "pdf_tools" -> NotificationTarget.TOOLS
            "recent", "recent_files" -> NotificationTarget.RECENT
            else -> NotificationTarget.DOCUMENTS
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context.applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context.applicationContext).areNotificationsEnabled()
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val appContext = context.applicationContext
                val channelId = appContext.getString(R.string.default_notification_channel_id)
                val channelName = appContext.getString(R.string.default_notification_channel_name)
                val channelDescription = appContext.getString(R.string.default_notification_channel_description)
                val channel = NotificationChannel(
                    channelId,
                    channelName,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = channelDescription
                }
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.createNotificationChannel(channel)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to create notification channel", t)
            }
        }
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        refreshPermissionState(appContext)
        if (initialized) return
        initialized = true

        managerScope.launch {
            try {
                val prefs = appContext.notificationDataStore.data.first()
                val asked = prefs[KEY_HAS_ASKED_PERMISSION] ?: false
                val launchedSystem = prefs[KEY_HAS_LAUNCHED_SYSTEM_PROMPT] ?: false
                val updatesEnabled = prefs[KEY_UPDATES_TOPIC] ?: true
                val tipsEnabled = prefs[KEY_TIPS_TOPIC] ?: true
                val cachedToken = prefs[KEY_FCM_TOKEN].orEmpty()

                _uiState.value = _uiState.value.copy(
                    hasAskedPermission = asked,
                    hasLaunchedSystemPrompt = launchedSystem,
                    updatesTopicEnabled = updatesEnabled,
                    tipsTopicEnabled = tipsEnabled,
                    fcmTokenAvailable = cachedToken.isNotBlank()
                )
                refreshPermissionState(appContext)
                syncTopicSubscriptions(appContext, updatesEnabled, tipsEnabled)
                fetchAndStoreToken(appContext)
            } catch (t: Throwable) {
                Log.w(TAG, "PushNotificationManager initialization failed", t)
            }
        }
    }

    fun refreshPermissionState(context: Context, activity: Activity? = null) {
        val appContext = context.applicationContext
        val granted = hasNotificationPermission(appContext)
        val systemHint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted && activity != null) {
            _uiState.value.hasLaunchedSystemPrompt &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )
        } else {
            false
        }
        _uiState.value = _uiState.value.copy(
            notificationsEnabled = granted,
            shouldShowSystemSettingsHint = systemHint
        )
    }

    suspend fun shouldShowFirstLaunchRationale(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val appContext = context.applicationContext
        if (hasNotificationPermission(appContext)) return false
        return try {
            val prefs = appContext.notificationDataStore.data.first()
            val alreadyAsked = prefs[KEY_HAS_ASKED_PERMISSION] ?: false
            !alreadyAsked
        } catch (_: Exception) {
            false
        }
    }

    fun markPermissionAsked(context: Context) {
        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(hasAskedPermission = true)
        managerScope.launch {
            try {
                appContext.notificationDataStore.edit { prefs ->
                    prefs[KEY_HAS_ASKED_PERMISSION] = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to persist permission prompt state", t)
            }
        }
    }

    fun onPermissionResult(context: Context, granted: Boolean, activity: Activity? = null) {
        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(
            hasAskedPermission = true,
            hasLaunchedSystemPrompt = true
        )
        managerScope.launch {
            try {
                appContext.notificationDataStore.edit { prefs ->
                    prefs[KEY_HAS_ASKED_PERMISSION] = true
                    prefs[KEY_HAS_LAUNCHED_SYSTEM_PROMPT] = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to persist system permission prompt state", t)
            }
        }
        refreshPermissionState(appContext, activity)
        AppAnalytics.logNotificationPermissionResult(appContext, granted)
        if (granted) {
            val state = _uiState.value
            syncTopicSubscriptions(appContext, state.updatesTopicEnabled, state.tipsTopicEnabled)
        }
    }

    fun setUpdatesTopicEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(updatesTopicEnabled = enabled)
        AppAnalytics.logNotificationTopicChanged(appContext, TOPIC_APP_UPDATES, enabled)
        managerScope.launch {
            try {
                appContext.notificationDataStore.edit { prefs ->
                    prefs[KEY_UPDATES_TOPIC] = enabled
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to save updates topic preference", t)
            }
            applyTopicSubscription(appContext, TOPIC_APP_UPDATES, enabled)
        }
    }

    fun setTipsTopicEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        _uiState.value = _uiState.value.copy(tipsTopicEnabled = enabled)
        AppAnalytics.logNotificationTopicChanged(appContext, TOPIC_FEATURE_TIPS, enabled)
        managerScope.launch {
            try {
                appContext.notificationDataStore.edit { prefs ->
                    prefs[KEY_TIPS_TOPIC] = enabled
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to save tips topic preference", t)
            }
            applyTopicSubscription(appContext, TOPIC_FEATURE_TIPS, enabled)
        }
    }

    fun onNewFcmToken(context: Context, token: String) {
        val appContext = context.applicationContext
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        _uiState.value = _uiState.value.copy(fcmTokenAvailable = true)
        managerScope.launch {
            try {
                appContext.notificationDataStore.edit { prefs ->
                    prefs[KEY_FCM_TOKEN] = trimmed
                }
                val state = _uiState.value
                syncTopicSubscriptions(appContext, state.updatesTopicEnabled, state.tipsTopicEnabled)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to store FCM token", t)
            }
        }
    }

    fun openNotificationSettings(context: Context) {
        val appContext = context.applicationContext
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", appContext.packageName, null)
            }
        }
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to open notification settings", t)
        }
    }

    fun showLocalNotification(
        context: Context,
        title: String,
        body: String,
        target: NotificationTarget
    ) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        if (!hasNotificationPermission(appContext)) return

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NOTIFICATION_TARGET, target.wireValue)
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            target.ordinal + 1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = appContext.getString(R.string.default_notification_channel_id)
        val accentColor = ContextCompat.getColor(appContext, R.color.notification_accent)

        val notification = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_notification_pdf)
            .setColor(accentColor)
            .setContentTitle(title.ifBlank { appContext.getString(R.string.app_name) })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            val notificationId = (System.currentTimeMillis() and 0x7FFFFFFFL).toInt()
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing notification permission when posting local notification", se)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to display notification", t)
        }
    }

    private fun isFirebaseAvailable(appContext: Context): Boolean {
        return try {
            FirebaseApp.getApps(appContext).isNotEmpty() || FirebaseApp.initializeApp(appContext) != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun fetchAndStoreToken(appContext: Context) {
        if (!isFirebaseAvailable(appContext)) return
        try {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        onNewFcmToken(appContext, token)
                    }
                }
                .addOnFailureListener { error ->
                    Log.w(TAG, "FCM token fetch failed: ${error.message}")
                }
        } catch (t: Throwable) {
            Log.w(TAG, "FCM token request unavailable", t)
        }
    }

    private fun syncTopicSubscriptions(
        appContext: Context,
        updatesEnabled: Boolean,
        tipsEnabled: Boolean
    ) {
        applyTopicSubscription(appContext, TOPIC_APP_UPDATES, updatesEnabled)
        applyTopicSubscription(appContext, TOPIC_FEATURE_TIPS, tipsEnabled)
    }

    private fun applyTopicSubscription(appContext: Context, topic: String, subscribe: Boolean) {
        if (!isFirebaseAvailable(appContext)) return
        try {
            val messaging = FirebaseMessaging.getInstance()
            val task = if (subscribe) {
                messaging.subscribeToTopic(topic)
            } else {
                messaging.unsubscribeFromTopic(topic)
            }
            task.addOnFailureListener { error ->
                Log.w(TAG, "FCM topic sync ($topic=$subscribe) failed: ${error.message}")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "FCM topic sync unavailable", t)
        }
    }
}
