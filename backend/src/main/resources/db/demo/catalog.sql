INSERT INTO category (slug, name)
VALUES ('invitations', '청첩장'), ('wedding-photography', '본식 스냅')
ON CONFLICT (slug) DO NOTHING;

INSERT INTO product (category_id, slug, type, name, description, base_price, attributes, reservation_duration_minutes)
SELECT id, 'classic-invitation', 'SHIPPING', '클래식 청첩장', '두꺼운 종이에 인쇄하는 접이식 청첩장입니다.',
       2500, '{"paper":"무광"}'::jsonb, NULL
FROM category WHERE slug = 'invitations'
ON CONFLICT (slug) DO NOTHING;

INSERT INTO product (category_id, slug, type, name, description, base_price, attributes, reservation_duration_minutes)
SELECT id, 'ceremony-photo', 'RESERVATION', '본식 스냅 기본 촬영', '예식과 가족 사진을 촬영합니다.',
       450000, '{"coverage":"예식과 가족 사진"}'::jsonb, 120
FROM category WHERE slug = 'wedding-photography'
ON CONFLICT (slug) DO NOTHING;

INSERT INTO product_option (product_id, name, price_delta)
SELECT id, '봉투 추가', 300 FROM product WHERE slug = 'classic-invitation' AND type = 'SHIPPING'
ON CONFLICT (product_id, name) DO NOTHING;

INSERT INTO product_option (product_id, name, price_delta)
SELECT id, '사진 인화', 30000 FROM product WHERE slug = 'ceremony-photo' AND type = 'RESERVATION'
ON CONFLICT (product_id, name) DO NOTHING;

INSERT INTO shipping_stock (product_id, remaining_quantity)
SELECT id, 300 FROM product WHERE slug = 'classic-invitation' AND type = 'SHIPPING'
ON CONFLICT (product_id) DO NOTHING;
