package com.marrymarket.common.web

import org.springframework.http.HttpStatus

class ApiException(val status: HttpStatus, val error: ApiError) : RuntimeException(error.message)
