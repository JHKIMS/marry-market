package com.marrymarket.catalog.supplement

import com.fasterxml.jackson.databind.ObjectMapper
import com.marrymarket.catalog.ProductCatalog
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import io.github.resilience4j.circuitbreaker.CallNotPermittedException
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import io.github.resilience4j.timelimiter.TimeLimiter
import io.github.resilience4j.timelimiter.TimeLimiterConfig
import io.micrometer.core.instrument.MeterRegistry
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Positive
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeoutException

internal data class SupplementView(val status: String, val note: String? = null)

@Service
internal class ProductSupplement(
    private val mapper: ObjectMapper,
    private val registry: MeterRegistry,
    @Value("\${marry.supplement.base-url:}") baseUrl: String,
) {
    private val origin = baseUrl.takeIf { it.isNotBlank() }?.let { URI.create(it.trimEnd('/') + "/") }
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(150)).build()
    private val permits = Semaphore(32)
    private val breaker = CircuitBreaker.of("product-supplement", CircuitBreakerConfig.custom()
        .slidingWindowSize(4)
        .minimumNumberOfCalls(4)
        .failureRateThreshold(50f)
        .waitDurationInOpenState(Duration.ofSeconds(5))
        .permittedNumberOfCallsInHalfOpenState(1)
        .build())
    private val limiter = TimeLimiter.of(TimeLimiterConfig.custom()
        .timeoutDuration(Duration.ofMillis(200))
        .cancelRunningFuture(true)
        .build())

    init {
        breaker.eventPublisher.onStateTransition { change ->
            registry.counter("marry.supplement.transitions", "state", change.stateTransition.toState.name.lowercase()).increment()
        }
    }

    fun load(productId: Long): SupplementView {
        val endpoint = origin?.resolve("products/$productId") ?: return SupplementView("DISABLED")
        if (!permits.tryAcquire()) return fallback("busy")
        try {
            val note = breaker.executeCallable {
                val request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMillis(300)).GET().build()
                val response = limiter.executeFutureSupplier {
                    client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                }
                check(response.statusCode() == 200) { "Supplement service returned an error" }
                val value = mapper.readTree(response.body()).path("note")
                check(value.isTextual && value.asText().length in 1..200) { "Invalid supplement response" }
                value.asText()
            }
            registry.counter("marry.supplement.requests", "result", "success").increment()
            return SupplementView("AVAILABLE", note)
        } catch (exception: InterruptedException) {
            Thread.currentThread().interrupt()
            return fallback("interrupted")
        } catch (exception: Exception) {
            return fallback(when (exception) {
                is CallNotPermittedException -> "open"
                is TimeoutException -> "timeout"
                else -> "error"
            })
        } finally {
            permits.release()
        }
    }

    private fun fallback(reason: String): SupplementView {
        registry.counter("marry.supplement.requests", "result", reason).increment()
        return SupplementView("UNAVAILABLE")
    }
}

@Tag(name = "상품")
@RestController
internal class ProductSupplementController(private val catalog: ProductCatalog, private val supplement: ProductSupplement) {
    @GetMapping("/api/products/{id}/supplement")
    @Operation(summary = "상품 부가 안내 조회")
    fun get(@PathVariable("id") @Positive id: Long): SupplementView {
        if (catalog.findDetail(id) == null) throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))
        return supplement.load(id)
    }
}
