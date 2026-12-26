package com.spasinnya.data.service.purchase

import com.apple.itunes.storekit.model.Environment
import com.apple.itunes.storekit.verification.SignedDataVerifier
import com.apple.itunes.storekit.verification.VerificationException
import com.apple.itunes.storekit.verification.VerificationStatus
import com.spasinnya.domain.exception.PurchaseError
import com.spasinnya.domain.exception.PurchaseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SignedAppleTransactionDecoder(bundleId: String, rootCertificate: File) : AppleTransactionDecoder {
    private val verifier = rootCertificate.inputStream().use { root ->
        SignedDataVerifier(setOf(root), bundleId, null, Environment.SANDBOX, true)
    }

    override suspend fun verifyAndDecode(signedTransaction: String): AppleTransaction = withContext(Dispatchers.IO) {
        val transaction = try {
            verifier.verifyAndDecodeTransaction(signedTransaction)
        } catch (failure: VerificationException) {
            throw PurchaseException(when (failure.status) {
                VerificationStatus.RETRYABLE_VERIFICATION_FAILURE -> PurchaseError.VERIFICATION_UNAVAILABLE
                VerificationStatus.INVALID_APP_IDENTIFIER -> PurchaseError.WRONG_APPLICATION
                VerificationStatus.INVALID_ENVIRONMENT -> PurchaseError.UNSUPPORTED_ENVIRONMENT
                else -> PurchaseError.INVALID_PROOF
            })
        }
        AppleTransaction(
            transactionId = transaction.transactionId.orEmpty(),
            productId = transaction.productId.orEmpty(),
            bundleId = transaction.bundleId.orEmpty(),
            purchaseDate = transaction.purchaseDate ?: 0,
            environment = transaction.rawEnvironment.orEmpty(),
            type = transaction.rawType.orEmpty(),
            revocationDate = transaction.revocationDate,
            ownershipType = transaction.rawInAppOwnershipType.orEmpty(),
            appAccountToken = transaction.appAccountToken?.toString(),
        )
    }
}
