package com.marrymarket.reservation

import com.marrymarket.pricing.PriceSnapshot
import java.time.Instant
import java.util.UUID

data class CreateReservationRequest(
    val productId: Long,
    val slotId: Long,
    val quantity: Int,
    val confirmedTotal: Long,
    val optionIds: List<Long?> = emptyList(),
)

data class SlotView(
    val id: Long,
    val startsAt: Instant,
    val endsAt: Instant,
    val remainingQuantity: Int,
    val available: Boolean,
)

enum class ReservationStatus { CONFIRMED, CANCELLED }

data class ReservationView(
    val id: UUID,
    val slotId: Long,
    val startsAt: Instant,
    val endsAt: Instant,
    val createdAt: Instant,
    val status: ReservationStatus,
    val cancelledAt: Instant?,
    val priceSnapshot: PriceSnapshot,
)

data class ReservationPage(val items: List<ReservationView>, val page: Int, val size: Int, val hasNext: Boolean)

internal data class SlotWindow(val startsAt: Instant, val endsAt: Instant)
internal data class OwnedReservation(val customerId: UUID, val view: ReservationView)
