package com.example.ads

import android.util.Log
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.AdBadgeAmber
import com.example.ui.theme.AdBadgeAmberContainer
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WhiteMixSurface
import com.example.ui.theme.WhiteMixSurfaceVariant
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import kotlinx.coroutines.delay

enum class BannerAdState {
    LOADING,
    LOADED,
    RETRYING,
    FAILED
}

/**
 * Policy-compliant anchored AdMob Banner container with:
 * - Standard 320x50 [AdSize.BANNER] inside Compose [AndroidView]
 * - Reserved height slot to prevent layout shift and accidental clicks
 * - Bounded failure retry and lifecycle-aware pause/resume/destroy handling
 */
@Composable
fun AdMobBannerView(
    modifier: Modifier = Modifier,
    applyNavigationBarsPadding: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSdkInitialized by AdMobManager.isInitializedFlow.collectAsState()

    var adViewRef by remember { mutableStateOf<AdView?>(null) }
    var bannerState by remember { mutableStateOf(BannerAdState.LOADING) }
    var retryCount by remember { mutableIntStateOf(0) }
    var lastFailureTimestampMs by remember { mutableStateOf(0L) }

    LaunchedEffect(bannerState, retryCount, isSdkInitialized) {
        if (isSdkInitialized &&
            bannerState == BannerAdState.RETRYING &&
            retryCount in 1..AdMobManager.MAX_LOAD_RETRIES
        ) {
            val delayMs = AdMobManager.retryDelayForAttempt(retryCount - 1)
            delay(delayMs)
            val currentAdView = adViewRef
            if (currentAdView != null && bannerState == BannerAdState.RETRYING) {
                bannerState = BannerAdState.LOADING
                try {
                    currentAdView.loadAd(AdRequest.Builder().build())
                } catch (t: Throwable) {
                    bannerState = BannerAdState.FAILED
                    Log.e("AdMobBannerView", "AdMob banner retry error", t)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    try { adViewRef?.resume() } catch (_: Throwable) {}
                    val now = System.currentTimeMillis()
                    if (bannerState == BannerAdState.FAILED &&
                        (now - lastFailureTimestampMs) >= AdMobManager.INTERSTITIAL_COOLDOWN_MS
                    ) {
                        retryCount = 0
                        bannerState = BannerAdState.LOADING
                        try {
                            adViewRef?.loadAd(AdRequest.Builder().build())
                        } catch (_: Throwable) {
                            lastFailureTimestampMs = System.currentTimeMillis()
                            bannerState = BannerAdState.FAILED
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    try { adViewRef?.pause() } catch (_: Throwable) {}
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                adViewRef?.destroy()
                adViewRef = null
            } catch (_: Throwable) {}
        }
    }

    val containerModifier = if (applyNavigationBarsPadding) {
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    } else {
        modifier.fillMaxWidth()
    }

    Surface(
        color = if (bannerState == BannerAdState.LOADED) WhiteMixSurfaceVariant else Color(0xFFE8EFFC),
        modifier = containerModifier.testTag("banner_ad_container")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = BrandPrimary.copy(alpha = 0.22f), thickness = 1.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .defaultMinSize(minHeight = 50.dp)
                    .height(52.dp),
                contentAlignment = Alignment.Center
            ) {
                if (bannerState != BannerAdState.LOADED) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(enabled = bannerState == BannerAdState.FAILED) {
                                    retryCount = 0
                                    bannerState = BannerAdState.LOADING
                                    try {
                                        AdMobManager.initialize(context)
                                        adViewRef?.loadAd(AdRequest.Builder().build())
                                    } catch (_: Throwable) {}
                                }
                                .testTag("banner_ad_placeholder"),
                            shape = RoundedCornerShape(8.dp),
                            color = WhiteMixSurface,
                            border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.3f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = AdBadgeAmberContainer,
                                    border = BorderStroke(0.8.dp, AdBadgeAmber.copy(alpha = 0.7f))
                                ) {
                                    Text(
                                        text = "AD",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AdBadgeAmber,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when (bannerState) {
                                        BannerAdState.RETRYING -> "Ad Space • Retrying ($retryCount/${AdMobManager.MAX_LOAD_RETRIES})..."
                                        BannerAdState.FAILED -> "Ad Space • Unavailable • Tap to retry"
                                        else -> "Ad Space • Loading..."
                                    },
                                    fontSize = 12.sp,
                                    color = if (bannerState == BannerAdState.FAILED) BrandPrimary else TextSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isSdkInitialized) {
                    AndroidView(
                        modifier = Modifier.defaultMinSize(minHeight = 50.dp),
                        factory = { ctx ->
                            AdView(ctx).apply {
                                setAdSize(AdSize.BANNER)
                                adUnitId = AdMobManager.BANNER_AD_UNIT_ID
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                                adListener = object : AdListener() {
                                    override fun onAdLoaded() {
                                        bannerState = BannerAdState.LOADED
                                        retryCount = 0
                                        lastFailureTimestampMs = 0L
                                        Log.d("AdMobBannerView", "AdMob banner loaded")
                                    }

                                    override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                                        Log.w("AdMobBannerView", "AdMob banner failed to load: ${loadAdError.message}")
                                        lastFailureTimestampMs = System.currentTimeMillis()
                                        if (retryCount < AdMobManager.MAX_LOAD_RETRIES) {
                                            retryCount += 1
                                            bannerState = BannerAdState.RETRYING
                                        } else {
                                            bannerState = BannerAdState.FAILED
                                        }
                                    }
                                }
                                adViewRef = this
                                try {
                                    loadAd(AdRequest.Builder().build())
                                } catch (t: Throwable) {
                                    lastFailureTimestampMs = System.currentTimeMillis()
                                    bannerState = BannerAdState.FAILED
                                    Log.e("AdMobBannerView", "Failed to start banner ad load", t)
                                }
                            }
                        }
                    )
                }
            }
            HorizontalDivider(color = BrandPrimary.copy(alpha = 0.16f), thickness = 1.dp)
        }
    }
}
