package com.marrymarket.catalog

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.jdbc.core.ResultSetExtractor
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet

@Repository
class ProductCatalog(
    private val jdbc: NamedParameterJdbcTemplate,
    private val mapper: ObjectMapper,
) {
    fun listCategories(): List<CategoryView> = jdbc.query(
        "SELECT id, slug, name FROM category ORDER BY id",
    ) { row, _ ->
        CategoryView(row.getLong("id"), row.getString("slug"), row.getString("name"))
    }

    fun list(categoryId: Long?, page: Int, size: Int, sort: PriceSort, searchTerm: String? = null): ProductPage {
        val filters = buildList {
            if (categoryId != null) add("p.category_id = :categoryId")
            if (!searchTerm.isNullOrBlank()) {
                add("(strpos(lower(p.name), lower(:search)) > 0 OR strpos(lower(c.name), lower(:search)) > 0)")
            }
        }
        val filter = if (filters.isEmpty()) "" else filters.joinToString(" AND ", prefix = "WHERE ")
        val direction = when (sort) {
            PriceSort.PRICE_ASC -> "ASC"
            PriceSort.PRICE_DESC -> "DESC"
        }
        val rows = jdbc.query(
            """
            SELECT p.id, p.name, p.type, p.base_price, c.id AS category_id,
                   c.slug AS category_slug, c.name AS category_name
            FROM product p JOIN category c ON c.id = p.category_id
            $filter
            ORDER BY p.base_price $direction, p.id ASC
            LIMIT :limit OFFSET :offset
            """.trimIndent(),
            mapOf("categoryId" to categoryId, "search" to searchTerm?.trim(), "limit" to size + 1, "offset" to page.toLong() * size),
        ) { row, _ ->
            ProductSummary(
                id = row.getLong("id"),
                name = row.getString("name"),
                type = ProductType.valueOf(row.getString("type")),
                basePrice = row.getLong("base_price"),
                category = row.category(),
            )
        }
        return ProductPage(rows.take(size), page, size, rows.size > size)
    }

    fun findDetail(id: Long): ProductDetail? = jdbc.query(
        """
        SELECT p.id, p.name, p.type, p.base_price, p.description, p.attributes,
               p.reservation_duration_minutes, s.remaining_quantity,
               c.id AS category_id, c.slug AS category_slug, c.name AS category_name,
               o.id AS option_id, o.name AS option_name, o.price_delta
        FROM product p
        JOIN category c ON c.id = p.category_id
        LEFT JOIN shipping_stock s ON s.product_id = p.id
        LEFT JOIN product_option o ON o.product_id = p.id
        WHERE p.id = :id
        ORDER BY o.id
        """.trimIndent(),
        mapOf("id" to id),
        ResultSetExtractor { rows ->
            if (!rows.next()) return@ResultSetExtractor null
            val type = ProductType.valueOf(rows.getString("type"))
            val options = mutableListOf<ProductOptionView>()
            val detail = ProductDetail(
                id = rows.getLong("id"),
                name = rows.getString("name"),
                type = type,
                basePrice = rows.getLong("base_price"),
                category = rows.category(),
                description = rows.getString("description"),
                attributes = mapper.readTree(rows.getString("attributes")),
                options = options,
                shipping = if (type == ProductType.SHIPPING) ShippingView(rows.getInt("remaining_quantity")) else null,
                reservation = if (type == ProductType.RESERVATION) {
                    ReservationView(rows.getInt("reservation_duration_minutes"))
                } else null,
            )
            do {
                val optionId = rows.getLong("option_id")
                if (!rows.wasNull()) {
                    options.add(ProductOptionView(optionId, rows.getString("option_name"), rows.getLong("price_delta")))
                }
            } while (rows.next())
            detail
        },
    )

    @Transactional(propagation = Propagation.MANDATORY)
    fun lockPricing(productId: Long, optionIds: Set<Long>): Set<Long>? {
        val productExists = jdbc.queryForList(
            "SELECT id FROM product WHERE id = :id FOR SHARE",
            mapOf("id" to productId),
            Long::class.java,
        ).isNotEmpty()
        if (!productExists) return null
        if (optionIds.isEmpty()) return emptySet()

        return jdbc.queryForList(
            """
            SELECT id FROM product_option WHERE product_id = :productId AND id IN (:optionIds)
            ORDER BY id FOR SHARE
            """.trimIndent(),
            mapOf("productId" to productId, "optionIds" to optionIds),
            Long::class.java,
        ).toSet()
    }

    private fun ResultSet.category() = CategoryView(
        id = getLong("category_id"),
        slug = getString("category_slug"),
        name = getString("category_name"),
    )
}
