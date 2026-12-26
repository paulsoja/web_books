INSERT INTO store_product_mappings (platform, store_product_id, product_id)
VALUES ('IOS', 'mentorship_1_uk', 20)
ON CONFLICT (platform, store_product_id) DO NOTHING;
