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
        ExperimentManager.init(this)
        PaywallManager.hostReportsPurchaseResult = true
        billing.start()
        com.kreativekoala.whatsnew.WhatsNew.init(this)
        // "Enjoying Sketchly?" (RatingKit-Android :enjoy): EmailSink, nothing is sent unless the person emails it. See EnjoyPrompt.
        // Play review card after feedback on drawings (ReviewAsk). Never gated by the Enjoying question.
        ReviewAsk.init(this)
        com.kreativekoala.enjoy.Enjoy.init(this, com.kreativekoala.enjoy.Enjoy.Config(appName = EnjoyPrompt.APP_NAME, sink = com.kreativekoala.enjoy.EmailSink(EnjoyPrompt.SUPPORT_EMAIL), replyEmail = "support@kreativekoala.llc"))
    }
}
