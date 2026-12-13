package com.marrymarket.p1

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.MediaType
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.HexFormat

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/db/demo/catalog.sql")
class ReviewAndAdminTest @Autowired constructor(
    private val mvc: MockMvc, private val sql: JdbcTemplate, private val mapper: ObjectMapper,
) {
    @Test
    fun `review eligibility ownership and aggregate follow stored purchases`() {
        val id = productId("classic-invitation")
        val path = "/api/products/$id/reviews"
        val input = """{"rating":4,"content":"봉투와 종이가 잘 맞습니다."}"""
        mvc.get(path).andExpect { jsonPath("$.summary.reviewCount") { value(0) } }
        submit(path, input, CUSTOMER).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("REVIEW_NOT_ELIGIBLE") }
        }
        submit("/api/orders", """{"productId":$id,"quantity":1,"confirmedTotal":5500}""", CUSTOMER, "review-order")
            .andExpect { status { isCreated() } }
        mvc.get("$path/mine") { header("Authorization", "Bearer $CUSTOMER") }.andExpect {
            jsonPath("$.eligible") { value(true) }
        }
        submit(path, """{"rating":6,"content":"잘못된 별점"}""", CUSTOMER).andExpect { status { isBadRequest() } }
        val created = submit(path, input, CUSTOMER).andExpect { status { isCreated() } }.andReturn()
        val reviewId = mapper.readTree(created.response.contentAsString).get("id").asText()
        submit(path, input, CUSTOMER).andExpect { status { isConflict() } }
        mvc.get(path).andExpect {
            jsonPath("$.summary.reviewCount") { value(1) }
            jsonPath("$.summary.averageRating") { value(4.0) }
            jsonPath("$.items[0].customerId") { doesNotExist() }
        }
        mvc.delete("/api/reviews/$reviewId") { header("Authorization", "Bearer $OTHER") }
            .andExpect { status { isForbidden() } }
        mvc.put("/api/reviews/$reviewId") {
            header("Authorization", "Bearer $CUSTOMER")
            contentType = MediaType.APPLICATION_JSON
            content = """{"rating":5,"content":"수정한 리뷰"}"""
        }.andExpect { status { isOk() } }
        mvc.get(path).andExpect { jsonPath("$.summary.averageRating") { value(5.0) } }
        mvc.delete("/api/reviews/$reviewId") { header("Authorization", "Bearer $CUSTOMER") }
            .andExpect { status { isNoContent() } }
        mvc.get(path).andExpect { jsonPath("$.summary.reviewCount") { value(0) } }
    }

    @Test
    fun `only ended confirmed reservations qualify for reviews`() {
        val id = productId("ceremony-photo")
        val manages = "/api/admin/products/$id/slots"
        val starts = Instant.now().plus(4, ChronoUnit.DAYS)
        val ends = starts.plus(2, ChronoUnit.HOURS)
        val slot = readId(submit(manages, """{"startsAt":"$starts","endsAt":"$ends","capacity":3}""", ADMIN)
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString)
        val path = "/api/products/$id/reviews"
        val booking = submit("/api/reservations", """{"productId":$id,"slotId":$slot,"quantity":1,"confirmedTotal":450000}""", OTHER, "review-slot")
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val bookingId = mapper.readTree(booking).get("id").asText()
        val input = """{"rating":5,"content":"예식 사진 리뷰"}"""
        submit(path, input, OTHER).andExpect { status { isForbidden() } }
        sql.update("UPDATE reservation SET starts_at = now() - interval '2 days', ends_at = now() - interval '1 day' WHERE id = ?::uuid", bookingId)
        sql.update("UPDATE reservation SET status = 'CANCELLED', cancelled_at = now() WHERE id = ?::uuid", bookingId)
        submit(path, input, OTHER).andExpect { status { isForbidden() } }
        sql.update("UPDATE reservation SET status = 'CONFIRMED', cancelled_at = NULL WHERE id = ?::uuid", bookingId)
        submit(path, input, OTHER).andExpect { status { isCreated() } }
    }

    @Test
    fun `admin mutations enforce role ownership and preserve slot allocation`() {
        val category = sql.queryForObject("SELECT id FROM category WHERE slug = 'invitations'", Long::class.java)
        val input = """{"categoryId":$category,"slug":"admin-demo","type":"SHIPPING","name":"관리자 청첩장","description":"예시","basePrice":1000,"initialShippingQuantity":2}"""
        val path = "/api/admin/products"
        submit(path, input, CUSTOMER).andExpect { status { isForbidden() } }
        mvc.get("/api/admin/orders").andExpect { status { isUnauthorized() } }
        val product = readId(submit(path, input, ADMIN).andExpect { status { isCreated() } }.andReturn().response.contentAsString)
        submit(path, input, ADMIN).andExpect { status { isConflict() } }
        val option = readId(submit("$path/$product/options", """{"name":"샘플","priceDelta":50}""", ADMIN)
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString)
        mvc.put("$path/${productId("classic-invitation")}/options/$option") {
            header("Authorization", "Bearer $ADMIN")
            contentType = MediaType.APPLICATION_JSON
            content = """{"name":"변경","priceDelta":60}"""
        }.andExpect { status { isNotFound() } }
        mvc.get("/api/products/$product").andExpect {
            jsonPath("$.shipping.remainingQuantity") { value(2) }
            jsonPath("$.options[0].id") { value(option.toInt()) }
        }

        mvc.put("$path/$product") {
            header("Authorization", "Bearer $ADMIN")
            contentType = MediaType.APPLICATION_JSON
            content = input.replace(",\"initialShippingQuantity\":2", "").replace("\"basePrice\":1000", "\"basePrice\":1200")
        }.andExpect {
            status { isOk() }
            jsonPath("$.basePrice") { value(1200) }
            jsonPath("$.shipping.remainingQuantity") { value(2) }
        }
        mvc.put("$path/$product/options/$option") {
            header("Authorization", "Bearer $ADMIN")
            contentType = MediaType.APPLICATION_JSON
            content = """{"name":"수정 옵션","priceDelta":60}"""
        }.andExpect { jsonPath("$.priceDelta") { value(60) } }
        mvc.delete("$path/$product/options/$option") { header("Authorization", "Bearer $ADMIN") }
            .andExpect { status { isNoContent() } }

        val photo = productId("ceremony-photo")
        val starts = Instant.now().plus(3, ChronoUnit.DAYS)
        val manages = "$path/$photo/slots"
        val slot = readId(submit(manages, """{"startsAt":"$starts","endsAt":"${starts.plusSeconds(7200)}","capacity":3}""", ADMIN)
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString)
        val reservation = submit("/api/reservations", """{"productId":$photo,"slotId":$slot,"quantity":2,"confirmedTotal":900000}""", CUSTOMER, "admin-capacity")
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString
        capacity(manages, slot, 1).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("CAPACITY_BELOW_BOOKINGS") }
        }
        capacity(manages, slot, 4).andExpect {
            status { isOk() }
            jsonPath("$.remainingQuantity") { value(2) }
        }
        val reservationId = mapper.readTree(reservation).get("id").asText()
        mvc.post("/api/reservations/$reservationId/cancel") { header("Authorization", "Bearer $CUSTOMER") }
            .andExpect { status { isOk() } }
        val slots = mvc.get(manages) { header("Authorization", "Bearer $ADMIN") }
            .andExpect { status { isOk() } }.andReturn().response.contentAsString
        val restored = mapper.readTree(slots).path("items").single { it.path("id").asLong() == slot }
        assertThat(restored.path("remainingQuantity").asInt()).isEqualTo(4)
        mvc.get("/api/admin/reservations?customerId=00000000-0000-0000-0000-000000000001") {
            header("Authorization", "Bearer $ADMIN")
        }.andExpect { jsonPath("$.items[0].id") { value(reservationId) } }
        mvc.get("/api/admin/orders") { header("Authorization", "Bearer $ADMIN") }.andExpect { status { isOk() } }
        mvc.get("/api/admin/reservations") { header("Authorization", "Bearer $OTHER") }.andExpect { status { isForbidden() } }
    }

    private fun productId(slug: String): Long =
        checkNotNull(sql.queryForObject("SELECT id FROM product WHERE slug = ?", Long::class.java, slug))

    private fun readId(body: String) = mapper.readTree(body).get("id").asLong()

    private fun capacity(path: String, slot: Long, capacity: Int) = mvc.patch("$path/$slot") {
        header("Authorization", "Bearer $ADMIN")
        contentType = MediaType.APPLICATION_JSON
        content = """{"capacity":$capacity}"""
    }

    private fun submit(path: String, json: String, token: String, key: String? = null) = mvc.post(path) {
        header("Authorization", "Bearer $token")
        if (key != null) header("Idempotency-Key", key)
        contentType = MediaType.APPLICATION_JSON
        content = json
    }

    companion object {
        private const val CUSTOMER = "p1-test-customer"
        private const val OTHER = "p1-test-other"
        private const val ADMIN = "p1-test-admin"

        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            listOf(CUSTOMER, OTHER, ADMIN).forEachIndexed { index, token ->
                val prefix = "marry.access.accounts[$index]"
                registry.add("$prefix.id") { "00000000-0000-0000-0000-00000000000${index + 1}" }
                registry.add("$prefix.role") { if (index == 2) "ADMIN" else "CUSTOMER" }
                registry.add("$prefix.token-sha256") {
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))
                }
            }
        }
    }
}
