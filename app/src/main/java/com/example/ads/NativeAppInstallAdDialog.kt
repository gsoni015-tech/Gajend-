package com.example.ads

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RatingBar
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AdBadgeAmber
import com.example.ui.theme.AdBadgeAmberContainer
import com.example.ui.theme.BrandPrimary
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Policy-compliant Google AdMob Native App Install Ad modal shown before launching
 * Tools menu options. Always provides an immediate Close / Continue button and binds
 * every asset inside a real [NativeAdView] so clicks and AdChoices work natively.
 */
@Composable
fun NativeAppInstallAdDialog(
    nativeAd: NativeAd,
    continueLabel: String = "Continue to Tool",
    onContinue: () -> Unit
) {
    DisposableEffect(nativeAd) {
        onDispose {
            try {
                nativeAd.destroy()
            } catch (_: Throwable) {
                // Safe cleanup
            }
        }
    }

    Dialog(
        onDismissRequest = onContinue,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .testTag("app_install_ad_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header strip with clear AD attribution and instant Close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sponsored App",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onContinue,
                        modifier = Modifier.testTag("app_install_ad_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close ad and continue",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Native AdView bound via AdMob SDK
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    factory = { ctx ->
                        val density = ctx.resources.displayMetrics.density
                        fun dp(v: Int): Int = (v * density).toInt()

                        val adView = NativeAdView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        }

                        val root = LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                            setPadding(0, dp(4), 0, dp(8))
                        }

                        // App icon + Headline + Rating/Store row
                        val headerRow = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        }

                        val iconView = ImageView(ctx).apply {
                            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                                marginEnd = dp(12)
                            }
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }

                        val titleCol = LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                0,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f
                            )
                        }

                        val headlineView = TextView(ctx).apply {
                            textSize = 15.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(0xFF0F172A.toInt())
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }

                        val metaRow = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                topMargin = dp(2)
                            }
                        }

                        val ratingBar = RatingBar(ctx, null, android.R.attr.ratingBarStyleSmall).apply {
                            setIsIndicator(true)
                            numStars = 5
                            stepSize = 0.5f
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                marginEnd = dp(8)
                            }
                        }

                        val storeView = TextView(ctx).apply {
                            textSize = 12f
                            setTextColor(0xFF64748B.toInt())
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }

                        metaRow.addView(ratingBar)
                        metaRow.addView(storeView)
                        titleCol.addView(headlineView)
                        titleCol.addView(metaRow)
                        headerRow.addView(iconView)
                        headerRow.addView(titleCol)

                        val bodyView = TextView(ctx).apply {
                            textSize = 13f
                            setTextColor(0xFF334155.toInt())
                            maxLines = 3
                            ellipsize = TextUtils.TruncateAt.END
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                topMargin = dp(10)
                            }
                        }

                        val mediaView = MediaView(ctx).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                dp(164)
                            ).apply {
                                topMargin = dp(10)
                            }
                        }

                        val ctaButton = Button(ctx).apply {
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                            isAllCaps = true
                            setTextColor(0xFFFFFFFF.toInt())
                            background = GradientDrawable().apply {
                                cornerRadius = dp(10).toFloat()
                                setColor(0xFF1D4ED8.toInt())
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                dp(48)
                            ).apply {
                                topMargin = dp(12)
                            }
                        }

                        root.addView(headerRow)
                        root.addView(bodyView)
                        root.addView(mediaView)
                        root.addView(ctaButton)
                        adView.addView(root)

                        adView.iconView = iconView
                        adView.headlineView = headlineView
                        adView.starRatingView = ratingBar
                        adView.storeView = storeView
                        adView.bodyView = bodyView
                        adView.mediaView = mediaView
                        adView.callToActionView = ctaButton

                        // Populate assets
                        headlineView.text = nativeAd.headline.orEmpty()
                        if (nativeAd.icon?.drawable != null) {
                            iconView.setImageDrawable(nativeAd.icon?.drawable)
                            iconView.visibility = View.VISIBLE
                        } else {
                            iconView.visibility = View.GONE
                        }

                        val stars = nativeAd.starRating
                        if (stars != null && stars > 0.0) {
                            ratingBar.rating = stars.toFloat()
                            ratingBar.visibility = View.VISIBLE
                        } else {
                            ratingBar.visibility = View.GONE
                        }

                        val storeOrAdv = listOfNotNull(nativeAd.store, nativeAd.advertiser)
                            .firstOrNull { it.isNotBlank() }
                        if (!storeOrAdv.isNullOrBlank()) {
                            storeView.text = storeOrAdv
                            storeView.visibility = View.VISIBLE
                        } else {
                            storeView.visibility = View.GONE
                        }

                        if (!nativeAd.body.isNullOrBlank()) {
                            bodyView.text = nativeAd.body
                            bodyView.visibility = View.VISIBLE
                        } else {
                            bodyView.visibility = View.GONE
                        }

                        val mc = nativeAd.mediaContent
                        if (mc != null && (mc.hasVideoContent() || mc.aspectRatio > 0f)) {
                            mediaView.mediaContent = mc
                            mediaView.visibility = View.VISIBLE
                        } else {
                            mediaView.visibility = View.GONE
                        }

                        if (!nativeAd.callToAction.isNullOrBlank()) {
                            ctaButton.text = nativeAd.callToAction
                            ctaButton.visibility = View.VISIBLE
                        } else {
                            ctaButton.visibility = View.GONE
                        }

                        adView.setNativeAd(nativeAd)
                        adView
                    }
                )

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onContinue,
                        modifier = Modifier.testTag("app_install_ad_continue_button")
                    ) {
                        Text(
                            text = continueLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandPrimary
                        )
                    }
                }
            }
        }
    }
}
