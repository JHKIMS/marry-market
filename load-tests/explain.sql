\timing on
BEGIN;
SELECT id AS benchmark_category FROM category WHERE slug = 'benchmark' \gset
\echo 'Existing index — three runs'
SELECT repeat('EXPLAIN (ANALYZE, BUFFERS) SELECT id, base_price FROM product WHERE category_id = ' || :'benchmark_category' || ' ORDER BY base_price, id LIMIT 20;' || chr(10), 3) \gexec
DROP INDEX product_category_base_price_id_idx;
\echo 'Without composite index — three runs'
SELECT repeat('EXPLAIN (ANALYZE, BUFFERS) SELECT id, base_price FROM product WHERE category_id = ' || :'benchmark_category' || ' ORDER BY base_price, id LIMIT 20;' || chr(10), 3) \gexec
ROLLBACK;
