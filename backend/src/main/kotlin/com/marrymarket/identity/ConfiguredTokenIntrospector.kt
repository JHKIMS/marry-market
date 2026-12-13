package com.marrymarket.identity

import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector
import java.security.MessageDigest
import java.util.HexFormat

internal class ConfiguredTokenIntrospector(properties: AccessProperties) : OpaqueTokenIntrospector {
    private val accounts = properties.accounts.map { HexFormat.of().parseHex(it.tokenSha256) to it }

    override fun introspect(token: String): DefaultOAuth2AuthenticatedPrincipal {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        val account = accounts
            .firstOrNull { (expected, _) -> MessageDigest.isEqual(expected, digest) }
            ?.second ?: throw BadOpaqueTokenException("Invalid bearer token.")
        val id = account.id.toString()
        return DefaultOAuth2AuthenticatedPrincipal(
            id,
            mapOf("sub" to id),
            listOf(SimpleGrantedAuthority("ROLE_${account.role.name}")),
        )
    }
}
