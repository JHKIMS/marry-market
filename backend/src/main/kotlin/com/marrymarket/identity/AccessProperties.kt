package com.marrymarket.identity

import org.springframework.boot.context.properties.ConfigurationProperties
import java.util.UUID

@ConfigurationProperties("marry.access")
class AccessProperties(val accounts: List<Account> = emptyList()) {
    init {
        require(accounts.map { it.id }.toSet().size == accounts.size) { "Access account IDs must be unique." }
        require(accounts.map { it.tokenSha256 }.toSet().size == accounts.size) { "Access token digests must be unique." }
    }

    class Account(val id: UUID, val role: Role, val tokenSha256: String) {
        init {
            require(tokenSha256.matches(Regex("[0-9a-f]{64}"))) {
                "Access token digests must be lowercase SHA-256 hex."
            }
        }
    }

    enum class Role { CUSTOMER, ADMIN }
}
