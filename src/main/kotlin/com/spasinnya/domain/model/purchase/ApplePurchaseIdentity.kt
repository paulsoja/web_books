package com.spasinnya.domain.model.purchase

import java.util.UUID

object ApplePurchaseIdentity {
    fun accountToken(userId: Long): String =
        UUID.nameUUIDFromBytes("com.books.spasinnya:apple-purchase:$userId".toByteArray(Charsets.UTF_8)).toString()
}
