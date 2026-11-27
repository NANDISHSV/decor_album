package com.nandi.srctenthouse.ads

import android.app.Activity
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

object InterstitialAdManager {
    private const val SHARE_PREFS = "interstitial_ad_prefs"
    private const val SHARE_COUNT_KEY = "shares_since_interstitial"
    private const val SHARES_PER_AD = 3

    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false
    private var adsAllowed = false

    fun setAdsAllowed(allowed: Boolean) {
        adsAllowed = allowed
        if (!allowed) {
            interstitialAd = null
            isLoading = false
        }
    }

    fun preload(activity: Activity) {
        if (!adsAllowed || interstitialAd != null || isLoading) return
        isLoading = true
        InterstitialAd.load(
            activity,
            AdIds.INTERSTITIAL_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad.takeIf { adsAllowed }
                    isLoading = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    isLoading = false
                }
            }
        )
    }

    fun showIfAvailable(activity: Activity, onDismissed: () -> Unit) {
        if (!adsAllowed) {
            onDismissed()
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preload(activity) // wasn't ready this time — make sure it's loading for next time
            onDismissed()
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                preload(activity)
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                interstitialAd = null
                preload(activity)
                onDismissed()
            }
        }
        ad.show(activity)
    }

    /** Show an interstitial after every few shares, once the user returns from the share UI. */
    fun onShareReturned(activity: Activity) {
        val preferences = activity.applicationContext.getSharedPreferences(SHARE_PREFS, Activity.MODE_PRIVATE)
        val nextCount = preferences.getInt(SHARE_COUNT_KEY, 0) + 1
        if (nextCount >= SHARES_PER_AD) {
            preferences.edit().putInt(SHARE_COUNT_KEY, 0).apply()
            showIfAvailable(activity) {}
        } else {
            preferences.edit().putInt(SHARE_COUNT_KEY, nextCount).apply()
        }
    }
}
