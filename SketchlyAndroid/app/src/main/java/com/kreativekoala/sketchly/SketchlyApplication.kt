package com.kreativekoala.sketchly

import android.app.Application
import com.kreativekoala.paywallkit.manager.ExperimentManager
import com.kreativekoala.paywallkit.manager.PaywallManager
import com.kreativekoala.sketchly.billing.BillingManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SketchlyApplication : Application() {
    @Inject lateinit var billing: BillingManager

    override fun onCreate() {
        super.onCreate()
        // Device facts on every UserSignalKit answer and counter (robot filtering, owner 2026-12-25). Evaluated on the sender's thread.
        com.kreativekoala.usersignal.WireExtras.supplier = { com.kreativekoala.ratingkit.DeviceTags.fields(this) }
        ExperimentManager.init(this)
        PaywallManager.hostReportsPurchaseResult = true
        billing.start()
        // Daily sketch idea: re-arm the alarm if it is on (idempotent, no-op when off).
        com.kreativekoala.sketchly.notify.DailySketch.schedule(this)
        // WhatsNew's card plus Play's in-app update prompt at a calm moment (RatingKit-Android :update; flag
        // kreativekoala.llc/app-flags/<applicationId>.json, missing = off). InAppUpdate starts WhatsNew itself.
        // Events as id-free daily feature counters (FeatureEvents.Steps.UPDATE; names only).
        com.kreativekoala.update.InAppUpdate.init(
            this,
            com.kreativekoala.update.InAppUpdate.Config(
                analytics = { name, _ -> com.kreativekoala.sketchly.feedback.FeatureEvents.step(name) },
            ),
        )
        // "Enjoying Sketchly?" (RatingKit-Android :enjoy): answers and No reasons (never typed text) to /api/feedback, the email step as before (feedback/ReasonsSink.kt).
        // Play review card after feedback on drawings (ReviewAsk). Never gated by the Enjoying question.
        // Review card and "Enjoying?" events as id-free daily counters (app_lifecycle.prompt_counters, family pulse).
        com.kreativekoala.sketchly.feedback.RatingCounters.init(this)
        // First open and first core action (AI feedback shown on a drawing) as two once-per-install, id-free counters (Activation.kt, dashboard row 26).
        com.kreativekoala.sketchly.feedback.Activation.start(this)
        // Feature use as id-free daily counters step.<name> (FeatureEvents.kt, owner Yes 2026-12-26).
        com.kreativekoala.sketchly.feedback.FeatureEvents.init(this)
        ReviewAsk.init(this)
        com.kreativekoala.enjoy.Enjoy.init(this, com.kreativekoala.enjoy.Enjoy.Config(appName = EnjoyPrompt.APP_NAME, sink = com.kreativekoala.sketchly.feedback.ReasonsSink(EnjoyPrompt.SUPPORT_EMAIL) { com.kreativekoala.enjoy.SessionTrail.snapshot() }, replyEmail = "support@kreativekoala.llc"))
        // What the person just did (save, AI feedback, reopening a drawing: outcome, short error code, wait) rides on every Yes / No,
        // so a No without reasons still says what happened (feedback/Trail.kt). Ids, codes and timings only.
        com.kreativekoala.enjoy.SessionTrail.init(this)
        com.kreativekoala.enjoy.Enjoy.setContextProvider { com.kreativekoala.enjoy.SessionTrail.snapshot() }
        // Fix notices (RatingKit-Android :notices): "we're fixing a problem you ran into" / "it's fixed", from the fix harness via the
        // failure-reporter Worker. Inert until the Worker serves notices. No ids: this app has no lifecycle install id and no user_ref.
        com.kreativekoala.notices.Notices.init(this, com.kreativekoala.notices.Notices.Config(
            appId = "sketchly",
            analytics = { name, _ -> com.kreativekoala.sketchly.feedback.FeatureEvents.step(name) },
        ))
    }
}
