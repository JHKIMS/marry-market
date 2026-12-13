package com.marrymarket.order

import com.marrymarket.pricing.PriceSnapshot
import java.time.Instant
import java.util.UUID

data class CreateOrderRequest(
    val productId: Long,
    val quantity: Int,
    val confirmedTotal: Long,
    val optionIds: List<Long?> = emptyList(),
)

data class ShippingOrder(
    val id: UUID,
    val createdAt: Instant,
    val priceSnapshot: PriceSnapshot,
)

data class OrderPage(val items: List<ShippingOrder>, val page: Int, val size: Int, val hasNext: Boolean)
