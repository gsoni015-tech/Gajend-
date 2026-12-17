package com.example.ads

import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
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

/**
 * Policy-compliant anchored AdMob Banner container backed by a single shared [AdMobManager] AdView:
 * - Waits passively on the background preload instead of hammering AdMob with rapid retries
 * - Reuses the already-filled AdView across all screens so impressions are preserved without extra requests
 * - Reserved height slot prevents layout shift and accidental clicks
 */
@Composable
fun AdMobBannerView(
    modifier: Modifier = Modifier,
    applyNavigationBarsPadding: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSdkInitialized by AdMobManager.isInitializedFlow.collectAsState()
    val bannerState by AdMobManager.bannerStateFlow.collectAsState()

    LaunchedEffect(isSdkInitialized) {
        if (isSdkInitialized) {
            AdMobManager.preloadBannerAd(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> AdMobManager.onBannerScreenResumed(context)
                Lifecycle.Event.ON_PAUSE -> AdMobManager.onBannerScreenPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
                                    text = if (bannerState == BannerAdState.LOADING) {
                                        "Sponsored • Waiting for ad..."
                                    } else {
                                        "Narayani PDF Reader • Ad Space"
                                    },
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                            }
                        },
                        update = { host ->
                            val sharedAdView = AdMobManager.acquireSharedBannerAdView()
                            if (sharedAdView != null && sharedAdView.parent !== host) {
                                host.removeAllViews()
                                (sharedAdView.parent as? ViewGroup)?.removeView(sharedAdView)
                                host.addView(
                                    sharedAdView,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT,
                                        Gravity.CENTER
                                    )
                                )
                            }
                        },
                        onRelease = { host ->
                            host.removeAllViews()
                        }
                    )
                }
            }
            HorizontalDivider(color = BrandPrimary.copy(alpha = 0.16f), thickness = 1.dp)
        }
    }
}
