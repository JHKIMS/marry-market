package com.marrymarket.catalog

import com.marrymarket.common.cache.ReadModelChanged
import com.marrymarket.common.web.ApiError
import com.marrymarket.common.web.ApiException
import com.marrymarket.common.web.ApiFieldError
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import org.springframework.context.ApplicationEventPublisher
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

internal data class ProductInput(
    @field:Positive val categoryId: Long,
    @field:NotBlank @field:Size(max = 120) val slug: String,
    val type: ProductType,
    @field:NotBlank @field:Size(max = 150) val name: String,
    @field:NotBlank val description: String,
    @field:PositiveOrZero val basePrice: Long,
    @field:Positive val reservationDurationMinutes: Int? = null,
    @field:PositiveOrZero val initialShippingQuantity: Int? = null,
)

internal data class OptionInput(
    @field:NotBlank @field:Size(max = 100) val name: String,
    @field:PositiveOrZero val priceDelta: Long,
)

@Service
internal class CatalogManagement(
    private val jdbc: NamedParameterJdbcTemplate,
    private val catalog: ProductCatalog,
    private val events: ApplicationEventPublisher,
) {
    @Transactional
    fun create(input: ProductInput): ProductDetail {
        val params = productParams(input)
        val id = jdbc.query(
            """
            INSERT INTO product (category_id, slug, type, name, description, base_price, reservation_duration_minutes)
            VALUES (:categoryId, :slug, :type, :name, :description, :basePrice, CAST(:duration AS integer))
            ON CONFLICT (slug) DO NOTHING RETURNING id
            """.trimIndent(), params,
        ) { row, _ -> row.getLong("id") }.singleOrNull() ?: conflict("PRODUCT_SLUG_EXISTS")
        if (input.type == ProductType.SHIPPING) {
            jdbc.update(
                "INSERT INTO shipping_stock (product_id, remaining_quantity) VALUES (:id, :quantity)",
                mapOf("id" to id, "quantity" to (input.initialShippingQuantity ?: 0)),
            )
        }
        return checkNotNull(catalog.findDetail(id))
    }

    @Transactional
    fun update(id: Long, input: ProductInput): ProductDetail {
        val type = lockProduct(id)
        if (type != input.type) invalid("type", "Product type cannot be changed.")
        if (input.initialShippingQuantity != null) invalid("initialShippingQuantity", "Only supported when creating a product.")
        val params = productParams(input) + ("id" to id)
        try {
            jdbc.update(
                """
                UPDATE product SET category_id = :categoryId, slug = :slug, name = :name,
                    description = :description, base_price = :basePrice, reservation_duration_minutes = CAST(:duration AS integer)
                WHERE id = :id
                """.trimIndent(), params,
            )
        } catch (_: DuplicateKeyException) {
            conflict("PRODUCT_SLUG_EXISTS")
        }
        changed(id)
        return checkNotNull(catalog.findDetail(id))
    }

    @Transactional
    fun createOption(productId: Long, input: OptionInput): ProductOptionView {
        lockProduct(productId)
        val option = jdbc.query(
            """
            INSERT INTO product_option (product_id, name, price_delta)
            VALUES (:productId, :name, :priceDelta)
            ON CONFLICT (product_id, name) DO NOTHING RETURNING id, name, price_delta
            """.trimIndent(), optionParams(productId, input),
        ) { row, _ -> ProductOptionView(row.getLong("id"), row.getString("name"), row.getLong("price_delta")) }
            .singleOrNull() ?: conflict("OPTION_NAME_EXISTS")
        changed(productId)
        return option
    }

    @Transactional
    fun updateOption(productId: Long, optionId: Long, input: OptionInput): ProductOptionView {
        lockProduct(productId)
        val params = optionParams(productId, input) + ("optionId" to optionId)
        try {
            val option = jdbc.query(
                """
                UPDATE product_option SET name = :name, price_delta = :priceDelta
                WHERE product_id = :productId AND id = :optionId RETURNING id, name, price_delta
                """.trimIndent(), params,
            ) { row, _ -> ProductOptionView(row.getLong("id"), row.getString("name"), row.getLong("price_delta")) }
                .singleOrNull() ?: notFound()
            changed(productId)
            return option
        } catch (_: DuplicateKeyException) {
            conflict("OPTION_NAME_EXISTS")
        }
    }

    @Transactional
    fun deleteOption(productId: Long, optionId: Long) {
        lockProduct(productId)
        if (jdbc.update(
                "DELETE FROM product_option WHERE product_id = :productId AND id = :optionId",
                mapOf("productId" to productId, "optionId" to optionId),
            ) == 0
        ) notFound()
        changed(productId)
    }

    private fun changed(productId: Long) = events.publishEvent(ReadModelChanged("product:$productId"))

    private fun lockProduct(id: Long): ProductType = jdbc.query(
        "SELECT type FROM product WHERE id = :id FOR UPDATE", mapOf("id" to id),
    ) { row, _ -> ProductType.valueOf(row.getString("type")) }.singleOrNull() ?: notFound()

    private fun productParams(input: ProductInput): Map<String, Any?> {
        if ((input.type == ProductType.RESERVATION) != (input.reservationDurationMinutes != null)) {
            invalid("reservationDurationMinutes", "Only reservation products require a duration.")
        }
        if (input.type == ProductType.RESERVATION && input.initialShippingQuantity != null) {
            invalid("initialShippingQuantity", "Only shipping products have shipping inventory.")
        }
        if (jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM category WHERE id = :id)", mapOf("id" to input.categoryId), Boolean::class.java,
            ) != true
        ) invalid("categoryId", "Category does not exist.")
        return mapOf("categoryId" to input.categoryId, "slug" to input.slug.trim(), "type" to input.type.name,
            "name" to input.name.trim(), "description" to input.description.trim(), "basePrice" to input.basePrice,
            "duration" to input.reservationDurationMinutes)
    }

    private fun optionParams(productId: Long, input: OptionInput) =
        mapOf("productId" to productId, "name" to input.name.trim(), "priceDelta" to input.priceDelta)

    private fun invalid(field: String, message: String): Nothing =
        throw ApiException(HttpStatus.BAD_REQUEST, ApiError.forStatus(HttpStatus.BAD_REQUEST, listOf(ApiFieldError(field, message))))

    private fun notFound(): Nothing = throw ApiException(HttpStatus.NOT_FOUND, ApiError.forStatus(HttpStatus.NOT_FOUND))

    private fun conflict(code: String): Nothing = throw ApiException(HttpStatus.CONFLICT, ApiError(code, "The value is already in use."))
}
