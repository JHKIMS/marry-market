package com.marrymarket.common.web

import com.fasterxml.jackson.annotation.JsonInclude
import org.springframework.http.HttpStatusCode

data class ApiError(
    val code: String,
    val message: String,
    val fieldErrors: List<ApiFieldError> = emptyList(),
    @get:JsonInclude(JsonInclude.Include.NON_NULL)
    val details: Any? = null,
) {
    companion object {
        fun forStatus(status: HttpStatusCode, fields: List<ApiFieldError> = emptyList()): ApiError =
            when (status.value()) {
                400 -> ApiError("INVALID_REQUEST", "Check the request input.", fields)
                401 -> ApiError("UNAUTHENTICATED", "A valid bearer token is required.")
                403 -> ApiError("FORBIDDEN", "Access is denied.")
                404 -> ApiError("NOT_FOUND", "The resource was not found.")
                405 -> ApiError("METHOD_NOT_ALLOWED", "The HTTP method is not supported.")
                406 -> ApiError("NOT_ACCEPTABLE", "The requested response format is not supported.")
                415 -> ApiError("UNSUPPORTED_MEDIA_TYPE", "The request media type is not supported.")
                else -> if (status.is5xxServerError) {
                    ApiError("INTERNAL_ERROR", "The server could not process the request.")
                } else {
                    ApiError("REQUEST_FAILED", "The request could not be processed.")
                }
            }
    }
}

data class ApiFieldError(val field: String, val message: String)
