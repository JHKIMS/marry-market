package com.marrymarket.catalog

import com.marrymarket.common.web.ApiException
import com.marrymarket.pricing.PriceChangeDetails
import com.marrymarket.pricing.QuotePricing
import com.marrymarket.pricing.QuoteRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.jdbc.Sql
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Transactional
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.security.MessageDigest
import java.sql.SQLException
import java.util.HexFormat

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Sql("/db/demo/catalog.sql")
class ProductCatalogTest @Autowired constructor(
    private val sql: JdbcTemplate,
    private val mvc: MockMvc,
    private val pricing: QuotePricing,
) {
    @Test
    fun `anonymous category listing returns filter choices`() {
        val wedding = categoryId("wedding-photography")
        val invitations = categoryId("invitations")

        mvc.get("/api/categories").andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(2) }
            jsonPath("$[0].id") { value(invitations) }
            jsonPath("$[0].slug") { value("invitations") }
            jsonPath("$[1].id") { value(wedding) }
            jsonPath("$[1].name") { value("본식 스냅") }
        }
    }

    @Test
    @Transactional
    fun `anonymous listing filters and pages in price order with stable ties`() {
        val shipping = productId("classic-invitation")
        val reservation = productId("ceremony-photo")
        val category = categoryId("invitations")
        val tiedProduct = checkNotNull(
            sql.queryForObject(
                """
                INSERT INTO product (category_id, slug, type, name, description, base_price)
                VALUES (?, 'tied-invitation', 'SHIPPING', '청첩장', '테스트', 2500)
                RETURNING id
                """.trimIndent(),
                Long::class.java,
                category,
            ),
        )

        assertPage("/api/products?size=1", shipping, 0, true)
        assertPage("/api/products?size=1&page=1", tiedProduct, 1, true)
        assertPage("/api/products?size=1&page=2", reservation, 2, false)
        assertPage("/api/products?size=1&sort=PRICE_DESC", reservation, 0, true)
        assertPage("/api/products?size=1&sort=PRICE_DESC&page=1", shipping, 1, true)
        assertPage("/api/products?size=1&sort=PRICE_DESC&page=2", tiedProduct, 2, false)
        assertPage("/api/products?categoryId=$category&size=1&page=1", tiedProduct, 1, false)
        mvc.get("/api/products?categoryId=${Long.MAX_VALUE}").andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
            jsonPath("$.hasNext") { value(false) }
        }
        mvc.get("/api/products?size=1&page=3").andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
            jsonPath("$.hasNext") { value(false) }
        }
    }

    @Test
    fun `keyword matches product and category names and composes with filters`() {
        val shipping = productId("classic-invitation")
        val reservation = productId("ceremony-photo")
        assertPage("/api/products?size=1&q=클래식", shipping, 0, false)
        assertPage("/api/products?size=1&q=본식 스냅&sort=PRICE_DESC", reservation, 0, false)
        mvc.get("/api/products?q=청첩장&categoryId=${categoryId("wedding-photography")}").andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
        mvc.get("/api/products") { param("q", "%") }.andExpect {
            status { isOk() }
            jsonPath("$.items") { isEmpty() }
        }
        mvc.get("/api/products") { param("q", "가".repeat(81)) }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }

    @Test
    @Transactional
    fun `shipping detail uses one PostgreSQL query with multiple options`() {
        val shipping = productId("classic-invitation")
        sql.update("INSERT INTO product_option (product_id, name, price_delta) VALUES (?, '리본', 200)", shipping)
        val queriesBefore = statementCount()

        mvc.get("/api/products/$shipping").andExpect {
            status { isOk() }
            jsonPath("$.type") { value("SHIPPING") }
            jsonPath("$.basePrice") { value(2500) }
            jsonPath("$.category.slug") { value("invitations") }
            jsonPath("$.attributes.paper") { value("무광") }
            jsonPath("$.options.length()") { value(2) }
            jsonPath("$.options[0].priceDelta") { value(300) }
            jsonPath("$.options[1].name") { value("리본") }
            jsonPath("$.shipping.remainingQuantity") { value(300) }
            jsonPath("$.reservation") { doesNotExist() }
        }

        assertThat(statementCount() - queriesBefore).isEqualTo(1L)
    }

    @Test
    @Transactional
    fun `reservation details return duration and handle empty options`() {
        val id = productId("ceremony-photo")
        sql.update("DELETE FROM product_option WHERE product_id = ?", id)
        mvc.get("/api/products/$id").andExpect {
            status { isOk() }
            jsonPath("$.type") { value("RESERVATION") }
            jsonPath("$.reservation.durationMinutes") { value(120) }
            jsonPath("$.shipping") { doesNotExist() }
            jsonPath("$.options") { isEmpty() }
        }
    }

    @Test
    fun `invalid parameters and missing detail use common errors`() {
        val invalid = listOf(
            "/api/products?page=-1" to "page",
            "/api/products?size=101" to "size",
            "/api/products?size=0" to "size",
            "/api/products?sort=UNKNOWN" to "sort",
            "/api/products?categoryId=0" to "categoryId",
            "/api/products/0" to "id",
        )
        for ((url, field) in invalid) {
            mvc.get(url).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_REQUEST") }
                jsonPath("$.fieldErrors[0].field") { value(field) }
            }
        }
        mvc.get("/api/products/${Long.MAX_VALUE}").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("NOT_FOUND") }
        }
    }

    @Test
    fun `PostgreSQL enforces option ownership and stock constraints`() {
        val shipping = productId("classic-invitation")
        val reservation = productId("ceremony-photo")

        assertConstraint("23503", "INSERT INTO product_option (product_id, name, price_delta) VALUES (?, 'X', 0)", Long.MAX_VALUE)
        assertConstraint("23505", "INSERT INTO product_option (product_id, name, price_delta) VALUES (?, '봉투 추가', 0)", shipping)
        assertConstraint("23514", "INSERT INTO product_option (product_id, name, price_delta) VALUES (?, 'X', -1)", shipping)
        assertConstraint("23514", "UPDATE shipping_stock SET remaining_quantity = -1 WHERE product_id = ?", shipping)
        assertConstraint("23505", "INSERT INTO shipping_stock (product_id, remaining_quantity) VALUES (?, 1)", shipping)
        assertConstraint("23503", "INSERT INTO shipping_stock (product_id, remaining_quantity) VALUES (?, 1)", reservation)
    }

    @Test
    fun `authenticated quote API calculates real catalog prices and rejects fractional quantities`() {
        val productId = productId("classic-invitation")
        val body = """{"productId":$productId,"quantity":2}"""
        mvc.post("/api/quotes") {
            contentType = MediaType.APPLICATION_JSON
            content = body
        }.andExpect { status { isUnauthorized() } }

        mvc.post("/api/quotes") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN")
            contentType = MediaType.APPLICATION_JSON
            content = body
        }.andExpect {
            status { isOk() }
            jsonPath("$.productName") { value("클래식 청첩장") }
            jsonPath("$.total") { value(8000) }
        }

        mvc.post("/api/quotes") {
            header(HttpHeaders.AUTHORIZATION, "Bearer $CUSTOMER_TOKEN")
            contentType = MediaType.APPLICATION_JSON
            content = """{"productId":$productId,"quantity":1.5}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }

    @Test
    @Transactional
    fun `confirmation recalculates after a catalog price change and returns the latest snapshot`() {
        val productId = productId("classic-invitation")
        val selection = QuoteRequest(productId, 2)
        val original = pricing.quote(selection)
        assertThat(pricing.confirm(selection, original.total)).isEqualTo(original)

        sql.update("UPDATE product SET base_price = 3000 WHERE id = ?", productId)
        val latest = pricing.confirm(selection, 9_000)
        val changed = assertThrows<ApiException> { pricing.confirm(selection, original.total) }
        assertThat(changed.status).isEqualTo(HttpStatus.CONFLICT)
        assertThat(changed.error.code).isEqualTo("PRICE_CHANGED")
        assertThat(changed.error.details).isEqualTo(PriceChangeDetails(latest))
        assertThat(latest.baseUnitPrice).isEqualTo(3_000)
    }

    private fun assertPage(url: String, id: Long, page: Int, next: Boolean) {
        mvc.get(url).andExpect {
            status { isOk() }
            jsonPath("$.items.length()") { value(1) }
            jsonPath("$.items[0].id") { value(id.toInt()) }
            jsonPath("$.page") { value(page) }
            jsonPath("$.size") { value(1) }
            jsonPath("$.hasNext") { value(next) }
        }
    }

    private fun productId(slug: String): Long =
        checkNotNull(sql.queryForObject("SELECT id FROM product WHERE slug = ?", Long::class.java, slug))

    private fun categoryId(slug: String): Long =
        checkNotNull(sql.queryForObject("SELECT id FROM category WHERE slug = ?", Long::class.java, slug))

    private fun assertConstraint(state: String, statement: String, id: Long) {
        val exception = assertThrows<DataIntegrityViolationException> { sql.update(statement, id) }
        assertThat((exception.mostSpecificCause as SQLException).sqlState).isEqualTo(state)
    }

    private fun statementCount(): Long =
        checkNotNull(
            sql.queryForObject(
                "SELECT coalesce(sum(calls), 0) FROM pg_stat_statements WHERE query LIKE 'SELECT p.id, p.name, p.type,%'",
                Long::class.java,
            ),
        )

    companion object {
        private const val CUSTOMER_TOKEN = "catalog-quote-customer"

        @JvmStatic
        @DynamicPropertySource
        fun credentials(registry: DynamicPropertyRegistry) {
            registry.add("marry.access.accounts[0].id") { "00000000-0000-0000-0000-000000000001" }
            registry.add("marry.access.accounts[0].role") { "CUSTOMER" }
            registry.add("marry.access.accounts[0].token-sha256") {
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(CUSTOMER_TOKEN.toByteArray()))
            }
        }

        @Container
        @ServiceConnection
        @JvmField
        val postgres = PostgreSQLContainer("postgres:17")
            .withCommand("postgres", "-c", "shared_preload_libraries=pg_stat_statements")
            .withInitScript("db/test/enable_statement_stats.sql")
    }
}
