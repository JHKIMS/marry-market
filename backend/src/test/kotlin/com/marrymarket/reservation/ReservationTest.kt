package com.marrymarket.reservation

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.core.io.ClassPathResource
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.security.MessageDigest
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/db/demo/catalog.sql")
class ReservationTest @Autowired constructor(
    private val sql: JdbcTemplate,
    private val mvc: MockMvc,
    private val mapper: ObjectMapper,
) {
    private var productId = 0L

    @BeforeEach
    fun clearReservations() {
        sql.update("DELETE FROM reservation_request")
        sql.update("DELETE FROM reservation")
        sql.update("DELETE FROM reservation_slot")
        productId = number("SELECT id FROM product WHERE slug = 'ceremony-photo'")
    }

    @Test
    fun `slot listing uses an inclusive Seoul start and exclusive end date`() {
        val zone = ZoneId.of("Asia/Seoul")
        val date = LocalDate.now(zone).plusDays(2)
        val midnight = date.atStartOfDay(zone).toOffsetDateTime()
        insertSlot(midnight.minusMinutes(1))
        val first = insertSlot(midnight)
        val last = insertSlot(midnight.plusHours(23), remaining = 0)
        insertSlot(midnight.plusDays(1))

        mvc.get("/api/products/$productId/slots?from=$date&to=${date.plusDays(1)}").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(2) }
            jsonPath("$[0].id") { value(first.toInt()) }
            jsonPath("$[0].available") { value(true) }
            jsonPath("$[1].id") { value(last.toInt()) }
            jsonPath("$[1].available") { value(false) }
        }
        mvc.get("/api/products/$productId/slots?from=$date&to=${date.plusDays(32)}").andExpect {
            status { isBadRequest() }
            jsonPath("$.fieldErrors[0].field") { value("to") }
        }
    }

    @Test
    fun `one hundred simultaneous HTTP requests yield one reservation and ninety-nine shortages`() {
        val slot = insertSlot()
        val results = concurrent(100) { index ->
            create(slot, "race-$index").andReturn().response.let {
                it.status to mapper.readTree(it.contentAsString).path("code").asText()
            }
        }
        assertThat(results.count { it.first == 201 }).isEqualTo(1)
        assertThat(results.count { it == (409 to "OUT_OF_STOCK") }).isEqualTo(99)
        assertThat(remaining(slot)).isZero()
        assertThat(number("SELECT count(*) FROM reservation")).isEqualTo(1L)
        assertThat(number("SELECT count(*) FROM reservation_request")).isEqualTo(1L)
    }

    @Test
    fun `double cancellation restores only once and replay keeps the original creation response`() {
        val slot = insertSlot(capacity = 2)
        val response = create(slot, "cancel", quantity = 2).andExpect {
            status { isCreated() }
            jsonPath("$.status") { value("CONFIRMED") }
        }.andReturn().response.contentAsString
        val id = mapper.readTree(response).get("id").asText()

        cancel(id, OTHER_TOKEN).andExpect { status { isForbidden() } }
        assertThat(remaining(slot)).isZero()

        val cancellations = concurrent(8) {
            cancel(id, TOKEN).andExpect { status { isOk() } }.andReturn().response.contentAsString
        }
        assertThat(cancellations.toSet()).hasSize(1)
        assertThat(mapper.readTree(cancellations.first()).get("status").asText()).isEqualTo("CANCELLED")
        assertThat(remaining(slot)).isEqualTo(2L)

        val replay = create(slot, "cancel", quantity = 2).andExpect { status { isCreated() } }.andReturn().response.contentAsString
        assertThat(replay).isEqualTo(response)
        assertThat(remaining(slot)).isEqualTo(2L)

        mvc.get("/api/reservations") { header(HttpHeaders.AUTHORIZATION, "Bearer $TOKEN") }.andExpect {
            status { isOk() }
            jsonPath("$.items[0].status") { value("CANCELLED") }
        }
        mvc.get("/api/reservations") { header(HttpHeaders.AUTHORIZATION, "Bearer $OTHER_TOKEN") }.andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
    }

    @Test
    fun `cancellation inside the 24 hour cutoff leaves capacity unchanged`() {
        val slot = insertSlot(OffsetDateTime.now(ZoneOffset.UTC).plusHours(23))
        val body = create(slot, "cutoff").andExpect { status { isCreated() } }.andReturn().response.contentAsString
        val id = mapper.readTree(body).get("id").asText()

        cancel(id, TOKEN).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("CANCEL_WINDOW_CLOSED") }
        }
        assertThat(remaining(slot)).isZero()
        assertThat(number("SELECT count(*) FROM reservation WHERE status = 'CONFIRMED'")).isEqualTo(1L)
    }

    @Test
    fun `checkout rejects stale price and a started slot and binds the key to the chosen slot`() {
        val expired = insertSlot(OffsetDateTime.now(ZoneOffset.UTC).minusHours(1))
        val future = insertSlot()
        val other = insertSlot(OffsetDateTime.now(ZoneOffset.UTC).plusDays(4))
        create(expired, "expired").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("OUT_OF_STOCK") }
        }
        create(future, "retry", total = 1).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("PRICE_CHANGED") }
            jsonPath("$.details.latestQuote.total") { value(450000) }
        }
        assertThat(number("SELECT count(*) FROM reservation_request")).isZero()
        create(future, "retry").andExpect { status { isCreated() } }
        create(other, "retry").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("IDEMPOTENCY_CONFLICT") }
        }
    }

    @Test
    fun `demo seed is repeatable without replacing remaining capacity`() {
        val seed = ResourceDatabasePopulator(ClassPathResource("db/demo/reservation_slots.sql"))
        val dataSource = checkNotNull(sql.dataSource)
        seed.execute(dataSource)
        val slot = number("SELECT id FROM reservation_slot WHERE product_id = ?", productId)
        create(slot, "demo").andExpect { status { isCreated() } }
        seed.execute(dataSource)
        assertThat(remaining(slot)).isEqualTo(2L)
        assertThat(number("SELECT count(*) FROM reservation_slot WHERE product_id = ?", productId)).isEqualTo(1L)
    }

    @Test
    fun `PostgreSQL enforces reservation type duplicate start and capacity bounds`() {
        val start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3)
        val slot = insertSlot(start)
        assertThrows<DataIntegrityViolationException> { insertSlot(start) }
        assertThrows<DataIntegrityViolationException> {
            sql.update("UPDATE reservation_slot SET remaining_quantity = 2 WHERE id = ?", slot)
        }
        assertThrows<DataIntegrityViolationException> {
            sql.update("UPDATE reservation_slot SET remaining_quantity = -1 WHERE id = ?", slot)
        }
        val shippingProduct = number("SELECT id FROM product WHERE slug = 'classic-invitation'")
        assertThrows<DataIntegrityViolationException> {
            sql.update("UPDATE reservation_slot SET product_id = ? WHERE id = ?", shippingProduct, slot)
        }
    }

    private fun create(slot: Long, key: String, quantity: Int = 1, total: Int = quantity * 450_000) =
        mvc.post("/api/reservations") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $TOKEN")
            header("Idempotency-Key", key)
            contentType = MediaType.APPLICATION_JSON
            content = """{"productId":$productId,"slotId":$slot,"quantity":$quantity,"confirmedTotal":$total}"""
        }

    private fun cancel(id: String, token: String) =
        mvc.post("/api/reservations/$id/cancel") { header(HttpHeaders.AUTHORIZATION, "Bearer $token") }

    private fun insertSlot(
        start: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3),
        capacity: Int = 1,
        remaining: Int = capacity,
    ): Long = number(
        """
        INSERT INTO reservation_slot (product_id, starts_at, ends_at, capacity, remaining_quantity)
        VALUES (?, ?, ?, ?, ?) RETURNING id
        """.trimIndent(),
        productId, start, start.plusHours(2), capacity, remaining,
    )

    private fun remaining(slot: Long) = number("SELECT remaining_quantity FROM reservation_slot WHERE id = ?", slot)

    private fun number(statement: String, vararg args: Any): Long =
        checkNotNull(sql.queryForObject(statement, Long::class.java, *args))

    private fun <T> concurrent(count: Int, action: (Int) -> T): List<T> {
        val ready = CountDownLatch(count)
        val start = CountDownLatch(1)
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            val futures = (0 until count).map { index ->
                pool.submit<T> {
                    ready.countDown()
                    check(start.await(15, TimeUnit.SECONDS))
                    action(index)
                }
            }
            check(ready.await(15, TimeUnit.SECONDS))
            start.countDown()
            return futures.map { it.get(45, TimeUnit.SECONDS) }
        }
    }

    companion object {
        private const val TOKEN = "reservation-test-customer"
        private const val OTHER_TOKEN = "reservation-test-other-customer"

        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            listOf(TOKEN, OTHER_TOKEN).forEachIndexed { index, token ->
                val prefix = "marry.access.accounts[$index]"
                registry.add("$prefix.id") { "00000000-0000-0000-0000-00000000000${index + 1}" }
                registry.add("$prefix.role") { "CUSTOMER" }
                registry.add("$prefix.token-sha256") {
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))
                }
            }
        }
    }
}
