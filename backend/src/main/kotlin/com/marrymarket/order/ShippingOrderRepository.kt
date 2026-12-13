package com.marrymarket.order

import com.fasterxml.jackson.databind.ObjectMapper
import com.marrymarket.pricing.PriceSnapshot
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
class ShippingOrderRepository(private val jdbc: NamedParameterJdbcTemplate, private val mapper: ObjectMapper) {
    private val orderRow = RowMapper { row, _ ->
        ShippingOrder(
            id = row.getObject("id", UUID::class.java),
            createdAt = row.getObject("created_at", OffsetDateTime::class.java).toInstant(),
            priceSnapshot = mapper.readValue(row.getString("price_snapshot"), PriceSnapshot::class.java),
        )
    }

    fun claim(customerId: UUID, key: String, fingerprint: String, orderId: UUID): Boolean =
        jdbc.update(
            """
            INSERT INTO shipping_order_request (customer_id, idempotency_key, request_fingerprint, order_id)
            VALUES (:customerId, :key, :fingerprint, :orderId)
            ON CONFLICT (customer_id, idempotency_key) DO NOTHING
            """.trimIndent(),
            mapOf("customerId" to customerId, "key" to key, "fingerprint" to fingerprint, "orderId" to orderId),
        ) == 1

    fun findRequest(customerId: UUID, key: String): Pair<String, ShippingOrder> = jdbc.query(
        """
        SELECT r.request_fingerprint, o.id, o.created_at, o.price_snapshot
        FROM shipping_order_request r
        JOIN shipping_order o ON o.customer_id = r.customer_id AND o.id = r.order_id
        WHERE r.customer_id = :customerId AND r.idempotency_key = :key
        """.trimIndent(),
        mapOf("customerId" to customerId, "key" to key),
    ) { row, index ->
        row.getString("request_fingerprint") to checkNotNull(orderRow.mapRow(row, index))
    }.single()

    fun deductStock(productId: Long, quantity: Int): Boolean = jdbc.update(
        """
        UPDATE shipping_stock
        SET remaining_quantity = remaining_quantity - :quantity
        WHERE product_id = :productId AND remaining_quantity >= :quantity
        """.trimIndent(),
        mapOf("productId" to productId, "quantity" to quantity),
    ) == 1

    fun insert(id: UUID, customerId: UUID, snapshot: PriceSnapshot): ShippingOrder = jdbc.query(
        """
        INSERT INTO shipping_order (id, customer_id, product_id, quantity, total, price_snapshot)
        VALUES (:id, :customerId, :productId, :quantity, :total, CAST(:snapshot AS jsonb))
        RETURNING id, created_at, price_snapshot
        """.trimIndent(),
        mapOf(
            "id" to id,
            "customerId" to customerId,
            "productId" to snapshot.productId,
            "quantity" to snapshot.quantity,
            "total" to snapshot.total,
            "snapshot" to mapper.writeValueAsString(snapshot),
        ),
        orderRow,
    ).single()

    fun hasReviewablePurchase(customerId: UUID, productId: Long): Boolean = jdbc.queryForObject(
        """
        SELECT EXISTS (
            SELECT 1 FROM shipping_order WHERE customer_id = :customerId AND product_id = :productId
        )
        """.trimIndent(),
        mapOf("customerId" to customerId, "productId" to productId),
        Boolean::class.java,
    ) == true

    fun history(customerId: UUID?, page: Int, size: Int): OrderPage {
        val filter = if (customerId == null) "" else "WHERE customer_id = :customerId"
        val orders = jdbc.query(
            """
            SELECT id, created_at, price_snapshot
            FROM shipping_order
            $filter
            ORDER BY created_at DESC, id DESC
            LIMIT :limit OFFSET :offset
            """.trimIndent(),
            mapOf("customerId" to customerId, "limit" to size + 1, "offset" to page.toLong() * size),
            orderRow,
        )
        return OrderPage(orders.take(size), page, size, orders.size > size)
    }
}
