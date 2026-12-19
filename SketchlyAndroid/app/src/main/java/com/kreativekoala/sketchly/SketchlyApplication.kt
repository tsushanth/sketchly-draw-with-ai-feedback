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
    }
}
