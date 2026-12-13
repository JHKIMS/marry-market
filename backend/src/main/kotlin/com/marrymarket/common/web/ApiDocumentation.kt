package com.marrymarket.common.web

import io.swagger.v3.core.converter.ModelConverters
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.responses.ApiResponse
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
internal class ApiDocumentation {
    @Bean
    fun customerApiContract() = OpenApiCustomizer { api ->
        ModelConverters.getInstance().read(ApiError::class.java).forEach { (name, schema) ->
            api.components.addSchemas(name, schema)
        }
        api.components.addSecuritySchemes(
            "customerBearer",
            SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
                .description("개발·데모 고객 토큰"),
        )

        api.components.addSecuritySchemes(
            "adminBearer",
            SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
                .description("개발·데모 관리자 토큰"),
        )

        with(api.paths) {
            getValue("/api/products/{id}/supplement").get.resourceErrors()
            getValue("/api/products").get.error("400", "INVALID_REQUEST")
            getValue("/api/products/{id}").get.resourceErrors()
            getValue("/api/products/{id}/slots").get.apply {
                description = "한국 시간 기준으로 시작일은 포함하고 종료일은 제외합니다. 조회 범위는 1~31일입니다."
                resourceErrors()
            }

            getValue("/api/products/{id}/reviews").get.resourceErrors()
            getValue("/api/products/{id}/reviews").post.apply {
                customer()
                resourceErrors()
                error("403", "FORBIDDEN, REVIEW_NOT_ELIGIBLE")
                error("409", "REVIEW_ALREADY_EXISTS")
            }
            getValue("/api/products/{id}/reviews/mine").get.apply {
                customer()
                resourceErrors()
            }
            getValue("/api/reviews/{id}").readOperations().forEach { operation ->
                operation.customer()
                operation.resourceErrors()
            }
            filterKeys { it.startsWith("/api/admin/") }.values.flatMap { it.readOperations() }.forEach { operation ->
                operation.addSecurityItem(SecurityRequirement().addList("adminBearer"))
                operation.resourceErrors()
                operation.error("401", "UNAUTHENTICATED")
                operation.error("403", "FORBIDDEN")
            }
            getValue("/api/admin/products").post.error("409", "PRODUCT_SLUG_EXISTS")
            getValue("/api/admin/products/{productId}").put.error("409", "PRODUCT_SLUG_EXISTS")
            getValue("/api/admin/products/{productId}/options").post.error("409", "OPTION_NAME_EXISTS")
            getValue("/api/admin/products/{productId}/options/{optionId}").put.error("409", "OPTION_NAME_EXISTS")
            getValue("/api/admin/products/{productId}/slots").post.error("409", "SLOT_START_EXISTS")
            getValue("/api/admin/products/{productId}/slots/{slotId}").patch.error("409", "CAPACITY_BELOW_BOOKINGS")

            getValue("/api/quotes").post.apply {
                customer()
                resourceErrors()
            }
            for (path in listOf("/api/orders", "/api/reservations")) {
                getValue(path).get.apply {
                    customer()
                    error("400", "INVALID_REQUEST")
                }
                getValue(path).post.apply {
                    customer()
                    resourceErrors()
                    error("409", "PRICE_CHANGED (details.latestQuote), OUT_OF_STOCK, IDEMPOTENCY_CONFLICT")
                }
            }
            getValue("/api/reservations/{id}/cancel").post.apply {
                description = "예약 시작까지 24시간보다 많이 남았을 때 취소할 수 있습니다. 이미 취소된 예약은 현재 상태를 반환합니다."
                customer()
                resourceErrors()
                error("409", "CANCEL_WINDOW_CLOSED")
            }
        }

        api.paths.values.flatMap { it.readOperations() }.forEach { operation ->
            operation.responses.filterKeys { it.startsWith("2") }.values.forEach { response ->
                response.content?.remove("*/*")?.let { response.content.addMediaType("application/json", it) }
            }
        }
    }

    private fun Operation.customer() {
        addSecurityItem(SecurityRequirement().addList("customerBearer"))
        error("401", "UNAUTHENTICATED")
        error("403", "FORBIDDEN")
    }

    private fun Operation.resourceErrors() {
        error("400", "INVALID_REQUEST")
        error("404", "NOT_FOUND")
    }

    private fun Operation.error(status: String, codes: String) {
        val mediaType = MediaType().schema(Schema<ApiError>().`$ref`("#/components/schemas/ApiError"))
        responses.addApiResponse(status, ApiResponse().description(codes)
            .content(Content().addMediaType("application/json", mediaType)))
    }
}
