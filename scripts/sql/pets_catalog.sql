-- Catálogo de mascotes (DML avulso, fora do Flyway): roda no banco DEV primeiro e, aprovado, no de produção.
-- Idempotente (procura as páginas pelo code_name e as ofertas por página + catalog_name): rodar de novo não duplica.
-- Pré-requisito: a migration V40__pets.sql (tipos pet_food/pet_drink/pet_toy/pet_nest e estados), aplicada no boot.
--
-- Uso: MYSQL_PWD=... mariadb -h<host> -u<user> <banco> < scripts/sql/pets_catalog.sql
--
-- Seção "Mascotes" (code_name pets_info), depois da página "Cães" (pet_dog):
--   * Mascotes clássicos, tipos 1-7 do productdata ("a0 pet1".."a0 pet7", "<mascote> e comida inicial"): os assets
--     têm as mesmas posturas do cachorro (mesmos 18 comandos); as raças já estão em `pet_breeds`. Mesmo formato da
--     página do cachorro: layout `pets`, item_name = Repolho (petfood3, a comida inicial entregue de brinde).
--   * Aranha, tartaruga, pintinho, sapo, dragão, macaco e cavalo ("a0 pet8".."a0 pet15"): comandos inferidos das
--     posturas do asset de cada um (PetCommand/PetAssets); comida inicial pela descrição do furnidata ("Uvas Aranhosas:
--     somente para aranhas", "Camarões: só para tartarugas", "Milho: os pintinhos vão amar", "A mosca", pimenta para o
--     dragão, banana para o macaco e o milho de cavalo `pet_food_corn` = "375,15,0"). Raças do pintinho: as 5 paletas
--     do chicken.swf (as mesmas do Morningstar).
--   * Acessórios (furnidata, categoria de mascote, só os que têm offerid): Comida, Água e Brinquedos, Camas e os
--     produtos do cavalo (selas, shampoos, tinturas e penteados; specialtype 13-16).
-- Preços: mascotes 20 (igual ao cachorro já existente); comida, água, brinquedos e produtos 3; camas e selas 5.
-- Pré-requisito do cavalo: a migration V41__horse.sql (pacotes, pet_product, pet_breeds.color_tag).

-- 1) Páginas
INSERT INTO `catalog_pages` (`parent_id`, `name`, `code_name`, `icon_image`, `visible`, `enabled`, `min_rank`,
                             `club_only`, `order_num`, `page_layout`, `page_headline`, `page_teaser`, `page_special`,
                             `page_text1`, `page_text2`, `page_text_details`, `page_text_teaser`)
SELECT parent.`id`, v.`name`, v.`code_name`, 24, 1, 1, 1, 0, v.`order_num`, v.`layout`, v.`headline`, '', '',
       v.`text1`, v.`text2`, v.`details`, v.`teaser`
FROM (
SELECT 'Gatos' AS `name`, 'pet_cat' AS `code_name`, 2 AS `order_num`, 'pets' AS `layout`,
       'catalog_pet_headline1_br' AS `headline`,
       'Ronrons, arranhões e cochilos no sol. Um gatinho é o companheiro perfeito para o seu Quarto!' AS `text1`,
       'Escolha o nome:' AS `text2`, 'Escolha uma cor:' AS `details`, 'Escolha uma raça:' AS `teaser`
UNION ALL SELECT 'Crocodilos', 'pet_croco', 3, 'pets', 'catalog_pet_headline1_br',
       'Escamas, dentes afiados e um sorriso enorme. Quem disse que um crocodilo não pode ser fofo?',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Terriers', 'pet_terrier', 4, 'pets', 'catalog_pet_headline1_br',
       'Pequeno, peludo e cheio de energia: o terrier adora brincar e seguir o dono por todo lado.',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Ursos', 'pet_bear', 5, 'pets', 'catalog_pet_headline1_br',
       'Grande, fofo e dorminhoco. Um urso precisa de muita comida e de um bom ninho para descansar.',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Porcos', 'pet_pig', 6, 'pets', 'catalog_pet_headline1_br',
       'Ele adora comida, lama e carinho. Um porquinho deixa qualquer Quarto mais divertido!',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Leões', 'pet_lion', 7, 'pets', 'catalog_pet_headline1_br',
       'O Rei da Floresta! Treine o seu leão e mostre quem manda no Quarto.',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Rinocerontes', 'pet_rhino', 8, 'pets', 'catalog_pet_headline1_br',
       'Forte, teimoso e de bom coração. Com paciência, até um rinoceronte aprende truques.',
       'Escolha o nome:', 'Escolha uma cor:', 'Escolha uma raça:'
UNION ALL SELECT 'Aranhas', 'pet_spider', 9, 'pets', 'catalog_pet_headline1_br',
       'Oito patas, muita energia e passos de dança. A aranha é o mascote mais sinistro (e divertido) do Hotel.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Tartarugas', 'pet_turtle', 10, 'pets', 'catalog_pet_headline1_br',
       'Devagar e sempre: a tartaruga rola, nada e se esconde no casco quando quer sossego.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Pintinhos', 'pet_chicken', 11, 'pets', 'catalog_pet_headline1_br',
       'Piu piu! O pintinho dança a dança da galinha e dá saltos triplos.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Sapos', 'pet_frog', 12, 'pets', 'catalog_pet_headline1_br',
       'Ele coaxa, mergulha, acena e relaxa. Um sapo canta para você no seu Quarto!',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Dragões', 'pet_dragon', 13, 'pets', 'catalog_pet_headline1_br',
       'Abra as asas e solte fogo! Treine o seu dragão até o anel de fogo.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Macacos', 'pet_monkey', 14, 'pets', 'catalog_pet_headline1_br',
       'Bagunceiro e brincalhão: o macaco dança, gira e adora uma banana.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Cavalos', 'pet_horse', 15, 'pets', 'catalog_pet_headline1_br',
       'O primeiro mascote que você pode montar! Com uma sela, cavalgue pelo seu Quarto e mude crina e pelagem com os produtos.',
       'Escolha o nome:', 'Escolha uma cor:', ''
UNION ALL SELECT 'Acessórios para Cavalos', 'pet_horse_accessories', 23, 'default_3x3', 'catalog_pet_header1_pt',
       'Sela para montar e shampoos, tinturas e penteados para o seu cavalo. Coloque no Quarto e clique duas vezes para usar (uso único, menos a sela).',
       '', '', ''
UNION ALL SELECT 'Comida', 'pet_food', 20, 'default_3x3', 'catalog_header_petfood',
       'Mascote com fome não obedece! Cada comida rende várias porções e devolve a energia para treinar.',
       '', '', ''
UNION ALL SELECT 'Água e Brinquedos', 'pet_accessories', 21, 'default_3x3', 'catalog_pet_header1_pt',
       'Água fresca para matar a sede e brinquedos para deixar o seu mascote feliz.',
       '', '', ''
UNION ALL SELECT 'Camas', 'pet_nests', 22, 'default_3x3', 'catalog_pet_header2_pt',
       'Mascote cansado procura a cama para dormir e recupera a energia mais rápido nela.',
       '', '', ''
) v
JOIN `catalog_pages` parent ON parent.`code_name` = 'pets_info'
WHERE NOT EXISTS (SELECT 1 FROM `catalog_pages` p WHERE p.`code_name` = v.`code_name`);

-- 2) Mascotes (comprados pelo CatalogPetService: catalog_name = código do productdata)
INSERT INTO `catalog_items` (`page_id`, `item_name`, `order_num`, `catalog_name`, `cost_credits`, `price_points`,
                             `point_type`, `amount`, `extra_data`)
SELECT p.`id`, v.`food`, 1, v.`catalog_name`, 20, 0, 0, 1, '{}'
FROM (
SELECT 'pet_cat' AS `code_name`, 'a0 pet1' AS `catalog_name`, 'petfood3' AS `food`
UNION ALL SELECT 'pet_croco', 'a0 pet2', 'petfood3'
UNION ALL SELECT 'pet_terrier', 'a0 pet3', 'petfood3'
UNION ALL SELECT 'pet_bear', 'a0 pet4', 'petfood3'
UNION ALL SELECT 'pet_pig', 'a0 pet5', 'petfood3'
UNION ALL SELECT 'pet_lion', 'a0 pet6', 'petfood3'
UNION ALL SELECT 'pet_rhino', 'a0 pet7', 'petfood3'
UNION ALL SELECT 'pet_spider', 'a0 pet8', 'petfood18'
UNION ALL SELECT 'pet_turtle', 'a0 pet9', 'petfood24'
UNION ALL SELECT 'pet_chicken', 'a0 pet10', 'petfood20'
UNION ALL SELECT 'pet_frog', 'a0 pet11', 'petfood19'
UNION ALL SELECT 'pet_dragon', 'a0 pet12', 'petfood22'
UNION ALL SELECT 'pet_monkey', 'a0 pet14', 'petfood25'
UNION ALL SELECT 'pet_horse', 'a0 pet15', 'pet_food_corn'
) v
JOIN `catalog_pages` p ON p.`code_name` = v.`code_name`
WHERE NOT EXISTS (SELECT 1 FROM `catalog_items` i WHERE i.`page_id` = p.`id` AND i.`catalog_name` = v.`catalog_name`);

-- 2b) Raças: pintinho (não vinha em pet_breeds) e crocodilo (11 de 12 estavam com sellable=0);
-- pets >= 8 usam NewPetsCatalogWidget (swatches multi-cor, sem dropdown de raça), então page_text_teaser fica vazio.
INSERT INTO `pet_breeds` (`pet_type`, `breed_id`, `palette_id`, `sellable`, `rare`)
VALUES (10, 0, 0, 1, 0), (10, 1, 1, 1, 0), (10, 2, 2, 1, 0), (10, 3, 3, 1, 0), (10, 4, 4, 1, 0)
ON DUPLICATE KEY UPDATE `sellable` = VALUES(`sellable`);

UPDATE `pet_breeds` SET `sellable` = 1 WHERE `pet_type` = 2;

UPDATE `catalog_pages` SET `page_text_teaser` = ''
WHERE `code_name` IN ('pet_spider', 'pet_turtle', 'pet_chicken', 'pet_frog', 'pet_dragon', 'pet_monkey', 'pet_horse');

-- 3) Acessórios (mobis comuns; só os que existem em `furnishings`, na ordem da lista).
-- catalog_name = código do productdata quando existe (o client tira dele nome e descrição da oferta); sem código
-- certo, em branco e o client usa o nome do furnidata. Códigos conferidos no productdata do hotel: petfood1-4 têm
-- prefixo ("A0 petfood1".."a0 petfood4"), o resto das comidas, brinquedos e camas usa o próprio item_name. Baldes de
-- água e bolas de borracha só casam pelo nome, de forma ambígua (um nome em 2 códigos; 5 códigos "A0 pettoyN" para as
-- 5 cores): em branco.
INSERT INTO `catalog_items` (`page_id`, `item_name`, `order_num`, `catalog_name`, `cost_credits`, `price_points`,
                             `point_type`, `amount`, `extra_data`)
SELECT p.`id`, v.`item_name`, v.`order_num`,
       CASE
           WHEN v.`item_name` IN ('petfood1', 'petfood2', 'petfood3') THEN CONCAT('A0 ', v.`item_name`)
           WHEN v.`item_name` = 'petfood4' THEN 'a0 petfood4'
           WHEN v.`item_name` LIKE 'waterbowl%' OR v.`item_name` LIKE 'toy1%' THEN ''
           ELSE v.`item_name`
       END,
       v.`credits`, 0, 0, 1, '{}'
FROM (
SELECT 'pet_food' AS `code_name`, 'petfood3' AS `item_name`, 1 AS `order_num`, 3 AS `credits`
UNION ALL SELECT 'pet_food', 'petfood1', 2, 3
UNION ALL SELECT 'pet_food', 'petfood2', 3, 3
UNION ALL SELECT 'pet_food', 'petfood4', 4, 3
UNION ALL SELECT 'pet_food', 'petfood5', 5, 3
UNION ALL SELECT 'pet_food', 'petfood6', 6, 3
UNION ALL SELECT 'pet_food', 'petfood7', 7, 3
UNION ALL SELECT 'pet_food', 'petfood8', 8, 3
UNION ALL SELECT 'pet_food', 'petfood9', 9, 3
UNION ALL SELECT 'pet_food', 'petfood10', 10, 3
UNION ALL SELECT 'pet_food', 'petfood11', 11, 3
UNION ALL SELECT 'pet_food', 'petfood12', 12, 3
UNION ALL SELECT 'pet_food', 'petfood13', 13, 3
UNION ALL SELECT 'pet_food', 'petfood14', 14, 3
UNION ALL SELECT 'pet_food', 'petfood15', 15, 3
UNION ALL SELECT 'pet_food', 'petfood16', 16, 3
UNION ALL SELECT 'pet_food', 'petfood17', 17, 3
UNION ALL SELECT 'pet_food', 'pet_food_corn', 18, 3
UNION ALL SELECT 'pet_food', 'petfood_19', 19, 3
UNION ALL SELECT 'pet_food', 'petfood18', 20, 3
UNION ALL SELECT 'pet_food', 'petfood19', 21, 3
UNION ALL SELECT 'pet_food', 'petfood22', 22, 3
UNION ALL SELECT 'pet_food', 'petfood23', 23, 3
UNION ALL SELECT 'pet_food', 'petfood24', 24, 3
UNION ALL SELECT 'pet_food', 'petfood25', 25, 3
UNION ALL SELECT 'pet_food', 'petfood26', 26, 3
UNION ALL SELECT 'pet_food', 'petfood27', 27, 3
UNION ALL SELECT 'pet_food', 'petfood28', 28, 3
UNION ALL SELECT 'pet_food', 'petfood29', 29, 3
UNION ALL SELECT 'pet_food', 'petfood30', 30, 3
UNION ALL SELECT 'pet_food', 'petfood31', 31, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl*1', 1, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl*2', 2, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl*3', 3, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl*4', 4, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl*5', 5, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl_basic*1', 6, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl_basic*2', 7, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl_basic*3', 8, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl_basic*4', 9, 3
UNION ALL SELECT 'pet_accessories', 'waterbowl_basic*5', 10, 3
UNION ALL SELECT 'pet_accessories', 'pet_waterbottle', 11, 3
UNION ALL SELECT 'pet_accessories', 'toy1', 12, 3
UNION ALL SELECT 'pet_accessories', 'toy1*1', 13, 3
UNION ALL SELECT 'pet_accessories', 'toy1*2', 14, 3
UNION ALL SELECT 'pet_accessories', 'toy1*3', 15, 3
UNION ALL SELECT 'pet_accessories', 'toy1*4', 16, 3
UNION ALL SELECT 'pet_accessories', 'pet_toy_ball', 17, 3
UNION ALL SELECT 'pet_accessories', 'toy2', 18, 3
UNION ALL SELECT 'pet_accessories', 'pet_toy_trampoline', 19, 3
UNION ALL SELECT 'pet_accessories', 'pet_puppy_toy', 20, 3
UNION ALL SELECT 'pet_accessories', 'pet_ufo_toy', 21, 3
UNION ALL SELECT 'pet_nests', 'nest_plow_reg', 1, 5
UNION ALL SELECT 'pet_nests', 'nest_plow_bro', 2, 5
UNION ALL SELECT 'pet_nests', 'nest_plow_blu', 3, 5
UNION ALL SELECT 'pet_nests', 'nest_plow_red', 4, 5
UNION ALL SELECT 'pet_nests', 'nest_plow_skl', 5, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_red', 6, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_blu', 7, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_bla', 8, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_prp', 9, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_grn', 10, 5
UNION ALL SELECT 'pet_nests', 'nest_snug_yel', 11, 5
UNION ALL SELECT 'pet_nests', 'nest_basket', 12, 5
UNION ALL SELECT 'pet_nests', 'nest_bed', 13, 5
UNION ALL SELECT 'pet_nests', 'nest_box', 14, 5
UNION ALL SELECT 'pet_nests', 'nest_nest', 15, 5
UNION ALL SELECT 'pet_nests', 'nest_nails', 16, 5
UNION ALL SELECT 'pet_nests', 'pet_basket_blue', 17, 5
UNION ALL SELECT 'pet_nests', 'pet_basket_pink', 18, 5
UNION ALL SELECT 'pet_nests', 'pet_blanket_blue', 19, 5
UNION ALL SELECT 'pet_nests', 'pet_blanket_pink', 20, 5
UNION ALL SELECT 'pet_nests', 'nest_dirt', 21, 5
UNION ALL SELECT 'pet_nests', 'nest_ice', 22, 5
UNION ALL SELECT 'pet_nests', 'nest_lion', 23, 5
UNION ALL SELECT 'pet_nests', 'nest_lion2', 24, 5
UNION ALL SELECT 'pet_nests', 'nest_rhino', 25, 5
UNION ALL SELECT 'pet_nests', 'nest_pig', 26, 5
UNION ALL SELECT 'pet_nests', 'nest_terrarium', 27, 5
UNION ALL SELECT 'pet_nests', 'nest_turtle', 28, 5
UNION ALL SELECT 'pet_nests', 'nest_chick', 29, 5
UNION ALL SELECT 'pet_nests', 'nest_frog', 30, 5
UNION ALL SELECT 'pet_nests', 'nest_dragon', 31, 5
UNION ALL SELECT 'pet_nests', 'nest_monkey', 32, 5
UNION ALL SELECT 'pet_nests', 'nest_bunny', 33, 5
UNION ALL SELECT 'pet_nests', 'nest_bunny_dep', 34, 5
UNION ALL SELECT 'pet_nests', 'nest_bunny_love', 35, 5
UNION ALL SELECT 'pet_nests', 'nest_gnome', 36, 5
UNION ALL SELECT 'pet_nests', 'nest_leprechaun', 37, 5
UNION ALL SELECT 'pet_nests', 'nest_pterosaur', 38, 5
UNION ALL SELECT 'pet_nests', 'nest_raptor', 39, 5
UNION ALL SELECT 'pet_horse_accessories', 'horse_saddle1', 1, 5
UNION ALL SELECT 'pet_horse_accessories', 'horse_saddle2', 2, 5
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_01', 10, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_02', 11, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_03', 12, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_04', 13, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_05', 14, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_06', 15, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_07', 16, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_08', 17, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_09', 18, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_10', 19, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_11', 20, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_12', 21, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_13', 22, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_14', 23, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_dye_17', 24, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_01', 30, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_02', 31, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_03', 32, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_04', 33, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_05', 34, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_06', 35, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_07', 36, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_08', 37, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_09', 38, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_10', 39, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_11', 40, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_12', 41, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_13', 42, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_14', 43, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_15', 44, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_16', 45, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairdye_17', 46, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_0', 50, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_1', 51, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_2', 52, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_3', 53, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_4', 54, 3
UNION ALL SELECT 'pet_horse_accessories', 'horse_hairstyle_5', 55, 3
) v
JOIN `catalog_pages` p ON p.`code_name` = v.`code_name`
JOIN `furnishings` f ON f.`item_name` = v.`item_name`
WHERE NOT EXISTS (SELECT 1 FROM `catalog_items` i WHERE i.`page_id` = p.`id` AND i.`item_name` = v.`item_name`);
