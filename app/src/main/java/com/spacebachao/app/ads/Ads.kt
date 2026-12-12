package com.spacebachao.app.ads

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.spacebachao.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ads on the free plan only (Pro never starts this):
 * - a banner at the bottom of Home and of the "Compressing" screen
 * - one full-screen ad when a batch has finished (a natural break, never when a button is tapped)
 * - a rewarded ad the user chooses to watch for more free space
 *
 * Ad unit IDs come from gradle.properties; test builds always use Google's test ads.
 */
object Ads {
    private val main = Handler(Looper.getMainLooper())
    private val started = AtomicBoolean(false)
    private val sdkStarted = AtomicBoolean(false)

    private val _ready = MutableStateFlow(false)
    /** SDK started and the user's consent (EU/UK only) allows ads. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private var interstitial: InterstitialAd? = null
    private var loadedAt = 0L
    private var loading = false
    private var lastShownAt = 0L

    /** At most one full-screen ad per minute; a loaded ad is replaced after 50 minutes (they expire at 60). */
    private const val GAP_MS = 60_000L
    private const val MAX_AGE_MS = 50 * 60_000L

    /** Free plan: ask for consent where the law needs it (EU/UK), then start the SDK. */
    fun start(activity: Activity) {
        if (!started.compareAndSet(false, true)) return
        val consent = UserMessagingPlatform.getConsentInformation(activity)
        runCatching {
            consent.requestConsentInfoUpdate(
                activity,
                ConsentRequestParameters.Builder().build(),
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                        if (consent.canRequestAds()) startSdk(activity.applicationContext)
                    }
                },
                { if (consent.canRequestAds()) startSdk(activity.applicationContext) },
            )
        }
        // Consent given in an earlier session: no need to wait
        if (consent.canRequestAds()) startSdk(activity.applicationContext)
    }

    private fun startSdk(app: Context) {
        if (!sdkStarted.compareAndSet(false, true)) return
        Thread {
            runCatching {
                MobileAds.initialize(app) {
                    main.post {
                        _ready.value = true
                        preload(app)
                        preloadRewarded(app)
                    }
                }
            }
        }.start()
    }

    /** Loads the full-screen ad ahead of time so it never pops up late. */
    fun preload(context: Context) {
        main.post {
            if (!_ready.value || loading) return@post
            val age = SystemClock.elapsedRealtime() - loadedAt
            if (interstitial != null && age < MAX_AGE_MS) return@post
            interstitial = null
            loading = true
            runCatching {
                InterstitialAd.load(
                    context.applicationContext,
                    BuildConfig.ADMOB_INTERSTITIAL_ID,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            interstitial = ad
                            loadedAt = SystemClock.elapsedRealtime()
                            loading = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            interstitial = null
                            loading = false
                        }
                    },
                )
            }.onFailure { loading = false }
        }
    }

    /** After a free batch has finished. [onDone] runs when the ad is closed, or right away if there is none. */
    fun showAfterBatch(activity: Activity, onDone: () -> Unit) {
        val ad = interstitial
        val now = SystemClock.elapsedRealtime()
        val fresh = ad != null && now - loadedAt < MAX_AGE_MS
        if (!_ready.value || !fresh || now - lastShownAt < GAP_MS) {
            onDone()
            preload(activity)
            return
        }
        interstitial = null
        ad!!.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                lastShownAt = SystemClock.elapsedRealtime()
                onDone()
                preload(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                onDone()
                preload(activity.applicationContext)
            }
        }
        runCatching { ad.show(activity) }.onFailure { onDone() }
    }

    // ---------- Rewarded ad ("Watch a short ad, get 1 GB free") ----------

    private var rewarded: RewardedAd? = null
    private var rewardedLoadedAt = 0L
    private var rewardedLoading = false
    private val _rewardedReady = MutableStateFlow(false)
    /** A rewarded ad is loaded and can be shown. */
    val rewardedReady: StateFlow<Boolean> = _rewardedReady.asStateFlow()

    fun preloadRewarded(context: Context) {
        main.post {
            if (!_ready.value || rewardedLoading) return@post
            val age = SystemClock.elapsedRealtime() - rewardedLoadedAt
            if (rewarded != null && age < MAX_AGE_MS) return@post
            rewarded = null
            _rewardedReady.value = false
            rewardedLoading = true
            runCatching {
                RewardedAd.load(
                    context.applicationContext,
                    BuildConfig.ADMOB_REWARDED_ID,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            rewarded = ad
                            rewardedLoadedAt = SystemClock.elapsedRealtime()
                            rewardedLoading = false
                            _rewardedReady.value = true
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            rewarded = null
                            rewardedLoading = false
                            _rewardedReady.value = false
                        }
                    },
                )
            }.onFailure { rewardedLoading = false }
        }
    }

    /**
     * Shows the rewarded ad. [onReward] runs only if it was watched to the end. Returns false when no ad is
     * ready (one is requested for next time).
     */
    fun showRewarded(activity: Activity, onReward: () -> Unit): Boolean {
        val ad = rewarded
        val fresh = ad != null && SystemClock.elapsedRealtime() - rewardedLoadedAt < MAX_AGE_MS
        if (!_ready.value || !fresh) {
            preloadRewarded(activity)
            return false
        }
        rewarded = null
        _rewardedReady.value = false
        ad!!.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = preloadRewarded(activity.applicationContext)
            override fun onAdFailedToShowFullScreenContent(error: AdError) = preloadRewarded(activity.applicationContext)
        }
        return runCatching { ad.show(activity) { onReward() }; true }.getOrDefault(false)
    }
}
