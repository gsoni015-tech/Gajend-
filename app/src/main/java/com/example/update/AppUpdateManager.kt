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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Keep
data class AppReleaseConfig(
    val latestVersionCode: Long = 0L,
    val latestVersionName: String = "",
    val apkUrl: String = "",
    val releaseNotes: String = "",
    val forceUpdate: Boolean = false,
    val releaseTitle: String = "",
    val publishedAt: String = ""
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
        val latestRelease: AppReleaseConfig? = null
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
    const val GITHUB_RELEASES_LATEST_API_URL =
        "https://api.github.com/repos/gsoni015-tech/gajend-/releases/latest"
    const val GITHUB_RELEASES_LIST_API_URL =
        "https://api.github.com/repos/gsoni015-tech/gajend-/releases?per_page=3"
    const val GITHUB_COMMITS_API_URL =
        "https://api.github.com/repos/gsoni015-tech/gajend-/commits?per_page=5"
    const val GITHUB_RELEASES_LATEST_WEB_URL =
        "https://github.com/gsoni015-tech/gajend-/releases/latest"
    const val GOOGLE_DRIVE_UPDATE_SHARE_URL =
        "https://drive.google.com/file/d/1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R/view?usp=drivesdk"
    const val GOOGLE_DRIVE_UPDATE_FILE_ID = "1ysexC-oh3Ntp-0c0l0dCTBgLnj5xiH9R"
    const val GOOGLE_DRIVE_APK_SHARE_URL =
        "https://drive.google.com/file/d/13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn/view?usp=drivesdk"
    const val GOOGLE_DRIVE_APK_FILE_ID = "13tNw6PJUWFdA48G6UTEYuj1YYwO1fmmn"
    private const val UPDATES_SUBDIR = "app_updates"
    private const val UPDATE_APK_FILENAME = "narayani_update.apk"
    private const val UPDATE_CHECK_TIMEOUT_MS = 25_000L
    private const val MAX_UPDATE_TEXT_BYTES = 128 * 1024L

    internal class DriveAccessException(message: String) : Exception(message)
    internal class DriveResponseException(message: String) : Exception(message)
    internal class GithubApiException(message: String) : Exception(message)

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

    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return Dns.SYSTEM.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
        }
    }

    private val driveCookieJar = object : CookieJar {
        private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isEmpty()) return
            val hostCookies = cookieStore.getOrPut(url.host) { mutableListOf() }
            synchronized(hostCookies) {
                val now = System.currentTimeMillis()
                hostCookies.removeAll { existing ->
                    existing.expiresAt <= now ||
                        cookies.any { incoming ->
                            incoming.name == existing.name &&
                                incoming.domain == existing.domain &&
                                incoming.path == existing.path
                        }
                }
                cookies.filterTo(hostCookies) { it.expiresAt > now }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val matching = mutableListOf<Cookie>()
            for ((_, hostCookies) in cookieStore) {
                synchronized(hostCookies) {
                    hostCookies.removeAll { it.expiresAt <= now }
                    hostCookies.filterTo(matching) { it.matches(url) }
                }
            }
            return matching
        }
    }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .cookieJar(driveCookieJar)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val downloadHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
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

    internal fun buildGoogleDocTextExportUrl(
        fileIdOrShareUrl: String = GOOGLE_DRIVE_UPDATE_SHARE_URL
    ): String {
        val fileId = extractGoogleDriveFileId(fileIdOrShareUrl)
            ?: fileIdOrShareUrl.trim().ifEmpty { GOOGLE_DRIVE_UPDATE_FILE_ID }
        return "https://docs.google.com/document/d/$fileId/export?format=txt"
    }

    internal fun buildUpdateMetadataCandidateUrls(
        fileIdOrShareUrl: String = GOOGLE_DRIVE_UPDATE_SHARE_URL
    ): List<String> {
        val fileId = extractGoogleDriveFileId(fileIdOrShareUrl)
            ?: fileIdOrShareUrl.trim().ifEmpty { GOOGLE_DRIVE_UPDATE_FILE_ID }
        return listOf(
            "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t",
            "https://drive.google.com/uc?export=download&id=$fileId&confirm=t",
            "https://drive.google.com/uc?export=download&id=$fileId",
            "https://docs.google.com/document/d/$fileId/export?format=txt"
        )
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
            ?: data["driveUrl"]
            ?: data["drive_url"]
            ?: data["url"]
            ?: data["link"]) as? String)?.trim().orEmpty()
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
                    "driveUrl", "drive_url",
                    "url", "link"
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

        // 2. Plain text key=value / key: value / comma- or space-separated / multi-line text format
        val kv = linkedMapOf<String, String>()
        val unstructuredNotes = mutableListOf<String>()
        var lastKey: String? = null
        val urlInLineRegex = Regex("""https://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        val schemeRegex = Regex("""https?://""", RegexOption.IGNORE_CASE)
        val spaceVersionCodeRegex = Regex(
            """^(?:latest\s*)?(?:version\s*code|build(?:\s*number)?|code)\s+v?(\d+)$""",
            RegexOption.IGNORE_CASE
        )
        val spaceVersionNameRegex = Regex(
            """^(?:latest\s*)?(?:version\s*name|version)\s+v?([0-9]+(?:\.[0-9]+)*(?:[A-Za-z0-9._-]*)?)$""",
            RegexOption.IGNORE_CASE
        )
        val spaceForceUpdateRegex = Regex(
            """^(?:force\s*update|mandatory|required)\s+(true|false)$""",
            RegexOption.IGNORE_CASE
        )
        val urlLabels = setOf(
            "apkurl", "downloadurl", "updateurl", "driveurl", "url", "link",
            "apklink", "downloadlink", "updatelink"
        )
        val noteKeys = setOf(
            "releasenotes", "notes", "changelog", "whatsnew", "message", "description"
        )

        fun findSafeSeparatorIndex(segment: String): Int {
            val schemeStart = schemeRegex.find(segment)?.range?.first ?: segment.length
            val prefixPart = segment.substring(0, schemeStart)
            val eqIdx = prefixPart.indexOf('=')
            val colonIdx = prefixPart.indexOf(':')
            return when {
                eqIdx > 0 && (colonIdx <= 0 || eqIdx < colonIdx) -> eqIdx
                colonIdx > 0 -> {
                    val candidateKey = prefixPart.substring(0, colonIdx).trim()
                    if (candidateKey.matches(Regex("[a-zA-Z0-9_ .-]{1,32}"))) colonIdx else -1
                }
                else -> -1
            }
        }

        fun parseSegment(segment: String, allowNotesContinuation: Boolean) {
            val trimmedSeg = segment.trim()
            if (trimmedSeg.isEmpty()) return

            val urlMatch = urlInLineRegex.find(trimmedSeg)
            if (urlMatch != null) {
                val prefixBeforeUrl = trimmedSeg.substring(0, urlMatch.range.first)
                val cleanLabel = prefixBeforeUrl
                    .trimEnd('=', ':', ' ')
                    .lowercase()
                    .replace(Regex("[\\s_-]+"), "")
                if (cleanLabel.isEmpty() || cleanLabel in urlLabels) {
                    if (urlLabels.none { kv.containsKey(it) }) {
                        kv["downloadurl"] = urlMatch.value.trimEnd(',', ';')
                    }
                    lastKey = null
                    return
                }
            }

            val sepIdx = findSafeSeparatorIndex(trimmedSeg)
            if (sepIdx > 0) {
                val normalizedKey = trimmedSeg.substring(0, sepIdx)
                    .trim()
                    .lowercase()
                    .replace(Regex("[\\s_-]+"), "")
                val value = trimmedSeg.substring(sepIdx + 1).trim()
                if (normalizedKey.isNotEmpty()) {
                    kv[normalizedKey] = value
                    lastKey = normalizedKey
                }
                return
            }

            spaceVersionCodeRegex.matchEntire(trimmedSeg)?.let { m ->
                kv["versioncode"] = m.groupValues[1]
                lastKey = "versioncode"
                return
            }
            spaceVersionNameRegex.matchEntire(trimmedSeg)?.let { m ->
                kv["versionname"] = m.groupValues[1]
                lastKey = "versionname"
                return
            }
            spaceForceUpdateRegex.matchEntire(trimmedSeg)?.let { m ->
                kv["forceupdate"] = m.groupValues[1]
                lastKey = "forceupdate"
                return
            }

            if (allowNotesContinuation && lastKey in noteKeys) {
                val currentKey = lastKey!!
                kv[currentKey] = listOfNotNull(kv[currentKey]?.takeIf { it.isNotEmpty() }, trimmedSeg)
                    .joinToString("\n")
                return
            }

            val normalizedCandidate = trimmedSeg.removePrefix("v").removePrefix("V").trim()
            val hasVersionCode = kv.containsKey("latestversioncode") || kv.containsKey("versioncode") ||
                kv.containsKey("build") || kv.containsKey("buildnumber") || kv.containsKey("code")
            val hasVersionName = kv.containsKey("latestversionname") || kv.containsKey("versionname") ||
                kv.containsKey("latestversion") || kv.containsKey("version")

            when {
                !hasVersionCode && normalizedCandidate.matches(Regex("\\d+")) -> {
                    kv["versioncode"] = normalizedCandidate
                }
                !hasVersionName && normalizedCandidate.matches(Regex("\\d+(\\.\\d+)+([A-Za-z0-9._-]*)?")) -> {
                    kv["versionname"] = normalizedCandidate
                }
                else -> {
                    unstructuredNotes.add(trimmedSeg)
                }
            }
        }

        val lines = trimmed.lines()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue

            val wholeSepIdx = findSafeSeparatorIndex(line)
            val wholeKey = if (wholeSepIdx > 0) {
                line.substring(0, wholeSepIdx).trim().lowercase().replace(Regex("[\\s_-]+"), "")
            } else {
                ""
            }
            val startsWithNotesKey = wholeKey in noteKeys
            val inNotesContinuation = lastKey in noteKeys && wholeSepIdx <= 0 &&
                spaceVersionCodeRegex.matchEntire(line) == null &&
                spaceVersionNameRegex.matchEntire(line) == null &&
                urlInLineRegex.find(line) == null

            if (!startsWithNotesKey && !inNotesContinuation && line.contains(",")) {
                val segments = line.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val looksLikeMultiFieldLine = segments.size > 1 && segments.any { seg ->
                    findSafeSeparatorIndex(seg) > 0 ||
                        spaceVersionCodeRegex.matchEntire(seg) != null ||
                        spaceVersionNameRegex.matchEntire(seg) != null ||
                        spaceForceUpdateRegex.matchEntire(seg) != null
                }
                if (looksLikeMultiFieldLine) {
                    segments.forEach { seg -> parseSegment(seg, allowNotesContinuation = false) }
                    continue
                }
            }

            parseSegment(line, allowNotesContinuation = true)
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
            ?: kv["driveurl"]
            ?: kv["apklink"]
            ?: kv["downloadlink"]
            ?: kv["updatelink"]
            ?: kv["url"]
            ?: kv["link"]).orEmpty().trim()
        val structuredNotes = (kv["releasenotes"]
            ?: kv["notes"]
            ?: kv["changelog"]
            ?: kv["whatsnew"]
            ?: kv["message"]
            ?: kv["description"]).orEmpty().trim().replace("\\n", "\n")
        val notes = structuredNotes.ifEmpty { unstructuredNotes.joinToString("\n").trim() }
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

    fun formatGithubChangelog(rawBody: String): String {
        val cleaned = rawBody
            .replace("\r\n", "\n")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .trim()
        if (cleaned.isEmpty()) return ""

        val markdownLinkRegex = Regex("""\[([^]]+)]\((https?://[^)]+)\)""")
        val formattedLines = mutableListOf<String>()
        for (rawLine in cleaned.lines()) {
            var line = rawLine.trim()
            if (line.isEmpty()) {
                if (formattedLines.isNotEmpty() && formattedLines.last().isNotEmpty()) {
                    formattedLines.add("")
                }
                continue
            }
            if (line.startsWith("**Full Changelog**", ignoreCase = true) ||
                line.startsWith("Full Changelog:", ignoreCase = true)
            ) {
                continue
            }
            line = markdownLinkRegex.replace(line) { match -> match.groupValues[1].trim() }
            line = line
                .replace(Regex("""^#{1,6}\s*"""), "")
                .replace(Regex("""^[-*+]\s+"""), "• ")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim()
            if (line.isNotEmpty()) {
                formattedLines.add(line)
            }
        }
        return formattedLines
            .joinToString("\n")
            .trim()
            .replace(Regex("\n{3,}"), "\n\n")
    }

    private fun parseGithubReleaseJsonObject(json: org.json.JSONObject): AppReleaseConfig? {
        if (json.optBoolean("draft", false)) return null

        val rawTagName = json.optString("tag_name")
            .trim()
            .takeIf { it.isNotEmpty() && !json.isNull("tag_name") }
            .orEmpty()
        val normalizedVersionName = rawTagName
            .removePrefix("v")
            .removePrefix("V")
            .trim()
        if (normalizedVersionName.isEmpty()) return null

        var apkDownloadUrl = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name").trim()
                val contentType = asset.optString("content_type").trim()
                val browserDownloadUrl = asset.optString("browser_download_url").trim()
                val isApkAsset = assetName.endsWith(".apk", ignoreCase = true) ||
                    contentType.equals("application/vnd.android.package-archive", ignoreCase = true)
                if (isApkAsset && isValidHttpsApkUrl(browserDownloadUrl)) {
                    apkDownloadUrl = browserDownloadUrl
                    break
                }
            }
        }

        val htmlUrl = json.optString("html_url")
            .trim()
            .takeIf { it.isNotEmpty() && !json.isNull("html_url") && isValidHttpsApkUrl(it) }
            .orEmpty()
        val resolvedUrl = apkDownloadUrl.ifEmpty { htmlUrl }

        val rawNotes = json.optString("body")
            .trim()
            .takeIf { it.isNotEmpty() && !json.isNull("body") }
            .orEmpty()
        val releaseTitle = json.optString("name")
            .trim()
            .takeIf { it.isNotEmpty() && !json.isNull("name") }
            .orEmpty()
        val distinctTitle = if (
            releaseTitle.isNotEmpty() &&
            !releaseTitle.equals(rawTagName, ignoreCase = true) &&
            !releaseTitle.equals("v$normalizedVersionName", ignoreCase = true)
        ) {
            releaseTitle
        } else {
            ""
        }
        val formattedBody = formatGithubChangelog(rawNotes)
        val notes = formattedBody.ifEmpty { distinctTitle }
        val publishedDate = json.optString("published_at")
            .trim()
            .takeIf { it.length >= 10 && !json.isNull("published_at") }
            ?.substring(0, 10)
            .orEmpty()

        val extractedBuildCode = Regex("""\b(?:build|versionCode|version_code)\s*[:=#]?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
            .find("$releaseTitle\n$rawNotes")
            ?.groupValues
            ?.getOrNull(1)
            ?.toLongOrNull() ?: 0L

        return AppReleaseConfig(
            latestVersionCode = extractedBuildCode,
            latestVersionName = normalizedVersionName,
            apkUrl = resolvedUrl,
            releaseNotes = notes,
            forceUpdate = false,
            releaseTitle = distinctTitle,
            publishedAt = publishedDate
        )
    }

    fun parseGithubReleaseJson(jsonBody: String): AppReleaseConfig? {
        val trimmed = jsonBody.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return null
        return try {
            parseGithubReleaseJsonObject(org.json.JSONObject(trimmed))
        } catch (_: Exception) {
            null
        }
    }

    fun parseGithubReleasesListJson(jsonArrayBody: String): AppReleaseConfig? {
        val trimmed = jsonArrayBody.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return null
        return try {
            val array = org.json.JSONArray(trimmed)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val parsed = parseGithubReleaseJsonObject(obj)
                if (parsed != null) return parsed
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun parseGithubCommitsChangelog(jsonArrayBody: String): String {
        val trimmed = jsonArrayBody.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return ""
        return try {
            val array = org.json.JSONArray(trimmed)
            val entries = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val commitItem = array.optJSONObject(i) ?: continue
                val commitObj = commitItem.optJSONObject("commit") ?: continue
                val firstLine = commitObj.optString("message")
                    .lineSequence()
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (firstLine.isNotEmpty() && !firstLine.contains("[skip ci]", ignoreCase = true)) {
                    entries.add("• $firstLine")
                }
                if (entries.size >= 5) break
            }
            entries.joinToString("\n")
        } catch (_: Exception) {
            ""
        }
    }

    fun formatUpdateErrorMessage(error: Throwable): String {
        return when (error) {
            is TimeoutCancellationException ->
                "Update check timed out. Please check your internet connection and try again."
            is SocketTimeoutException ->
                "Connection timed out while checking GitHub Releases. Please check your internet connection and try again."
            is UnknownHostException, is ConnectException, is SSLException, is IOException ->
                "Unable to connect to GitHub. Please check your internet connection and try again."
            is GithubApiException ->
                error.message ?: "Could not fetch update info from GitHub Releases. You can open the releases page in your browser."
            is DriveAccessException ->
                error.message ?: "Google Drive update file is restricted. Set sharing to 'Anyone with the link'."
            is DriveResponseException ->
                error.message ?: "Could not read update info from Google Drive. You can open the update link in your browser."
            else ->
                "Unable to check for updates right now. Please check your internet connection."
        }
    }

    private fun isNetworkFailureThrowable(error: Throwable): Boolean {
        return error is TimeoutCancellationException ||
            error is SocketTimeoutException ||
            error is UnknownHostException ||
            error is ConnectException ||
            error is SSLException ||
            error is IOException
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
        val existingJob = checkJob
        if (existingJob?.isActive == true) {
            if (isManual && !activeCheckIsManual) {
                existingJob.cancel()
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
        var launchedJob: Job? = null
        launchedJob = managerScope.launch {
            try {
                checkForUpdates(
                    context = appContext,
                    isManual = isManual,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName
                )
            } finally {
                if (checkJob === launchedJob) {
                    activeCheckIsManual = false
                }
            }
        }
        checkJob = launchedJob
    }

    fun startDownloadAndInstall(context: Context, release: AppReleaseConfig) {
        resolveActivity(context)?.let { bindActivity(it) }
        val targetUrl = release.apkUrl.trim()
        if (!isValidHttpsApkUrl(targetUrl)) {
            _state.value = UpdateCheckState.Error(
                message = "APK download link was not found in the latest GitHub release.",
                fallbackApkUrl = GITHUB_RELEASES_LATEST_WEB_URL
            )
            _dialogVisible.value = true
            return
        }
        if (!isDirectApkUpdateEnabled()) {
            _dialogVisible.value = false
            openDownloadUrlExternally(context, targetUrl)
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

    private data class DriveHttpResponse(
        val code: Int,
        val body: String,
        val contentType: String,
        val finalUrl: String
    )

    private suspend fun Call.awaitResponse(): Response {
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                try {
                    cancel()
                } catch (_: Exception) {
                }
            }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) {
                        continuation.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }
    }

    internal fun isGoogleSignInResponse(finalUrl: String, htmlBody: String): Boolean {
        val lowerUrl = finalUrl.lowercase()
        if (lowerUrl.contains("accounts.google.com") || lowerUrl.contains("/servicelogin")) {
            return true
        }
        val snippet = htmlBody.take(4096)
        return snippet.contains("accounts.google.com/ServiceLogin", ignoreCase = true) ||
            snippet.contains("Sign in - Google Accounts", ignoreCase = true) ||
            snippet.contains("Sign in to continue to Google Drive", ignoreCase = true)
    }

    internal fun extractGoogleDriveConfirmUrl(htmlBody: String): String? {
        val formActionMatch = Regex(
            """<form[^>]*action=["']([^"']+)["'][^>]*>""",
            RegexOption.IGNORE_CASE
        ).find(htmlBody)
        if (formActionMatch != null) {
            val actionUrl = formActionMatch.groupValues[1].replace("&amp;", "&").trim()
            val resolvedAction = if (actionUrl.startsWith("/")) "https://drive.google.com$actionUrl" else actionUrl
            if (isValidGoogleDriveDownloadHost(resolvedAction)) {
                val params = mutableListOf<String>()
                val inputRegex = Regex("""<input[^>]*type=["']hidden["'][^>]*>""", RegexOption.IGNORE_CASE)
                val nameRegex = Regex("""name=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                val valueRegex = Regex("""value=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                for (inputMatch in inputRegex.findAll(htmlBody)) {
                    val tag = inputMatch.value
                    val name = nameRegex.find(tag)?.groupValues?.getOrNull(1) ?: continue
                    val value = valueRegex.find(tag)?.groupValues?.getOrNull(1).orEmpty()
                    params.add(
                        "${URLEncoder.encode(name, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
                    )
                }
                val separator = if (resolvedAction.contains("?")) "&" else "?"
                return if (params.isNotEmpty()) "$resolvedAction$separator${params.joinToString("&")}" else resolvedAction
            }
        }
        val hrefMatch = Regex(
            """href=["']([^"']*export=download[^"']*confirm=[^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(htmlBody)
        if (hrefMatch != null) {
            val rawHref = hrefMatch.groupValues[1].replace("&amp;", "&").trim()
            val resolved = if (rawHref.startsWith("/")) "https://drive.google.com$rawHref" else rawHref
            if (isValidGoogleDriveDownloadHost(resolved)) return resolved
        }
        val metaRefreshMatch = Regex(
            """<meta[^>]*http-equiv=["']?refresh["']?[^>]*content=["'][^"']*url=([^"'>\s]+)["']""",
            RegexOption.IGNORE_CASE
        ).find(htmlBody)
        if (metaRefreshMatch != null) {
            val rawRefresh = metaRefreshMatch.groupValues[1].replace("&amp;", "&").trim()
            val resolved = if (rawRefresh.startsWith("/")) "https://drive.google.com$rawRefresh" else rawRefresh
            if (isValidGoogleDriveDownloadHost(resolved)) return resolved
        }
        val jsonDownloadMatch = Regex(
            """"downloadUrl"\s*:\s*"([^"]+)""""
        ).find(htmlBody)
        if (jsonDownloadMatch != null) {
            val rawJsonUrl = jsonDownloadMatch.groupValues[1]
                .replace("\\u003d", "=")
                .replace("\\u0026", "&")
                .replace("\\/", "/")
                .trim()
            if (isValidGoogleDriveDownloadHost(rawJsonUrl)) return rawJsonUrl
        }
        return null
    }

    private fun isValidGoogleDriveDownloadHost(rawUrl: String): Boolean {
        if (!isValidHttpsApkUrl(rawUrl)) return false
        return try {
            val host = URI(rawUrl).host?.lowercase().orEmpty()
            host == "drive.google.com" ||
                host.endsWith(".drive.google.com") ||
                host == "drive.usercontent.google.com" ||
                host.endsWith(".googleusercontent.com")
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun executeDriveHttpGet(url: String): DriveHttpResponse? {
        val request = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-cache")
            .header("Accept", "text/plain, application/json, text/html, */*")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android) NarayaniPDFReader/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        httpClient.newCall(request).awaitResponse().use { response ->
            val contentType = response.header("Content-Type").orEmpty()
            val finalUrl = response.request.url.toString()
            val body = response.body ?: return DriveHttpResponse(response.code, "", contentType, finalUrl)
            val contentLength = body.contentLength()
            val isExplicitArchiveMime = contentType.contains("package-archive", ignoreCase = true) ||
                contentType.contains("application/zip", ignoreCase = true)
            if (isExplicitArchiveMime || contentLength > MAX_UPDATE_TEXT_BYTES) {
                return null
            }
            val bytes = body.source().let { source ->
                source.request(MAX_UPDATE_TEXT_BYTES + 1)
                val available = minOf(source.buffer.size, MAX_UPDATE_TEXT_BYTES).toInt()
                source.buffer.clone().readByteArray(available.toLong())
            }
            if (isValidApkHeader(bytes, bytes.size) || bytes.any { it == 0.toByte() }) {
                return null
            }
            return DriveHttpResponse(
                code = response.code,
                body = bytes.toString(Charsets.UTF_8),
                contentType = contentType,
                finalUrl = finalUrl
            )
        }
    }

    private suspend fun fetchGithubRecentCommitsChangelog(): String {
        return try {
            val request = Request.Builder()
                .url(GITHUB_COMMITS_API_URL)
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("User-Agent", "NarayaniPDFReader/${BuildConfig.VERSION_NAME}")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            httpClient.newCall(request).awaitResponse().use { response ->
                if (!response.isSuccessful) return ""
                parseGithubCommitsChangelog(response.body?.string().orEmpty())
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun fetchReleaseListFallbackFromGithub(): RemoteReleaseLookup {
        val request = Request.Builder()
            .url(GITHUB_RELEASES_LIST_API_URL)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .addHeader("User-Agent", "NarayaniPDFReader/${BuildConfig.VERSION_NAME}")
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        return httpClient.newCall(request).awaitResponse().use { response ->
            val responseBody = response.body?.string().orEmpty()
            when (response.code) {
                in 200..299 -> {
                    val parsed = parseGithubReleasesListJson(responseBody)
                    if (parsed != null) {
                        val enriched = if (parsed.releaseNotes.isBlank()) {
                            val commitNotes = fetchGithubRecentCommitsChangelog()
                            if (commitNotes.isNotBlank()) parsed.copy(releaseNotes = commitNotes) else parsed
                        } else {
                            parsed
                        }
                        RemoteReleaseLookup.Found(enriched)
                    } else {
                        RemoteReleaseLookup.MissingDocument
                    }
                }
                404 -> RemoteReleaseLookup.Failed(
                    GithubApiException(
                        "GitHub repository (gsoni015-tech/gajend-) returned 404. If the repository is Private, make it Public or publish a release so the app can check updates."
                    )
                )
                403, 429 -> RemoteReleaseLookup.Failed(
                    GithubApiException(
                        "GitHub API rate limit reached or access denied (HTTP ${response.code}). You can open the releases page in your browser."
                    )
                )
                else -> RemoteReleaseLookup.Failed(
                    GithubApiException(
                        "GitHub returned HTTP ${response.code}. Please try again or open the releases page in your browser."
                    )
                )
            }
        }
    }

    private suspend fun fetchLatestReleaseFromGithub(): RemoteReleaseLookup {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(GITHUB_RELEASES_LATEST_API_URL)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .addHeader("Accept", "application/vnd.github+json")
                    .addHeader("X-GitHub-Api-Version", "2022-11-28")
                    .addHeader("User-Agent", "NarayaniPDFReader/${BuildConfig.VERSION_NAME}")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                httpClient.newCall(request).awaitResponse().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    when (response.code) {
                        in 200..299 -> {
                            val parsed = parseGithubReleaseJson(responseBody)
                            if (parsed != null) {
                                val enriched = if (parsed.releaseNotes.isBlank()) {
                                    val commitNotes = fetchGithubRecentCommitsChangelog()
                                    if (commitNotes.isNotBlank()) parsed.copy(releaseNotes = commitNotes) else parsed
                                } else {
                                    parsed
                                }
                                RemoteReleaseLookup.Found(enriched)
                            } else {
                                RemoteReleaseLookup.MissingDocument
                            }
                        }
                        404 -> fetchReleaseListFallbackFromGithub()
                        403, 429 -> {
                            val rateLimitRemaining = response.header("X-RateLimit-Remaining")
                            val message = if (rateLimitRemaining == "0" || response.code == 429) {
                                "GitHub API rate limit reached. You can open the releases page in your browser."
                            } else {
                                "GitHub denied access (HTTP ${response.code}). You can open the releases page in your browser."
                            }
                            RemoteReleaseLookup.Failed(GithubApiException(message))
                        }
                        else -> {
                            RemoteReleaseLookup.Failed(
                                GithubApiException(
                                    "GitHub returned HTTP ${response.code}. Please try again or open the releases page in your browser."
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                RemoteReleaseLookup.Failed(e)
            }
        }
    }

    @Suppress("unused")
    private suspend fun fetchLatestReleaseFromGoogleDrive(): RemoteReleaseLookup {
        return withContext(Dispatchers.IO) {
            val candidateUrls = buildUpdateMetadataCandidateUrls(GOOGLE_DRIVE_UPDATE_SHARE_URL)
            var lastError: Throwable? = null

            for (url in candidateUrls) {
                try {
                    val result = executeDriveHttpGet(url) ?: continue
                    when (result.code) {
                        in 200..299 -> {
                            val parsed = parseDriveUpdateText(
                                rawBody = result.body,
                                fallbackDownloadUrl = GOOGLE_DRIVE_APK_SHARE_URL
                            )
                            if (parsed != null) {
                                return@withContext RemoteReleaseLookup.Found(parsed)
                            }
                            val looksHtml = result.contentType.contains("text/html", ignoreCase = true) ||
                                result.body.trimStart().startsWith("<", ignoreCase = true)
                            if (looksHtml) {
                                if (isGoogleSignInResponse(result.finalUrl, result.body)) {
                                    lastError = DriveAccessException(
                                        "Google Drive update file is restricted. Set sharing to 'Anyone with the link'."
                                    )
                                    continue
                                }
                                var confirmUrl = extractGoogleDriveConfirmUrl(result.body)
                                var hops = 0
                                while (confirmUrl != null && hops < 2) {
                                    hops++
                                    val confirmResult = executeDriveHttpGet(confirmUrl) ?: break
                                    if (confirmResult.code in 200..299) {
                                        val confirmedParsed = parseDriveUpdateText(
                                            rawBody = confirmResult.body,
                                            fallbackDownloadUrl = GOOGLE_DRIVE_APK_SHARE_URL
                                        )
                                        if (confirmedParsed != null) {
                                            return@withContext RemoteReleaseLookup.Found(confirmedParsed)
                                        }
                                        if (isGoogleSignInResponse(confirmResult.finalUrl, confirmResult.body)) {
                                            lastError = DriveAccessException(
                                                "Google Drive update file is restricted. Set sharing to 'Anyone with the link'."
                                            )
                                            break
                                        }
                                        confirmUrl = extractGoogleDriveConfirmUrl(confirmResult.body)
                                    } else {
                                        break
                                    }
                                }
                                if (lastError == null) {
                                    lastError = DriveResponseException(
                                        "Google Drive returned a webpage preview instead of version text. You can open the update link in your browser."
                                    )
                                }
                            } else {
                                return@withContext RemoteReleaseLookup.MissingDocument
                            }
                        }
                        401, 403 -> {
                            lastError = DriveAccessException(
                                "Google Drive denied access (HTTP ${result.code}). Make sure the update file is shared as 'Anyone with the link'."
                            )
                        }
                        404 -> {
                            // Try next candidate URL (e.g., docs.google.com/document/d/.../export?format=txt)
                        }
                        429 -> {
                            lastError = DriveResponseException(
                                "Google Drive is temporarily rate-limiting requests (HTTP 429). Try again shortly or open in browser."
                            )
                        }
                        else -> {
                            lastError = DriveResponseException(
                                "Google Drive returned HTTP ${result.code}. Please try again or open the update link in your browser."
                            )
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e
                }
            }

            if (lastError == null) {
                RemoteReleaseLookup.MissingDocument
            } else {
                RemoteReleaseLookup.Failed(lastError)
            }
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
                hasRemoteRelease = false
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
                latestRelease = release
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
                fetchLatestReleaseFromGithub()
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
                    Log.w(TAG, "GitHub update check failed: ${lookupResult.error.message}", lookupResult.error)
                    AppAnalytics.logAppUpdateCheckResult(appContext, "error")
                    if (isManual) {
                        val errorMsg = if (
                            isNetworkFailureThrowable(lookupResult.error) &&
                            !isNetworkConnected(appContext)
                        ) {
                            "No internet connection. Please connect to the internet and retry."
                        } else {
                            formatUpdateErrorMessage(lookupResult.error)
                        }
                        _state.value = UpdateCheckState.Error(
                            message = errorMsg,
                            fallbackApkUrl = GITHUB_RELEASES_LATEST_WEB_URL
                        )
                        _dialogVisible.value = true
                    } else if (_state.value is UpdateCheckState.Checking) {
                        _state.value = UpdateCheckState.Idle
                    }
                }
            }
        } catch (ce: CancellationException) {
            if (ce !is TimeoutCancellationException) {
                throw ce
            }
            if (_state.value is UpdateCheckState.Checking) {
                _state.value = UpdateCheckState.Idle
            }
            Log.w(TAG, "GitHub update check timed out", ce)
            AppAnalytics.logAppUpdateCheckResult(appContext, "timeout")
            if (isManual) {
                _state.value = UpdateCheckState.Error(
                    message = formatUpdateErrorMessage(ce),
                    fallbackApkUrl = GITHUB_RELEASES_LATEST_WEB_URL
                )
                _dialogVisible.value = true
            }
        }
    }

    suspend fun downloadAndInstallApk(context: Context, release: AppReleaseConfig) {
        resolveActivity(context)?.let { bindActivity(it) }
        val targetUrl = release.apkUrl.trim()
        if (!isDirectApkUpdateEnabled()) {
            if (isValidHttpsApkUrl(targetUrl)) {
                _dialogVisible.value = false
                openDownloadUrlExternally(context, targetUrl)
            } else {
                _state.value = UpdateCheckState.Error(
                    message = "APK download link was not found in the latest GitHub release.",
                    fallbackApkUrl = GITHUB_RELEASES_LATEST_WEB_URL
                )
                _dialogVisible.value = true
            }
            return
        }
        if (!isValidHttpsApkUrl(targetUrl)) {
            _state.value = UpdateCheckState.Error("Invalid APK download URL. Only HTTPS links are allowed.")
            _dialogVisible.value = true
            return
        }
        val lowerTargetUrl = targetUrl.lowercase()
        val isGithubReleaseWebPage = lowerTargetUrl.startsWith("https://github.com/") &&
            (lowerTargetUrl.contains("/releases/tag/") || lowerTargetUrl.endsWith("/releases/latest")) &&
            !lowerTargetUrl.endsWith(".apk")
        if (isGithubReleaseWebPage) {
            _dialogVisible.value = false
            openDownloadUrlExternally(context, targetUrl)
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

                var currentDownloadUrl = extractGoogleDriveFileId(release.apkUrl)
                    ?.let { buildGoogleDriveUserContentUrl(it) }
                    ?: release.apkUrl.trim()

                var downloaded = false
                var confirmHops = 0
                while (!downloaded && confirmHops <= 2) {
                    val request = Request.Builder()
                        .url(currentDownloadUrl)
                        .header("Cache-Control", "no-cache")
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android) NarayaniPDFReader/${BuildConfig.VERSION_NAME}")
                        .get()
                        .build()

                    downloadHttpClient.newCall(request).awaitResponse().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("Download failed (HTTP ${response.code})")
                        }
                        val contentType = response.header("Content-Type").orEmpty()
                        val body = response.body ?: throw IllegalStateException("Empty download response")
                        if (contentType.contains("text/html", ignoreCase = true)) {
                            val htmlBytes = body.source().let { source ->
                                source.request(MAX_UPDATE_TEXT_BYTES + 1)
                                val available = minOf(source.buffer.size, MAX_UPDATE_TEXT_BYTES).toInt()
                                source.buffer.clone().readByteArray(available.toLong())
                            }
                            val html = htmlBytes.toString(Charsets.UTF_8)
                            if (isGoogleSignInResponse(response.request.url.toString(), html)) {
                                throw DriveAccessException(
                                    "Google Drive APK file is restricted. Set sharing to 'Anyone with the link'."
                                )
                            }
                            val confirmUrl = extractGoogleDriveConfirmUrl(html)
                            if (confirmUrl != null && confirmHops < 2) {
                                currentDownloadUrl = confirmUrl
                                confirmHops++
                                return@use
                            }
                            throw IllegalStateException("Update link returned a webpage instead of a direct APK file.")
                        }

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
                        downloaded = true
                    }
                }
                if (!downloaded) {
                    throw IllegalStateException("Update link returned a webpage instead of a direct APK file.")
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

    private fun openDownloadUrlExternally(context: Context, rawUrl: String) {
        val trimmedUrl = rawUrl.trim()
        if (!isValidHttpsApkUrl(trimmedUrl)) {
            _state.value = UpdateCheckState.Error(
                message = "Invalid update download link. Only HTTPS URLs are allowed.",
                fallbackApkUrl = null
            )
            _dialogVisible.value = true
            return
        }
        val launchTarget = resolveActivity(context) ?: context.applicationContext
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmedUrl)).apply {
                if (launchTarget !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchTarget.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open download URL externally: ${e.message}", e)
            _state.value = UpdateCheckState.Error(
                message = "Unable to open the update download link in a browser.",
                fallbackApkUrl = trimmedUrl
            )
            _dialogVisible.value = true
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

    fun showDialog() {
        if (_state.value !is UpdateCheckState.Idle) {
            _dialogVisible.value = true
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
