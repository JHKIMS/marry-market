package com.marrymarket.review

import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
internal class ReviewRepository(private val jdbc: NamedParameterJdbcTemplate) {
    private val row = RowMapper { rs, _ ->
        ReviewView(
            rs.getObject("id", UUID::class.java), rs.getInt("rating"), rs.getString("content"),
            rs.getObject("created_at", OffsetDateTime::class.java).toInstant(),
            rs.getObject("updated_at", OffsetDateTime::class.java).toInstant(),
        )
    }

    fun summary(productId: Long): ReviewSummary? = jdbc.query(
        """
        SELECT COUNT(r.id) AS review_count, ROUND(AVG(r.rating), 2) AS average_rating
        FROM product p LEFT JOIN review r ON r.product_id = p.id
        WHERE p.id = :productId GROUP BY p.id
        """.trimIndent(), mapOf("productId" to productId),
    ) { rs, _ -> ReviewSummary(rs.getLong("review_count"), rs.getBigDecimal("average_rating")) }.singleOrNull()

    fun list(productId: Long, page: Int, size: Int): List<ReviewView> = jdbc.query(
        """
        SELECT * FROM review WHERE product_id = :productId
        ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset
        """.trimIndent(),
        mapOf("productId" to productId, "limit" to size + 1, "offset" to page.toLong() * size), row,
    )

    fun findMine(productId: Long, customerId: UUID): ReviewView? = jdbc.query(
        "SELECT * FROM review WHERE product_id = :productId AND customer_id = :customerId",
        mapOf("productId" to productId, "customerId" to customerId), row,
    ).singleOrNull()

    fun owner(id: UUID): Pair<UUID, Long>? = jdbc.query(
        "SELECT customer_id, product_id FROM review WHERE id = :id", mapOf("id" to id),
    ) { rs, _ -> rs.getObject("customer_id", UUID::class.java) to rs.getLong("product_id") }.singleOrNull()

    fun insert(productId: Long, customerId: UUID, input: ReviewInput): ReviewView? = jdbc.query(
        """
        INSERT INTO review (id, product_id, customer_id, rating, content)
        VALUES (:id, :productId, :customerId, :rating, :content)
        ON CONFLICT (product_id, customer_id) DO NOTHING
        RETURNING *
        """.trimIndent(),
        mapOf("id" to UUID.randomUUID(), "productId" to productId, "customerId" to customerId,
            "rating" to input.rating, "content" to input.content.trim()), row,
    ).singleOrNull()

    fun update(id: UUID, customerId: UUID, input: ReviewInput): ReviewView? = jdbc.query(
        """
        UPDATE review SET rating = :rating, content = :content, updated_at = clock_timestamp()
        WHERE id = :id AND customer_id = :customerId RETURNING *
        """.trimIndent(),
        mapOf("id" to id, "customerId" to customerId, "rating" to input.rating, "content" to input.content.trim()), row,
    ).singleOrNull()

    fun delete(id: UUID, customerId: UUID): Boolean = jdbc.update(
        "DELETE FROM review WHERE id = :id AND customer_id = :customerId",
        mapOf("id" to id, "customerId" to customerId),
    ) == 1
}
