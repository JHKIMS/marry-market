package com.marrymarket.common.web

import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {
    @ExceptionHandler(ApiException::class)
    fun handleApiException(ex: ApiException): ResponseEntity<ApiError> =
        ResponseEntity.status(ex.status).body(ex.error)

    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val fields = when (ex) {
            is MethodArgumentNotValidException -> ex.bindingResult.fieldErrors.map {
                ApiFieldError(it.field, it.defaultMessage ?: "Invalid value.")
            }
            is HandlerMethodValidationException -> if (ex.isForReturnValue) {
                emptyList()
            } else {
                ex.parameterValidationResults.flatMap { result ->
                    val parameter = result.methodParameter
                    val name = parameter.parameterName ?: "arg${parameter.parameterIndex}"
                    result.resolvableErrors.map { ApiFieldError(name, it.defaultMessage ?: "Invalid value.") }
                }
            }
            is MethodArgumentTypeMismatchException -> listOf(ApiFieldError(ex.name, "Invalid value."))
            is MissingRequestHeaderException -> listOf(ApiFieldError(ex.headerName, "Required."))
            is MissingServletRequestParameterException -> listOf(ApiFieldError(ex.parameterName, "Required."))
            else -> emptyList()
        }
        return super.handleExceptionInternal(ex, ApiError.forStatus(statusCode, fields), headers, statusCode, request)
    }
}
