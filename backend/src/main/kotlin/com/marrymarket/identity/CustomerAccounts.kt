package com.marrymarket.identity

import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.util.HexFormat
import java.util.UUID

internal data class CustomerProfile(val username: String, val displayName: String)
internal class CustomerLogin(val token: String, val customerId: UUID)

@Service
internal class CustomerAccounts(private val jdbc: NamedParameterJdbcTemplate) {
    private val encoder = BCryptPasswordEncoder()
    private val missingAccountHash = encoder.encode(UUID.randomUUID().toString())
    private val random = SecureRandom()
    private val usernamePattern = Regex("[a-z0-9_]{4,32}")
    private val reservedUsernames = setOf("customer01", "customer02")

    private class Account(val id: UUID, val profile: CustomerProfile, val passwordHash: String)
    private val accountRow = RowMapper { row, _ ->
        Account(
            row.getObject("id", UUID::class.java),
            CustomerProfile(row.getString("username"), row.getString("display_name")),
            row.getString("password_hash"),
        )
    }

    @Transactional
    fun register(usernameInput: String, displayNameInput: String, password: String): CustomerLogin {
        val username = usernameInput.trim().lowercase()
        val displayName = displayName(displayNameInput)
        if (!usernamePattern.matches(username)) invalidRequest()
        validateNewPassword(password)
        if (username in reservedUsernames) usernameTaken()

        val id = UUID.randomUUID()
        val inserted = jdbc.update(
            """
            INSERT INTO customer_account (id, username, display_name, password_hash)
            VALUES (:id, :username, :displayName, :hash)
            ON CONFLICT (username) DO NOTHING
            """.trimIndent(),
            mapOf("id" to id, "username" to username, "displayName" to displayName, "hash" to encoder.encode(password)),
        )
        if (inserted == 0) usernameTaken()
        return createSession(id)
    }

    @Transactional
    fun login(username: String, password: String): CustomerLogin {
        val account = jdbc.query(
            "SELECT * FROM customer_account WHERE username = :username FOR UPDATE",
            mapOf("username" to username.trim().lowercase()),
            accountRow,
        ).singleOrNull()

        if (!matches(password, account?.passwordHash ?: missingAccountHash) || account == null) invalidCredentials()
        val id = account.id
        jdbc.update(
            "DELETE FROM customer_session WHERE customer_id = :id AND expires_at <= clock_timestamp()",
            mapOf("id" to id),
        )
        return createSession(id)
    }

    fun profile(id: UUID): CustomerProfile = jdbc.query(
        "SELECT username, display_name FROM customer_account WHERE id = :id",
        mapOf("id" to id),
    ) { row, _ -> CustomerProfile(row.getString("username"), row.getString("display_name")) }
        .singleOrNull() ?: accountMissing()

    @Transactional
    fun changeDisplayName(id: UUID, value: String): CustomerProfile {
        val name = displayName(value)
        return jdbc.query(
            "UPDATE customer_account SET display_name = :name WHERE id = :id RETURNING username, display_name",
            mapOf("id" to id, "name" to name),
        ) { row, _ -> CustomerProfile(row.getString("username"), row.getString("display_name")) }
            .singleOrNull() ?: accountMissing()
    }

    @Transactional
    fun changePassword(id: UUID, currentPassword: String, newPassword: String) {
        validateNewPassword(newPassword)
        verifyPassword(id, currentPassword)
        jdbc.update(
            "UPDATE customer_account SET password_hash = :hash WHERE id = :id",
            mapOf("id" to id, "hash" to encoder.encode(newPassword)),
        )
        jdbc.update("DELETE FROM customer_session WHERE customer_id = :id", mapOf("id" to id))
    }

    @Transactional
    fun withdraw(id: UUID, password: String) {
        verifyPassword(id, password)
        jdbc.update("DELETE FROM customer_account WHERE id = :id", mapOf("id" to id))
    }

    fun logout(token: String) {
        jdbc.update("DELETE FROM customer_session WHERE token_sha256 = :hash", mapOf("hash" to tokenDigest(token)))
    }

    private fun createSession(id: UUID): CustomerLogin {
        val token = HexFormat.of().formatHex(ByteArray(32).also(random::nextBytes))
        jdbc.update(
            """
            INSERT INTO customer_session (token_sha256, customer_id, expires_at)
            VALUES (:hash, :id, clock_timestamp() + interval '24 hours')
            """.trimIndent(),
            mapOf("hash" to tokenDigest(token), "id" to id),
        )
        return CustomerLogin(token, id)
    }

    private fun verifyPassword(id: UUID, password: String) {
        val hash = jdbc.query(
            "SELECT password_hash FROM customer_account WHERE id = :id FOR UPDATE",
            mapOf("id" to id),
        ) { row, _ -> row.getString("password_hash") }.singleOrNull() ?: accountMissing()
        if (!matches(password, hash)) {
            throw ApiException(HttpStatus.BAD_REQUEST, ApiError("INCORRECT_PASSWORD", "Incorrect current password."))
        }
    }

    private fun displayName(value: String): String = value.trim().also {
        if (it.isEmpty() || it.length > 50 || it.any(Char::isISOControl)) invalidRequest()
    }

    private fun matches(password: String, hash: String): Boolean =
        password.toByteArray(Charsets.UTF_8).size <= 72 && encoder.matches(password, hash)

    private fun validateNewPassword(password: String) {
        if (password.length < 8 || password.toByteArray(Charsets.UTF_8).size > 72 || password.isBlank()) {
            throw ApiException(HttpStatus.BAD_REQUEST, ApiError("INVALID_PASSWORD", "Password must be at least 8 characters and at most 72 UTF-8 bytes."))
        }
    }

    private fun invalidCredentials(): Nothing =
        throw ApiException(HttpStatus.UNAUTHORIZED, ApiError("INVALID_CREDENTIALS", "Invalid username or password."))

    private fun invalidRequest(): Nothing =
        throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST))

    private fun usernameTaken(): Nothing =
        throw ApiException(HttpStatus.CONFLICT, ApiError("USERNAME_TAKEN", "Username is unavailable."))

    private fun accountMissing(): Nothing =
        throw ApiException(HttpStatus.NOT_FOUND, ApiError("CUSTOMER_ACCOUNT_NOT_FOUND", "No registered customer account."))
}
