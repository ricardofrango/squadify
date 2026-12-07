package com.sportssoftw.squadcall.coach.presentation.billing

import com.sportssoftw.squadcall.model.StoreProduct

/**
 * Billing where the app can't buy a plan (iOS, the browser): plans are asked for instead ("Request plan"), so
 * no prices and no purchases. The App Store's subscriptions come in their own change (REQUIREMENTS, payments).
 */
internal object NoStoreBilling : StoreBilling {
    override val available = false
    override suspend fun prices(products: List<StoreProduct>): Map<StoreProduct, String> = emptyMap()
    override suspend fun owned(): List<OwnedPurchase> = emptyList()
    override suspend fun purchase(product: StoreProduct, accountId: String, current: OwnedPurchase?, replacement: Replacement) = PurchaseOutcome.Failed
}
