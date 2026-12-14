package com.marrymarket.identity

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.validation.Valid
import jakarta.validation.constraints.Size
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/customers")
internal class CustomerAccountController(private val accounts: CustomerAccounts, private val access: CustomerAccess) {
    @PostMapping
    @Operation(summary = "고객 회원가입")
    fun register(@Valid @RequestBody input: Registration): ResponseEntity<CustomerLogin> =
        ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
            .body(accounts.register(input.username, input.displayName, input.password))

    @PostMapping("/sessions")
    @Operation(summary = "고객 로그인")
    fun login(@Valid @RequestBody input: Credentials): ResponseEntity<CustomerLogin> =
        ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(accounts.login(input.username, input.password))

    @DeleteMapping("/sessions/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "현재 고객 세션 로그아웃", security = [SecurityRequirement(name = "customerBearer")])
    fun logout(authentication: BearerTokenAuthentication) {
        accounts.logout(authentication.token.tokenValue)
    }

    @GetMapping("/me")
    @Operation(summary = "본인 회원 정보 조회", security = [SecurityRequirement(name = "customerBearer")])
    fun profile(authentication: Authentication): CustomerProfile = accounts.profile(access.customerId(authentication))

    @PutMapping("/me")
    @Operation(summary = "본인 표시 이름 수정", security = [SecurityRequirement(name = "customerBearer")])
    fun changeDisplayName(
        authentication: Authentication,
        @Valid @RequestBody input: DisplayName,
    ): CustomerProfile = accounts.changeDisplayName(access.customerId(authentication), input.displayName)

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "본인 비밀번호 변경", security = [SecurityRequirement(name = "customerBearer")])
    fun changePassword(authentication: Authentication, @Valid @RequestBody input: PasswordChange) {
        accounts.changePassword(access.customerId(authentication), input.currentPassword, input.newPassword)
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "본인 회원 탈퇴", security = [SecurityRequirement(name = "customerBearer")])
    fun withdraw(authentication: Authentication, @Valid @RequestBody input: Withdrawal) {
        accounts.withdraw(access.customerId(authentication), input.password)
    }

    class Registration(
        @field:Size(min = 1, max = 32) val username: String,
        @field:Size(min = 1, max = 50) val displayName: String,
        @field:Size(min = 8, max = 72) val password: String,
    )

    class Credentials(
        @field:Size(min = 1, max = 32) val username: String,
        @field:Size(min = 1, max = 72) val password: String,
    )

    class DisplayName(@field:Size(min = 1, max = 50) val displayName: String)

    class PasswordChange(
        @field:Size(min = 1, max = 72) val currentPassword: String,
        @field:Size(min = 8, max = 72) val newPassword: String,
    )

    class Withdrawal(@field:Size(min = 1, max = 72) val password: String)
}
