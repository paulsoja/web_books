-- Purchase product IDs identify access to books bundled in the app.
ALTER TABLE store_product_mappings DROP CONSTRAINT store_product_mappings_product_id_fkey;
ALTER TABLE purchases DROP CONSTRAINT purchases_product_id_fkey;
ALTER TABLE entitlements DROP CONSTRAINT entitlements_product_id_fkey;

-- Keep the IDs already used for books 1/en and 1/uk so past grants still work.
INSERT INTO store_product_mappings (platform, store_product_id, product_id)
VALUES
    ('ANDROID', 'mentorship_1_en', 10),
    ('ANDROID', 'mentorship_1_uk', 20),
    ('ANDROID', 'mentorship_0_uk', 21)
ON CONFLICT (platform, store_product_id) DO NOTHING;
