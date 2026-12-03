-- Catálogo de cruzamento de mascotes (caixas de criação) e plantas monstro (DML avulso, fora do Flyway):
-- roda no banco DEV primeiro e, aprovado, no de produção.
-- Idempotente (procura as páginas pelo code_name e as ofertas por página + item_name): rodar de novo não duplica.
-- Pré-requisitos: V44__pet_breeding.sql (breeding_nest) e V45__monster_plants.sql (monsterplant_seed / pet_product),
-- além de scripts/sql/pets_catalog.sql (seção pets_info).
--
-- Uso: MYSQL_PWD=... mariadb -h<host> -u<user> <banco> < scripts/sql/pets_breeding_and_plants_catalog.sql
--
-- Seção "Mascotes" (code_name pets_info):
--   * Plantas Monstro (order_num 16, logo após Cavalos = 15): sementes (comum e rara), adubo, revitalizador e as 3
--     poções de recruzamento (faixas 1-5, 6-8 e 9-10). Ficam de fora as variantes _nt (não negociáveis), mnstr_compost
--     (gerado ao compostar planta morta) e mnstr_waterfall (mobi decorativo).
--   * Caixas de Criação (order_num 24, após Acessórios para Cavalos = 23): as 5 caixas de filhotes (cão, gato,
--     terrier, urso e porco).

-- 1) Páginas
INSERT INTO `catalog_pages` (`parent_id`, `name`, `code_name`, `icon_image`, `visible`, `enabled`, `min_rank`,
                             `club_only`, `order_num`, `page_layout`, `page_headline`, `page_teaser`, `page_special`,
                             `page_text1`, `page_text2`, `page_text_details`, `page_text_teaser`)
SELECT parent.`id`, v.`name`, v.`code_name`, 24, 1, 1, 1, 0, v.`order_num`, 'default_3x3', v.`headline`, '', '',
       v.`text1`, '', '', ''
FROM (
SELECT 'Plantas Monstro' AS `name`, 'monster_plants' AS `code_name`, 16 AS `order_num`,
       'catalog_pet_header1_pt' AS `headline`,
       'Plante uma semente, cuide do bem-estar da sua Planta Monstro até ela crescer e cruze plantas adultas para gerar novas sementes e raridades!' AS `text1`
UNION ALL SELECT 'Caixas de Criação', 'pet_breeding', 24,
       'catalog_pet_header2_pt',
       'Coloque a caixa da espécie no Quarto e use o comando "Cruzar" em dois mascotes da mesma espécie para gerar um filhote!'
) v
JOIN `catalog_pages` parent ON parent.`code_name` = 'pets_info'
WHERE NOT EXISTS (SELECT 1 FROM `catalog_pages` p WHERE p.`code_name` = v.`code_name`);

-- 2) Ofertas (só as que existem em `furnishings`)
INSERT INTO `catalog_items` (`page_id`, `item_name`, `order_num`, `catalog_name`, `cost_credits`, `price_points`,
                             `point_type`, `amount`, `extra_data`)
SELECT p.`id`, v.`item_name`, v.`order_num`, v.`item_name`, v.`credits`, 0, 0, 1, '{}'
FROM (
SELECT 'monster_plants' AS `code_name`, 'mnstr_seed' AS `item_name`, 1 AS `order_num`, 5 AS `credits`
UNION ALL SELECT 'monster_plants', 'mnstr_seed_rare', 2, 15
UNION ALL SELECT 'monster_plants', 'mnstr_fert', 3, 3
UNION ALL SELECT 'monster_plants', 'mnstr_revival', 4, 3
UNION ALL SELECT 'monster_plants', 'mnstr_rebreed', 5, 10
UNION ALL SELECT 'monster_plants', 'mnstr_rebreed_2', 6, 30
UNION ALL SELECT 'monster_plants', 'mnstr_rebreed_3', 7, 80
UNION ALL SELECT 'pet_breeding', 'pet_breeding_dog', 1, 10
UNION ALL SELECT 'pet_breeding', 'pet_breeding_cat', 2, 10
UNION ALL SELECT 'pet_breeding', 'pet_breeding_terrier', 3, 10
UNION ALL SELECT 'pet_breeding', 'pet_breeding_bear', 4, 10
UNION ALL SELECT 'pet_breeding', 'pet_breeding_pig', 5, 10
) v
JOIN `catalog_pages` p ON p.`code_name` = v.`code_name`
JOIN `furnishings` f ON f.`item_name` = v.`item_name`
WHERE NOT EXISTS (SELECT 1 FROM `catalog_items` i WHERE i.`page_id` = p.`id` AND i.`item_name` = v.`item_name`);
