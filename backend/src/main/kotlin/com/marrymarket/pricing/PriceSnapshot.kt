package com.marrymarket.pricing

import com.marrymarket.catalog.ProductType

data class QuoteRequest(
    val productId: Long,
    val quantity: Int,
    val optionIds: List<Long?> = emptyList(),
)

data class PriceSnapshot(
    val productId: Long,
    val productName: String,
    val productType: ProductType,
    val baseUnitPrice: Long,
    val options: List<PricedOption>,
    val quantity: Int,
    val unitPrice: Long,
    val subtotal: Long,
    val shippingFee: Long,
    val total: Long,
    val currency: String = "KRW",
)

data class PricedOption(val id: Long, val name: String, val unitPriceDelta: Long)

data class PriceChangeDetails(val latestQuote: PriceSnapshot)
