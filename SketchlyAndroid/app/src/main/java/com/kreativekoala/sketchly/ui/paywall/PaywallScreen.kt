package com.kreativekoala.sketchly.ui.paywall

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.android.billingclient.api.ProductDetails
import com.kreativekoala.paywallkit.models.PaywallFeature
import com.kreativekoala.paywallkit.models.PaywallProduct
import com.kreativekoala.paywallkit.models.PaywallTheme
import com.kreativekoala.paywallkit.view.PaywallView
import com.kreativekoala.sketchly.billing.BillingManager
import com.kreativekoala.sketchly.billing.FeedbackAllowance
import com.kreativekoala.sketchly.billing.ProductIds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PaywallViewModel @Inject constructor(val billing: BillingManager) : ViewModel()

/**
 * Sketchly Premium paywall (shared PaywallKit UI, Google Play Billing).
 * Shown only from the daily feedback limit or the gallery's Premium button,
 * never before first use. Monthly and yearly plans; no weekly plan.
 */
@Composable
fun PaywallScreen(
    placement: String,
    onDismiss: () -> Unit,
    viewModel: PaywallViewModel = hiltViewModel(),
) {
    val billing = viewModel.billing
    val context = LocalContext.current
    val loaded by billing.products.collectAsState()
    val premium by billing.isPremium.collectAsState()
    val message by billing.message.collectAsState()
    val attemptsEnded by billing.attemptsEnded.collectAsState()

    // Plans may have failed to load at app start; ask Play again when the paywall opens.
    LaunchedEffect(Unit) { billing.refreshProducts() }
    LaunchedEffect(premium) { if (premium) onDismiss() }
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            billing.clearMessage()
        }
    }

    val products = listOf(
        loaded.firstOrNull { it.productId == ProductIds.YEARLY }?.toPaywallProduct(PaywallProduct.Period.YEARLY)
            ?: PaywallProduct(ProductIds.YEARLY, "$24.99", 24.99, "USD", null, PaywallProduct.Period.YEARLY),
        loaded.firstOrNull { it.productId == ProductIds.MONTHLY }?.toPaywallProduct(PaywallProduct.Period.MONTHLY)
            ?: PaywallProduct(ProductIds.MONTHLY, "$3.99", 3.99, "USD", null, PaywallProduct.Period.MONTHLY),
    )

    // Re-key after a failed or cancelled attempt so PaywallKit's buy button stops spinning.
    key(attemptsEnded) {
        PaywallView(
            appId = "sketchly",
            placement = placement,
            appName = "Sketchly",
            features = listOf(
                PaywallFeature("✏️", "Feedback on every drawing", "No daily limit (free: ${FeedbackAllowance.FREE_DRAWINGS_PER_DAY} drawings a day)"),
                PaywallFeature("📊", "Four scores each time", "Proportions, shading, line weight and composition"),
                PaywallFeature("🔒", "Stays on your phone", "Feedback runs on-device; drawings are never uploaded"),
                PaywallFeature("🎨", "Drawing stays free", "Canvas, saving and gallery are free for everyone"),
            ),
            products = products,
            theme = PaywallTheme(accent = Color(0xFFFF7A00), accent2 = Color(0xFFEC4899)),
            showWinback = false,
            isDismissible = true,
            onPurchase = { id -> context.findActivity()?.let { billing.purchase(it, id) } },
            onRestore = { billing.restore() },
            onRedeemCode = null,
            onDismiss = onDismiss,
        )
    }
}

private fun ProductDetails.toPaywallProduct(period: PaywallProduct.Period): PaywallProduct? {
    val offer = subscriptionOfferDetails?.firstOrNull() ?: return null
    val phases = offer.pricingPhases.pricingPhaseList
    val base = phases.lastOrNull() ?: return null
    val trialDays = phases.firstOrNull { it.priceAmountMicros == 0L }?.billingPeriod?.let(::isoPeriodDays)
    return PaywallProduct(
        id = productId,
        localizedPrice = base.formattedPrice,
        price = base.priceAmountMicros / 1_000_000.0,
        currencyCode = base.priceCurrencyCode,
        trialDays = trialDays,
        period = period,
    )
}

private fun isoPeriodDays(p: String): Int? = runCatching { java.time.Period.parse(p).let { it.days + it.months * 30 + it.years * 365 } }.getOrNull()

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
