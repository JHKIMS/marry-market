package com.marrymarket.identity

import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import org.springframework.context.annotation.Profile
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.security.SecureRandom
import java.util.HexFormat
import java.util.UUID

@Profile("local-test")
@RestController
internal class TestCustomerLogin {
    private val encoder = BCryptPasswordEncoder()
    private val random = SecureRandom()
    private val hex = HexFormat.of()
    private val customers = mapOf(
        "customer01" to Customer("bde85cc2-a01b-4034-9a7c-49853d0dde33", "\$2y\$10\$TAz.NtUbCEVp7IlnyrPYx..TpCiVhdt5XzA6IEWcKuzcN35MzhduC"),
        "customer02" to Customer("4baa27bc-e8ab-4038-aeb6-ca80df696828", "\$2y\$10\$YGooY6LAQfY3ck9s62YHWOJ1M8dRygnwlpFAFuIqPVWRWCeC0nuOO"),
    )

    val accounts = customers.values.map { it.account }

    @PostMapping(PATH)
    fun login(@Valid @RequestBody request: LoginRequest): ResponseEntity<LoginResponse> {
        val customer = customers[request.username]
        if (customer == null || request.password.toByteArray(Charsets.UTF_8).size > 72 ||
            !encoder.matches(request.password, customer.passwordHash)
        ) {
            throw ApiException(HttpStatus.UNAUTHORIZED, ApiError("INVALID_CREDENTIALS", "Invalid username or password."))
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(LoginResponse(customer.token))
    }

    private inner class Customer(id: String, val passwordHash: String) {
        val token = hex.formatHex(ByteArray(32).also(random::nextBytes))
        val account = AccessProperties.Account(
            UUID.fromString(id),
            AccessProperties.Role.CUSTOMER,
            tokenDigest(token),
        )
    }

    class LoginRequest(@field:Size(min = 1, max = 32) val username: String, @field:Size(min = 1, max = 72) val password: String)
    class LoginResponse(val token: String)

    companion object {
        const val PATH = "/api/test-customer/login"
    }
}
