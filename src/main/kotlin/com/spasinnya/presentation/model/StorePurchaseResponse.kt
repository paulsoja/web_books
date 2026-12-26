package com.spasinnya.presentation.model

import kotlinx.serialization.Serializable

@Serializable
data class IosPurchaseAccountResponse(val appAccountToken: String, val billingEnabled: Boolean)

@Serializable
data class IosPurchaseRequest(val signedTransaction: String)

@Serializable
data class AndroidPurchaseRequest(val purchaseToken: String)

@Serializable
data class AndroidPurchaseAccountResponse(val obfuscatedAccountId: String, val billingEnabled: Boolean)

@Serializable
data class StorePurchaseResponse(val productId: Long, val granted: Boolean)

@Serializable
data class EntitlementsResponse(val products: List<Long>)
