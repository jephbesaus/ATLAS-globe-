package com.atlasglobe.app.ads

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Identifiants publicitaires. Les valeurs ci-dessous sont les identifiants de TEST de Google (ils affichent de fausses publicités et ne rapportent rien).
 * Quand ton compte AdMob est prêt : remplace REWARDED_UNIT ici, et l'identifiant d'application dans AndroidManifest.xml (balise APPLICATION_ID).
 */
object AdsConfig {
    const val REWARDED_UNIT = "ca-app-pub-3940256099942544/5224354917"
}

/** Vidéo avec récompense, affichée seulement quand le client la demande (écran « Essai gratuit »). */
object RewardAds {
    private var started = false
    /** Dernière raison d'échec (code AdMob) : affichée au client pour comprendre pourquoi aucune vidéo n'arrive. */
    @Volatile var lastError = ""
    fun init(ctx: Context) {
        if (started) return
        started = true
        runCatching { MobileAds.initialize(ctx.applicationContext) }
    }

    /** Charge puis montre une vidéo. cb(true) seulement si le client est allé jusqu'au bout. */
    fun show(act: Activity, cb: (Boolean) -> Unit) {
        init(act)
        RewardedAd.load(act, AdsConfig.REWARDED_UNIT, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdFailedToLoad(error: LoadAdError) { lastError = "code " + error.code + " : " + error.message; cb(false) }
            override fun onAdLoaded(ad: RewardedAd) {
                var earned = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() { cb(earned) }
                    override fun onAdFailedToShowFullScreenContent(error: AdError) { lastError = "affichage : " + error.message; cb(false) }
                }
                ad.show(act) { earned = true }
            }
        })
    }
}
