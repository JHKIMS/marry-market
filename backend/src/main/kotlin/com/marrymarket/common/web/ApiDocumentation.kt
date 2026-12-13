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
                .description("Development and demo customer token"),
        )

        with(api.paths) {
            getValue("/api/products").get.error("400", "INVALID_REQUEST")
            getValue("/api/products/{id}").get.resourceErrors()
            getValue("/api/products/{id}/slots").get.apply {
                description = "Seoul dates: from is inclusive and to is exclusive. The range must span 1 to 31 days."
                resourceErrors()
            }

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
                description = "Cancels the customer's reservation more than 24 hours before it starts. An already cancelled reservation returns its current state."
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
