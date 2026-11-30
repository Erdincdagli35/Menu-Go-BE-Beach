-- Assign an individual, product-appropriate image to each seeded menu item.
-- Existing manually configured image URLs are intentionally preserved.
UPDATE items AS i
SET image_url = image_map.image_url
FROM (VALUES
    ('Çay', 'https://images.pexels.com/photos/35386135/pexels-photo-35386135.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Türk Kahvesi', 'https://images.pexels.com/photos/30571885/pexels-photo-30571885.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Nescafe', 'https://www.nescafe.com/no/sites/default/files/2023-11/SBU_Nescafe_Product-Desc_Desktop-Mobile_Classic-2_205210398_1680by1240px_220606_1.jpg'),
    ('Küçük Su', 'https://images.pexels.com/photos/9550784/pexels-photo-9550784.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Büyük Su', 'https://images.pexels.com/photos/25216812/pexels-photo-25216812.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Soğuk Kahve Çeşitleri', 'https://images.pexels.com/photos/35633449/pexels-photo-35633449.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Soda', 'https://images.pexels.com/photos/4222707/pexels-photo-4222707.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Ayran', 'https://images.pexels.com/photos/18142603/pexels-photo-18142603.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Soğuk İçecekler', 'https://images.pexels.com/photos/37617226/pexels-photo-37617226.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Ev Yapımı Limonata', 'https://images.pexels.com/photos/25328043/pexels-photo-25328043.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Red Bull', 'https://images.pexels.com/photos/17423286/pexels-photo-17423286.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Tuborg', 'https://images.pexels.com/photos/7421851/pexels-photo-7421851.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Carlsberg', 'https://images.pexels.com/photos/4336734/pexels-photo-4336734.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Sol', 'https://images.pexels.com/photos/4955258/pexels-photo-4955258.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Kaşarlı Tost', 'https://images.pexels.com/photos/14773001/pexels-photo-14773001.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Karışık Tost', 'https://images.pexels.com/photos/5836767/pexels-photo-5836767.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Gözleme Çeşitleri', 'https://images.pexels.com/photos/14777154/pexels-photo-14777154.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Hamburger', 'https://images.pexels.com/photos/3219609/pexels-photo-3219609.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Cheese Hamburger', 'https://images.pexels.com/photos/7764699/pexels-photo-7764699.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Patates', 'https://images.pexels.com/photos/5378423/pexels-photo-5378423.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Sigara Böreği', 'https://images.pexels.com/photos/38356213/pexels-photo-38356213.jpeg?auto=compress&cs=tinysrgb&w=900'),
    ('Bira Tabağı', 'https://images.pexels.com/photos/33929953/pexels-photo-33929953.jpeg?auto=compress&cs=tinysrgb&w=900')
) AS image_map(tr_name, image_url),
items_translation AS translation
WHERE translation.menu_item_id = i.id
  AND translation.lang = 'TR'
  AND translation.name = image_map.tr_name
  AND (i.image_url IS NULL OR i.image_url = '');
