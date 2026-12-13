package com.marrymarket.pricing

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.marrymarket.catalog.CategoryView
import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.catalog.ProductDetail
import com.marrymarket.catalog.ProductOptionView
import com.marrymarket.catalog.ProductType
import com.marrymarket.common.web.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.http.HttpStatus

class QuotePricingTest {
    private val catalog = mock(ProductCatalog::class.java)
    private val pricing = QuotePricing(catalog)

    @Test
    fun `shipping prices include per-unit options and one flat shipping fee`() {
        `when`(catalog.findDetail(1)).thenReturn(product())
        val quote = pricing.quote(QuoteRequest(1, 3, listOf(11L, 10L)))

        assertThat(quote).isEqualTo(pricing.quote(QuoteRequest(1, 3, listOf(10L, 11L))))
        assertThat(quote.baseUnitPrice).isEqualTo(2_500)
        assertThat(quote.unitPrice).isEqualTo(3_000)
        assertThat(quote.subtotal).isEqualTo(9_000)
        assertThat(quote.shippingFee).isEqualTo(3_000)
        assertThat(quote.total).isEqualTo(12_000)
        assertThat(quote.options).containsExactly(PricedOption(10, "봉투", 300), PricedOption(11, "리본", 200))
    }

    @Test
    fun `reservation with no options has no shipping fee`() {
        `when`(catalog.findDetail(1)).thenReturn(product(type = ProductType.RESERVATION))
        val quote = pricing.quote(QuoteRequest(1, 2))

        assertThat(quote.shippingFee).isZero()
        assertThat(quote.options).isEmpty()
        assertThat(quote.total).isEqualTo(5_000)
    }

    @Test
    fun `missing products and foreign options are rejected`() {
        val missing = assertThrows<ApiException> { pricing.quote(QuoteRequest(2, 1)) }
        assertThat(missing.status).isEqualTo(HttpStatus.NOT_FOUND)
        `when`(catalog.findDetail(1)).thenReturn(product())
        val foreign = assertThrows<ApiException> { pricing.quote(QuoteRequest(1, 1, listOf(10L, 12L))) }
        assertThat(foreign.error.fieldErrors.single().field).isEqualTo("optionIds")
    }

    @Test
    fun `invalid quantities and option selections are rejected before reading catalog`() {
        val requests = listOf(
            QuoteRequest(0, 1),
            QuoteRequest(1, 0),
            QuoteRequest(1, 101),
            QuoteRequest(1, 1, listOf(10L, 10L)),
            QuoteRequest(1, 1, listOf(0L)),
            QuoteRequest(1, 1, listOf(null)),
            QuoteRequest(1, 1, (1L..21L).toList()),
        )

        for (request in requests) {
            assertThat(assertThrows<ApiException> { pricing.quote(request) }.status).isEqualTo(HttpStatus.BAD_REQUEST)
        }
        verifyNoInteractions(catalog)
    }

    @Test
    fun `total cap includes shipping and rejects both excess and arithmetic overflow`() {
        `when`(catalog.findDetail(1)).thenReturn(product(basePrice = 99_997_000))
        assertThat(pricing.quote(QuoteRequest(1, 1)).total).isEqualTo(100_000_000)

        for (basePrice in listOf(99_997_001, Long.MAX_VALUE)) {
            `when`(catalog.findDetail(1)).thenReturn(product(basePrice = basePrice))
            val error = assertThrows<ApiException> { pricing.quote(QuoteRequest(1, 1)) }
            assertThat(error.status).isEqualTo(HttpStatus.BAD_REQUEST)
            assertThat(error.error.fieldErrors.single().field).isEqualTo("total")
        }
        `when`(catalog.findDetail(1)).thenReturn(product(basePrice = 1_000_000, type = ProductType.RESERVATION))
        assertThat(pricing.quote(QuoteRequest(1, 100)).total).isEqualTo(100_000_000)
    }

    private fun product(basePrice: Long = 2_500, type: ProductType = ProductType.SHIPPING) = ProductDetail(
        id = 1,
        name = "상품",
        type = type,
        basePrice = basePrice,
        category = CategoryView(1, "items", "상품"),
        description = "",
        attributes = JsonNodeFactory.instance.objectNode(),
        options = listOf(ProductOptionView(10, "봉투", 300), ProductOptionView(11, "리본", 200)),
        shipping = null,
        reservation = null,
    )
}
