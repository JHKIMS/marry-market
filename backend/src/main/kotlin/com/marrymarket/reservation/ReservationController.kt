package com.marrymarket.reservation

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import com.marrymarket.identity.CustomerAccess
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.util.UUID

@Tag(name = "예약", description = "예약 가능 일정과 본인 예약을 조회하고 예약을 확정하거나 취소합니다.")
@RestController
internal class ReservationController(private val reservations: Reservations, private val access: CustomerAccess) {
    @GetMapping("/api/products/{id}/slots")
    @Operation(summary = "날짜별 예약 가능 일정 조회")
    fun slots(
        @PathVariable("id") @Positive id: Long,
        @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) from: LocalDate,
        @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) to: LocalDate,
    ): List<SlotView> = reservations.slots(id, from, to)

    @PostMapping("/api/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "예약 확정")
    fun create(
        authentication: Authentication,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: CreateReservationRequest,
    ): ReservationView = reservations.create(access.customerId(authentication), key, request)

    @GetMapping("/api/reservations")
    @Operation(summary = "내 예약 내역 조회")
    fun history(
        authentication: Authentication,
        @RequestParam("page", defaultValue = "0") @Min(0) page: Int,
        @RequestParam("size", defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ReservationPage = reservations.history(access.customerId(authentication), page, size)

    @PostMapping("/api/reservations/{id}/cancel")
    @Operation(summary = "내 예약 취소")
    fun cancel(authentication: Authentication, @PathVariable("id") id: UUID): ReservationView =
        reservations.cancel(authentication, id)
}
