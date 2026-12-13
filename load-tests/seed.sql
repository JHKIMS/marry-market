-- Run only against an isolated measurement database.
INSERT INTO category (slug, name) VALUES ('benchmark', '측정 상품') ON CONFLICT (slug) DO NOTHING;
INSERT INTO product (category_id, slug, type, name, description, base_price)
SELECT c.id, 'bench-' || n, 'SHIPPING', '측정 상품 ' || n, '부하 측정용 상품', 1000 + n
FROM category c CROSS JOIN generate_series(1, 10000) n WHERE c.slug = 'benchmark'
ON CONFLICT (slug) DO NOTHING;
INSERT INTO product_option (product_id, name, price_delta)
SELECT p.id, '측정 옵션', 200 FROM product p JOIN category c ON c.id = p.category_id WHERE c.slug = 'benchmark'
ON CONFLICT (product_id, name) DO NOTHING;
INSERT INTO shipping_stock (product_id, remaining_quantity)
SELECT p.id, 100 FROM product p JOIN category c ON c.id = p.category_id WHERE c.slug = 'benchmark'
ON CONFLICT (product_id) DO NOTHING;
INSERT INTO review (id, product_id, customer_id, rating, content)
SELECT md5(p.slug || ':' || n)::uuid, p.id, md5('synthetic-reviewer:' || n)::uuid, 1 + n % 5, '측정용 리뷰 ' || n
FROM product p JOIN category c ON c.id = p.category_id CROSS JOIN generate_series(1, 10) n
WHERE c.slug = 'benchmark'
ON CONFLICT (product_id, customer_id) DO NOTHING;
ANALYZE;
