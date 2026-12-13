package com.marrymarket.review

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.catalog.ProductType
import com.marrymarket.common.cache.ReadCache
import com.marrymarket.common.cache.ReadModelChanged
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.identity.CustomerAccess
import com.marrymarket.order.ShippingOrders
import com.marrymarket.reservation.Reservations
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

internal data class ReviewInput(
    @field:Min(1) @field:Max(5) val rating: Int,
    @field:NotBlank @field:Size(max = 2000) val content: String,
)

internal data class ReviewView(val id: UUID, val rating: Int, val content: String, val createdAt: Instant, val updatedAt: Instant)
internal data class ReviewSummary(val reviewCount: Long, val averageRating: BigDecimal?)
internal data class ReviewPage(val summary: ReviewSummary, val items: List<ReviewView>, val page: Int, val size: Int, val hasNext: Boolean)
internal data class MyReview(val eligible: Boolean, val review: ReviewView?)

@Service
internal class Reviews(
    private val repository: ReviewRepository,
    private val catalog: ProductCatalog,
    private val orders: ShippingOrders,
    private val reservations: Reservations,
    private val access: CustomerAccess,
    private val events: ApplicationEventPublisher,
) {
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun list(productId: Long, page: Int, size: Int): ReviewPage {
        val summary = repository.summary(productId) ?: notFound()
        val rows = repository.list(productId, page, size)
        return ReviewPage(summary, rows.take(size), page, size, rows.size > size)
    }

    fun mine(productId: Long, customerId: UUID): MyReview = MyReview(
        eligible(productId, customerId), repository.findMine(productId, customerId),
    )

    @Transactional
    fun create(productId: Long, customerId: UUID, input: ReviewInput): ReviewView {
        if (!eligible(productId, customerId)) {
            throw ApiException(HttpStatus.FORBIDDEN, ApiError("REVIEW_NOT_ELIGIBLE", "An eligible purchase is required."))
        }
        val review = repository.insert(productId, customerId, input)
            ?: throw ApiException(HttpStatus.CONFLICT, ApiError("REVIEW_ALREADY_EXISTS", "A review already exists for this product."))
        changed(productId)
        return review
    }

    @Transactional
    fun update(authentication: Authentication, id: UUID, input: ReviewInput): ReviewView {
        val (owner, productId) = repository.owner(id) ?: notFound()
        access.requireOwner(authentication, owner)
        val review = repository.update(id, owner, input) ?: notFound()
        changed(productId)
        return review
    }

    @Transactional
    fun delete(authentication: Authentication, id: UUID) {
        val (owner, productId) = repository.owner(id) ?: notFound()
        access.requireOwner(authentication, owner)
        if (!repository.delete(id, owner)) notFound()
        changed(productId)
    }

    private fun changed(productId: Long) = events.publishEvent(ReadModelChanged("reviews:$productId"))

    private fun eligible(productId: Long, customerId: UUID): Boolean =
        when (catalog.findDetail(productId)?.type ?: notFound()) {
            ProductType.SHIPPING -> orders.hasReviewablePurchase(customerId, productId)
            ProductType.RESERVATION -> reservations.hasReviewablePurchase(customerId, productId)
        }

    private fun notFound(): Nothing = throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))
}

@Tag(name = "리뷰", description = "상품 리뷰와 평점을 조회하고 본인 리뷰를 관리합니다.")
@RestController
internal class ReviewController(
    private val reviews: Reviews,
    private val access: CustomerAccess,
    private val cache: ReadCache,
) {
    @GetMapping("/api/products/{id}/reviews")
    @Operation(summary = "상품 리뷰 목록과 평점 조회")
    fun list(
        @PathVariable("id") @Positive id: Long,
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        response: HttpServletResponse,
    ): ReviewPage {
        if (page != 0 || size !in listOf(5, 10, 20)) return reviews.list(id, page, size)
        return checkNotNull(cache.read<ReviewPage>("reviews", "reviews:$id", response, size.toString()) {
            reviews.list(id, page, size)
        })
    }

    @GetMapping("/api/products/{id}/reviews/mine")
    @Operation(summary = "내 리뷰와 작성 자격 조회")
    fun mine(authentication: Authentication, @PathVariable("id") @Positive id: Long): MyReview =
        reviews.mine(id, access.customerId(authentication))

    @PostMapping("/api/products/{id}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "상품 리뷰 작성")
    fun create(authentication: Authentication, @PathVariable("id") @Positive id: Long, @Valid @RequestBody input: ReviewInput): ReviewView =
        reviews.create(id, access.customerId(authentication), input)

    @PutMapping("/api/reviews/{id}")
    @Operation(summary = "내 리뷰 수정")
    fun update(authentication: Authentication, @PathVariable("id") id: UUID, @Valid @RequestBody input: ReviewInput): ReviewView =
        reviews.update(authentication, id, input)

    @DeleteMapping("/api/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "내 리뷰 삭제")
    fun delete(authentication: Authentication, @PathVariable("id") id: UUID) = reviews.delete(authentication, id)
}
