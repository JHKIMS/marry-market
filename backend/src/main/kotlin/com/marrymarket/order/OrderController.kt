package com.marrymarket.order

import com.marrymarket.identity.CustomerAccess
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/orders")
class OrderController(private val orders: ShippingOrders, private val access: CustomerAccess) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(
        authentication: Authentication,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: CreateOrderRequest,
    ): ShippingOrder = orders.create(access.customerId(authentication), key, request)

    @GetMapping
    fun history(
        authentication: Authentication,
        @RequestParam("page", defaultValue = "0") @Min(0) page: Int,
        @RequestParam("size", defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): OrderPage = orders.history(access.customerId(authentication), page, size)
}
