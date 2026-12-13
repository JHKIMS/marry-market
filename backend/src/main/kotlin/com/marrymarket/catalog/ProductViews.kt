package com.marrymarket.catalog

import com.fasterxml.jackson.databind.JsonNode
import io.swagger.v3.oas.annotations.media.Schema

enum class ProductType { SHIPPING, RESERVATION }

enum class PriceSort { PRICE_ASC, PRICE_DESC }

data class CategoryView(val id: Long, val slug: String, val name: String)

data class ProductSummary(
    val id: Long,
    val name: String,
    val type: ProductType,
    val basePrice: Long,
    val category: CategoryView,
)

data class ProductPage(
    val items: List<ProductSummary>,
    val page: Int,
    val size: Int,
    val hasNext: Boolean,
)

data class ProductDetail(
    val id: Long,
    val name: String,
    val type: ProductType,
    val basePrice: Long,
    val category: CategoryView,
    val description: String,
    val attributes: JsonNode,
    val options: List<ProductOptionView>,
    val shipping: ShippingView?,
    val reservation: ReservationView?,
)

data class ProductOptionView(val id: Long, val name: String, val priceDelta: Long)
data class ShippingView(val remainingQuantity: Int)
@Schema(name = "ProductReservationView")
data class ReservationView(val durationMinutes: Int)
