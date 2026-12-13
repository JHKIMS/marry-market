package com.marrymarket.pricing

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@Tag(name = "견적", description = "옵션과 수량에 따른 결제 전 확인 금액을 계산합니다.")
@RestController
class QuoteController(private val pricing: QuotePricing) {
    @PostMapping("/api/quotes")
    @Operation(summary = "상품 견적 계산")
    fun quote(@RequestBody request: QuoteRequest): PriceSnapshot = pricing.quote(request)
}
