package com.kreativekoala.sketchly.ui.paywall

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
    LaunchedEffect(Unit) { com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.PAYWALL_OPENED) }
    LaunchedEffect(premium) { if (premium) onDismiss() }
    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            billing.clearMessage()
        }
    }

    val products = paywallProducts(
        yearly = loaded.firstOrNull { it.productId == ProductIds.YEARLY }?.toPaywallProduct(PaywallProduct.Period.YEARLY),
        monthly = loaded.firstOrNull { it.productId == ProductIds.MONTHLY }?.toPaywallProduct(PaywallProduct.Period.MONTHLY),
    )
    // No plan from Play yet: never show a made-up price (the old USD fallback was wrong outside the US). "Loading plans…"
    // and a Buy button that asks Play again and shows the usual "couldn't load this plan" message.
    if (products.isEmpty()) {
        LoadingPlans(
            onBuy = { context.findActivity()?.let { billing.purchase(it, ProductIds.YEARLY) } },
            onDismiss = onDismiss,
        )
        return
    }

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

/** Only plans Play actually returned, yearly first. Empty while none are loaded: there is no hard-coded fallback price. */
internal fun paywallProducts(yearly: PaywallProduct?, monthly: PaywallProduct?): List<PaywallProduct> = listOfNotNull(yearly, monthly)

const val LOADING_PLANS_TEXT = "Loading plans…"

@Composable
private fun LoadingPlans(onBuy: () -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Close")
        }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Sketchly Premium", style = MaterialTheme.typography.headlineSmall)
            CircularProgressIndicator()
            Text(LOADING_PLANS_TEXT, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onBuy) { Text("Buy") }
        }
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
