-- V4__seed_runway_catalog.sql — Replace dev placeholder catalog with the real SNIDEL runway catalog.
-- Runs in every profile (classpath:db/migration only), including Render/TiDB production on startup.
-- Sources: D:\Study\Project\snidel-asa-ruka\src\data\runway-catalog.ts (13 unique items).
-- Idempotent: INSERT ... ON DUPLICATE KEY UPDATE keyed on the unique indexes
-- (categories.slug, products.slug, product_variants.sku). Safe to re-run / repair.
-- The 4 old dev products are ARCHIVED via status='HIDDEN' (CatalogStatus.HIDDEN in the Java
-- code: only ACTIVE/HIDDEN exist). No hard DELETE, so order_items / cart_items FKs stay intact.
-- Products appearing in BOTH editions (8 items) are assigned their PRIMARY edition:
--   1023 My Select (looks 01-04: blush-shaggy, ribbon-bow-pinafore, blush-teddy, trench)
--   1201 Holiday (accessories/footwear carried in both anchor 1201-only skirts/bags:
--                 boots beige/black, vanity noir floral + black, shoulder bag mocha)
-- Items only in Holiday 1201 (houndstooth cape, tulle skort, polka dress, pumps) stay 1201.

-- ── 1. Categories (idempotent by slug) ──────────────────────────────────────
INSERT INTO categories (name, slug, description, display_order, status) VALUES
    ('Áo khoác & Blazer', 'outerwear', 'Áo khoác dạ, blazer và jacket phom dáng tinh tế.', 1, 'ACTIVE'),
    ('Áo len & Cardigan', 'knitwear', 'Thiết kế len dệt mềm mại và áo khoác len nhẹ.', 2, 'ACTIVE'),
    ('Đầm & Váy liền', 'dresses', 'Đầm dài và đầm midi phong cách Street x Formal.', 3, 'ACTIVE'),
    ('Chân váy', 'skirts', 'Chân váy xếp ly và chân váy dáng dài.', 4, 'ACTIVE'),
    ('Giày & Boot', 'shoes', 'Boot cổ cao và giày cao gót SNIDEL.', 5, 'ACTIVE'),
    ('Túi xách', 'bags', 'Túi xách quilted và shoulder bag.', 6, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    display_order = VALUES(display_order),
    status = 'ACTIVE';

-- ── 2. Archive the 4 old dev products (HIDDEN, never DELETE) ───────────────
UPDATE products
SET status = 'HIDDEN'
WHERE slug IN (
    'napoleon-gobelin-duo',
    'holiday-cable-knit-cardigan',
    'ribbon-tweed-mini-dress',
    'satin-bias-pleated-skirt'
);

-- ── 3. Products — 13 unique runway items (slug = runway id) ─────────────────
-- 1023 My Select (primary) — ASA_EDIT clothing
INSERT INTO products (category_id, name, slug, edition_code, edit_label, description, styling_note, base_price, status) VALUES
    ((SELECT id FROM categories WHERE slug = 'knitwear'),
     'Blush Shaggy Cardigan & Floral Lace Slip',
     'blush-shaggy-cardigan-slip',
     '1023', 'ASA_EDIT',
     'A shaggy blush cardigan layered over a floral lace slip dress, capturing soft femininity with vintage charm.',
     'Layer over the floral lace slip or pair with a camisole.',
     2890000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'dresses'),
     'Ribbon Bow Blouse & Pleated Pinafore',
     'ribbon-bow-pinafore',
     '1023', 'ASA_EDIT',
     'A sheer ivory ribbon bow blouse paired with a pleated noir pinafore, finished with timeless SNIDEL elegance.',
     'Finish with square-toe long boots for a polished look.',
     2490000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'outerwear'),
     'Blush Teddy Coat & Lace Mini',
     'blush-teddy-lace-mini',
     '1023', 'ASA_EDIT',
     'A plush blush teddy coat layered over a charcoal lace-trim mini, turning soft texture into sharp silhouette.',
     'Wear open over the lace mini dress.',
     3090000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'outerwear'),
     'Belted Wool Maxi Trench Coat',
     'belted-wool-maxi-trench',
     '1023', 'ASA_EDIT',
     'A tailored taupe wool maxi trench cinched at the waist, embodying effortless sophistication and atelier craftsmanship.',
     'Cinch the belt at the waist; pair with long boots.',
     4290000, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    category_id = VALUES(category_id),
    name = VALUES(name),
    edition_code = VALUES(edition_code),
    edit_label = VALUES(edit_label),
    description = VALUES(description),
    styling_note = VALUES(styling_note),
    base_price = VALUES(base_price),
    status = 'ACTIVE',
    deleted_at = NULL;

-- 1201 Holiday — clothing only in Holiday
INSERT INTO products (category_id, name, slug, edition_code, edit_label, description, styling_note, base_price, status) VALUES
    ((SELECT id FROM categories WHERE slug = 'outerwear'),
     'Houndstooth Bow Cape Coat',
     'houndstooth-bow-cape-coat',
     '1201', 'RUKA_EDIT',
     'A structured houndstooth bow cape coat, blending heritage tailoring with modern feminine detail.',
     'Layer over a mini skirt or slim trousers.',
     3190000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'dresses'),
     'Sheer Polka-Dot Ruffle Dress',
     'sheer-polka-dot-ruffle-dress',
     '1201', 'RUKA_EDIT',
     'A sheer polka-dot ruffle dress, capturing evening elegance with delicate texture and timeless noir sophistication.',
     'Pair with bow chunky-heel pumps for evening.',
     2890000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'skirts'),
     'Tulle Flare Mini Skort (Black)',
     'tulle-flare-mini-skort-black',
     '1201', 'RUKA_EDIT',
     'A tulle flare mini skort in black with a soft, voluminous silhouette.',
     'Pair with the houndstooth bow cape coat.',
     2450000, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    category_id = VALUES(category_id),
    name = VALUES(name),
    edition_code = VALUES(edition_code),
    edit_label = VALUES(edit_label),
    description = VALUES(description),
    styling_note = VALUES(styling_note),
    base_price = VALUES(base_price),
    status = 'ACTIVE',
    deleted_at = NULL;

-- 1201 Holiday — accessories & footwear (anchor edition: product-only image
-- paths under /images/snidel-1201/product-only/ exist only in the 1201 set)
INSERT INTO products (category_id, name, slug, edition_code, edit_label, description, styling_note, base_price, status) VALUES
    ((SELECT id FROM categories WHERE slug = 'shoes'),
     'Square-Toe Long Boots (Beige)',
     'square-toe-long-boots-beige',
     '1201', 'RUKA_EDIT',
     'Square-toe long boots in beige with a clean, elongated silhouette.',
     'Pairs with the maxi trench and lace slip dress.',
     3890000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'shoes'),
     'Square-Toe Long Boots (Black)',
     'square-toe-long-boots-black',
     '1201', 'RUKA_EDIT',
     'Square-toe long boots in black with a clean, elongated silhouette.',
     'Pairs with the pleated pinafore and lace mini.',
     3890000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'bags'),
     'Quilted Vanity Bag (Noir Floral)',
     'quilted-vanity-bag-floral',
     '1201', 'RUKA_EDIT',
     'A quilted vanity bag in noir floral with a soft, structured finish.',
     'Carry with the ribbon bow pinafore look.',
     2450000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'bags'),
     'Quilted Vanity Bag (Black)',
     'quilted-vanity-bag-black',
     '1201', 'RUKA_EDIT',
     'A quilted vanity bag in black with a soft, structured finish.',
     'Carry with the houndstooth bow cape coat.',
     2450000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'bags'),
     'Long Shoulder Bag (Mocha)',
     'long-shoulder-bag-mocha',
     '1201', 'RUKA_EDIT',
     'A long shoulder bag in mocha with a clean, elongated silhouette.',
     'Pairs with the blush teddy coat look.',
     2290000, 'ACTIVE'),
    ((SELECT id FROM categories WHERE slug = 'shoes'),
     'Bow Chunky-Heel Pumps (Black)',
     'bow-chunky-heel-pumps-black',
     '1201', 'RUKA_EDIT',
     'Bow chunky-heel pumps in black with a delicate ribbon detail.',
     'Pair with the sheer polka-dot ruffle dress.',
     2990000, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    category_id = VALUES(category_id),
    name = VALUES(name),
    edition_code = VALUES(edition_code),
    edit_label = VALUES(edit_label),
    description = VALUES(description),
    styling_note = VALUES(styling_note),
    base_price = VALUES(base_price),
    status = 'ACTIVE',
    deleted_at = NULL;

-- ── 4. Variants — XS/S/M/L for all 13 products, unique SKUs ────────────────
-- 1023 My Select clothing (SKUs SN-1023-<code>-<color>-<size>)
INSERT INTO product_variants (product_id, sku, color_name, color_hex, size, price, compare_at_price, stock, status) VALUES
    ((SELECT id FROM products WHERE slug = 'blush-shaggy-cardigan-slip'), 'SN-1023-BSCS-BLS-XS', 'Blush', '#EBC8CF', 'XS', 2890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-shaggy-cardigan-slip'), 'SN-1023-BSCS-BLS-S', 'Blush', '#EBC8CF', 'S', 2890000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-shaggy-cardigan-slip'), 'SN-1023-BSCS-BLS-M', 'Blush', '#EBC8CF', 'M', 2890000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-shaggy-cardigan-slip'), 'SN-1023-BSCS-BLS-L', 'Blush', '#EBC8CF', 'L', 2890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'ribbon-bow-pinafore'), 'SN-1023-RBP-IVR-XS', 'Ivory', '#FAF7F2', 'XS', 2490000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'ribbon-bow-pinafore'), 'SN-1023-RBP-IVR-S', 'Ivory', '#FAF7F2', 'S', 2490000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'ribbon-bow-pinafore'), 'SN-1023-RBP-IVR-M', 'Ivory', '#FAF7F2', 'M', 2490000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'ribbon-bow-pinafore'), 'SN-1023-RBP-IVR-L', 'Ivory', '#FAF7F2', 'L', 2490000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-teddy-lace-mini'), 'SN-1023-BTL-BLS-XS', 'Blush', '#EBC8CF', 'XS', 3090000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-teddy-lace-mini'), 'SN-1023-BTL-BLS-S', 'Blush', '#EBC8CF', 'S', 3090000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-teddy-lace-mini'), 'SN-1023-BTL-BLS-M', 'Blush', '#EBC8CF', 'M', 3090000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'blush-teddy-lace-mini'), 'SN-1023-BTL-BLS-L', 'Blush', '#EBC8CF', 'L', 3090000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'belted-wool-maxi-trench'), 'SN-1023-BWMT-TAU-XS', 'Taupe', '#A99B8A', 'XS', 4290000, NULL, 6, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'belted-wool-maxi-trench'), 'SN-1023-BWMT-TAU-S', 'Taupe', '#A99B8A', 'S', 4290000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'belted-wool-maxi-trench'), 'SN-1023-BWMT-TAU-M', 'Taupe', '#A99B8A', 'M', 4290000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'belted-wool-maxi-trench'), 'SN-1023-BWMT-TAU-L', 'Taupe', '#A99B8A', 'L', 4290000, NULL, 5, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id),
    color_name = VALUES(color_name),
    color_hex = VALUES(color_hex),
    size = VALUES(size),
    price = VALUES(price),
    compare_at_price = VALUES(compare_at_price),
    stock = VALUES(stock),
    status = 'ACTIVE';

-- 1201 Holiday clothing (SKUs SN-1201-<code>-<color>-<size>)
INSERT INTO product_variants (product_id, sku, color_name, color_hex, size, price, compare_at_price, stock, status) VALUES
    ((SELECT id FROM products WHERE slug = 'houndstooth-bow-cape-coat'), 'SN-1201-HBC-NOIR-XS', 'Noir', '#1E1B18', 'XS', 3190000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'houndstooth-bow-cape-coat'), 'SN-1201-HBC-NOIR-S', 'Noir', '#1E1B18', 'S', 3190000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'houndstooth-bow-cape-coat'), 'SN-1201-HBC-NOIR-M', 'Noir', '#1E1B18', 'M', 3190000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'houndstooth-bow-cape-coat'), 'SN-1201-HBC-NOIR-L', 'Noir', '#1E1B18', 'L', 3190000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'sheer-polka-dot-ruffle-dress'), 'SN-1201-SPD-NOIR-XS', 'Noir', '#1E1B18', 'XS', 2890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'sheer-polka-dot-ruffle-dress'), 'SN-1201-SPD-NOIR-S', 'Noir', '#1E1B18', 'S', 2890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'sheer-polka-dot-ruffle-dress'), 'SN-1201-SPD-NOIR-M', 'Noir', '#1E1B18', 'M', 2890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'sheer-polka-dot-ruffle-dress'), 'SN-1201-SPD-NOIR-L', 'Noir', '#1E1B18', 'L', 2890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'tulle-flare-mini-skort-black'), 'SN-1201-TFM-NOIR-XS', 'Noir', '#1E1B18', 'XS', 2450000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'tulle-flare-mini-skort-black'), 'SN-1201-TFM-NOIR-S', 'Noir', '#1E1B18', 'S', 2450000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'tulle-flare-mini-skort-black'), 'SN-1201-TFM-NOIR-M', 'Noir', '#1E1B18', 'M', 2450000, NULL, 12, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'tulle-flare-mini-skort-black'), 'SN-1201-TFM-NOIR-L', 'Noir', '#1E1B18', 'L', 2450000, NULL, 10, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id),
    color_name = VALUES(color_name),
    color_hex = VALUES(color_hex),
    size = VALUES(size),
    price = VALUES(price),
    compare_at_price = VALUES(compare_at_price),
    stock = VALUES(stock),
    status = 'ACTIVE';

-- 1201 accessories & footwear (XS/S/M/L to mirror the runway sizes array;
-- SKU color segment encodes the source colorway so SKUs stay unique)
INSERT INTO product_variants (product_id, sku, color_name, color_hex, size, price, compare_at_price, stock, status) VALUES
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-beige'), 'SN-1201-STLB-BGE-XS', 'Beige', '#D9C6A5', 'XS', 3890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-beige'), 'SN-1201-STLB-BGE-S', 'Beige', '#D9C6A5', 'S', 3890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-beige'), 'SN-1201-STLB-BGE-M', 'Beige', '#D9C6A5', 'M', 3890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-beige'), 'SN-1201-STLB-BGE-L', 'Beige', '#D9C6A5', 'L', 3890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-black'), 'SN-1201-STLB-BLK-XS', 'Black', '#1E1B18', 'XS', 3890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-black'), 'SN-1201-STLB-BLK-S', 'Black', '#1E1B18', 'S', 3890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-black'), 'SN-1201-STLB-BLK-M', 'Black', '#1E1B18', 'M', 3890000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'square-toe-long-boots-black'), 'SN-1201-STLB-BLK-L', 'Black', '#1E1B18', 'L', 3890000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-floral'), 'SN-1201-QVB-FLO-XS', 'Noir Floral', '#3A2E33', 'XS', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-floral'), 'SN-1201-QVB-FLO-S', 'Noir Floral', '#3A2E33', 'S', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-floral'), 'SN-1201-QVB-FLO-M', 'Noir Floral', '#3A2E33', 'M', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-floral'), 'SN-1201-QVB-FLO-L', 'Noir Floral', '#3A2E33', 'L', 2450000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-black'), 'SN-1201-QVB-BLK-XS', 'Black', '#1E1B18', 'XS', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-black'), 'SN-1201-QVB-BLK-S', 'Black', '#1E1B18', 'S', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-black'), 'SN-1201-QVB-BLK-M', 'Black', '#1E1B18', 'M', 2450000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'quilted-vanity-bag-black'), 'SN-1201-QVB-BLK-L', 'Black', '#1E1B18', 'L', 2450000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'long-shoulder-bag-mocha'), 'SN-1201-LSB-MOC-XS', 'Mocha', '#7A6658', 'XS', 2290000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'long-shoulder-bag-mocha'), 'SN-1201-LSB-MOC-S', 'Mocha', '#7A6658', 'S', 2290000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'long-shoulder-bag-mocha'), 'SN-1201-LSB-MOC-M', 'Mocha', '#7A6658', 'M', 2290000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'long-shoulder-bag-mocha'), 'SN-1201-LSB-MOC-L', 'Mocha', '#7A6658', 'L', 2290000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'bow-chunky-heel-pumps-black'), 'SN-1201-BCHP-BLK-XS', 'Black', '#1E1B18', 'XS', 2990000, NULL, 8, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'bow-chunky-heel-pumps-black'), 'SN-1201-BCHP-BLK-S', 'Black', '#1E1B18', 'S', 2990000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'bow-chunky-heel-pumps-black'), 'SN-1201-BCHP-BLK-M', 'Black', '#1E1B18', 'M', 2990000, NULL, 10, 'ACTIVE'),
    ((SELECT id FROM products WHERE slug = 'bow-chunky-heel-pumps-black'), 'SN-1201-BCHP-BLK-L', 'Black', '#1E1B18', 'L', 2990000, NULL, 8, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id),
    color_name = VALUES(color_name),
    color_hex = VALUES(color_hex),
    size = VALUES(size),
    price = VALUES(price),
    compare_at_price = VALUES(compare_at_price),
    stock = VALUES(stock),
    status = 'ACTIVE';

-- ── 5. Images — exact store-web paths from runway-catalog.ts ───────────────
-- product_images has no unique key on (product_id, image_url), so guard with
-- NOT EXISTS to stay idempotent on re-run.
INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Blush', '/images-1/products/blush-shaggy-cardigan-slip.webp',
       'Blush Shaggy Cardigan & Floral Lace Slip', 1, 1
FROM products p
WHERE p.slug = 'blush-shaggy-cardigan-slip'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/blush-shaggy-cardigan-slip.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Ivory', '/images-1/products/ribbon-bow-pinafore.webp',
       'Ribbon Bow Blouse & Pleated Pinafore', 1, 1
FROM products p
WHERE p.slug = 'ribbon-bow-pinafore'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/ribbon-bow-pinafore.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Blush', '/images-1/products/blush-teddy-lace-mini.webp',
       'Blush Teddy Coat & Lace Mini', 1, 1
FROM products p
WHERE p.slug = 'blush-teddy-lace-mini'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/blush-teddy-lace-mini.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Taupe', '/images-1/products/belted-wool-maxi-trench.webp',
       'Belted Wool Maxi Trench Coat', 1, 1
FROM products p
WHERE p.slug = 'belted-wool-maxi-trench'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/belted-wool-maxi-trench.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Noir', '/images-1/products/houndstooth-bow-cape-coat.webp',
       'Houndstooth Bow Cape Coat', 1, 1
FROM products p
WHERE p.slug = 'houndstooth-bow-cape-coat'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/houndstooth-bow-cape-coat.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Noir', '/images-1/products/sheer-polka-dot-ruffle-dress.webp',
       'Sheer Polka-Dot Ruffle Dress', 1, 1
FROM products p
WHERE p.slug = 'sheer-polka-dot-ruffle-dress'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images-1/products/sheer-polka-dot-ruffle-dress.webp');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Black', '/images/snidel-1201/product-only/SWFP265149_c_009_L.jpg',
       'Tulle Flare Mini Skort (Black)', 1, 1
FROM products p
WHERE p.slug = 'tulle-flare-mini-skort-black'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWFP265149_c_009_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Beige', '/images/snidel-1201/product-only/SWGS265617_c_056_L.jpg',
       'Square-Toe Long Boots (Beige)', 1, 1
FROM products p
WHERE p.slug = 'square-toe-long-boots-beige'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGS265617_c_056_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Black', '/images/snidel-1201/product-only/SWGS265617_c_009_L.jpg',
       'Square-Toe Long Boots (Black)', 1, 1
FROM products p
WHERE p.slug = 'square-toe-long-boots-black'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGS265617_c_009_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Noir Floral', '/images/snidel-1201/product-only/SWGB265630_c_930_L.jpg',
       'Quilted Vanity Bag (Noir Floral)', 1, 1
FROM products p
WHERE p.slug = 'quilted-vanity-bag-floral'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGB265630_c_930_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Black', '/images/snidel-1201/product-only/SWGB265630_c_009_L.jpg',
       'Quilted Vanity Bag (Black)', 1, 1
FROM products p
WHERE p.slug = 'quilted-vanity-bag-black'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGB265630_c_009_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Mocha', '/images/snidel-1201/product-only/SWGB265625_c_058_L.jpg',
       'Long Shoulder Bag (Mocha)', 1, 1
FROM products p
WHERE p.slug = 'long-shoulder-bag-mocha'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGB265625_c_058_L.jpg');

INSERT INTO product_images (product_id, color_name, image_url, alt_text, is_primary, display_order)
SELECT p.id, 'Black', '/images/snidel-1201/product-only/SWGS265619_c_009_L.jpg',
       'Bow Chunky-Heel Pumps (Black)', 1, 1
FROM products p
WHERE p.slug = 'bow-chunky-heel-pumps-black'
  AND NOT EXISTS (SELECT 1 FROM product_images i
                  WHERE i.product_id = p.id
                    AND i.image_url = '/images/snidel-1201/product-only/SWGS265619_c_009_L.jpg');
