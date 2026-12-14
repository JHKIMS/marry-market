package com.marrymarket

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PostgresBootstrapTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val mvc: MockMvc,
    private val mapper: ObjectMapper,
) {
    @Test
    fun `application applies the initial Flyway migration`() {
        val applied = jdbc.queryForObject(
            "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success",
            Long::class.java,
        )
        assertThat(checkNotNull(applied)).isEqualTo(1L)
    }

    @Test
    fun `health and API documentation remain publicly accessible`() {
        mvc.get("/actuator/health").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("UP") }
        }
        mvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.openapi") { exists() }
            jsonPath("$.paths..summary") { value(hasSize<String>(33)) }
            jsonPath("$.paths['/api/customers/me'].delete.security[0].customerBearer") { isArray() }
            jsonPath("$.paths['/api/products/{id}/slots'].get.tags[0]") { value("예약") }
            jsonPath("$.paths['/api/products/{id}/slots'].get.summary") { value("날짜별 예약 가능 일정 조회") }
            jsonPath("$.paths['/api/admin/products/{productId}/slots/{slotId}'].patch.summary") {
                value("예약 슬롯 정원 변경")
            }
            jsonPath("$.components.securitySchemes.customerBearer.scheme") { value("bearer") }
            jsonPath("$.components.schemas.ApiError.properties.fieldErrors") { exists() }
            jsonPath("$.paths['/api/products/{id}/slots'].get.security") { doesNotExist() }
            jsonPath("$.paths['/api/products/{id}/slots'].get.responses['200'].content['application/json']") { exists() }
            jsonPath("$.paths['/api/orders'].post.responses['201']") { exists() }
            jsonPath("$.paths['/api/reservations'].get.security[0].customerBearer") { isArray() }
            jsonPath("$.paths['/api/reservations'].post.responses['201']") { exists() }
            jsonPath("$.components.schemas.ReservationView.properties.slotId") { exists() }
            jsonPath("$.components.schemas.ProductReservationView.properties.durationMinutes") { exists() }
            jsonPath("$.paths['/api/reservations/{id}/cancel'].post.responses['409'].description") {
                value("CANCEL_WINDOW_CLOSED")
            }
        }
        mvc.get("/swagger-ui/index.html").andExpect { status { isOk() } }
    }

    @Test
    fun `customer registration profile password change and withdrawal manage credentials and sessions`() {
        val registration = register("Member_01").andExpect { status { isCreated() } }.andReturn().response
        val account = mapper.readTree(registration.contentAsString)
        val firstToken = account.get("token").asText()
        val firstId = account.get("customerId").asText()
        val secondToken = login("member_01", "MemberPass1!")
        assertThat(jdbc.queryForObject(
            "SELECT password_hash FROM customer_account WHERE username = 'member_01'", String::class.java,
        )).startsWith("\$2").isNotEqualTo("MemberPass1!")
        register("member_01").andExpect { status { isConflict() }; jsonPath("$.code") { value("USERNAME_TAKEN") } }
        register("customer01").andExpect { status { isConflict() } }

        mvc.get("/api/customers/me").andExpect { status { isUnauthorized() } }
        mvc.put("/api/customers/me") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $firstToken")
            contentType = MediaType.APPLICATION_JSON
            content = """{"displayName":" 수정 이름 "}"""
        }.andExpect { status { isOk() }; jsonPath("$.displayName") { value("수정 이름") } }
        profile(secondToken).andExpect {
            status { isOk() }
            jsonPath("$.username") { value("member_01") }
            jsonPath("$.displayName") { value("수정 이름") }
            jsonPath("$.passwordHash") { doesNotExist() }
        }
        mvc.put("/api/customers/me/password") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $firstToken")
            contentType = MediaType.APPLICATION_JSON
            content = """{"currentPassword":"MemberPass1!","newPassword":"MemberPass2!"}"""
        }.andExpect { status { isNoContent() } }
        profile(firstToken).andExpect { status { isUnauthorized() } }
        profile(secondToken).andExpect { status { isUnauthorized() } }

        credentials("member_01", "MemberPass1!").andExpect { status { isUnauthorized() } }
        val changedToken = login("member_01", "MemberPass2!")
        val otherSession = login("member_01", "MemberPass2!")
        withdrawal(changedToken, "wrong-password").andExpect { status { isBadRequest() } }
        profile(changedToken).andExpect { status { isOk() } }
        withdrawal(changedToken, "MemberPass2!").andExpect { status { isNoContent() } }
        profile(changedToken).andExpect { status { isUnauthorized() } }
        profile(otherSession).andExpect { status { isUnauthorized() } }
        credentials("member_01", "MemberPass2!").andExpect { status { isUnauthorized() } }

        val rejoined = register("member_01").andExpect { status { isCreated() } }.andReturn().response
        assertThat(mapper.readTree(rejoined.contentAsString).get("customerId").asText()).isNotEqualTo(firstId)
    }

    @Test
    fun `logout revokes only the current session and expiry prevents authentication`() {
        register("logout_member").andExpect { status { isCreated() } }
        val first = login("logout_member", "MemberPass1!")
        val second = login("logout_member", "MemberPass1!")
        mvc.delete("/api/customers/sessions/current") { header(HttpHeaders.AUTHORIZATION, "Bearer $first") }
            .andExpect { status { isNoContent() } }
        profile(first).andExpect { status { isUnauthorized() } }
        profile(second).andExpect { status { isOk() } }
        jdbc.update(
            """
            UPDATE customer_session SET expires_at = clock_timestamp() - interval '1 second'
            WHERE customer_id = (SELECT id FROM customer_account WHERE username = 'logout_member')
            """.trimIndent(),
        )
        profile(second).andExpect { status { isUnauthorized() } }
    }

    private fun register(username: String): ResultActionsDsl = mvc.post("/api/customers") {
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(mapOf("username" to username, "displayName" to "테스트 이름", "password" to "MemberPass1!"))
    }

    private fun credentials(username: String, password: String): ResultActionsDsl = mvc.post("/api/customers/sessions") {
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(mapOf("username" to username, "password" to password))
    }

    private fun login(username: String, password: String): String {
        val response = credentials(username, password).andExpect { status { isOk() } }.andReturn().response
        return mapper.readTree(response.contentAsString).get("token").asText()
    }

    private fun profile(token: String) = mvc.get("/api/customers/me") {
        header(HttpHeaders.AUTHORIZATION, "Bearer $token")
    }

    private fun withdrawal(token: String, password: String) = mvc.delete("/api/customers/me") {
        header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        contentType = MediaType.APPLICATION_JSON
        content = mapper.writeValueAsString(mapOf("password" to password))
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")
    }
}
