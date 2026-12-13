package com.marrymarket.identity

import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CustomerAccess {
    fun customerId(authentication: Authentication): UUID {
        if (!authentication.isAuthenticated || authentication.authorities.none { it.authority == "ROLE_CUSTOMER" }) {
            throw AccessDeniedException("Customer role required.")
        }
        return UUID.fromString(authentication.name)
    }

    fun requireOwner(authentication: Authentication, ownerId: UUID) {
        if (customerId(authentication) != ownerId) {
            throw AccessDeniedException("Resource belongs to another customer.")
        }
    }
}
