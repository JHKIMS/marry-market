package com.marrymarket

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PostgresBootstrapTest @Autowired constructor(private val jdbc: JdbcTemplate, private val mvc: MockMvc) {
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
            jsonPath("$.components.securitySchemes.customerBearer.scheme") { value("bearer") }
            jsonPath("$.components.schemas.ApiError.properties.fieldErrors") { exists() }
            jsonPath("$.paths['/api/products/{id}/slots'].get.security") { doesNotExist() }
            jsonPath("$.paths['/api/products/{id}/slots'].get.responses['200'].content['application/json']") { exists() }
            jsonPath("$.paths['/api/orders'].post.responses['201']") { exists() }
            jsonPath("$.paths['/api/reservations'].get.security[0].customerBearer") { isArray() }
            jsonPath("$.paths['/api/reservations'].post.responses['201']") { exists() }
            jsonPath("$.paths['/api/reservations/{id}/cancel'].post.responses['409'].description") {
                value("CANCEL_WINDOW_CLOSED")
            }
        }
        mvc.get("/swagger-ui/index.html").andExpect { status { isOk() } }
    }

    companion object {
        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")
    }
}
