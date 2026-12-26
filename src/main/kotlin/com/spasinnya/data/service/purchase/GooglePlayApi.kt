package com.spasinnya.data.service.purchase

import com.spasinnya.domain.exception.PurchaseError
import com.spasinnya.domain.exception.PurchaseException
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GoogleProductPurchase(
    val productLineItem: List<GoogleProductLineItem> = emptyList(),
    val purchaseStateContext: GooglePurchaseState = GooglePurchaseState(),
    val testPurchaseContext: kotlinx.serialization.json.JsonObject? = null,
    val orderId: String? = null,
    val obfuscatedExternalAccountId: String? = null,
    val purchaseCompletionTime: String? = null,
    val acknowledgementState: String = ""
)

@Serializable
data class GooglePurchaseState(val purchaseState: String = "")

@Serializable
data class GoogleProductLineItem(val productId: String = "", val productOfferDetails: GoogleOfferDetails? = null)

@Serializable
data class GoogleOfferDetails(
    val quantity: Int = 0,
    val refundableQuantity: Int = 0,
    val consumptionState: String = "",
    val rentOfferDetails: kotlinx.serialization.json.JsonObject? = null,
    val preorderOfferDetails: kotlinx.serialization.json.JsonObject? = null
)

@Serializable
data class VoidedPage(
    val voidedPurchases: List<VoidedItem> = emptyList(),
    val tokenPagination: PageTokens? = null,
)
@Serializable data class VoidedItem(val purchaseToken: String)
@Serializable data class PageTokens(val nextPageToken: String? = null)

interface GooglePlayApi {
    suspend fun voidedPage(page: String?): VoidedPage
    suspend fun getPurchase(token: String): GoogleProductPurchase
    suspend fun acknowledge(productId: String, token: String)
}

/** The Play API destination is fixed independently of the purchase proof. */
class GooglePlayHttpApi(
    private val client: HttpClient,
    private val packageName: String,
    private val accessToken: suspend () -> String
) : GooglePlayApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val base = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${packageName.encodeURLPathPart()}"

    override suspend fun voidedPage(page: String?): VoidedPage = googleRequest {
        val response = client.get("$base/purchases/voidedpurchases") {
            bearerAuth(accessToken())
            if (page != null) parameter("pageSelection.token", page)
        }
        checkStatus(response.status)
        json.decodeFromString<VoidedPage>(response.bodyAsText())
    }

    override suspend fun getPurchase(token: String): GoogleProductPurchase = googleRequest {
        val response = client.get("$base/purchases/productsv2/tokens/${token.encodeURLPathPart()}") {
            bearerAuth(accessToken())
        }
        checkStatus(response.status)
        json.decodeFromString<GoogleProductPurchase>(response.bodyAsText())
    }

    override suspend fun acknowledge(productId: String, token: String): Unit = googleRequest {
        val response = client.post("$base/purchases/products/${productId.encodeURLPathPart()}/tokens/${token.encodeURLPathPart()}:acknowledge") {
            bearerAuth(accessToken())
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        checkStatus(response.status)
    }

    private fun checkStatus(status: HttpStatusCode) {
        when (status.value) {
            in 200..299 -> Unit
            400, 404, 410 -> throw PurchaseException(PurchaseError.INVALID_PROOF)
            else -> throw PurchaseException(PurchaseError.VERIFICATION_UNAVAILABLE)
        }
    }
}

// Do not propagate HTTP exceptions: their messages can contain the purchase token in the URL.
internal suspend fun <T> googleRequest(block: suspend () -> T): T = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (expected: PurchaseException) {
    throw expected
} catch (_: Exception) {
    throw PurchaseException(PurchaseError.VERIFICATION_UNAVAILABLE)
}
