INSERT INTO store_product_mappings (platform, store_product_id, product_id)
VALUES
    ('IOS', 'mentorship_1_en', 10),
    ('IOS', 'mentorship_0_uk', 21)
ON CONFLICT (platform, store_product_id) DO NOTHING;
