package com.example.data.sync

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.FileObserver
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Observes MediaStore external/internal document stores via Android [ContentObserver]
 * as well as app-internal NarayaniDocuments directory via [FileObserver].
 *
 * Notifications are debounced on a background coroutine dispatcher so rapid file
 * writes, downloads, or deletions trigger a single clean Room database sync.
 */
class StorageContentObserver(
    context: Context,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val onSyncRequested: suspend (reason: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var handlerThread: HandlerThread? = null
    private var contentObserver: ContentObserver? = null
    private var internalDirObserver: FileObserver? = null
    private var debounceJob: Job? = null

    private val _isObserving = MutableStateFlow(false)
    val isObserving: StateFlow<Boolean> = _isObserving.asStateFlow()

    private val _syncEventsCount = MutableStateFlow(0)
    val syncEventsCount: StateFlow<Int> = _syncEventsCount.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow(0L)
    val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

    private val _lastObservedUri = MutableStateFlow<String?>(null)
    val lastObservedUri: StateFlow<String?> = _lastObservedUri.asStateFlow()

    @Synchronized
    fun register() {
        if (_isObserving.value) return

        val thread = HandlerThread("NarayaniStorageSyncThread").apply { start() }
        handlerThread = thread
        val handler = Handler(thread.looper)

        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                onChange(selfChange, null)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                _lastObservedUri.value = uri?.toString() ?: "media_store"
                scheduleDebouncedSync("content_observer:${uri ?: "unknown"}")
            }
        }
        contentObserver = observer

        val resolver = appContext.contentResolver
        val observedUris = buildObservedUris()
        var registeredAny = false
        for (targetUri in observedUris) {
            try {
                resolver.registerContentObserver(targetUri, true, observer)
                registeredAny = true
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to register ContentObserver for $targetUri", t)
            }
        }

        // Also monitor app-private NarayaniDocuments folder for local additions/deletions
        try {
            val internalDocsDir = File(appContext.filesDir, "NarayaniDocuments").apply { mkdirs() }
            val mask = FileObserver.CREATE or
                FileObserver.DELETE or
                FileObserver.MOVED_TO or
                FileObserver.MOVED_FROM or
                FileObserver.CLOSE_WRITE

            val dirObserver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : FileObserver(internalDocsDir, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        if (!path.isNullOrBlank() && !path.startsWith(".")) {
                            _lastObservedUri.value = File(internalDocsDir, path).absolutePath
                            scheduleDebouncedSync("file_observer:$path")
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                object : FileObserver(internalDocsDir.absolutePath, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        if (!path.isNullOrBlank() && !path.startsWith(".")) {
                            _lastObservedUri.value = File(internalDocsDir, path).absolutePath
                            scheduleDebouncedSync("file_observer:$path")
                        }
                    }
                }
            }
            dirObserver.startWatching()
            internalDirObserver = dirObserver
            registeredAny = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to start internal directory FileObserver", t)
        }

        _isObserving.value = registeredAny
    }

    /**
     * Exposed so tests or internal triggers can dispatch a ContentObserver change cleanly.
     */
    fun dispatchContentChange(uri: Uri? = null) {
        val observer = contentObserver
        if (observer != null) {
            observer.onChange(false, uri)
        } else {
            _lastObservedUri.value = uri?.toString() ?: "manual"
            scheduleDebouncedSync("manual_dispatch")
        }
    }

    private fun scheduleDebouncedSync(reason: String) {
        debounceJob?.cancel()
        debounceJob = observerScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            try {
                onSyncRequested(reason)
                _lastSyncTimestamp.value = System.currentTimeMillis()
                _syncEventsCount.value = _syncEventsCount.value + 1
            } catch (t: Throwable) {
                Log.w(TAG, "Background storage sync failed ($reason)", t)
            }
        }
    }

    @Synchronized
    fun unregister() {
        debounceJob?.cancel()
        debounceJob = null

        contentObserver?.let { obs ->
            try {
                appContext.contentResolver.unregisterContentObserver(obs)
            } catch (_: Throwable) {
            }
        }
        contentObserver = null

        internalDirObserver?.let { dirObs ->
            try {
                dirObs.stopWatching()
            } catch (_: Throwable) {
            }
        }
        internalDirObserver = null

        handlerThread?.let { thread ->
            try {
                thread.quitSafely()
            } catch (_: Throwable) {
            }
        }
        handlerThread = null

        _isObserving.value = false
    }

    fun release() {
        unregister()
        observerScope.cancel()
    }

    companion object {
        private const val TAG = "StorageContentObserver"
        const val DEFAULT_DEBOUNCE_MS = 650L

        fun buildObservedUris(): List<Uri> {
            val uris = mutableListOf<Uri>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                uris.add(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL))
                uris.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            } else {
                uris.add(MediaStore.Files.getContentUri("external"))
            }
            return uris
        }
    }
}
