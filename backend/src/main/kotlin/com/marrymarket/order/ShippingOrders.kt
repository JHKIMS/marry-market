package com.marrymarket.order

import com.marrymarket.catalog.ProductType
import com.marrymarket.common.cache.ReadModelChanged
import com.marrymarket.common.idempotency.Idempotency
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.pricing.QuotePricing
import com.marrymarket.pricing.QuoteRequest
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ShippingOrders(
    private val orders: ShippingOrderRepository,
    private val pricing: QuotePricing,
    private val events: ApplicationEventPublisher,
) {
    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun create(customerId: UUID, key: String, request: CreateOrderRequest): ShippingOrder {
        Idempotency.validateKey(key)
        val id = UUID.randomUUID()
        val fingerprint = Idempotency.fingerprint(request.productId, request.quantity, request.confirmedTotal, request.optionIds)
        if (!orders.claim(customerId, key, fingerprint, id)) {
            val (originalFingerprint, originalOrder) = orders.findRequest(customerId, key)
            Idempotency.requireSameRequest(originalFingerprint, fingerprint, "order")
            return originalOrder
        }

        val selection = QuoteRequest(request.productId, request.quantity, request.optionIds)
        val snapshot = pricing.confirm(selection, request.confirmedTotal, ProductType.SHIPPING)

        if (!orders.deductStock(snapshot.productId, snapshot.quantity)) {
            throw ApiException(HttpStatus.CONFLICT, ApiError("OUT_OF_STOCK", "Insufficient shipping stock."))
        }
        return orders.insert(id, customerId, snapshot).also {
            events.publishEvent(ReadModelChanged("product:${snapshot.productId}"))
        }
    }

    fun hasReviewablePurchase(customerId: UUID, productId: Long): Boolean =
        orders.hasReviewablePurchase(customerId, productId)

    internal fun adminHistory(customerId: UUID?, page: Int, size: Int): OrderPage =
        orders.history(customerId, page, size)

    fun history(customerId: UUID, page: Int, size: Int): OrderPage = orders.history(customerId, page, size)
}
