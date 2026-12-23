package ir.rakhsh.dl.billing

import android.content.Context
import androidx.activity.result.ActivityResultRegistry
import ir.cafebazaar.poolakey.Connection
import ir.cafebazaar.poolakey.ConnectionState
import ir.cafebazaar.poolakey.Payment
import ir.cafebazaar.poolakey.config.PaymentConfiguration
import ir.cafebazaar.poolakey.config.SecurityCheck
import ir.cafebazaar.poolakey.entity.PurchaseInfo
import ir.cafebazaar.poolakey.entity.PurchaseState
import ir.cafebazaar.poolakey.request.PurchaseRequest
import ir.rakhsh.dl.BuildConfig
import ir.rakhsh.dl.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Subscription plans sold through Cafe Bazaar; SKUs come from BuildConfig. */
enum class PremiumPlan(val sku: String) {
    MONTHLY(BuildConfig.SUB_SKU_MONTHLY),
    YEARLY(BuildConfig.SUB_SKU_YEARLY),
}

/** What the Plus screen should tell the user after a billing round-trip. */
enum class PremiumNotice {
    ACTIVATED,
    RESTORED,
    NOT_ACTIVE,
    CANCELED,
    FAILED,
    UNAVAILABLE,
}

data class PremiumState(
    val active: Boolean = false,
    val productId: String = "",
    val checking: Boolean = false,
    val purchasing: Boolean = false,
    val notice: PremiumNotice? = null,
    /** Live prices from the Bazaar billing service, keyed by SKU. */
    val prices: Map<String, String> = emptyMap(),
)

/**
 * Wraps Poolakey so the rest of the app only sees a small state flow.
 *
 * Entitlement is cached in [SettingsRepository] so offline launches keep working; every
 * visit to the Plus screen (and the user's "check again" button) refreshes it from Bazaar.
 */
class SubscriptionManager(
    context: Context,
    private val settings: SettingsRepository,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(PremiumState())
    val state: StateFlow<PremiumState> = _state.asStateFlow()

    private var payment: Payment? = null
    private var connection: Connection? = null

    private val planSkus: Set<String> get() = PremiumPlan.entries.map { it.sku }.toSet()

    /** Puts the cached entitlement into the flow before Bazaar is contacted. */
    fun seed(active: Boolean, productId: String) {
        _state.update { it.copy(active = active, productId = productId) }
    }

    /** Re-reads the subscription list from Cafe Bazaar. */
    fun refresh(announce: Boolean = false) {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, notice = null) }
        withConnection(
            onReady = {
                val pay = payment
                if (pay != null) {
                    pay.getSubscribedProducts {
                        querySucceed { list -> applySubscriptions(list, announce) }
                        queryFailed {
                            _state.update {
                                it.copy(
                                    checking = false,
                                    purchasing = false,
                                    notice = if (announce) PremiumNotice.UNAVAILABLE else null,
                                )
                            }
                        }
                    }
                    pay.getSubscriptionSkuDetails(PremiumPlan.entries.map { it.sku }) {
                        getSkuDetailsSucceed { list ->
                            _state.update { current ->
                                current.copy(prices = list.associate { detail -> detail.sku to detail.price })
                            }
                        }
                        getSkuDetailsFailed { }
                    }
                }
            },
            onFailed = {
                _state.update {
                    it.copy(
                        checking = false,
                        purchasing = false,
                        notice = if (announce) PremiumNotice.UNAVAILABLE else null,
                    )
                }
            },
        )
    }

    /** Opens Bazaar's checkout sheet for [plan]; must run on the main thread. */
    fun purchase(registry: ActivityResultRegistry, plan: PremiumPlan) {
        if (_state.value.purchasing) return
        _state.update { it.copy(purchasing = true, notice = null) }
        withConnection(
            onReady = {
                val pay = payment
                if (pay != null) {
                    pay.subscribeProduct(
                        registry,
                        PurchaseRequest(productId = plan.sku, payload = "rakhsh-plus"),
                    ) {
                        purchaseFlowBegan { }
                        purchaseSucceed { info ->
                            onPurchaseResult(info)
                        }
                        purchaseCanceled {
                            _state.update { it.copy(purchasing = false, notice = PremiumNotice.CANCELED) }
                        }
                        purchaseFailed {
                            _state.update { it.copy(purchasing = false, notice = PremiumNotice.FAILED) }
                        }
                        failedToBeginFlow {
                            _state.update { it.copy(purchasing = false, notice = PremiumNotice.UNAVAILABLE) }
                        }
                    }
                }
            },
            onFailed = {
                _state.update {
                    it.copy(
                        checking = false,
                        purchasing = false,
                        notice = PremiumNotice.UNAVAILABLE,
                    )
                }
            },
        )
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun onPurchaseResult(info: PurchaseInfo) {
        if (info.purchaseState != PurchaseState.PURCHASED) {
            _state.update { it.copy(purchasing = false, notice = PremiumNotice.FAILED) }
            return
        }
        persist(active = true, productId = info.productId)
        _state.update {
            it.copy(
                active = true,
                productId = info.productId,
                purchasing = false,
                notice = PremiumNotice.ACTIVATED,
            )
        }
    }

    private fun applySubscriptions(list: List<PurchaseInfo>, announce: Boolean) {
        val purchased = list.filter { it.purchaseState == PurchaseState.PURCHASED }
        val activeInfo = purchased.firstOrNull { it.productId in planSkus } ?: purchased.firstOrNull()
        val active = activeInfo != null
        val productId = activeInfo?.productId.orEmpty()
        persist(active, productId)
        _state.update {
            it.copy(
                active = active,
                productId = productId,
                checking = false,
                purchasing = false,
                notice = when {
                    announce && active -> PremiumNotice.RESTORED
                    announce && !active -> PremiumNotice.NOT_ACTIVE
                    else -> null
                },
            )
        }
    }

    private fun persist(active: Boolean, productId: String) {
        val checkedAt = System.currentTimeMillis()
        scope.launch {
            runCatching { settings.setSubscription(active, productId, checkedAt) }
        }
    }

    private fun withConnection(onReady: () -> Unit, onFailed: () -> Unit) {
        val existing = connection
        if (existing?.getState() == ConnectionState.Connected) {
            onReady()
            return
        }
        runCatching { existing?.disconnect() }
        val pay = payment ?: buildPayment().also { payment = it }
        connection = runCatching {
            pay.connect {
                connectionSucceed { onReady() }
                connectionFailed {
                    connection = null
                    onFailed()
                }
                disconnected { connection = null }
            }
        }.getOrNull()
        if (connection == null) onFailed()
    }

    private fun buildPayment(): Payment {
        val key = BuildConfig.BAZAAR_RSA_KEY.trim()
        val securityCheck = if (key.isNotEmpty()) {
            SecurityCheck.Enable(key)
        } else {
            // Before the Bazaar panel key is configured, local signature verification is off.
            // Server-side verification (and the panel key) should be set up for release.
            SecurityCheck.Disable
        }
        return Payment(
            appContext,
            PaymentConfiguration(
                localSecurityCheck = securityCheck,
                shouldSupportSubscription = true,
            ),
        )
    }
}
