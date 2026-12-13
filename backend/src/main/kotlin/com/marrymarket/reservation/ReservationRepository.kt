package com.marrymarket.reservation

import com.fasterxml.jackson.databind.ObjectMapper
import com.marrymarket.pricing.PriceSnapshot
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
internal class ReservationRepository(private val jdbc: NamedParameterJdbcTemplate, private val mapper: ObjectMapper) {
    private val reservationRow = RowMapper { row, _ ->
        ReservationView(
            id = row.getObject("id", UUID::class.java),
            slotId = row.getLong("slot_id"),
            startsAt = row.instant("starts_at"),
            endsAt = row.instant("ends_at"),
            createdAt = row.instant("created_at"),
            status = ReservationStatus.valueOf(row.getString("status")),
            cancelledAt = row.getObject("cancelled_at", OffsetDateTime::class.java)?.toInstant(),
            priceSnapshot = mapper.readValue(row.getString("price_snapshot"), PriceSnapshot::class.java),
        )
    }

    fun slots(productId: Long, from: Instant, to: Instant): List<SlotView> = jdbc.query(
        """
        SELECT id, starts_at, ends_at, remaining_quantity,
               starts_at > statement_timestamp() AND remaining_quantity > 0 AS available
        FROM reservation_slot
        WHERE product_id = :productId AND starts_at >= :from AND starts_at < :to
        ORDER BY starts_at, id
        """.trimIndent(),
        mapOf("productId" to productId, "from" to from.atOffset(ZoneOffset.UTC), "to" to to.atOffset(ZoneOffset.UTC)),
    ) { row, _ ->
        SlotView(
            id = row.getLong("id"),
            startsAt = row.instant("starts_at"),
            endsAt = row.instant("ends_at"),
            remainingQuantity = row.getInt("remaining_quantity"),
            available = row.getBoolean("available"),
        )
    }

    fun claim(customerId: UUID, key: String, fingerprint: String, id: UUID): Boolean = jdbc.update(
        """
        INSERT INTO reservation_request (customer_id, idempotency_key, request_fingerprint, reservation_id)
        VALUES (:customerId, :key, :fingerprint, :id)
        ON CONFLICT (customer_id, idempotency_key) DO NOTHING
        """.trimIndent(),
        mapOf("customerId" to customerId, "key" to key, "fingerprint" to fingerprint, "id" to id),
    ) == 1

    fun findRequest(customerId: UUID, key: String): Pair<String, ReservationView> = jdbc.query(
        """
        SELECT req.request_fingerprint, r.*
        FROM reservation_request req
        JOIN reservation r ON r.customer_id = req.customer_id AND r.id = req.reservation_id
        WHERE req.customer_id = :customerId AND req.idempotency_key = :key
        """.trimIndent(),
        mapOf("customerId" to customerId, "key" to key),
    ) { row, index ->
        row.getString("request_fingerprint") to checkNotNull(reservationRow.mapRow(row, index))
    }.single()

    fun hasSlot(productId: Long, slotId: Long): Boolean = jdbc.queryForList(
        "SELECT id FROM reservation_slot WHERE product_id = :productId AND id = :slotId",
        mapOf("productId" to productId, "slotId" to slotId),
        Long::class.java,
    ).isNotEmpty()

    fun deductSlot(productId: Long, slotId: Long, quantity: Int): SlotWindow? = jdbc.query(
        """
        UPDATE reservation_slot
        SET remaining_quantity = remaining_quantity - :quantity
        WHERE product_id = :productId AND id = :slotId
          AND remaining_quantity >= :quantity AND starts_at > clock_timestamp()
        RETURNING starts_at, ends_at
        """.trimIndent(),
        mapOf("productId" to productId, "slotId" to slotId, "quantity" to quantity),
    ) { row, _ -> SlotWindow(row.instant("starts_at"), row.instant("ends_at")) }.singleOrNull()

    fun insert(id: UUID, customerId: UUID, slotId: Long, window: SlotWindow, snapshot: PriceSnapshot): ReservationView =
        jdbc.query(
            """
            INSERT INTO reservation (id, customer_id, product_id, slot_id, starts_at, ends_at, quantity, total, price_snapshot)
            VALUES (:id, :customerId, :productId, :slotId, :startsAt, :endsAt, :quantity, :total, CAST(:snapshot AS jsonb))
            RETURNING *
            """.trimIndent(),
            mapOf(
                "id" to id, "customerId" to customerId, "productId" to snapshot.productId, "slotId" to slotId,
                "startsAt" to window.startsAt.atOffset(ZoneOffset.UTC), "endsAt" to window.endsAt.atOffset(ZoneOffset.UTC),
                "quantity" to snapshot.quantity, "total" to snapshot.total, "snapshot" to mapper.writeValueAsString(snapshot),
            ),
            reservationRow,
        ).single()

    fun find(id: UUID): OwnedReservation? = jdbc.query(
        "SELECT * FROM reservation WHERE id = :id", mapOf("id" to id),
    ) { row, index ->
        OwnedReservation(row.getObject("customer_id", UUID::class.java), checkNotNull(reservationRow.mapRow(row, index)))
    }.singleOrNull()

    fun cancel(id: UUID, customerId: UUID): ReservationView? = jdbc.query(
        """
        UPDATE reservation SET status = 'CANCELLED', cancelled_at = clock_timestamp()
        WHERE id = :id AND customer_id = :customerId AND status = 'CONFIRMED'
          AND starts_at > clock_timestamp() + INTERVAL '24 hours'
        RETURNING *
        """.trimIndent(),
        mapOf("id" to id, "customerId" to customerId),
        reservationRow,
    ).singleOrNull()

    fun restoreSlot(id: Long, quantity: Int) {
        check(jdbc.update(
            "UPDATE reservation_slot SET remaining_quantity = remaining_quantity + :quantity WHERE id = :id",
            mapOf("id" to id, "quantity" to quantity),
        ) == 1)
    }

    fun hasReviewablePurchase(customerId: UUID, productId: Long): Boolean = jdbc.queryForObject(
        """
        SELECT EXISTS (
            SELECT 1 FROM reservation WHERE customer_id = :customerId AND product_id = :productId AND status = 'CONFIRMED' AND ends_at <= statement_timestamp()
        )
        """.trimIndent(),
        mapOf("customerId" to customerId, "productId" to productId),
        Boolean::class.java,
    ) == true

    fun history(customerId: UUID?, page: Int, size: Int): ReservationPage {
        val filter = if (customerId == null) "" else "WHERE customer_id = :customerId"
        val results = jdbc.query(
            """
            SELECT * FROM reservation $filter
            ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset
            """.trimIndent(),
            mapOf("customerId" to customerId, "limit" to size + 1, "offset" to page.toLong() * size),
            reservationRow,
        )
        return ReservationPage(results.take(size), page, size, results.size > size)
    }

    private fun ResultSet.instant(column: String): Instant = getObject(column, OffsetDateTime::class.java).toInstant()
}
