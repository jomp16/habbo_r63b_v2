/*
 * Copyright (C) 2015-2026 jomp16 <root@rwx.ovh>
 *
 * This file is part of habbo_r63b_v2.
 *
 * habbo_r63b_v2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * habbo_r63b_v2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with habbo_r63b_v2. If not, see <http://www.gnu.org/licenses/>.
 */

-- Cruzamento de mascotes nas caixas de criação (docs/PLAN_PET_BREEDING.md). Expand-only, idempotente.

-- 1) Cores que o cruzamento pode dar, por filhote, e a raridade de cada uma (1 comum, 2 incomum, 3 raro, 4 épico).
-- breed_id = paleta do asset do filhote = índice de pet.breed.<tipo>.<n> (24/25: 0-19; 28/29/30: 1-20, a 20 é a
-- "dourada"). Raridade pelas listas dos guias; as 4 cores que eles não citam seguem o bloco por índice.
CREATE TABLE IF NOT EXISTS `pet_breeding_races` (
    `pet_type`     INT     NOT NULL,
    `breed_id`     INT     NOT NULL,
    `rarity_level` TINYINT NOT NULL,
    PRIMARY KEY (`pet_type`, `breed_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `pet_breeding_races` (`pet_type`, `breed_id`, `rarity_level`)
VALUES (24, 0, 1), (24, 1, 1), (24, 2, 1), (24, 4, 1), (24, 5, 1), (24, 6, 1),
       (24, 7, 2), (24, 8, 2), (24, 9, 2), (24, 14, 2), (24, 19, 2),
       (24, 12, 3), (24, 13, 3), (24, 15, 3), (24, 16, 3), (24, 17, 3), (24, 18, 3),
       (24, 3, 4), (24, 10, 4), (24, 11, 4),
       (25, 0, 1), (25, 1, 1), (25, 2, 1), (25, 3, 1), (25, 7, 1), (25, 8, 1), (25, 9, 1),
       (25, 4, 2), (25, 5, 2), (25, 6, 2), (25, 11, 2), (25, 12, 2), (25, 13, 2),
       (25, 10, 3), (25, 14, 3), (25, 15, 3), (25, 16, 3),
       (25, 17, 4), (25, 18, 4), (25, 19, 4),
       (28, 1, 1), (28, 2, 1), (28, 3, 1), (28, 4, 1), (28, 5, 1), (28, 6, 1),
       (28, 7, 2), (28, 8, 2), (28, 9, 2), (28, 10, 2), (28, 11, 2),
       (28, 12, 3), (28, 13, 3), (28, 14, 3), (28, 15, 3), (28, 16, 3), (28, 17, 3),
       (28, 18, 4), (28, 19, 4), (28, 20, 4),
       (29, 1, 1), (29, 2, 1), (29, 3, 1), (29, 4, 1), (29, 5, 1), (29, 6, 1),
       (29, 7, 2), (29, 8, 2), (29, 9, 2), (29, 10, 2), (29, 11, 2),
       (29, 12, 3), (29, 13, 3), (29, 14, 3), (29, 15, 3), (29, 16, 3), (29, 17, 3),
       (29, 18, 4), (29, 19, 4), (29, 20, 4),
       (30, 1, 1), (30, 2, 1), (30, 3, 1), (30, 4, 1), (30, 5, 1), (30, 6, 1),
       (30, 7, 2), (30, 8, 2), (30, 9, 2), (30, 10, 2), (30, 11, 2),
       (30, 12, 3), (30, 13, 3), (30, 14, 3), (30, 15, 3), (30, 16, 3), (30, 17, 3),
       (30, 18, 4), (30, 19, 4), (30, 20, 4)
ON DUPLICATE KEY UPDATE `rarity_level` = VALUES(`rarity_level`);

-- 2) Chance de cada raridade (%) com os pais no nível 1 e no 20; entre os dois, interpolação linear pela média dos
-- níveis (nenhuma fonte dá a fórmula da Sulake; o client só mostra os números que o servidor manda).
CREATE TABLE IF NOT EXISTS `pet_breeding_rarities` (
    `rarity_level`    TINYINT NOT NULL,
    `chance_level_1`  INT     NOT NULL,
    `chance_level_20` INT     NOT NULL,
    PRIMARY KEY (`rarity_level`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `pet_breeding_rarities` (`rarity_level`, `chance_level_1`, `chance_level_20`)
VALUES (1, 60, 30), (2, 25, 30), (3, 12, 28), (4, 3, 12)
ON DUPLICATE KEY UPDATE `chance_level_1` = VALUES(`chance_level_1`), `chance_level_20` = VALUES(`chance_level_20`);

-- 3) As caixas (furniture_multistate: 0 vazia, 1 um mascote, 2 cruzando). O banco tinha breedingbear/breedingterrier
-- e default.
UPDATE `furnishings`
SET `interaction_type` = 'breeding_nest', `interaction_modes_count` = 3
WHERE `item_name` IN ('pet_breeding_bear', 'pet_breeding_terrier', 'pet_breeding_cat', 'pet_breeding_dog',
                      'pet_breeding_pig');

-- 4) Headers. Cliente -> servidor: ConfirmPetBreedingComposer (nestId, name, pet1, pet2) e CancelPetBreeding (nestId).
-- Servidor -> cliente: ConfirmBreedingRequest (abre a janela), ConfirmBreedingResult e NestBreedingSuccess.
-- WIN63: hash da mensagem no Messages.txt de cada build; os de 2025-12 a 2026-01 (hash do 2572 diferente) e o
-- RELEASE63 2013 saem da classe registrada em onConfirmPetBreeding/onConfirmPetBreedingResult/onNestBreedingSuccess
-- e dos composers de confirmPetBreeding/cancelPetBreeding no AS3. 2011-10, 2011-12, 2012-04 e 2012-07 não têm a
-- janela da caixa (nem as strings breedpets.nestbreeding): DISABLED. PRODUCTION: pelas mesmas classes no AS3 de cada
-- build (AvatarInfoWidget -> composers; handler de pets da sessão -> eventos), mesmo formato dos parsers.
CREATE TEMPORARY TABLE `v44_headers` (
    `release_name` VARCHAR(100) NOT NULL,
    `confirm`      INT          NOT NULL,
    `cancel`       INT          NOT NULL,
    `request`      INT          NOT NULL,
    `result`       INT          NOT NULL,
    `success`      INT          NOT NULL
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `v44_headers` (`release_name`, `confirm`, `cancel`, `request`, `result`, `success`)
VALUES ('RELEASE63-201305221112-286302280', 1693, 50, 2630, 1969, 3967),
       ('PRODUCTION-201611291003-338511768', 3382, 2713, 634, 1625, 2527),
       ('PRODUCTION-202104091531-593308026', 1294, 3203, 1163, 1097, 2705),
       ('PRODUCTION-202111191349-636893688', 3636, 162, 2217, 3392, 636),
       ('PRODUCTION-202311200305-397722618', 1333, 912, 2489, 1291, 1782),
       ('WIN63-202512101753-364126151', 2856, 3730, 839, 1034, 3581),
       ('WIN63-202601062255-671620806', 226, 3578, 1875, 3778, 1772),
       ('WIN63-202601121721-391685409', 899, 447, 730, 999, 1127),
       ('WIN63-202601221005-86019430', 2472, 621, 540, 841, 2825),
       ('WIN63-202602091725-383015954', 41, 436, 3407, 97, 2406),
       ('WIN63-202602131518-521997437', 3529, 2409, 3961, 753, 2336),
       ('WIN63-202602181049-129106954', 3952, 77, 1804, 425, 1934),
       ('WIN63-202604081729-823620372', 3740, 3880, 2588, 3317, 1052),
       ('WIN63-202608061514-667123007', 434, 934, 1411, 3688, 854),
       ('WIN63-202609021410-356326612', 2045, 3442, 2502, 1882, 2888),
       ('WIN63-202609021434-290314188', 303, 2214, 2173, 4, 1901),
       ('WIN63-202609091217-117204808', 3592, 1409, 583, 1349, 1817),
       ('WIN63-202609161723-93809945', 2794, 3341, 2727, 40, 3925),
       ('WIN63-202610121709-785561319', 161, 674, 129, 2401, 769),
       ('WIN63-202610271147-806594867', 3680, 616, 1920, 2069, 1117),
       ('WIN63-202611041140-327405090', 652, 920, 2572, 3480, 2410);

-- (tabela derivada: um LEFT JOIN ... ON logo antes do ON DUPLICATE KEY confunde o parser do MariaDB)
INSERT INTO `releases_incoming_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT x.`release_name`, x.`name`, x.`header`, x.`override_method`
FROM (
    SELECT r.`release_name`, n.`name`,
           CASE n.`name` WHEN 'PET_BREEDING_CONFIRM' THEN v.`confirm` ELSE v.`cancel` END AS `header`,
           CASE WHEN v.`release_name` IS NULL AND r.`release_name` LIKE 'RELEASE63-%' THEN 'DISABLED' END AS `override_method`
    FROM `releases` r
    CROSS JOIN (SELECT 'PET_BREEDING_CONFIRM' AS `name` UNION ALL SELECT 'PET_BREEDING_CANCEL') n
    LEFT JOIN `v44_headers` v ON v.`release_name` = r.`release_name`
) x
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

INSERT INTO `releases_outgoing_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT x.`release_name`, x.`name`, x.`header`, x.`override_method`
FROM (
    SELECT r.`release_name`, n.`name`,
           CASE n.`name`
               WHEN 'PET_BREEDING_CONFIRM_REQUEST' THEN v.`request`
               WHEN 'PET_BREEDING_CONFIRM_RESULT' THEN v.`result`
               ELSE v.`success` END AS `header`,
           CASE WHEN v.`release_name` IS NULL AND r.`release_name` LIKE 'RELEASE63-%' THEN 'DISABLED' END AS `override_method`
    FROM `releases` r
    CROSS JOIN (SELECT 'PET_BREEDING_CONFIRM_REQUEST' AS `name` UNION ALL SELECT 'PET_BREEDING_CONFIRM_RESULT'
                UNION ALL SELECT 'PET_BREEDING_NEST_SUCCESS') n
    LEFT JOIN `v44_headers` v ON v.`release_name` = r.`release_name`
) x
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

DROP TEMPORARY TABLE `v44_headers`;
