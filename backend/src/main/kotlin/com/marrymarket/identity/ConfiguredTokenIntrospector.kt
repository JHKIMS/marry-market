package com.marrymarket.identity

import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

internal class ConfiguredTokenIntrospector(
    properties: AccessProperties,
    private val sessions: CustomerSessionIntrospector?,
) : OpaqueTokenIntrospector {
    private val accounts = properties.accounts.map { HexFormat.of().parseHex(it.tokenSha256) to it }
    private val sessionToken = Regex("[0-9a-f]{64}")

    override fun introspect(token: String): DefaultOAuth2AuthenticatedPrincipal {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        val account = accounts
            .firstOrNull { (expected, _) -> MessageDigest.isEqual(expected, digest) }
            ?.second
        if (account != null) return accessPrincipal(account.id, account.role)
        if (sessionToken.matches(token)) sessions?.find(token)?.let { return it }
        throw BadOpaqueTokenException("Invalid bearer token.")
    }
}

internal fun tokenDigest(token: String): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))

internal fun accessPrincipal(customerId: UUID, role: AccessProperties.Role): DefaultOAuth2AuthenticatedPrincipal {
    val id = customerId.toString()
    return DefaultOAuth2AuthenticatedPrincipal(id, mapOf("sub" to id), listOf(SimpleGrantedAuthority("ROLE_${role.name}")))
}
