package com.marrymarket.order

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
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

@Tag(name = "배송 주문", description = "배송 주문을 확정하고 본인 주문 내역을 조회합니다.")
@RestController
@RequestMapping("/api/orders")
class OrderController(private val orders: ShippingOrders, private val access: CustomerAccess) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "배송 주문 확정")
    fun create(
        authentication: Authentication,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: CreateOrderRequest,
    ): ShippingOrder = orders.create(access.customerId(authentication), key, request)

    @GetMapping
    @Operation(summary = "내 배송 주문 내역 조회")
    fun history(
        authentication: Authentication,
        @RequestParam("page", defaultValue = "0") @Min(0) page: Int,
        @RequestParam("size", defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): OrderPage = orders.history(access.customerId(authentication), page, size)
}
