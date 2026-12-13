package com.marrymarket.reservation

import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.catalog.ProductType
import com.marrymarket.common.idempotency.Idempotency
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.common.web.ApiFieldError
import com.marrymarket.identity.CustomerAccess
import com.marrymarket.pricing.QuotePricing
import com.marrymarket.pricing.QuoteRequest
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
internal class Reservations(
    private val repository: ReservationRepository,
    private val catalog: ProductCatalog,
    private val pricing: QuotePricing,
    private val access: CustomerAccess,
) {
    fun slots(productId: Long, from: LocalDate, to: LocalDate): List<SlotView> {
        if (from.year !in 1..9999 || to.year !in 1..9999 || ChronoUnit.DAYS.between(from, to) !in 1..31) {
            invalid("to", "Use a date range between 1 and 31 days.")
        }
        val product = catalog.findDetail(productId) ?: notFound()
        if (product.type != ProductType.RESERVATION) invalid("productId", "Select a reservation product.")
        val zone = ZoneId.of("Asia/Seoul")
        return repository.slots(productId, from.atStartOfDay(zone).toInstant(), to.atStartOfDay(zone).toInstant())
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun create(customerId: UUID, key: String, request: CreateReservationRequest): ReservationView {
        Idempotency.validateKey(key)
        if (request.slotId <= 0) invalid("slotId", "Must be positive.")
        val id = UUID.randomUUID()
        val fingerprint = Idempotency.fingerprint(
            request.productId, request.quantity, request.confirmedTotal, request.optionIds, request.slotId,
        )
        if (!repository.claim(customerId, key, fingerprint, id)) {
            val (originalFingerprint, originalReservation) = repository.findRequest(customerId, key)
            Idempotency.requireSameRequest(originalFingerprint, fingerprint, "reservation")
            return originalReservation.copy(status = ReservationStatus.CONFIRMED, cancelledAt = null)
        }

        val selection = QuoteRequest(request.productId, request.quantity, request.optionIds)
        val snapshot = pricing.confirm(selection, request.confirmedTotal, ProductType.RESERVATION)
        if (!repository.hasSlot(snapshot.productId, request.slotId)) {
            invalid("slotId", "Select a slot belonging to the product.")
        }
        val window = repository.deductSlot(snapshot.productId, request.slotId, snapshot.quantity)
            ?: conflict("OUT_OF_STOCK", "The slot has started or does not have enough capacity.")
        return repository.insert(id, customerId, request.slotId, window, snapshot)
    }

    fun hasReviewablePurchase(customerId: UUID, productId: Long): Boolean =
        repository.hasReviewablePurchase(customerId, productId)

    internal fun adminHistory(customerId: UUID?, page: Int, size: Int): ReservationPage =
        repository.history(customerId, page, size)

    fun history(customerId: UUID, page: Int, size: Int): ReservationPage = repository.history(customerId, page, size)

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun cancel(authentication: Authentication, id: UUID): ReservationView {
        val owned = repository.find(id) ?: notFound()
        access.requireOwner(authentication, owned.customerId)
        if (owned.view.status == ReservationStatus.CANCELLED) return owned.view

        val cancelled = repository.cancel(id, owned.customerId)
        if (cancelled != null) {
            repository.restoreSlot(cancelled.slotId, cancelled.priceSnapshot.quantity)
            return cancelled
        }

        val latest = repository.find(id)?.view ?: notFound()
        if (latest.status == ReservationStatus.CANCELLED) return latest
        conflict("CANCEL_WINDOW_CLOSED", "Cancellation is allowed until more than 24 hours before the slot starts.")
    }

    private fun invalid(field: String, message: String): Nothing =
        throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST, listOf(ApiFieldError(field, message))))

    private fun notFound(): Nothing = throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))

    private fun conflict(code: String, message: String): Nothing = throw ApiException(HttpStatus.CONFLICT, ApiError(code, message))
}
