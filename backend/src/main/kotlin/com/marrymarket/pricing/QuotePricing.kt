package com.marrymarket.pricing

import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.catalog.ProductType
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.common.web.ApiFieldError
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
class QuotePricing(private val catalog: ProductCatalog) {
    fun quote(request: QuoteRequest): PriceSnapshot {
        validateSelection(request)
        return calculate(request)
    }

    private fun calculate(request: QuoteRequest): PriceSnapshot {
        val product = catalog.findDetail(request.productId)
            ?: throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))
        val requestedOptions = request.optionIds.toSet()
        val options = product.options.filter { it.id in requestedOptions }
            .map { PricedOption(it.id, it.name, it.priceDelta) }
        if (options.size != requestedOptions.size) {
            invalidOptions()
        }

        val shippingFee = if (product.type == ProductType.SHIPPING) SHIPPING_FEE else 0L
        val (unitPrice, subtotal, total) = try {
            val unitPrice = options.fold(product.basePrice) { sum, option ->
                Math.addExact(sum, option.unitPriceDelta)
            }
            val subtotal = Math.multiplyExact(unitPrice, request.quantity.toLong())
            Triple(unitPrice, subtotal, Math.addExact(subtotal, shippingFee))
        } catch (_: ArithmeticException) {
            invalidTotal()
        }
        if (total > MAX_TOTAL) invalidTotal()

        return PriceSnapshot(
            productId = product.id,
            productName = product.name,
            productType = product.type,
            baseUnitPrice = product.basePrice,
            options = options,
            quantity = request.quantity,
            unitPrice = unitPrice,
            subtotal = subtotal,
            shippingFee = shippingFee,
            total = total,
        )
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun confirm(request: QuoteRequest, confirmedTotal: Long, expectedType: ProductType? = null): PriceSnapshot {
        if (confirmedTotal !in 0..MAX_TOTAL) {
            invalidRequest(listOf(ApiFieldError("confirmedTotal", "Must be between 0 and $MAX_TOTAL KRW.")))
        }

        validateSelection(request)
        val options = request.optionIds.filterNotNull().toSet()
        val lockedOptions = catalog.lockPricing(request.productId, options)
            ?: throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))
        if (lockedOptions != options) invalidOptions()

        val latest = calculate(request)
        if (expectedType != null && latest.productType != expectedType) {
            invalidRequest(listOf(ApiFieldError("productId", "Select a product of type ${expectedType.name}.")))
        }
        if (latest.total != confirmedTotal) {
            throw ApiException(
                HttpStatus.CONFLICT,
                ApiError(
                    code = "PRICE_CHANGED",
                    message = "Confirm the latest total before retrying.",
                    details = PriceChangeDetails(latest),
                ),
            )
        }
        return latest
    }

    private fun validateSelection(request: QuoteRequest) {
        val errors = buildList {
            if (request.productId <= 0) add(ApiFieldError("productId", "Must be positive."))
            if (request.quantity !in 1..MAX_QUANTITY) {
                add(ApiFieldError("quantity", "Must be between 1 and $MAX_QUANTITY."))
            }
            when {
                request.optionIds.size > MAX_OPTIONS -> add(ApiFieldError("optionIds", "Select at most $MAX_OPTIONS options."))
                request.optionIds.any { it == null || it <= 0 } -> add(ApiFieldError("optionIds", "Option IDs must be positive."))
                request.optionIds.size != request.optionIds.toSet().size -> {
                    add(ApiFieldError("optionIds", "Each option can only be selected once."))
                }
            }
        }
        if (errors.isNotEmpty()) invalidRequest(errors)
    }

    private fun invalidRequest(errors: List<ApiFieldError>): Nothing =
        throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST, errors))

    private fun invalidOptions(): Nothing =
        invalidRequest(listOf(ApiFieldError("optionIds", "All options must belong to the product.")))

    private fun invalidTotal(): Nothing =
        invalidRequest(listOf(ApiFieldError("total", "Total must not exceed $MAX_TOTAL KRW.")))

    private companion object {
        const val MAX_QUANTITY = 100
        const val MAX_OPTIONS = 20
        const val MAX_TOTAL = 100_000_000L
        const val SHIPPING_FEE = 3_000L
    }
}
