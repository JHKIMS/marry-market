package com.marrymarket.identity

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class CustomerSessionIntrospector(private val jdbc: NamedParameterJdbcTemplate) {
    fun find(token: String): DefaultOAuth2AuthenticatedPrincipal? {
        val id = jdbc.query(
            """
            SELECT customer_id FROM customer_session
            WHERE token_sha256 = :hash AND expires_at > clock_timestamp()
            """.trimIndent(),
            mapOf("hash" to tokenDigest(token)),
        ) { row, _ -> row.getObject("customer_id", UUID::class.java) }.singleOrNull()

        return id?.let { accessPrincipal(it, AccessProperties.Role.CUSTOMER) }
    }
}
