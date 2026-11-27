package com.nandi.srctenthouse.ads

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

private fun Int.dpPx(context: android.content.Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

@Composable
fun rememberNativeAdState(adKey: String): NativeAdState {
    val context = LocalContext.current
    val state = remember(context, adKey) { NativeAdState() }

    DisposableEffect(context, adKey) {
        var active = true
        val startedAt = SystemClock.elapsedRealtime()
        val loader = AdLoader.Builder(context, AdIds.NATIVE_AD_UNIT_ID)
            .forNativeAd { loadedAd ->
                if (active) {
                    state.ad?.destroy()
                    state.ad = loadedAd
                    state.failed = false
                    Log.d("DecorNative", "Loaded in ${SystemClock.elapsedRealtime() - startedAt}ms")
                } else loadedAd.destroy()
            }
            .withNativeAdOptions(com.google.android.gms.ads.nativead.NativeAdOptions.Builder().build())
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    Log.w("DecorNative", "Load failed after ${SystemClock.elapsedRealtime() - startedAt}ms: domain=${error.domain}, code=${error.code}, message=${error.message}")
                    if (active) state.failed = true
                }
            })
            .build()
        loader.loadAd(AdRequest.Builder().build())
        onDispose {
            active = false
            state.ad?.destroy()
            state.ad = null
        }
    }
    return state
}

class NativeAdState {
    var ad by mutableStateOf<NativeAd?>(null)
        internal set
    var failed by mutableStateOf(false)
        internal set
}

@Composable
fun NativeAdvancedAdCard(state: NativeAdState?, modifier: Modifier = Modifier) {
    if (state?.failed != true) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(184.dp)
                .clip(RoundedCornerShape(18.dp))
                .padding(horizontal = 1.dp)
        ) {
            state?.ad?.let { ad ->
                key(ad) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { createNativeAdView(it).also { view -> bindNativeAd(view, ad) } },
                        onRelease = { it.destroy() }
                    )
                }
            } ?: Box(
                modifier = Modifier.fillMaxSize().background(com.nandi.srctenthouse.ui.theme.CardPlaceholderSurface),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.height(18.dp), color = Color(0xFFD4A24E), strokeWidth = 2.dp)
            }
        }
    }
}

private fun createNativeAdView(context: android.content.Context): NativeAdView {
    val root = NativeAdView(context)
    root.background = GradientDrawable().apply {
        setColor(AndroidColor.rgb(34, 33, 43))
        cornerRadius = 18.dpPx(context).toFloat()
        setStroke(1.dpPx(context), AndroidColor.argb(55, 201, 183, 156))
    }
    root.setPadding(10.dpPx(context), 10.dpPx(context), 10.dpPx(context), 10.dpPx(context))

    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val media = MediaView(context).apply {
        minimumWidth = 140.dpPx(context)
        minimumHeight = 140.dpPx(context)
        layoutParams = LinearLayout.LayoutParams(140.dpPx(context), 140.dpPx(context))
    }
    row.addView(media)

    val details = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(12.dpPx(context), 0, 4.dpPx(context), 0)
    }
    fun label(sizeSp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        maxLines = if (bold) 2 else 3
    }
    val attribution = label(10f, AndroidColor.rgb(212, 162, 78), true).apply {
        text = "AD"
        background = GradientDrawable().apply {
            setColor(AndroidColor.argb(45, 212, 162, 78))
            cornerRadius = 5.dpPx(context).toFloat()
        }
        setPadding(6.dpPx(context), 2.dpPx(context), 6.dpPx(context), 2.dpPx(context))
    }
    val headline = label(14f, AndroidColor.rgb(245, 239, 230), true)
    val advertiser = label(11f, AndroidColor.rgb(201, 183, 156))
    val body = label(11f, AndroidColor.rgb(230, 223, 213))
    val cta = label(12f, AndroidColor.rgb(20, 20, 31), true).apply {
        background = GradientDrawable().apply {
            setColor(AndroidColor.rgb(212, 162, 78))
            cornerRadius = 8.dpPx(context).toFloat()
        }
        setPadding(10.dpPx(context), 6.dpPx(context), 10.dpPx(context), 6.dpPx(context))
    }
    details.addView(attribution)
    details.addView(headline, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = 5.dpPx(context)
    })
    details.addView(advertiser, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = 2.dpPx(context)
    })
    details.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
        topMargin = 3.dpPx(context)
    })
    details.addView(cta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = 3.dpPx(context)
    })
    row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    root.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

    val adChoices = AdChoicesView(context)
    root.setAdChoicesView(adChoices)
    root.addView(adChoices, FrameLayout.LayoutParams(28.dpPx(context), 20.dpPx(context), Gravity.TOP or Gravity.END))
    root.mediaView = media
    root.headlineView = headline
    root.advertiserView = advertiser
    root.bodyView = body
    root.callToActionView = cta
    return root
}

private fun bindNativeAd(view: NativeAdView, ad: NativeAd) {
    view.mediaView?.mediaContent = ad.mediaContent
    (view.headlineView as? TextView)?.text = ad.headline
    (view.advertiserView as? TextView)?.text = ad.advertiser
    (view.bodyView as? TextView)?.apply {
        text = ad.body
        visibility = if (ad.body.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
    }
    (view.callToActionView as? TextView)?.apply {
        text = ad.callToAction
        visibility = if (ad.callToAction.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
    }
    view.setNativeAd(ad)
}
