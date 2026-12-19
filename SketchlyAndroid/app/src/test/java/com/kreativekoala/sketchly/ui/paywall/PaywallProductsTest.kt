package com.kreativekoala.sketchly.ui.paywall

import com.kreativekoala.paywallkit.models.PaywallProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The paywall never shows a made-up price: only plans Play returned, or "Loading plans…". */
class PaywallProductsTest {
    private val yearly = PaywallProduct("sketchly_premium_yearly", "24,99 €", 24.99, "EUR", null, PaywallProduct.Period.YEARLY)
    private val monthly = PaywallProduct("sketchly_premium_monthly", "3,99 €", 3.99, "EUR", null, PaywallProduct.Period.MONTHLY)

    @Test fun nothingLoadedMeansNoProducts() {
        assertTrue(paywallProducts(null, null).isEmpty())
    }

    @Test fun onlyLoadedPlansYearlyFirst() {
        assertEquals(listOf(yearly, monthly), paywallProducts(yearly, monthly))
        assertEquals(listOf(monthly), paywallProducts(null, monthly))
        assertEquals(listOf(yearly), paywallProducts(yearly, null))
    }

    @Test fun noHardCodedUsdFallbackInThePaywall() {
        val src = File("src/main/java/com/kreativekoala/sketchly/ui/paywall/PaywallScreen.kt").readText()
        assertFalse(src.contains("\"USD\""))
        assertFalse(Regex("\"\\$[0-9]").containsMatchIn(src))
        assertTrue(src.contains("LoadingPlans("))
        assertEquals("Loading plans…", LOADING_PLANS_TEXT)
    }
}
