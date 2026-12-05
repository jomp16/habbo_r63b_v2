-- Acessórios de mascote que a V40 deixou como 'default' (o regex dela só pegava waterbowl*, toy1/2, ...).
-- Classificados pelo furnidata (furniline pet_accessories, nomes/descrições) e pelos assets:
--   bebedouros: Calha, Tigelas básicas (water_bowl1*N), Taça de Leite, Cálices, Poça Sapo, Bacia Macacada;
--   brinquedo: Novelo vermelho.
-- Ficam como 'default' de propósito: horse_hay (Feno, decoração empilhável), ashtree (Árvore Queimada),
-- chão de feno/serragem, cercas, esterco e os demais mobis decorativos do estábulo.
-- Só troca o que ainda é 'default'.
UPDATE `furnishings` SET `interaction_type` = 'pet_drink'
WHERE `interaction_type` = 'default' AND `type` = 's'
  AND `item_name` REGEXP '^(horse_trough$|water_bowl1\\*|milkbowl$|grail_water$|grail_nectar$|pond$|lm_pond$)';

UPDATE `furnishings` SET `interaction_type` = 'pet_toy'
WHERE `interaction_type` = 'default' AND `type` = 's'
  AND `item_name` = 'yarn';
