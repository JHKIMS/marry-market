package com.marrymarket.catalog

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/products")
class ProductController(private val catalog: ProductCatalog) {
    @GetMapping
    fun list(
        @RequestParam("categoryId", required = false) @Positive categoryId: Long?,
        @RequestParam("page", defaultValue = "0") @Min(0) page: Int,
        @RequestParam("size", defaultValue = "20") @Min(1) @Max(100) size: Int,
        @RequestParam("sort", defaultValue = "PRICE_ASC") sort: PriceSort,
    ): ProductPage = catalog.list(categoryId, page, size, sort)

    @GetMapping("/{id}")
    fun detail(@PathVariable("id") @Positive id: Long): ProductDetail =
        catalog.findDetail(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
}

@RestController
@RequestMapping("/api/categories")
class CategoryController(private val catalog: ProductCatalog) {
    @GetMapping
    fun list(): List<CategoryView> = catalog.listCategories()
}
