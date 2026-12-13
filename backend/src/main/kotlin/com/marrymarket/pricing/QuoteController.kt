package com.marrymarket.pricing

import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class QuoteController(private val pricing: QuotePricing) {
    @PostMapping("/api/quotes")
    fun quote(@RequestBody request: QuoteRequest): PriceSnapshot = pricing.quote(request)
}
