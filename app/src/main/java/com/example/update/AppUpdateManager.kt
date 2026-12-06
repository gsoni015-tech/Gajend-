package com.example.update

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.Keep
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.analytics.AppAnalytics
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.URI
import java.util.concurrent.TimeUnit

@Keep
@IgnoreExtraProperties
data class AppReleaseConfig(
    val latestVersionCode: Long = 0L,
    val latestVersionName: String = "",
    val apkUrl: String = "",
    val releaseNotes: String = "",
    val forceUpdate: Boolean = false
)

sealed class UpdateCheckState {
    object Idle : UpdateCheckState()
    object Checking : UpdateCheckState()
    data class UpdateAvailable(
        val release: AppReleaseConfig,
        val currentVersionCode: Long,
        val currentVersionName: String
    ) : UpdateCheckState()

    data class UpToDate(
        val currentVersionCode: Long,
        val currentVersionName: String,
        val hasRemoteRelease: Boolean = false,
        val isPlayStoreManaged: Boolean = false
    ) : UpdateCheckState()

    data class Downloading(
        val progressPercent: Int,
        val release: AppReleaseConfig
    ) : UpdateCheckState()

    data class ReadyToInstall(
        val apkFile: File,
        val release: AppReleaseConfig,
        val needsInstallPermission: Boolean
    ) : UpdateCheckState()

    data class Error(
        val message: String,
        val fallbackApkUrl: String? = null
    ) : UpdateCheckState()
}

object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    const val GOOGLE_DRIVE_UPDATE_SHARE_URL =
        "https://drive.google.com/file/d/1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R/view?usp=drivesdk"
    const val GOOGLE_DRIVE_UPDATE_FILE_ID = "1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R"
    private const val UPDATES_SUBDIR = "app_updates"
    private const val UPDATE_APK_FILENAME = "narayani_update.apk"
    private const val UPDATE_CHECK_TIMEOUT_MS = 10_000L

    private val managerScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    private var checkJob: Job? = null
    private var activeCheckIsManual = false
    private var downloadJob: Job? = null
    private var activityRef: WeakReference<Activity>? = null

    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    private val _dialogVisible = MutableStateFlow(false)
    val dialogVisible: StateFlow<Boolean> = _dialogVisible.asStateFlow()

    private var hasRunLaunchCheck = false

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun bindActivity(activity: Activity) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            activityRef = WeakReference(activity)
        }
    }

    private fun resolveActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) {
                return current.takeIf { !it.isFinishing && !it.isDestroyed }
            }
            current = current.baseContext
        }
        return activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    fun isDirectApkUpdateEnabled(): Boolean = BuildConfig.ENABLE_DIRECT_APK_UPDATE

    fun extractGoogleDriveFileId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val pathRegex = Regex("/file/d/([a-zA-Z0-9_-]+)")
        pathRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        val queryRegex = Regex("[?&]id=([a-zA-Z0-9_-]+)")
        queryRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    fun buildGoogleDriveDirectDownloadUrl(
        fileIdOrShareUrl: String = GOOGLE_DRIVE_UPDATE_SHARE_URL
    ): String {
        val fileId = extractGoogleDriveFileId(fileIdOrShareUrl)
            ?: fileIdOrShareUrl.trim().ifEmpty { GOOGLE_DRIVE_UPDATE_FILE_ID }
        return "https://drive.google.com/uc?export=download&id=$fileId"
    }

    fun buildGoogleDriveUserContentUrl(
        fileIdOrShareUrl: String = GOOGLE_DRIVE_UPDATE_SHARE_URL
    ): String {
        val fileId = extractGoogleDriveFileId(fileIdOrShareUrl)
            ?: fileIdOrShareUrl.trim().ifEmpty { GOOGLE_DRIVE_UPDATE_FILE_ID }
        return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
    }

    fun isUpdateAvailable(currentVersionCode: Long, remoteVersionCode: Long): Boolean {
        return remoteVersionCode > currentVersionCode
    }

    fun compareVersionNames(remoteVersionName: String, currentVersionName: String): Int {
        val remoteParts = remoteVersionName.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split(Regex("[^0-9]+"))
            .filter { it.isNotEmpty() }
            .map { it.toIntOrNull() ?: 0 }
        val currentParts = currentVersionName.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split(Regex("[^0-9]+"))
            .filter { it.isNotEmpty() }
            .map { it.toIntOrNull() ?: 0 }
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return 0
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    fun isReleaseNewerThanCurrent(
        currentVersionCode: Long,
        currentVersionName: String,
        release: AppReleaseConfig
    ): Boolean {
        if (release.latestVersionCode > 0L && currentVersionCode > 0L) {
            if (release.latestVersionCode > currentVersionCode) return true
            if (release.latestVersionCode < currentVersionCode) return false
        }
        if (release.latestVersionName.isNotBlank() && currentVersionName.isNotBlank()) {
            return compareVersionNames(release.latestVersionName, currentVersionName) > 0
        }
        return false
    }

    fun isValidHttpsApkUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase()?.trim() ?: return false
            if (host.isEmpty()) return false
            if (isPrivateOrLocalHost(host)) return false
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "localhost.localdomain" || host == "::1" || host == "[::1]") {
            return true
        }
        if (host.endsWith(".local") || host.endsWith(".internal")) return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val first = parts[0].toInt()
            val second = parts[1].toInt()
            return first == 127 ||
                first == 10 ||
                first == 0 ||
                (first == 169 && second == 254) ||
                (first == 192 && second == 168) ||
                (first == 172 && second in 16..31)
        }
        return false
    }

    fun isValidApkHeader(headerBytes: ByteArray, length: Int): Boolean {
        if (length < 4 || headerBytes.size < 4) return false
        return headerBytes[0] == 0x50.toByte() &&
            headerBytes[1] == 0x4B.toByte() &&
            headerBytes[2] == 0x03.toByte() &&
            headerBytes[3] == 0x04.toByte()
    }

    fun parseReleaseMap(data: Map<String, Any?>?): AppReleaseConfig? {
        if (data == null) return null
        val rawVersionCode = data["latestVersionCode"]
            ?: data["latest_version_code"]
            ?: data["versionCode"]
            ?: data["version_code"]
            ?: data["build"]
            ?: data["code"]
        val versionCode = when (rawVersionCode) {
            is Number -> rawVersionCode.toLong()
            is String -> rawVersionCode.trim().toLongOrNull() ?: 0L
            else -> 0L
        }
        val versionName = ((data["latestVersionName"]
            ?: data["latest_version_name"]
            ?: data["versionName"]
            ?: data["version_name"]
            ?: data["latestVersion"]
            ?: data["latest_version"]
            ?: data["version"]) as? String)?.trim().orEmpty()
        val apkUrl = ((data["apkUrl"]
            ?: data["apk_url"]
            ?: data["downloadUrl"]
            ?: data["download_url"]
            ?: data["updateUrl"]
            ?: data["update_url"]
            ?: data["url"]
            ?: data["link"]
            ?: data["playStoreUrl"]
            ?: data["play_store_url"]) as? String)?.trim().orEmpty()
        val releaseNotes = ((data["releaseNotes"]
            ?: data["release_notes"]
            ?: data["notes"]
            ?: data["changelog"]
            ?: data["whatsNew"]
            ?: data["whats_new"]
            ?: data["message"]
            ?: data["description"]) as? String)?.trim().orEmpty()
        val rawForceUpdate = data["forceUpdate"]
            ?: data["force_update"]
            ?: data["mandatory"]
            ?: data["required"]
        val forceUpdate = when (rawForceUpdate) {
            is Boolean -> rawForceUpdate
            is String -> rawForceUpdate.equals("true", ignoreCase = true)
            else -> false
        }
        if (versionCode <= 0L || versionName.isEmpty() || !isValidHttpsApkUrl(apkUrl)) {
            return null
        }
        return AppReleaseConfig(
            latestVersionCode = versionCode,
            latestVersionName = versionName,
            apkUrl = apkUrl,
            releaseNotes = releaseNotes,
            forceUpdate = forceUpdate
        )
    }

    fun parseDriveUpdateText(
        rawBody: String,
        fallbackDownloadUrl: String = ""
    ): AppReleaseConfig? {
        val trimmed = rawBody.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return null
        val lowerStart = trimmed.take(128).lowercase()
        if (lowerStart.startsWith("<!doctype html") || lowerStart.startsWith("<html")) {
            return null
        }

        // 1. JSON format support
        if (trimmed.startsWith("{")) {
            try {
                val json = org.json.JSONObject(trimmed)
                val versionCode = when {
                    json.has("latestVersionCode") -> json.optLong("latestVersionCode", 0L)
                    json.has("latest_version_code") -> json.optLong("latest_version_code", 0L)
                    json.has("versionCode") -> json.optLong("versionCode", 0L)
                    json.has("version_code") -> json.optLong("version_code", 0L)
                    json.has("build") -> json.optLong("build", 0L)
                    json.has("code") -> json.optLong("code", 0L)
                    else -> 0L
                }
                val versionName = listOf(
                    "latestVersionName", "latest_version_name",
                    "versionName", "version_name",
                    "latestVersion", "latest_version", "version"
                ).firstNotNullOfOrNull { key ->
                    json.optString(key).trim().takeIf { it.isNotEmpty() && !json.isNull(key) }
                }.orEmpty()
                val rawUrl = listOf(
                    "downloadUrl", "download_url",
                    "apkUrl", "apk_url",
                    "updateUrl", "update_url",
                    "url", "link",
                    "playStoreUrl", "play_store_url"
                ).firstNotNullOfOrNull { key ->
                    json.optString(key).trim().takeIf { it.isNotEmpty() && !json.isNull(key) }
                }.orEmpty()
                val notes = listOf(
                    "releaseNotes", "release_notes",
                    "notes", "changelog",
                    "whatsNew", "whats_new",
                    "message", "description"
                ).firstNotNullOfOrNull { key ->
                    json.optString(key).trim().takeIf { it.isNotEmpty() && !json.isNull(key) }
                }.orEmpty().replace("\\n", "\n")
                val forceUpdate = json.optBoolean("forceUpdate", false) ||
                    json.optBoolean("force_update", false) ||
                    json.optBoolean("mandatory", false)

                val resolvedUrl = when {
                    isValidHttpsApkUrl(rawUrl) -> rawUrl
                    isValidHttpsApkUrl(fallbackDownloadUrl) -> fallbackDownloadUrl.trim()
                    else -> ""
                }
                if (versionCode > 0L || versionName.isNotEmpty()) {
                    return AppReleaseConfig(
                        latestVersionCode = versionCode,
                        latestVersionName = versionName.ifEmpty { versionCode.toString() },
                        apkUrl = resolvedUrl,
                        releaseNotes = notes,
                        forceUpdate = forceUpdate
                    )
                }
            } catch (_: Exception) {
                // Fall through to plain-text parsing
            }
        }

        // 2. Plain text key=value / key: value / multi-line release notes format
        val kv = linkedMapOf<String, String>()
        var lastKey: String? = null
        val lines = trimmed.lines()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue

            val eqIdx = line.indexOf('=')
            val colonIdx = line.indexOf(':')
            val sepIdx = when {
                eqIdx > 0 && (colonIdx <= 0 || eqIdx < colonIdx) -> eqIdx
                colonIdx > 0 && !line.startsWith("http://", true) && !line.startsWith("https://", true) -> {
                    val candidateKey = line.substring(0, colonIdx).trim()
                    if (candidateKey.matches(Regex("[a-zA-Z0-9_ .-]{1,32}"))) colonIdx else -1
                }
                else -> -1
            }

            if (sepIdx > 0) {
                val normalizedKey = line.substring(0, sepIdx)
                    .trim()
                    .lowercase()
                    .replace(Regex("[\\s_-]+"), "")
                val value = line.substring(sepIdx + 1).trim()
                if (normalizedKey.isNotEmpty()) {
                    kv[normalizedKey] = value
                    lastKey = normalizedKey
                }
            } else if (lastKey == "releasenotes" || lastKey == "notes" || lastKey == "changelog" || lastKey == "whatsnew" || lastKey == "message") {
                kv[lastKey] = listOfNotNull(kv[lastKey]?.takeIf { it.isNotEmpty() }, line).joinToString("\n")
            } else if (kv.isEmpty() && lines.count { it.isNotBlank() } == 1) {
                // Single-line version-only text file fallback (e.g. "1.1" or "2")
                val asCode = line.toLongOrNull()
                val resolvedUrl = if (isValidHttpsApkUrl(fallbackDownloadUrl)) fallbackDownloadUrl.trim() else ""
                return if (asCode != null && asCode > 0L) {
                    AppReleaseConfig(
                        latestVersionCode = asCode,
                        latestVersionName = asCode.toString(),
                        apkUrl = resolvedUrl
                    )
                } else {
                    AppReleaseConfig(
                        latestVersionCode = 0L,
                        latestVersionName = line.removePrefix("v").removePrefix("V"),
                        apkUrl = resolvedUrl
                    )
                }
            }
        }

        val versionCode = (kv["latestversioncode"]
            ?: kv["versioncode"]
            ?: kv["build"]
            ?: kv["buildnumber"]
            ?: kv["code"])?.toLongOrNull() ?: 0L
        val versionName = (kv["latestversionname"]
            ?: kv["versionname"]
            ?: kv["latestversion"]
            ?: kv["version"]).orEmpty().trim()
        val rawUrl = (kv["downloadurl"]
            ?: kv["apkurl"]
            ?: kv["updateurl"]
            ?: kv["url"]
            ?: kv["link"]
            ?: kv["playstoreurl"]).orEmpty().trim()
        val notes = (kv["releasenotes"]
            ?: kv["notes"]
            ?: kv["changelog"]
            ?: kv["whatsnew"]
            ?: kv["message"]
            ?: kv["description"]).orEmpty().trim().replace("\\n", "\n")
        val forceUpdate = (kv["forceupdate"] ?: kv["mandatory"] ?: kv["required"])
            .equals("true", ignoreCase = true)

        if (versionCode <= 0L && versionName.isEmpty()) return null
        val resolvedUrl = when {
            isValidHttpsApkUrl(rawUrl) -> rawUrl
            isValidHttpsApkUrl(fallbackDownloadUrl) -> fallbackDownloadUrl.trim()
            else -> ""
        }
        return AppReleaseConfig(
            latestVersionCode = versionCode,
            latestVersionName = versionName.ifEmpty { versionCode.toString() },
            apkUrl = resolvedUrl,
            releaseNotes = notes,
            forceUpdate = forceUpdate
        )
    }

    fun parseFirestoreRestReleaseJson(jsonBody: String): AppReleaseConfig? {
        val root = try {
            org.json.JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }
        val fields = root.optJSONObject("fields") ?: return null
        val map = mutableMapOf<String, Any?>()
        val keys = fields.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val valueObj = fields.optJSONObject(key) ?: continue
            map[key] = when {
                valueObj.has("integerValue") -> valueObj.optString("integerValue")
                valueObj.has("doubleValue") -> valueObj.optDouble("doubleValue").toLong()
                valueObj.has("stringValue") -> valueObj.optString("stringValue")
                valueObj.has("booleanValue") -> valueObj.optBoolean("booleanValue")
                else -> null
            }
        }
        return parseReleaseMap(map)
    }

    fun buildPlayStoreWebUrl(packageName: String): String {
        return "https://play.google.com/store/apps/details?id=${packageName.trim()}"
    }

    fun formatUpdateErrorMessage(error: Throwable): String {
        return when (error) {
            is TimeoutCancellationException ->
                "Update check timed out. Please check your internet connection or check Google Play Store."
            is FirebaseFirestoreException -> when (error.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Update server access denied. Please try updating from Google Play Store."
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Unable to reach update server. Please check your internet connection."
                else ->
                    "Unable to check for updates right now (${error.code.name})."
            }
            else ->
                "Unable to check for updates right now. Please check your internet connection."
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.applicationContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun isNetworkConnected(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun startCheckForUpdates(
        context: Context,
        isManual: Boolean,
        currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
        currentVersionName: String = BuildConfig.VERSION_NAME
    ) {
        resolveActivity(context)?.let { bindActivity(it) }
        if (downloadJob?.isActive == true) {
            if (isManual) _dialogVisible.value = true
            return
        }
        if (checkJob?.isActive == true) {
            if (isManual && !activeCheckIsManual) {
                checkJob?.cancel()
            } else {
                if (isManual) {
                    _state.value = UpdateCheckState.Checking
                    _dialogVisible.value = true
                }
                return
            }
        }
        if (isManual) {
            _state.value = UpdateCheckState.Checking
            _dialogVisible.value = true
        }
        activeCheckIsManual = isManual
        val appContext = context.applicationContext
        checkJob = managerScope.launch {
            try {
                checkForUpdates(
                    context = appContext,
                    isManual = isManual,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName
                )
            } finally {
                activeCheckIsManual = false
            }
        }
    }

    fun startDownloadAndInstall(context: Context, release: AppReleaseConfig) {
        resolveActivity(context)?.let { bindActivity(it) }
        val targetUrl = release.apkUrl.trim()
        val isPlayStoreUrl = targetUrl.contains("play.google.com/store/apps/details", ignoreCase = true) ||
            targetUrl.startsWith("market://", ignoreCase = true)
        if (!isDirectApkUpdateEnabled() || isPlayStoreUrl) {
            _dialogVisible.value = false
            if (!isPlayStoreUrl && isValidHttpsApkUrl(targetUrl)) {
                openDownloadUrlExternally(context, targetUrl)
            } else {
                openPlayStoreForUpdate(context)
            }
            return
        }
        if (downloadJob?.isActive == true) {
            _dialogVisible.value = true
            return
        }
        val appContext = context.applicationContext
        downloadJob = managerScope.launch {
            downloadAndInstallApk(appContext, release)
        }
    }

    private sealed class RemoteReleaseLookup {
        data class Found(val release: AppReleaseConfig?) : RemoteReleaseLookup()
        object MissingDocument : RemoteReleaseLookup()
        data class Failed(val error: Throwable) : RemoteReleaseLookup()
    }

    private suspend fun fetchLatestReleaseFromGoogleDrive(appContext: Context): RemoteReleaseLookup {
        return withContext(Dispatchers.IO) {
            val fallbackPlayUrl = buildPlayStoreWebUrl(appContext.packageName)
            val candidateUrls = listOf(
                buildGoogleDriveDirectDownloadUrl(GOOGLE_DRIVE_UPDATE_SHARE_URL),
                buildGoogleDriveUserContentUrl(GOOGLE_DRIVE_UPDATE_SHARE_URL)
            )
            var lastError: Throwable? = null

            for (url in candidateUrls) {
                try {
                    val request = Request.Builder()
                        .url(url)
                        .header("Cache-Control", "no-cache")
                        .get()
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        when (response.code) {
                            in 200..299 -> {
                                val parsed = parseDriveUpdateText(
                                    rawBody = body,
                                    fallbackDownloadUrl = fallbackPlayUrl
                                )
                                if (parsed != null) {
                                    return@withContext RemoteReleaseLookup.Found(parsed)
                                }
                                val contentType = response.header("Content-Type").orEmpty()
                                val looksHtml = contentType.contains("text/html", ignoreCase = true) ||
                                    body.trimStart().startsWith("<", ignoreCase = true)
                                if (looksHtml) {
                                    lastError = IllegalStateException("Google Drive returned HTML preview instead of text content.")
                                } else {
                                    return@withContext RemoteReleaseLookup.MissingDocument
                                }
                            }
                            404 -> return@withContext RemoteReleaseLookup.MissingDocument
                            else -> {
                                lastError = IllegalStateException("Google Drive update check returned HTTP ${response.code}")
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e
                }
            }

            RemoteReleaseLookup.Failed(
                lastError ?: IllegalStateException("Unable to read update file from Google Drive.")
            )
        }
    }

    private fun applyLookupSuccess(
        appContext: Context,
        release: AppReleaseConfig?,
        hasRemoteDoc: Boolean,
        isManual: Boolean,
        currentVersionCode: Long,
        currentVersionName: String
    ) {
        if (!hasRemoteDoc || release == null) {
            _state.value = UpdateCheckState.UpToDate(
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                hasRemoteRelease = false,
                isPlayStoreManaged = !isDirectApkUpdateEnabled()
            )
            AppAnalytics.logAppUpdateCheckResult(appContext, "no_remote_release")
            if (!isManual) {
                _dialogVisible.value = false
            }
            return
        }

        if (isReleaseNewerThanCurrent(currentVersionCode, currentVersionName, release)) {
            _state.value = UpdateCheckState.UpdateAvailable(
                release = release,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName
            )
            _dialogVisible.value = true
            AppAnalytics.logAppUpdateCheckResult(appContext, "update_available")
        } else {
            _state.value = UpdateCheckState.UpToDate(
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                hasRemoteRelease = true,
                isPlayStoreManaged = !isDirectApkUpdateEnabled()
            )
            AppAnalytics.logAppUpdateCheckResult(appContext, "up_to_date")
            if (!isManual) {
                _dialogVisible.value = false
            }
        }
    }

    suspend fun checkForUpdates(
        context: Context,
        isManual: Boolean,
        currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
        currentVersionName: String = BuildConfig.VERSION_NAME
    ) {
        resolveActivity(context)?.let { bindActivity(it) }
        if (!isManual && hasRunLaunchCheck) return
        if (!isManual) hasRunLaunchCheck = true

        if (isManual) {
            _state.value = UpdateCheckState.Checking
            _dialogVisible.value = true
        }

        val appContext = context.applicationContext
        try {
            val lookupResult = withTimeout(UPDATE_CHECK_TIMEOUT_MS) {
                fetchLatestReleaseFromGoogleDrive(appContext)
            }
            when (lookupResult) {
                is RemoteReleaseLookup.Found -> {
                    applyLookupSuccess(
                        appContext = appContext,
                        release = lookupResult.release,
                        hasRemoteDoc = lookupResult.release != null,
                        isManual = isManual,
                        currentVersionCode = currentVersionCode,
                        currentVersionName = currentVersionName
                    )
                }
                RemoteReleaseLookup.MissingDocument -> {
                    applyLookupSuccess(
                        appContext = appContext,
                        release = null,
                        hasRemoteDoc = false,
                        isManual = isManual,
                        currentVersionCode = currentVersionCode,
                        currentVersionName = currentVersionName
                    )
                }
                is RemoteReleaseLookup.Failed -> {
                    Log.w(TAG, "Google Drive update check failed: ${lookupResult.error.message}", lookupResult.error)
                    AppAnalytics.logAppUpdateCheckResult(appContext, "error")
                    if (isManual) {
                        val errorMsg = if (!isNetworkConnected(appContext)) {
                            "No internet connection. Please connect to the internet and retry, or check Google Play Store."
                        } else {
                            formatUpdateErrorMessage(lookupResult.error)
                        }
                        _state.value = UpdateCheckState.Error(message = errorMsg)
                        _dialogVisible.value = true
                    } else if (_state.value is UpdateCheckState.Checking) {
                        _state.value = UpdateCheckState.Idle
                    }
                }
            }
        } catch (ce: CancellationException) {
            if (_state.value is UpdateCheckState.Checking) {
                _state.value = UpdateCheckState.Idle
            }
            if (ce !is TimeoutCancellationException) {
                throw ce
            }
            Log.w(TAG, "Google Drive update check timed out", ce)
            AppAnalytics.logAppUpdateCheckResult(appContext, "timeout")
            if (isManual) {
                _state.value = UpdateCheckState.Error(message = formatUpdateErrorMessage(ce))
                _dialogVisible.value = true
            }
        }
    }

    suspend fun downloadAndInstallApk(context: Context, release: AppReleaseConfig) {
        resolveActivity(context)?.let { bindActivity(it) }
        if (!isDirectApkUpdateEnabled()) {
            _dialogVisible.value = false
            val targetUrl = release.apkUrl.trim()
            if (isValidHttpsApkUrl(targetUrl)) {
                openDownloadUrlExternally(context, targetUrl)
            } else {
                openPlayStoreForUpdate(context)
            }
            return
        }
        if (!isValidHttpsApkUrl(release.apkUrl)) {
            _state.value = UpdateCheckState.Error("Invalid APK download URL. Only HTTPS links are allowed.")
            _dialogVisible.value = true
            return
        }

        val appContext = context.applicationContext
        AppAnalytics.logAppUpdateDownloadStarted(appContext, release.latestVersionCode)
        _state.value = UpdateCheckState.Downloading(progressPercent = 0, release = release)
        _dialogVisible.value = true

        try {
            val apkFile = withContext(Dispatchers.IO) {
                val updatesDir = File(appContext.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
                val canonicalDir = updatesDir.canonicalPath
                val targetFile = File(updatesDir, UPDATE_APK_FILENAME).canonicalFile
                if (!targetFile.path.startsWith(canonicalDir + File.separator)) {
                    throw SecurityException("Invalid update cache destination")
                }

                val tempFile = File(updatesDir, "$UPDATE_APK_FILENAME.tmp").canonicalFile
                if (!tempFile.path.startsWith(canonicalDir + File.separator)) {
                    throw SecurityException("Invalid temporary update path")
                }
                if (tempFile.exists()) tempFile.delete()

                val request = Request.Builder()
                    .url(release.apkUrl.trim())
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", ignoreCase = true)) {
                        throw IllegalStateException("Update link returned a webpage instead of a direct APK file.")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty download response")
                    val totalBytes = body.contentLength()
                    var downloadedBytes = 0L
                    var lastProgress = -1

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloadedBytes += read
                                if (totalBytes > 0L) {
                                    val percent = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (percent != lastProgress) {
                                        lastProgress = percent
                                        _state.value = UpdateCheckState.Downloading(percent, release)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (!tempFile.exists() || tempFile.length() < 1024L) {
                    tempFile.delete()
                    throw IllegalStateException("Downloaded file is not a valid APK package.")
                }

                val header = ByteArray(4)
                val bytesRead = tempFile.inputStream().use { it.read(header) }
                if (!isValidApkHeader(header, bytesRead)) {
                    tempFile.delete()
                    throw IllegalStateException("URL returned a webpage instead of a direct APK file.")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                val archiveInfo = appContext.packageManager.getPackageArchiveInfo(targetFile.absolutePath, 0)
                if (archiveInfo != null && archiveInfo.packageName != appContext.packageName) {
                    targetFile.delete()
                    throw IllegalStateException(
                        "Downloaded APK (${archiveInfo.packageName}) does not match this app (${appContext.packageName})."
                    )
                }

                targetFile
            }

            val needsPerm = !canRequestPackageInstalls(appContext)
            _state.value = UpdateCheckState.ReadyToInstall(
                apkFile = apkFile,
                release = release,
                needsInstallPermission = needsPerm
            )
            _dialogVisible.value = true
            if (!needsPerm) {
                launchApkInstaller(resolveActivity(context) ?: appContext, apkFile)
            }
        } catch (ce: CancellationException) {
            if (_state.value is UpdateCheckState.Downloading) {
                _state.value = UpdateCheckState.UpdateAvailable(
                    release = release,
                    currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
                    currentVersionName = BuildConfig.VERSION_NAME
                )
            }
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "APK download failed: ${e.message}", e)
            _state.value = UpdateCheckState.Error(
                message = e.message ?: "Failed to download update APK.",
                fallbackApkUrl = release.apkUrl
            )
            _dialogVisible.value = true
        }
    }

    fun refreshInstallPermissionState(context: Context) {
        if (!isDirectApkUpdateEnabled()) return
        resolveActivity(context)?.let { bindActivity(it) }
        val current = _state.value
        if (current is UpdateCheckState.ReadyToInstall) {
            val needsPerm = !canRequestPackageInstalls(context)
            if (current.needsInstallPermission != needsPerm) {
                _state.value = current.copy(needsInstallPermission = needsPerm)
                if (!needsPerm && current.apkFile.exists()) {
                    _dialogVisible.value = true
                    launchApkInstaller(resolveActivity(context) ?: context, current.apkFile)
                }
            }
        }
    }

    fun showReadyToInstallPrompt() {
        if (!isDirectApkUpdateEnabled()) return
        if (_state.value is UpdateCheckState.ReadyToInstall) {
            _dialogVisible.value = true
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!isDirectApkUpdateEnabled()) return false
        val appContext = context.applicationContext
        val currentReleaseUrl = (_state.value as? UpdateCheckState.ReadyToInstall)?.release?.apkUrl
        if (!apkFile.exists()) {
            _state.value = UpdateCheckState.Error(
                message = "Downloaded APK file is missing. Please try updating again.",
                fallbackApkUrl = currentReleaseUrl
            )
            _dialogVisible.value = true
            return false
        }
        if (!canRequestPackageInstalls(appContext)) {
            val current = _state.value
            if (current is UpdateCheckState.ReadyToInstall && !current.needsInstallPermission) {
                _state.value = current.copy(needsInstallPermission = true)
            }
            openUnknownSourcesSettings(context)
            return false
        }

        val launchTarget = resolveActivity(context) ?: appContext
        val needsNewTask = launchTarget !is Activity
        val apkUri: Uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.provider",
            apkFile
        )

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            launchTarget.startActivity(viewIntent)
            return true
        } catch (e: Exception) {
            Log.w(TAG, "ACTION_VIEW APK install failed, trying fallback: ${e.message}", e)
        }

        @Suppress("DEPRECATION")
        val fallbackIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = apkUri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            launchTarget.startActivity(fallbackIntent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch installer: ${e.message}", e)
            _state.value = UpdateCheckState.Error(
                message = "Could not open the Android installer on this device. Try opening the update link in your browser.",
                fallbackApkUrl = currentReleaseUrl
            )
            _dialogVisible.value = true
            false
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (!isDirectApkUpdateEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val launchTarget = resolveActivity(context) ?: context.applicationContext
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    if (launchTarget !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchTarget.startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to open unknown sources settings: ${e.message}", e)
                _state.value = UpdateCheckState.Error(
                    message = "Please enable \"Install unknown apps\" for Narayani PDF Reader in Android Settings.",
                    fallbackApkUrl = (_state.value as? UpdateCheckState.ReadyToInstall)?.release?.apkUrl
                )
                _dialogVisible.value = true
            }
        }
    }

    fun openPlayStoreForUpdate(context: Context): Boolean {
        val launchTarget = resolveActivity(context) ?: context.applicationContext
        val needsNewTask = launchTarget !is Activity
        val packageName = context.packageName
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$packageName")
        ).apply {
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            launchTarget.startActivity(marketIntent)
            return true
        } catch (_: Exception) {
            // Fall back to HTTPS Play Store link in browser
        }

        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(buildPlayStoreWebUrl(packageName))
        ).apply {
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            launchTarget.startActivity(webIntent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open Play Store: ${e.message}", e)
            false
        }
    }

    private fun openDownloadUrlExternally(context: Context, rawUrl: String) {
        if (!isValidHttpsApkUrl(rawUrl)) {
            openPlayStoreForUpdate(context)
            return
        }
        val launchTarget = resolveActivity(context) ?: context.applicationContext
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())).apply {
                if (launchTarget !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchTarget.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open download URL externally: ${e.message}", e)
            openPlayStoreForUpdate(context)
        }
    }

    fun openDownloadInBrowser(context: Context, rawUrl: String) {
        if (!isDirectApkUpdateEnabled()) {
            openDownloadUrlExternally(context, rawUrl)
            return
        }
        if (!isValidHttpsApkUrl(rawUrl)) return
        val launchTarget = resolveActivity(context) ?: context.applicationContext
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())).apply {
                if (launchTarget !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchTarget.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open browser URL: ${e.message}", e)
        }
    }

    fun dismissDialog() {
        val current = _state.value
        if (current is UpdateCheckState.UpdateAvailable && current.release.forceUpdate) {
            return
        }
        if (current is UpdateCheckState.Downloading) {
            return
        }
        _dialogVisible.value = false
    }

    fun resetForTesting() {
        checkJob?.cancel()
        downloadJob?.cancel()
        checkJob = null
        activeCheckIsManual = false
        downloadJob = null
        activityRef = null
        hasRunLaunchCheck = false
        _state.value = UpdateCheckState.Idle
        _dialogVisible.value = false
    }
}
