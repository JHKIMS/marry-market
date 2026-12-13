package com.marrymarket.order

import com.marrymarket.common.web.ApiException
import com.marrymarket.pricing.QuotePricing
import com.marrymarket.pricing.QuoteRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataAccessException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.security.MessageDigest
import java.sql.SQLException
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/db/demo/catalog.sql")
class ShippingOrderTest @Autowired constructor(
    private val sql: JdbcTemplate,
    private val mvc: MockMvc,
    private val orders: ShippingOrders,
    private val pricing: QuotePricing,
    private val transactions: TransactionTemplate,
) {
    private var productId = 0L

    @BeforeEach
    fun resetOrders() {
        sql.update("DELETE FROM shipping_order_request")
        sql.update("DELETE FROM shipping_order")
        productId = checkNotNull(
            sql.queryForObject("SELECT id FROM product WHERE slug = 'classic-invitation'", Long::class.java),
        )
        sql.update("UPDATE shipping_stock SET remaining_quantity = 10 WHERE product_id = ?", productId)
        sql.update("UPDATE product SET base_price = 2500, name = '클래식 청첩장' WHERE id = ?", productId)
        sql.update("UPDATE product_option SET price_delta = 300 WHERE product_id = ? AND name = '봉투 추가'", productId)
    }

    @Test
    fun `HTTP creation replays its response and history is scoped to the current customer`() {
        val optionId = checkNotNull(sql.queryForObject("SELECT id FROM product_option WHERE product_id = ?", Long::class.java, productId))
        val body = """{"productId":$productId,"quantity":2,"optionIds":[$optionId],"confirmedTotal":8600}"""
        mvc.get("/api/orders").andExpect { status { isUnauthorized() } }
        val created = postOrder("create-one", body).andExpect {
            status { isCreated() }
            jsonPath("$.priceSnapshot.total") { value(8600) }
            jsonPath("$.priceSnapshot.options[0].name") { value("봉투 추가") }
        }.andReturn().response.contentAsString

        sql.update("UPDATE product SET base_price = 5000, name = '새 이름' WHERE id = ?", productId)
        sql.update("UPDATE product_option SET price_delta = 1000 WHERE id = ?", optionId)
        val replayed = postOrder("create-one", body).andExpect { status { isCreated() } }.andReturn().response.contentAsString
        assertThat(replayed).isEqualTo(created)
        assertThat(remaining()).isEqualTo(8)

        mvc.get("/api/orders?size=1") { header(HttpHeaders.AUTHORIZATION, "Bearer $TOKEN") }.andExpect {
            status { isOk() }
            jsonPath("$.items.length()") { value(1) }
            jsonPath("$.items[0].priceSnapshot.productName") { value("클래식 청첩장") }
            jsonPath("$.items[0].priceSnapshot.options[0].unitPriceDelta") { value(300) }
            jsonPath("$.hasNext") { value(false) }
        }
        mvc.get("/api/orders") { header(HttpHeaders.AUTHORIZATION, "Bearer $OTHER_TOKEN") }.andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
    }

    @Test
    fun `price conflict releases the key and changed confirmed requests conflict after success`() {
        val original = """{"productId":$productId,"quantity":2,"confirmedTotal":8000}"""
        sql.update("UPDATE product SET base_price = 3000 WHERE id = ?", productId)
        postOrder("changed-price", original).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("PRICE_CHANGED") }
            jsonPath("$.details.latestQuote.total") { value(9000) }
        }
        assertThat(remaining()).isEqualTo(10)
        assertThat(countRequests()).isZero()

        val updated = original.replace("8000", "9000")
        postOrder("changed-price", updated).andExpect { status { isCreated() } }
        postOrder("changed-price", original).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("IDEMPOTENCY_CONFLICT") }
        }
        postOrder("changed-price", updated, OTHER_TOKEN).andExpect { status { isCreated() } }
        assertThat(remaining()).isEqualTo(6)
    }

    @Test
    fun `key validation and reservation rejection do not change stock`() {
        val reservation = checkNotNull(
            sql.queryForObject("SELECT id FROM product WHERE slug = 'ceremony-photo'", Long::class.java),
        )
        val body = """{"productId":$reservation,"quantity":1,"confirmedTotal":450000}"""
        postOrder(null, body).andExpect {
            status { isBadRequest() }
            jsonPath("$.fieldErrors[0].field") { value("Idempotency-Key") }
        }
        postOrder("bad key", body).andExpect { status { isBadRequest() } }
        postOrder("wrong-product", body).andExpect {
            status { isBadRequest() }
            jsonPath("$.fieldErrors[0].field") { value("productId") }
        }
        assertThat(remaining()).isEqualTo(10)
        assertThat(countRequests()).isZero()
    }

    @Test
    fun `different keys competing for one unit create one order`() {
        sql.update("UPDATE shipping_stock SET remaining_quantity = 1 WHERE product_id = ?", productId)
        val results = concurrent(8) { index ->
            try {
                orders.create(CUSTOMER, "stock-$index", request())
                "CREATED"
            } catch (exception: ApiException) {
                exception.error.code
            }
        }
        assertThat(results.count { it == "CREATED" }).isEqualTo(1)
        assertThat(results.count { it == "OUT_OF_STOCK" }).isEqualTo(7)
        assertThat(remaining()).isZero()
        assertThat(countOrders()).isEqualTo(1)
        assertThat(countRequests()).isEqualTo(1)
    }

    @Test
    fun `concurrent identical retries all return the same order with one deduction`() {
        val results = concurrent(8) { orders.create(CUSTOMER, "same-key", request()) }
        assertThat(results.toSet()).hasSize(1)
        assertThat(remaining()).isEqualTo(9)
        assertThat(countOrders()).isEqualTo(1)
        assertThat(countRequests()).isEqualTo(1)
    }

    @Test
    fun `database insert failure after deduction rolls back stock and key`() {
        sql.execute("ALTER TABLE shipping_order ADD CONSTRAINT reject_test_order CHECK (total <> 5500)")
        try {
            assertThrows<DataIntegrityViolationException> { orders.create(CUSTOMER, "retry-failure", request()) }
            assertThat(remaining()).isEqualTo(10)
            assertThat(countOrders()).isZero()
            assertThat(countRequests()).isZero()
        } finally {
            sql.execute("ALTER TABLE shipping_order DROP CONSTRAINT reject_test_order")
        }
        orders.create(CUSTOMER, "retry-failure", request())
        assertThat(remaining()).isEqualTo(9)
    }

    @Test
    fun `confirmed product and option prices remain locked until the transaction commits`() {
        val optionId = checkNotNull(
            sql.queryForObject("SELECT id FROM product_option WHERE product_id = ?", Long::class.java, productId),
        )
        val updates = listOf(
            "UPDATE product SET base_price = 3000 WHERE id = ?" to productId,
            "UPDATE product_option SET price_delta = 350 WHERE id = ?" to optionId,
        )
        transactions.executeWithoutResult {
            pricing.confirm(QuoteRequest(productId, 1, listOf(optionId)), 5800)
            val lockStates = concurrent(updates.size) { index ->
                val exception = assertThrows<DataAccessException> {
                    transactions.executeWithoutResult {
                        sql.execute("SET LOCAL lock_timeout = '500ms'")
                        val (statement, id) = updates[index]
                        sql.update(statement, id)
                    }
                }
                (exception.mostSpecificCause as SQLException).sqlState
            }
            assertThat(lockStates).containsOnly("55P03")
        }
        updates.forEach { (statement, id) -> assertThat(sql.update(statement, id)).isEqualTo(1) }
    }

    private fun request() = CreateOrderRequest(productId, 1, 5500)

    private fun postOrder(key: String?, body: String, token: String = TOKEN) = mvc.post("/api/orders") {
        header(HttpHeaders.AUTHORIZATION, "Bearer $token")
        if (key != null) header("Idempotency-Key", key)
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun remaining(): Int = checkNotNull(
        sql.queryForObject("SELECT remaining_quantity FROM shipping_stock WHERE product_id = ?", Int::class.java, productId),
    )

    private fun countOrders(): Int =
        checkNotNull(sql.queryForObject("SELECT count(*) FROM shipping_order", Int::class.java))

    private fun countRequests(): Int =
        checkNotNull(sql.queryForObject("SELECT count(*) FROM shipping_order_request", Int::class.java))

    private fun <T> concurrent(count: Int, action: (Int) -> T): List<T> {
        val ready = CountDownLatch(count)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(count)
        try {
            val futures = (0 until count).map { index ->
                pool.submit<T> {
                    ready.countDown()
                    check(start.await(10, TimeUnit.SECONDS))
                    action(index)
                }
            }
            check(ready.await(10, TimeUnit.SECONDS))
            start.countDown()
            return futures.map { it.get(20, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }

    companion object {
        private const val TOKEN = "shipping-test-customer"
        private const val OTHER_TOKEN = "shipping-test-other-customer"
        private val CUSTOMER = UUID.fromString("00000000-0000-0000-0000-000000000001")

        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            configureAccount(registry, 0, CUSTOMER.toString(), TOKEN)
            configureAccount(registry, 1, "00000000-0000-0000-0000-000000000002", OTHER_TOKEN)
        }

        private fun configureAccount(registry: DynamicPropertyRegistry, index: Int, id: String, token: String) {
            val prefix = "marry.access.accounts[$index]"
            registry.add("$prefix.id") { id }
            registry.add("$prefix.role") { "CUSTOMER" }
            registry.add("$prefix.token-sha256") {
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))
            }
        }
    }
}
