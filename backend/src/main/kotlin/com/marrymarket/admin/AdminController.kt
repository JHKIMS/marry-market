package com.marrymarket.admin

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import com.marrymarket.catalog.CatalogManagement
import com.marrymarket.catalog.OptionInput
import com.marrymarket.catalog.ProductInput
import com.marrymarket.order.ShippingOrders
import com.marrymarket.reservation.Reservations
import com.marrymarket.reservation.SlotCapacityInput
import com.marrymarket.reservation.SlotInput
import com.marrymarket.reservation.SlotManagement
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "관리자", description = "관리자 토큰으로 상품·옵션·슬롯을 관리하고 주문·예약 내역을 조회합니다.")
@RestController
@RequestMapping("/api/admin")
internal class AdminController(
    private val catalog: CatalogManagement,
    private val slots: SlotManagement,
    private val orders: ShippingOrders,
    private val reservations: Reservations,
) {
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "상품 등록")
    fun createProduct(@Valid @RequestBody input: ProductInput) = catalog.create(input)

    @PutMapping("/products/{productId}")
    @Operation(summary = "상품 정보 수정")
    fun updateProduct(@PathVariable @Positive productId: Long, @Valid @RequestBody input: ProductInput) =
        catalog.update(productId, input)

    @PostMapping("/products/{productId}/options")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "상품 옵션 추가")
    fun createOption(@PathVariable @Positive productId: Long, @Valid @RequestBody input: OptionInput) =
        catalog.createOption(productId, input)

    @PutMapping("/products/{productId}/options/{optionId}")
    @Operation(summary = "상품 옵션 수정")
    fun updateOption(@PathVariable @Positive productId: Long, @PathVariable @Positive optionId: Long, @Valid @RequestBody input: OptionInput) =
        catalog.updateOption(productId, optionId, input)

    @DeleteMapping("/products/{productId}/options/{optionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "상품 옵션 삭제")
    fun deleteOption(@PathVariable @Positive productId: Long, @PathVariable @Positive optionId: Long) =
        catalog.deleteOption(productId, optionId)

    @GetMapping("/products/{productId}/slots")
    @Operation(summary = "예약 슬롯과 정원 조회")
    fun slots(
        @PathVariable @Positive productId: Long,
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ) = slots.list(productId, page, size)

    @PostMapping("/products/{productId}/slots")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "예약 슬롯 추가")
    fun createSlot(@PathVariable @Positive productId: Long, @Valid @RequestBody input: SlotInput) =
        slots.create(productId, input)

    @PatchMapping("/products/{productId}/slots/{slotId}")
    @Operation(summary = "예약 슬롯 정원 변경")
    fun updateSlot(
        @PathVariable @Positive productId: Long, @PathVariable @Positive slotId: Long, @Valid @RequestBody input: SlotCapacityInput,
    ) = slots.updateCapacity(productId, slotId, input.capacity)

    @GetMapping("/orders")
    @Operation(summary = "배송 주문 내역 조회")
    fun orders(
        @RequestParam(required = false) customerId: UUID?,
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ) = orders.adminHistory(customerId, page, size)

    @GetMapping("/reservations")
    @Operation(summary = "예약 내역 조회")
    fun reservations(
        @RequestParam(required = false) customerId: UUID?,
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ) = reservations.adminHistory(customerId, page, size)
}
