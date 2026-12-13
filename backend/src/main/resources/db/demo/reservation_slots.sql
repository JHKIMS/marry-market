INSERT INTO reservation_slot (product_id, starts_at, ends_at, capacity, remaining_quantity)
SELECT p.id, times.start_time, times.start_time + make_interval(mins => p.reservation_duration_minutes), 3, 3
FROM product p
CROSS JOIN LATERAL (
    SELECT ((CURRENT_TIMESTAMP AT TIME ZONE 'Asia/Seoul')::date + 3 + TIME '14:00')
               AT TIME ZONE 'Asia/Seoul' AS start_time
) times
WHERE p.slug = 'ceremony-photo' AND p.type = 'RESERVATION'
ON CONFLICT (product_id, starts_at) DO NOTHING;
