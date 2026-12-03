-- Catálogo dos coelhos (DML avulso, fora do Flyway): roda no banco DEV primeiro e, aprovado, no de produção.
-- Idempotente (páginas pelo code_name, ofertas por página + catalog_name): rodar de novo não duplica.
-- Pré-requisitos: a migration V47__bunny_breeds.sql (raças em `pet_breeds`, aplicada no boot) e o catálogo de
-- mascotes já carregado (scripts/sql/pets_catalog.sql: seção `pets_info`, camas `nest_bunny*`, comida `petfood28`).
--
-- Uso: MYSQL_PWD=... mariadb -h<host> -u<user> <banco> < scripts/sql/pets_bunnies_catalog.sql
--
-- Um mascote por página (mesmo padrão dos outros), layout `pets`, widget novo (swatches, sem dropdown de raça):
--   Coelho Branco    "a0 pet17" (bunnyeaster, 5 cores)
--   Coelho Malvado   "a0 pet18" (bunnyevil)
--   Coelho Entediado "a0 pet19" (bunnydepressed)
--   Coelho Apaixonado "a0 pet20" (bunnylove)
-- Preço 20 créditos (igual aos demais mascotes). Comida inicial entregue de brinde: Cenoura (petfood28, furnidata
-- "Carrot"). As camas dos coelhos já estão na página "Camas".

-- 1) Páginas (depois de "Cavalos", antes de Comida)
INSERT INTO `catalog_pages` (`parent_id`, `name`, `code_name`, `icon_image`, `visible`, `enabled`, `min_rank`,
                             `club_only`, `order_num`, `page_layout`, `page_headline`, `page_teaser`, `page_special`,
                             `page_text1`, `page_text2`, `page_text_details`, `page_text_teaser`)
SELECT parent.`id`, v.`name`, v.`code_name`, 24, 1, 1, 1, 0, v.`order_num`, 'pets', 'catalog_pet_headline1_br', '', '',
       v.`text1`, 'Escolha o nome:', 'Escolha uma cor:', ''
FROM (
SELECT 'Coelhos' AS `name`, 'pet_bunny_easter' AS `code_name`, 16 AS `order_num`,
       'Orelhas compridas e focinho que não para de mexer. O coelho branco é puro carinho!' AS `text1`
UNION ALL SELECT 'Coelhos Malvados', 'pet_bunny_evil', 17,
       'Parece fofo, mas é puro mau humor. Só os mais corajosos adotam o coelho malvado.'
UNION ALL SELECT 'Coelhos Entediados', 'pet_bunny_depressed', 18,
       'Suspira, boceja e olha pro nada. Será que você consegue animar o coelho entediado?'
UNION ALL SELECT 'Coelhos Apaixonados', 'pet_bunny_love', 19,
       'Cheio de corações e de energia! O coelho apaixonado vive de amores pelo dono.'
) v
JOIN `catalog_pages` parent ON parent.`code_name` = 'pets_info'
WHERE NOT EXISTS (SELECT 1 FROM `catalog_pages` p WHERE p.`code_name` = v.`code_name`);

-- 2) Mascotes (comprados pelo CatalogPetService: catalog_name = código do productdata)
INSERT INTO `catalog_items` (`page_id`, `item_name`, `order_num`, `catalog_name`, `cost_credits`, `price_points`,
                             `point_type`, `amount`, `extra_data`)
SELECT p.`id`, 'petfood28', 1, v.`catalog_name`, 20, 0, 0, 1, '{}'
FROM (
SELECT 'pet_bunny_easter' AS `code_name`, 'a0 pet17' AS `catalog_name`
UNION ALL SELECT 'pet_bunny_evil', 'a0 pet18'
UNION ALL SELECT 'pet_bunny_depressed', 'a0 pet19'
UNION ALL SELECT 'pet_bunny_love', 'a0 pet20'
) v
JOIN `catalog_pages` p ON p.`code_name` = v.`code_name`
WHERE NOT EXISTS (SELECT 1 FROM `catalog_items` i WHERE i.`page_id` = p.`id` AND i.`catalog_name` = v.`catalog_name`);
