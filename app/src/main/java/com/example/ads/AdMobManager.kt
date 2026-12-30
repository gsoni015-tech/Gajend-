package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

enum class BannerAdState {
    LOADING,
    LOADED,
    UNAVAILABLE
}

private data class PendingRewardedUnlockRequest(
    val activityRef: WeakReference<Activity>,
    val onRewardEarned: () -> Unit,
    val onClosed: () -> Unit
)

/**
 * Centralized Google Mobile Ads (AdMob) manager handling:
 * - Safe startup initialization wrapped in try-catch
 * - Single shared background-loaded Banner AdView reused across all screens (zero retry spam)
 * - Preloading & 30-second cooldown-gated Interstitial ads on document open / task completion
 * - Preloading & on-demand Rewarded Interstitial ads for unlocking Pro PDF tools
 */
object AdMobManager {
    private const val TAG = "AdMobManager"

    const val ADMOB_APP_ID = "ca-app-pub-9152382053485083~6422928689"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-9152382053485083/1469984904"
    const val REWARDED_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-9152382053485083/8342515019"
    const val BANNER_AD_UNIT_ID = "ca-app-pub-9152382053485083/7221005039"

    // Strict 30-second cooldown between Interstitial displays
    const val INTERSTITIAL_COOLDOWN_MS = 30_000L

    // 60-second cooldown after exhausted Interstitial/Rewarded retries; prevents OOM retry storms
    const val RETRY_EXHAUSTED_COOLDOWN_MS = 60_000L

    // Bounded retry backoff schedule for Interstitial / Rewarded ads
    const val MAX_LOAD_RETRIES = 3
    private val RETRY_DELAYS_MS = longArrayOf(4_000L, 10_000L, 25_000L)
    private const val PENDING_REWARDED_TIMEOUT_MS = 8_000L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val initScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    private val initStarted = AtomicBoolean(false)
    private val _isInitializedFlow = MutableStateFlow(false)
    val isInitializedFlow: StateFlow<Boolean> = _isInitializedFlow.asStateFlow()

    val isInitialized: Boolean
        get() = _isInitializedFlow.value

    private val _isInterstitialReadyFlow = MutableStateFlow(false)
    val isInterstitialReadyFlow: StateFlow<Boolean> = _isInterstitialReadyFlow.asStateFlow()

    private val _isRewardedLoadingFlow = MutableStateFlow(false)
    val isRewardedLoadingFlow: StateFlow<Boolean> = _isRewardedLoadingFlow.asStateFlow()

    private val _bannerStateFlow = MutableStateFlow(BannerAdState.LOADING)
    val bannerStateFlow: StateFlow<BannerAdState> = _bannerStateFlow.asStateFlow()

    private val _isBannerViewCreatedFlow = MutableStateFlow(false)
    val isBannerViewCreatedFlow: StateFlow<Boolean> = _isBannerViewCreatedFlow.asStateFlow()

    @Volatile
    private var sharedBannerAdView: AdView? = null
    @Volatile
    private var isBannerLoading = false
    @Volatile
    private var isBannerLoaded = false
    @Volatile
    private var bannerLoadRequested = false

    @Volatile
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var interstitialAd: InterstitialAd? = null
    @Volatile
    private var isInterstitialLoading = false
    @Volatile
    private var interstitialRetryCount = 0
    @Volatile
    private var lastInterstitialFailureMs: Long = 0L
    @Volatile
    private var interstitialRetryRunnable: Runnable? = null

    @Volatile
    private var isShowingFullScreenAd = false
    @Volatile
    private var lastInterstitialShownTimestampMs: Long = 0L

    @Volatile
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    @Volatile
    private var isRewardedLoading = false
    @Volatile
    private var rewardedRetryCount = 0
    @Volatile
    private var lastRewardedFailureMs: Long = 0L
    @Volatile
    private var rewardedRetryRunnable: Runnable? = null
    @Volatile
    private var pendingRewardedRequest: PendingRewardedUnlockRequest? = null
    @Volatile
    private var pendingRewardedTimeoutRunnable: Runnable? = null

    fun retryDelayForAttempt(attemptIndex: Int): Long {
        if (RETRY_DELAYS_MS.isEmpty()) return 4_000L
        return RETRY_DELAYS_MS[attemptIndex.coerceIn(0, RETRY_DELAYS_MS.lastIndex)]
    }

    private fun isActivityValid(activity: Activity?): Boolean {
        return activity != null && !activity.isFinishing && !activity.isDestroyed
    }

    private fun rememberActivityIfAvailable(context: Context?) {
        val activity = context?.findActivity()
        if (isActivityValid(activity)) {
            currentActivityRef = WeakReference(activity)
        }
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            true
        }
    }

    fun canAttemptBannerLoad(
        isLoaded: Boolean,
        isLoading: Boolean,
        hasAttempted: Boolean,
        hasNetwork: Boolean
    ): Boolean {
        return !isLoaded && !isLoading && !hasAttempted && hasNetwork
    }

    private fun createSharedBannerAdViewIfNeeded(appContext: Context): AdView? {
        return sharedBannerAdView ?: try {
            AdView(appContext).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BANNER_AD_UNIT_ID
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        isBannerLoading = false
                        isBannerLoaded = true
                        _bannerStateFlow.value = BannerAdState.LOADED
                        Log.d(TAG, "Shared AdMob banner loaded")
                    }

                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                        isBannerLoading = false
                        isBannerLoaded = false
                        _bannerStateFlow.value = BannerAdState.UNAVAILABLE
                        Log.w(TAG, "AdMob banner failed (${loadAdError.message}); no manual retry")
                    }
                }
                sharedBannerAdView = this
                _isBannerViewCreatedFlow.value = true
            }
        } catch (t: Throwable) {
            isBannerLoading = false
            isBannerLoaded = false
            _isBannerViewCreatedFlow.value = false
            _bannerStateFlow.value = BannerAdState.UNAVAILABLE
            Log.e(TAG, "Failed to create shared AdMob banner", t)
            null
        }
    }

    fun preloadBannerAd(context: Context) {
        val appContext = context.applicationContext ?: context
        if (!initStarted.get() && !_isInitializedFlow.value) return
        runOnMainThread {
            if (isBannerLoaded && sharedBannerAdView != null) {
                if (_bannerStateFlow.value != BannerAdState.LOADED) {
                    _bannerStateFlow.value = BannerAdState.LOADED
                }
                return@runOnMainThread
            }
            if (isBannerLoading || bannerLoadRequested) {
                return@runOnMainThread
            }
            val hasNetwork = isNetworkAvailable(appContext)
            if (!canAttemptBannerLoad(isBannerLoaded, isBannerLoading, bannerLoadRequested, hasNetwork)) {
                if (!hasNetwork) {
                    _bannerStateFlow.value = BannerAdState.UNAVAILABLE
                }
                return@runOnMainThread
            }

            val adView = createSharedBannerAdViewIfNeeded(appContext) ?: return@runOnMainThread
            bannerLoadRequested = true
            isBannerLoading = true
            _bannerStateFlow.value = BannerAdState.LOADING
            try {
                // Single fast request; AdMob SDK queues/executes immediately with OPTIMIZE_AD_LOADING
                adView.loadAd(AdRequest.Builder().build())
            } catch (t: Throwable) {
                isBannerLoading = false
                isBannerLoaded = false
                _bannerStateFlow.value = BannerAdState.UNAVAILABLE
                Log.e(TAG, "Failed to load shared AdMob banner", t)
            }
        }
    }

    /**
     * Returns the single shared AdView (creating it once SDK startup has begun) so it can be
     * attached to the visible layout immediately and display instantaneously once onAdLoaded() fires.
     */
    fun getOrCreateSharedBannerAdView(context: Context): AdView? {
        if (!initStarted.get() && !_isInitializedFlow.value) return null
        val appContext = context.applicationContext ?: context
        val adView = createSharedBannerAdViewIfNeeded(appContext) ?: return null
        if (!bannerLoadRequested && !isBannerLoaded && !isBannerLoading) {
            preloadBannerAd(appContext)
        }
        try {
            if (isBannerLoaded) {
                adView.resume()
            }
        } catch (_: Throwable) {}
        return adView
    }

    fun acquireSharedBannerAdView(): AdView? {
        val adView = sharedBannerAdView ?: return null
        if (!isBannerLoaded) return null
        try {
            (adView.parent as? ViewGroup)?.removeView(adView)
            adView.resume()
        } catch (_: Throwable) {}
        return adView
    }

    fun onBannerScreenResumed(context: Context) {
        val appContext = context.applicationContext ?: context
        try {
            if (isBannerLoaded) {
                sharedBannerAdView?.resume()
            } else {
                preloadBannerAd(appContext)
            }
        } catch (_: Throwable) {}
    }

    fun onBannerScreenPaused() {
        try {
            // Only pause once loaded so an active cold-start load isn't throttled during screen switches
            if (isBannerLoaded) {
                sharedBannerAdView?.pause()
            }
        } catch (_: Throwable) {}
    }

    fun initialize(context: Context) {
        rememberActivityIfAvailable(context)
        if (!initStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context

        // Kick off the single shared banner load right away on main thread instead of waiting
        // for all MobileAds mediation/adapter init callbacks to settle.
        runOnMainThread {
            preloadBannerAd(appContext)
        }

        initScope.launch {
            try {
                MobileAds.initialize(appContext) { initializationStatus ->
                    Log.d(TAG, "AdMob MobileAds initialized: ${initializationStatus.adapterStatusMap.keys}")
                    _isInitializedFlow.value = true
                    runOnMainThread {
                        preloadBannerAd(appContext)
                        loadInterstitial(appContext)
                        loadRewardedInterstitial(appContext)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize Google Mobile Ads SDK, continuing gracefully", t)
                _isInitializedFlow.value = false
            }
        }
    }

    fun onAppResumed(context: Context) {
        rememberActivityIfAvailable(context)
        val appContext = context.applicationContext ?: context
        if (!initStarted.get()) {
            initialize(appContext)
            return
        }
        runOnMainThread {
            if (isBannerLoaded) {
                try { sharedBannerAdView?.resume() } catch (_: Throwable) {}
            } else {
                preloadBannerAd(appContext)
            }
            val now = System.currentTimeMillis()
            if (interstitialAd == null && !isInterstitialLoading && interstitialRetryRunnable == null) {
                if (canAttemptRetryLoad(interstitialRetryCount, now, lastInterstitialFailureMs, isNetworkAvailable(appContext))) {
                    loadInterstitial(appContext)
                }
            }
            if (rewardedInterstitialAd == null && !isRewardedLoading && rewardedRetryRunnable == null) {
                if (canAttemptRetryLoad(rewardedRetryCount, now, lastRewardedFailureMs, isNetworkAvailable(appContext))) {
                    loadRewardedInterstitial(appContext)
                }
            }
        }
    }

    fun onTrimMemory(level: Int) {
        try {
            @Suppress("DEPRECATION")
            val isSevere = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
            if (!isSevere) return
            runOnMainThread {
                try {
                    interstitialRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                    rewardedRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                } catch (_: Throwable) {}
                interstitialRetryRunnable = null
                rewardedRetryRunnable = null
                try { sharedBannerAdView?.pause() } catch (_: Throwable) {}
                @Suppress("DEPRECATION")
                val isCritical = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                    level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                if (isCritical && !isShowingFullScreenAd) {
                    interstitialAd = null
                    _isInterstitialReadyFlow.value = false
                    rewardedInterstitialAd = null
                }
            }
        } catch (_: Throwable) {}
    }

    fun canAttemptRetryLoad(
        retryCount: Int,
        nowMs: Long,
        lastFailureMs: Long,
        hasNetwork: Boolean
    ): Boolean {
        if (!hasNetwork) return false
        if (retryCount >= MAX_LOAD_RETRIES &&
            lastFailureMs > 0L &&
            (nowMs - lastFailureMs) < RETRY_EXHAUSTED_COOLDOWN_MS
        ) {
            return false
        }
        return true
    }

    fun preloadAds(context: Context) {
        val appContext = context.applicationContext ?: context
        if (!initStarted.get()) {
            initialize(appContext)
            return
        }
        if (!_isInitializedFlow.value) return
        runOnMainThread {
            preloadBannerAd(appContext)
            loadInterstitial(appContext)
            loadRewardedInterstitial(appContext)
        }
    }

    /**
     * Timestamp-based 30-second anti-spam cooldown check for Interstitial displays.
     */
    fun canShowInterstitial(nowMs: Long = System.currentTimeMillis()): Boolean {
        return remainingInterstitialCooldownMs(nowMs) == 0L
    }

    fun remainingInterstitialCooldownMs(nowMs: Long = System.currentTimeMillis()): Long {
        val lastShown = lastInterstitialShownTimestampMs
        if (lastShown == 0L) return 0L
        val elapsed = nowMs - lastShown
        return if (elapsed >= INTERSTITIAL_COOLDOWN_MS) 0L else (INTERSTITIAL_COOLDOWN_MS - elapsed)
    }

    internal fun setLastInterstitialShownTimestampForTesting(timestampMs: Long) {
        lastInterstitialShownTimestampMs = timestampMs
    }

    internal fun resetForTesting() {
        try {
            interstitialRetryRunnable?.let { mainHandler.removeCallbacks(it) }
            rewardedRetryRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingRewardedTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        } catch (_: Throwable) {
            // Looper may not be prepared in plain JVM unit tests
        }
        interstitialRetryRunnable = null
        rewardedRetryRunnable = null
        pendingRewardedTimeoutRunnable = null
        currentActivityRef = null
        interstitialAd = null
        rewardedInterstitialAd = null
        isInterstitialLoading = false
        isRewardedLoading = false
        interstitialRetryCount = 0
        rewardedRetryCount = 0
        lastInterstitialFailureMs = 0L
        lastRewardedFailureMs = 0L
        isShowingFullScreenAd = false
        lastInterstitialShownTimestampMs = 0L
        try {
            sharedBannerAdView?.destroy()
        } catch (_: Throwable) {}
        sharedBannerAdView = null
        isBannerLoading = false
        isBannerLoaded = false
        bannerLoadRequested = false
        _isBannerViewCreatedFlow.value = false
        _bannerStateFlow.value = BannerAdState.LOADING
        pendingRewardedRequest = null
        initStarted.set(false)
        _isInitializedFlow.value = false
        _isInterstitialReadyFlow.value = false
        _isRewardedLoadingFlow.value = false
    }

    private fun scheduleInterstitialRetry(context: Context) {
        val currentAttempt = interstitialRetryCount
        if (currentAttempt >= MAX_LOAD_RETRIES) return
        val delayMs = retryDelayForAttempt(currentAttempt)
        interstitialRetryCount = currentAttempt + 1

        interstitialRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        val appContext = context.applicationContext ?: context
        val runnable = Runnable {
            interstitialRetryRunnable = null
            loadInterstitial(appContext)
        }
        interstitialRetryRunnable = runnable
        try {
            mainHandler.postDelayed(runnable, delayMs)
        } catch (_: Throwable) {}
    }

    private fun scheduleRewardedRetry(context: Context) {
        val currentAttempt = rewardedRetryCount
        if (currentAttempt >= MAX_LOAD_RETRIES) return
        val delayMs = retryDelayForAttempt(currentAttempt)
        rewardedRetryCount = currentAttempt + 1

        rewardedRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        val appContext = context.applicationContext ?: context
        val runnable = Runnable {
            rewardedRetryRunnable = null
            loadRewardedInterstitial(appContext)
        }
        rewardedRetryRunnable = runnable
        try {
            mainHandler.postDelayed(runnable, delayMs)
        } catch (_: Throwable) {}
    }

    fun loadInterstitial(context: Context, ignoreCooldown: Boolean = false) {
        val appContext = context.applicationContext ?: context
        if (!_isInitializedFlow.value) return
        runOnMainThread {
            if (interstitialAd != null || isInterstitialLoading) {
                return@runOnMainThread
            }
            if (!ignoreCooldown && interstitialRetryRunnable != null) {
                return@runOnMainThread
            }

            val now = System.currentTimeMillis()
            val hasNetwork = isNetworkAvailable(appContext)
            if (!hasNetwork) {
                return@runOnMainThread
            }
            if (!ignoreCooldown && !canAttemptRetryLoad(interstitialRetryCount, now, lastInterstitialFailureMs, true)) {
                return@runOnMainThread
            }
            if (ignoreCooldown) {
                interstitialRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                interstitialRetryRunnable = null
                interstitialRetryCount = 0
            } else if (interstitialRetryCount >= MAX_LOAD_RETRIES) {
                interstitialRetryCount = 0
            }

            isInterstitialLoading = true
            _isInterstitialReadyFlow.value = false

            try {
                val adRequest = AdRequest.Builder().build()
                InterstitialAd.load(
                    appContext,
                    INTERSTITIAL_AD_UNIT_ID,
                    adRequest,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(loadedAd: InterstitialAd) {
                            interstitialAd = loadedAd
                            isInterstitialLoading = false
                            interstitialRetryCount = 0
                            lastInterstitialFailureMs = 0L
                            _isInterstitialReadyFlow.value = true
                            Log.d(TAG, "AdMob Interstitial preloaded")
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            interstitialAd = null
                            isInterstitialLoading = false
                            lastInterstitialFailureMs = System.currentTimeMillis()
                            _isInterstitialReadyFlow.value = false
                            Log.w(TAG, "AdMob Interstitial failed to load: ${loadAdError.message}")
                            scheduleInterstitialRetry(appContext)
                        }
                    }
                )
            } catch (t: Throwable) {
                interstitialAd = null
                isInterstitialLoading = false
                lastInterstitialFailureMs = System.currentTimeMillis()
                _isInterstitialReadyFlow.value = false
                Log.e(TAG, "Exception loading AdMob Interstitial", t)
            }
        }
    }

    /**
     * Displays a preloaded AdMob Interstitial ONLY if 30 seconds have elapsed since the last
     * shown ad, an ad is ready, and the Activity is active. Always calls [onComplete] immediately
     * if not ready, on failure, or upon dismissal.
     */
    fun showOpenDocumentInterstitial(activity: Activity?, onComplete: () -> Unit) {
        var callbackInvoked = false
        fun completeOnce() {
            if (!callbackInvoked) {
                callbackInvoked = true
                onComplete()
            }
        }

        if (!isActivityValid(activity)) {
            completeOnce()
            return
        }
        val validActivity = activity!!
        rememberActivityIfAvailable(validActivity)

        try {
            val now = System.currentTimeMillis()
            if (!canShowInterstitial(now)) {
                if (interstitialAd == null) {
                    loadInterstitial(validActivity)
                }
                completeOnce()
                return
            }

            val ad = interstitialAd
            if (ad == null || isShowingFullScreenAd) {
                if (ad == null) {
                    loadInterstitial(validActivity, ignoreCooldown = true)
                }
                completeOnce()
                return
            }

            interstitialAd = null
            _isInterstitialReadyFlow.value = false
            isShowingFullScreenAd = true

            val appContext = validActivity.applicationContext ?: validActivity
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    lastInterstitialShownTimestampMs = System.currentTimeMillis()
                    Log.d(TAG, "AdMob Interstitial displayed")
                }

                override fun onAdDismissedFullScreenContent() {
                    ad.fullScreenContentCallback = null
                    isShowingFullScreenAd = false
                    lastInterstitialShownTimestampMs = System.currentTimeMillis()
                    interstitialRetryCount = 0
                    loadInterstitial(appContext)
                    completeOnce()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    ad.fullScreenContentCallback = null
                    isShowingFullScreenAd = false
                    Log.w(TAG, "AdMob Interstitial failed to show: ${adError.message}")
                    loadInterstitial(appContext)
                    completeOnce()
                }
            }

            ad.show(validActivity)
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            Log.e(TAG, "Error showing AdMob Interstitial", t)
            completeOnce()
        }
    }

    fun showBackPressInterstitial(activity: Activity?, onDismiss: () -> Unit) {
        showOpenDocumentInterstitial(activity, onDismiss)
    }

    fun showTaskCompletionInterstitial(activity: Activity?, onComplete: () -> Unit) {
        showOpenDocumentInterstitial(activity, onComplete)
    }

    /**
     * Displays a preloaded AdMob Interstitial when the user taps an option in the Tools menu,
     * respecting the 30-second cooldown and always invoking [onComplete] safely.
     */
    fun showToolOptionInterstitial(activity: Activity?, onComplete: () -> Unit) {
        showOpenDocumentInterstitial(activity, onComplete)
    }

    fun cancelPendingRewardedAd() {
        clearPendingRewardedTimeout()
        val pending = pendingRewardedRequest
        pendingRewardedRequest = null
        _isRewardedLoadingFlow.value = false
        pending?.onClosed?.invoke()
    }

    fun loadRewardedInterstitial(context: Context, ignoreCooldown: Boolean = false) {
        val appContext = context.applicationContext ?: context
        if (!_isInitializedFlow.value) return
        runOnMainThread {
            if (rewardedInterstitialAd != null || isRewardedLoading) return@runOnMainThread
            if (!ignoreCooldown && rewardedRetryRunnable != null) return@runOnMainThread

            val now = System.currentTimeMillis()
            val hasNetwork = isNetworkAvailable(appContext)
            if (!hasNetwork) {
                pendingRewardedRequest?.let { pending ->
                    pendingRewardedRequest = null
                    _isRewardedLoadingFlow.value = false
                    clearPendingRewardedTimeout()
                    pending.onClosed()
                }
                return@runOnMainThread
            }
            if (!ignoreCooldown && !canAttemptRetryLoad(rewardedRetryCount, now, lastRewardedFailureMs, true)) {
                return@runOnMainThread
            }
            if (rewardedRetryCount >= MAX_LOAD_RETRIES) {
                rewardedRetryCount = 0
            }

            isRewardedLoading = true

            try {
                val adRequest = AdRequest.Builder().build()
                RewardedInterstitialAd.load(
                    appContext,
                    REWARDED_INTERSTITIAL_AD_UNIT_ID,
                    adRequest,
                    object : RewardedInterstitialAdLoadCallback() {
                        override fun onAdLoaded(loadedAd: RewardedInterstitialAd) {
                            clearPendingRewardedTimeout()
                            rewardedInterstitialAd = loadedAd
                            isRewardedLoading = false
                            rewardedRetryCount = 0
                            lastRewardedFailureMs = 0L
                            Log.d(TAG, "AdMob Rewarded Interstitial preloaded")

                            val pending = pendingRewardedRequest
                            if (pending != null) {
                                pendingRewardedRequest = null
                                _isRewardedLoadingFlow.value = false
                                val pendingActivity = pending.activityRef.get()
                                if (isActivityValid(pendingActivity)) {
                                    showRewardedToolUnlock(
                                        activity = pendingActivity,
                                        onRewardEarned = pending.onRewardEarned,
                                        onClosed = pending.onClosed
                                    )
                                } else {
                                    pending.onClosed()
                                }
                            }
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            clearPendingRewardedTimeout()
                            rewardedInterstitialAd = null
                            isRewardedLoading = false
                            lastRewardedFailureMs = System.currentTimeMillis()
                            Log.w(TAG, "AdMob Rewarded Interstitial failed to load: ${loadAdError.message}")

                            val pending = pendingRewardedRequest
                            if (pending != null) {
                                pendingRewardedRequest = null
                                _isRewardedLoadingFlow.value = false
                                pending.onClosed()
                            }

                            scheduleRewardedRetry(appContext)
                        }
                    }
                )
            } catch (t: Throwable) {
                clearPendingRewardedTimeout()
                rewardedInterstitialAd = null
                isRewardedLoading = false
                lastRewardedFailureMs = System.currentTimeMillis()
                pendingRewardedRequest?.let { pending ->
                    pendingRewardedRequest = null
                    _isRewardedLoadingFlow.value = false
                    pending.onClosed()
                }
                Log.e(TAG, "Exception loading AdMob Rewarded Interstitial", t)
            }
        }
    }

    private fun clearPendingRewardedTimeout() {
        try {
            pendingRewardedTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        } catch (_: Throwable) {}
        pendingRewardedTimeoutRunnable = null
    }

    private fun schedulePendingRewardedTimeout() {
        clearPendingRewardedTimeout()
        val runnable = Runnable {
            pendingRewardedTimeoutRunnable = null
            val pending = pendingRewardedRequest
            if (pending != null) {
                pendingRewardedRequest = null
                _isRewardedLoadingFlow.value = false
                // Keep isRewardedLoading as-is until the in-flight SDK load callback settles
                pending.onClosed()
            }
        }
        pendingRewardedTimeoutRunnable = runnable
        try {
            mainHandler.postDelayed(runnable, PENDING_REWARDED_TIMEOUT_MS)
        } catch (_: Throwable) {}
    }

    fun isRewardedAdReady(): Boolean = rewardedInterstitialAd != null

    /**
     * Shows a preloaded Rewarded Interstitial Ad (`RewardedInterstitialAd`) for unlocking PDF tools.
     * Supports bounded on-demand loading when not yet cached and always calls [onClosed] gracefully
     * if the ad fails to load, times out, or is dismissed.
     */
    fun showRewardedToolUnlock(
        activity: Activity?,
        onRewardEarned: () -> Unit,
        onClosed: () -> Unit = {}
    ) {
        if (!isActivityValid(activity)) {
            onClosed()
            return
        }
        val validActivity = activity!!
        rememberActivityIfAvailable(validActivity)

        try {
            if (isShowingFullScreenAd) {
                onClosed()
                return
            }

            val ad = rewardedInterstitialAd
            if (ad == null) {
                pendingRewardedRequest = PendingRewardedUnlockRequest(
                    activityRef = WeakReference(validActivity),
                    onRewardEarned = onRewardEarned,
                    onClosed = onClosed
                )
                _isRewardedLoadingFlow.value = true
                rewardedRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                rewardedRetryRunnable = null
                schedulePendingRewardedTimeout()
                loadRewardedInterstitial(validActivity, ignoreCooldown = true)
                return
            }

            clearPendingRewardedTimeout()
            rewardedInterstitialAd = null
            pendingRewardedRequest = null
            _isRewardedLoadingFlow.value = false
            isShowingFullScreenAd = true

            var closedInvoked = false
            fun closeOnce() {
                if (!closedInvoked) {
                    closedInvoked = true
                    onClosed()
                }
            }

            val appContext = validActivity.applicationContext ?: validActivity
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    Log.d(TAG, "AdMob Rewarded Interstitial displayed")
                }

                override fun onAdDismissedFullScreenContent() {
                    ad.fullScreenContentCallback = null
                    isShowingFullScreenAd = false
                    rewardedRetryCount = 0
                    loadRewardedInterstitial(appContext)
                    closeOnce()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    ad.fullScreenContentCallback = null
                    isShowingFullScreenAd = false
                    Log.w(TAG, "AdMob Rewarded Interstitial failed to show: ${adError.message}")
                    loadRewardedInterstitial(appContext)
                    closeOnce()
                }
            }

            ad.show(validActivity) { rewardItem ->
                Log.d(
                    TAG,
                    "AdMob Rewarded Interstitial reward earned: ${rewardItem.amount} ${rewardItem.type}"
                )
                onRewardEarned()
            }
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            _isRewardedLoadingFlow.value = false
            pendingRewardedRequest = null
            Log.e(TAG, "Error showing AdMob Rewarded Interstitial", t)
            onClosed()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
