package com.marrymarket.identity

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.boot.test.context.TestComponent
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

@WebMvcTest(AccessTestController::class)
@Import(ApiSecurityConfiguration::class, CustomerAccess::class, AccessTestController::class)
class ApiAccessTest @Autowired constructor(private val mvc: MockMvc) {
    @Test
    fun `test customer login is disabled by default`() {
        mvc.post(TestCustomerLogin.PATH) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"customer01","password":"MarryTest01!"}"""
        }.andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `anonymous users can browse but a protected request returns a bearer challenge`() {
        mvc.get("/api/products").andExpect { status { isOk() } }
        mvc.get("/api/products/1").andExpect { status { isOk() } }
        mvc.get("/api/orders/${TEST_CUSTOMER_ID}").andExpect {
            status { isUnauthorized() }
            header { string(HttpHeaders.WWW_AUTHENTICATE, "Bearer") }
            jsonPath("$.code") { value("UNAUTHENTICATED") }
        }
    }

    @Test
    fun `invalid tokens are rejected`() {
        mvc.get("/api/orders/${TEST_CUSTOMER_ID}") { header(HttpHeaders.AUTHORIZATION, "Bearer unknown") }
            .andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("UNAUTHENTICATED") }
            }
    }

    @Test
    fun `customers can access their own resources only`() {
        mvc.get("/api/orders/${TEST_CUSTOMER_ID}") { header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN") }
            .andExpect { status { isOk() } }

        mvc.get("/api/orders/${OTHER_CUSTOMER_ID}") { header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN") }
            .andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("FORBIDDEN") }
            }
    }

    @Test
    fun `administrator and customer permissions are separate`() {
        mvc.post("/api/admin/products") { header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN") }
            .andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("FORBIDDEN") }
            }
        mvc.post("/api/admin/products") { header(HttpHeaders.AUTHORIZATION, "Bearer $ADMIN_TOKEN") }
            .andExpect { status { isOk() } }
        mvc.get("/api/orders/${TEST_CUSTOMER_ID}") { header(HttpHeaders.AUTHORIZATION, "Bearer $ADMIN_TOKEN") }
            .andExpect { status { isForbidden() } }
        mvc.get("/api/unlisted") { header(HttpHeaders.AUTHORIZATION, "Bearer $ADMIN_TOKEN") }
            .andExpect { status { isForbidden() } }
    }

    @Test
    fun `invalid body query and path inputs use the same error format`() {
        mvc.post("/api/quotes") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN")
            contentType = MediaType.APPLICATION_JSON
            content = """{"quantity":0}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
            jsonPath("$.fieldErrors[0].field") { value("quantity") }
        }

        mvc.get("/api/products?page=-1").andExpect {
            status { isBadRequest() }
            jsonPath("$.fieldErrors[0].field") { value("page") }
        }
        mvc.get("/api/products/not-a-number").andExpect {
            status { isBadRequest() }
            jsonPath("$.fieldErrors[0].field") { value("id") }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["{", "{}", """{"quantity":null}"""])
    fun `malformed or incomplete JSON returns a safe generic validation error`(body: String) {
        mvc.post("/api/quotes") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN")
            contentType = MediaType.APPLICATION_JSON
            content = body
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
            jsonPath("$.fieldErrors") { isEmpty() }
        }
    }

    companion object {
        private const val CUSTOMER_TOKEN = "test-customer-token"
        private const val ADMIN_TOKEN = "test-admin-token"

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            registerAccount(registry, 0, TEST_CUSTOMER_ID, "CUSTOMER", CUSTOMER_TOKEN)
            registerAccount(registry, 1, UUID.fromString("00000000-0000-0000-0000-000000000003"), "ADMIN", ADMIN_TOKEN)
        }

        private fun registerAccount(registry: DynamicPropertyRegistry, index: Int, id: UUID, role: String, token: String) {
            val prefix = "marry.access.accounts[$index]"
            registry.add("$prefix.id") { id.toString() }
            registry.add("$prefix.role") { role }
            registry.add("$prefix.token-sha256") {
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))
            }
        }
    }
}

@WebMvcTest(controllers = [AccessTestController::class, TestCustomerLogin::class])
@ActiveProfiles("local-test")
@Import(ApiSecurityConfiguration::class, CustomerAccess::class, AccessTestController::class)
class TestCustomerLoginTest @Autowired constructor(private val mvc: MockMvc, private val mapper: ObjectMapper) {
    @Test
    fun `wrong passwords are rejected`() {
        login("customer01", "MarryTest02!").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_CREDENTIALS") }
        }
    }

    @Test
    fun `test accounts can access their own resources only`() {
        val first = token("customer01", "MarryTest01!")
        val second = token("customer02", "MarryTest02!")
        val firstId = "bde85cc2-a01b-4034-9a7c-49853d0dde33"
        val secondId = "4baa27bc-e8ab-4038-aeb6-ca80df696828"
        mvc.get("/api/orders/$firstId") { header(HttpHeaders.AUTHORIZATION, "Bearer $first") }
            .andExpect { status { isOk() } }
        mvc.get("/api/orders/$secondId") { header(HttpHeaders.AUTHORIZATION, "Bearer $second") }
            .andExpect { status { isOk() } }
        mvc.get("/api/orders/$firstId") { header(HttpHeaders.AUTHORIZATION, "Bearer $second") }
            .andExpect { status { isForbidden() } }
        mvc.post("/api/admin/products") { header(HttpHeaders.AUTHORIZATION, "Bearer $first") }
            .andExpect { status { isForbidden() } }
    }

    private fun token(username: String, password: String): String {
        val response = login(username, password).andExpect {
            status { isOk() }
            header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
        }.andReturn().response
        return mapper.readTree(response.contentAsString).get("token").asText()
    }

    private fun login(username: String, password: String) = mvc.post(TestCustomerLogin.PATH) {
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(mapOf("username" to username, "password" to password))
    }
}

private val TEST_CUSTOMER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001")
private val OTHER_CUSTOMER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002")

@TestComponent
@RestController
class AccessTestController(private val access: CustomerAccess) {
    @GetMapping("/api/products")
    fun products(@RequestParam("page", defaultValue = "0") @Min(0) page: Int) = page

    @GetMapping("/api/products/{id}")
    fun product(@PathVariable("id") id: Long) = id

    @GetMapping("/api/orders/{id}")
    fun order(@PathVariable("id") id: UUID, authentication: Authentication): UUID {
        access.requireOwner(authentication, id)
        return id
    }

    @PostMapping("/api/quotes")
    fun quote(@Valid @RequestBody input: QuoteInput) = input.quantity

    @PostMapping("/api/admin/products")
    fun addProduct() = "ok"

    data class QuoteInput(@field:Positive val quantity: Int)
}
