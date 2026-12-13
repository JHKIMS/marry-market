package com.marrymarket.common.idempotency

import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.common.web.ApiFieldError
import org.springframework.http.HttpStatus
import java.security.MessageDigest
import java.util.HexFormat

object Idempotency {
    private val keyFormat = Regex("[A-Za-z0-9._-]{1,128}")

    fun validateKey(key: String) {
        if (!keyFormat.matches(key)) {
            val field = ApiFieldError("Idempotency-Key", "Use 1 to 128 letters, digits, dots, underscores, or hyphens.")
            throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST, listOf(field)))
        }
    }

    fun fingerprint(productId: Long, quantity: Int, total: Long, optionIds: List<Long?>, slotId: Long? = null): String {
        val options = optionIds.sortedWith(nullsLast()).joinToString(",")
        val selection = "$productId|$quantity|$total|$options"
        val canonical = if (slotId == null) selection else "$selection|$slotId"
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8)))
    }

    fun requireSameRequest(original: String, current: String, operation: String) {
        if (original != current) {
            throw ApiException(
                HttpStatus.CONFLICT,
                ApiError("IDEMPOTENCY_CONFLICT", "This key was already used with different $operation details."),
            )
        }
    }
}
