package com.marrymarket.reservation

import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.catalog.ProductType
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.common.web.ApiFieldError
import jakarta.validation.constraints.Positive
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal data class SlotInput(val startsAt: Instant, val endsAt: Instant, @field:Positive val capacity: Int)
internal data class SlotCapacityInput(@field:Positive val capacity: Int)
internal data class ManagedSlot(val id: Long, val startsAt: Instant, val endsAt: Instant, val capacity: Int, val remainingQuantity: Int)

internal data class ManagedSlotPage(val items: List<ManagedSlot>, val page: Int, val size: Int, val hasNext: Boolean)

@Service
internal class SlotManagement(private val jdbc: NamedParameterJdbcTemplate, private val catalog: ProductCatalog) {
    private val slotRow = RowMapper { row, _ ->
        ManagedSlot(
            row.getLong("id"), row.getObject("starts_at", OffsetDateTime::class.java).toInstant(),
            row.getObject("ends_at", OffsetDateTime::class.java).toInstant(),
            row.getInt("capacity"), row.getInt("remaining_quantity"),
        )
    }

    fun list(productId: Long, page: Int, size: Int): ManagedSlotPage {
        val product = catalog.findDetail(productId) ?: notFound()
        if (product.type != ProductType.RESERVATION) invalid("productId", "A reservation product is required.")
        val rows = jdbc.query(
            """
            SELECT * FROM reservation_slot WHERE product_id = :productId
            ORDER BY starts_at DESC, id DESC LIMIT :limit OFFSET :offset
            """.trimIndent(),
            mapOf("productId" to productId, "limit" to size + 1, "offset" to page.toLong() * size), slotRow,
        )
        return ManagedSlotPage(rows.take(size), page, size, rows.size > size)
    }

    @Transactional
    fun create(productId: Long, input: SlotInput): ManagedSlot {
        val product = catalog.findDetail(productId) ?: notFound()
        if (product.type != ProductType.RESERVATION) invalid("productId", "A reservation product is required.")
        if (input.startsAt >= input.endsAt) invalid("endsAt", "The end must follow the start.")
        if (input.startsAt <= Instant.now()) invalid("startsAt", "The slot must start in the future.")
        return jdbc.query(
            """
            INSERT INTO reservation_slot (product_id, starts_at, ends_at, capacity, remaining_quantity)
            VALUES (:productId, :startsAt, :endsAt, :capacity, :capacity)
            ON CONFLICT (product_id, starts_at) DO NOTHING RETURNING *
            """.trimIndent(),
            mapOf("productId" to productId, "startsAt" to input.startsAt.atOffset(ZoneOffset.UTC),
                "endsAt" to input.endsAt.atOffset(ZoneOffset.UTC), "capacity" to input.capacity), slotRow,
        ).singleOrNull() ?: conflict("SLOT_START_EXISTS", "A slot already starts at this time.")
    }

    @Transactional
    fun updateCapacity(productId: Long, slotId: Long, capacity: Int): ManagedSlot {
        val params = mapOf("productId" to productId, "slotId" to slotId, "capacity" to capacity)
        val slot = jdbc.query(
            "SELECT * FROM reservation_slot WHERE product_id = :productId AND id = :slotId FOR UPDATE",
            params, slotRow,
        ).singleOrNull() ?: notFound()
        val booked = slot.capacity - slot.remainingQuantity
        if (capacity < booked) conflict("CAPACITY_BELOW_BOOKINGS", "Capacity cannot be lower than the booked quantity.")
        return jdbc.query(
            """
            UPDATE reservation_slot SET capacity = :capacity, remaining_quantity = :remaining
            WHERE product_id = :productId AND id = :slotId RETURNING *
            """.trimIndent(), params + ("remaining" to capacity - booked), slotRow,
        ).single()
    }

    private fun invalid(field: String, message: String): Nothing =
        throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST, listOf(ApiFieldError(field, message))))

    private fun notFound(): Nothing = throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))

    private fun conflict(code: String, message: String): Nothing = throw ApiException(HttpStatus.CONFLICT, ApiError(code, message))
}
