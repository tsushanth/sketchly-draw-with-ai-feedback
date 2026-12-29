package com.kreativekoala.sketchly.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.kreativekoala.paywallkit.manager.PaywallManager
import com.kreativekoala.paywallkit.manager.PurchaseOutcome
import com.kreativekoala.paywallkit.manager.PurchaseTap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

object ProductIds {
    const val MONTHLY = "sketchly.premium.monthly"
    const val YEARLY = "sketchly.premium.yearly"
    val all = listOf(MONTHLY, YEARLY)

    /** True while any Sketchly plan is missing from what Play returned, so the plans must be queried again. */
    fun needsQuery(loadedIds: Collection<String>): Boolean = !loadedIds.containsAll(all)
}

/**
 * Google Play Billing for Sketchly Premium (monthly / yearly subscription).
 * Premium state is cached in SharedPreferences so it survives offline launches,
 * and refreshed from Play on every connection.
 */
@Singleton
class BillingManager @Inject constructor(
    @ApplicationContext private val context: Context,
) : PurchasesUpdatedListener {

    private val prefs = context.getSharedPreferences("sketchly_billing", Context.MODE_PRIVATE)

    private val _isPremium = MutableStateFlow(prefs.getBoolean(KEY_PREMIUM, false))
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _products = MutableStateFlow<List<ProductDetails>>(emptyList())
    val products: StateFlow<List<ProductDetails>> = _products.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** One-line status for the paywall (purchase failed, nothing to restore, ...). */
    val message: StateFlow<String?> = _message.asStateFlow()

    private var pendingTap: PurchaseTap? = null

    private val _attemptsEnded = MutableStateFlow(0)
    /**
     * Counts purchase attempts that ended without a sale (cancelled, failed, plan not loaded).
     * PaywallKit keeps its buy button spinning after a tap, so the paywall is re-keyed on this.
     */
    val attemptsEnded: StateFlow<Int> = _attemptsEnded.asStateFlow()

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private var connecting = false

    fun start() = connect()

    private fun connect(onReady: (() -> Unit)? = null) {
        if (client.isReady) { onReady?.invoke(); return }
        if (connecting) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProducts()
                    refreshPurchases()
                    onReady?.invoke()
                }
            }

            override fun onBillingServiceDisconnected() {
                connecting = false
            }
        })
    }

    private fun queryProducts() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(ProductIds.all.map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            })
            .build()
        client.queryProductDetailsAsync(params) { result, details ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) _products.value = details.productDetailsList
        }
    }

    /**
     * Queries the plans again if any is missing. The first query runs once at app start; if it came back
     * empty (offline, Play not ready, app not yet published) nothing else retried it, because connect()
     * returns early once the client is ready.
     */
    fun refreshProducts() {
        if (!ProductIds.needsQuery(_products.value.map { it.productId })) return
        if (client.isReady) queryProducts() else connect() // a new connection queries on setup
    }

    fun product(id: String): ProductDetails? = _products.value.firstOrNull { it.productId == id }

    fun clearMessage() { _message.value = null }

    fun purchase(activity: Activity, productId: String) {
        val tap = PaywallManager.lastPurchaseTap?.takeIf { it.productId == productId }
        val details = product(productId)
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken
        if (details == null || offerToken == null) {
            com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.Steps.PURCHASE_FAIL_NETWORK)
            tap?.let { PaywallManager.reportPurchaseResult(it, PurchaseOutcome.NotLoaded) }
            _message.value = "Google Play couldn't load this plan. Check your connection and try again."
            _attemptsEnded.value++
            refreshProducts()
            return
        }
        pendingTap = tap
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .setOfferToken(offerToken)
                    .build()
            ))
            .build()
        val launch = client.launchBillingFlow(activity, flow)
        if (launch.responseCode != BillingClient.BillingResponseCode.OK) {
            com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.purchaseStep(launch.responseCode))
            // No purchase sheet opened: say so instead of leaving the Buy tap unanswered.
            pendingTap = null
            _message.value = PURCHASE_COULDNT_START
            _attemptsEnded.value++
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        // Id-free outcome counter (response-code bucket only, no order or product ids).
        com.kreativekoala.sketchly.feedback.FeatureEvents.step(com.kreativekoala.sketchly.feedback.FeatureEvents.purchaseStep(result.responseCode, purchases.orEmpty().any { it.purchaseState == Purchase.PurchaseState.PURCHASED }))
        val tap = pendingTap
        pendingTap = null
        val outcome = when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val list = purchases.orEmpty()
                handlePurchases(list, fromQuery = false)
                if (list.any { it.purchaseState == Purchase.PurchaseState.PENDING }) {
                    _message.value = PURCHASE_PENDING
                    PurchaseOutcome.Pending
                } else PurchaseOutcome.Success
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseOutcome.Cancelled
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                refreshPurchases()
                PurchaseOutcome.AlreadyOwned
            }
            else -> {
                _message.value = "Purchase didn't go through (code ${result.responseCode})."
                PurchaseOutcome.Error(result.responseCode, responseName(result.responseCode))
            }
        }
        tap?.let { PaywallManager.reportPurchaseResult(it, outcome) }
        if (outcome !is PurchaseOutcome.Success) _attemptsEnded.value++
    }

    /** Restore: re-reads active subscriptions from Play. */
    fun restore() {
        connect {
            refreshPurchases { found ->
                _message.value = if (found) "Premium restored." else "No active Sketchly subscription found on this Google account."
            }
        }
    }

    private fun refreshPurchases(onDone: ((Boolean) -> Unit)? = null) {
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(purchases, fromQuery = true)
                onDone?.invoke(_isPremium.value)
            }
        }
    }

    private fun handlePurchases(purchases: List<Purchase>, fromQuery: Boolean) {
        val active = purchases.filter {
            it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any { id -> id in ProductIds.all }
        }
        active.filterNot { it.isAcknowledged }.forEach { p ->
            client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
            ) { }
        }
        // A query returns every active subscription, so it can also turn Premium off.
        if (fromQuery || active.isNotEmpty()) setPremium(active.isNotEmpty())
    }

    private fun setPremium(value: Boolean) {
        _isPremium.value = value
        prefs.edit().putBoolean(KEY_PREMIUM, value).apply()
    }

    private fun responseName(code: Int): String? = when (code) {
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> "SERVICE_UNAVAILABLE"
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> "BILLING_UNAVAILABLE"
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> "ITEM_UNAVAILABLE"
        BillingClient.BillingResponseCode.DEVELOPER_ERROR -> "DEVELOPER_ERROR"
        BillingClient.BillingResponseCode.ERROR -> "ERROR"
        BillingClient.BillingResponseCode.NETWORK_ERROR -> "NETWORK_ERROR"
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> "SERVICE_DISCONNECTED"
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> "FEATURE_NOT_SUPPORTED"
        else -> null
    }

    private companion object {
        const val KEY_PREMIUM = "is_premium"
    }
}

/** Shown when Play's purchase sheet could not open (launchBillingFlow returned an error). */
internal const val PURCHASE_COULDNT_START = "Couldn't open Google Play's purchase screen. Check your connection and try again."
/** Shown when Play accepted the order but the payment is still pending. */
internal const val PURCHASE_PENDING = "Your payment is pending. Premium turns on as soon as Google Play confirms it."
