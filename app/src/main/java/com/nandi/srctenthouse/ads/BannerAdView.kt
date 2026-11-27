package com.nandi.srctenthouse.ads

import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.nandi.srctenthouse.BuildConfig
import kotlinx.coroutines.delay

@Composable
fun BannerAdView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current
    val orientation = LocalConfiguration.current.orientation
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(1)
        val adSize = remember(context, widthDp, orientation) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        }
        // Recreate only for a size/context change, not when navigating between screens.
        key(context, adSize) {
            var failureCount by remember { mutableIntStateOf(0) }
            var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
            val adView = remember {
                AdView(context).apply {
                    setAdSize(adSize)
                    adUnitId = AdIds.BANNER_AD_UNIT_ID
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            failureCount = 0
                            Log.d("DecorBanner", "Banner loaded")
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            Log.w("DecorBanner", "Load failed: domain=${error.domain}, code=${error.code}, message=${error.message}")
                            if (BuildConfig.DEBUG) Log.d("DecorBanner", "Response: ${error.responseInfo}")
                            // Invalid requests require a configuration fix, not repeated requests.
                            failureCount = if (error.domain == MobileAds.ERROR_DOMAIN &&
                                error.code == AdRequest.ERROR_CODE_INVALID_REQUEST) 0
                                else (failureCount + 1).coerceAtMost(5)
                        }
                    }
                }
            }

            DisposableEffect(adView, lifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> { resumed = true; adView.resume() }
                        Lifecycle.Event.ON_PAUSE -> { resumed = false; adView.pause() }
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                if (!resumed) adView.pause()
                onDispose {
                    lifecycle.removeObserver(observer)
                    adView.destroy()
                }
            }

            var requested by remember { mutableStateOf(false) }
            LaunchedEffect(adView, resumed, failureCount) {
                if (!resumed) return@LaunchedEffect
                if (!requested) {
                    requested = true
                    adView.loadAd(AdRequest.Builder().build())
                } else if (failureCount > 0) {
                    // Retry failures only; successful banners use AdMob's configured refresh.
                    // Also allows recovery if automatic refresh is disabled in AdMob.
                    while (true) {
                        delay((60_000L * (1L shl (failureCount - 1))).coerceAtMost(300_000L))
                        if (!adView.isLoading) adView.loadAd(AdRequest.Builder().build())
                    }
                }
            }

            AndroidView(
                factory = { adView },
                modifier = Modifier.fillMaxWidth().height(
                    (adSize.getHeightInPixels(context) / density.density).dp
                )
            )
        }
    }
}
