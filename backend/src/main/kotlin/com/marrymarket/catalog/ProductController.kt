package com.marrymarket.catalog

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import com.marrymarket.common.cache.ReadCache
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@Tag(name = "상품", description = "상품 목록과 상세 정보를 조회합니다.")
@RestController
@RequestMapping("/api/products")
internal class ProductController(private val catalog: ProductCatalog, private val cache: ReadCache) {
    @GetMapping
    @Operation(summary = "상품 목록 조회")
    fun list(
        @RequestParam("categoryId", required = false) @Positive categoryId: Long?,
        @RequestParam("page", defaultValue = "0") @Min(0) page: Int,
        @RequestParam("size", defaultValue = "20") @Min(1) @Max(100) size: Int,
        @RequestParam("sort", defaultValue = "PRICE_ASC") sort: PriceSort,
        @RequestParam("q", required = false) @Size(max = 80) q: String?,
    ): ProductPage = catalog.list(categoryId, page, size, sort, q?.trim())

    @GetMapping("/{id}")
    @Operation(summary = "상품 상세 조회")
    fun detail(@PathVariable("id") @Positive id: Long, response: HttpServletResponse): ProductDetail =
        cache.read<ProductDetail>("product", "product:$id", response) { catalog.findDetail(id) } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
}

@Tag(name = "카테고리", description = "상품 목록에서 사용할 카테고리를 조회합니다.")
@RestController
@RequestMapping("/api/categories")
internal class CategoryController(private val catalog: ProductCatalog, private val cache: ReadCache) {
    @GetMapping
    @Operation(summary = "카테고리 목록 조회")
    fun list(response: HttpServletResponse): List<CategoryView> =
        checkNotNull(cache.read<List<CategoryView>>("categories", "categories", response) { catalog.listCategories() })
}
