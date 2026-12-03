-- Plantas monstro (pet type 16): plano em docs/PLAN_MONSTER_PLANTS.md.

-- 1) Mobis. A semente vira planta pelo uso (interactor monsterplant_seed); revitalizador, adubo e poções de recruzamento
-- são produtos de mascote (furnidata specialtype 20-22, customparams 16), como sela e shampoo. mnstr_compost fica comum.
UPDATE `furnishings`
SET `interaction_type` = 'monsterplant_seed'
WHERE `item_name` IN ('mnstr_seed', 'mnstr_seed_rare', 'mnstr_seed_nt');

UPDATE `furnishings`
SET `interaction_type` = 'pet_product'
WHERE `item_name` IN ('mnstr_revival', 'mnstr_revival_nt', 'mnstr_rebreed', 'mnstr_rebreed_2', 'mnstr_rebreed_3',
                      'mnstr_fert', 'mnstr_fert_nt');

-- 2) Headers. Cliente -> servidor: BreedPets (state, pet1, pet2), CompostPlant (petId), TogglePetBreedingPermission
-- (petId). Servidor -> cliente: PetStatusUpdate, PetLevelUpdate, PetBreeding (convite) e PetBreedingResult.
-- WIN63: hash de cada mensagem no Messages.txt do AIR 2026-11 (único em cada build; a 2025-12 conferida pela classe).
-- RELEASE63 2012-07 e 2013: pela classe (métodos do RoomSession após pickUpPet e o bloco de eventos após o PetInfo); no
-- 2012-07 o hash do toggle de cruzar do 2013 é o de MONTAR, por isso pela classe. PRODUCTION: Sulek
-- (habboair-patcher/cache/flash-<release>.json); o 2023-11 não tem compost/toggle lá, saíram da classe. 2012-07 não tem
-- compostagem (NULL = DISABLED); 2011-10, 2011-12 e 2012-04 não têm plantas: DISABLED.
-- O 2526 (2012-07) e o 3434 (2013) estavam como SETTINGS_SAVE_CHAT (V14/V7), mas são o BreedPets: 3 ints mandados só
-- pelo AvatarInfoWidget (cancelar/aceitar/pedir cruzamento), e esses clients não têm preferência de chat (o "salvar
-- chat" é do AIR). A chave única (release_name, header) faria o INSERT abaixo só reescrever a linha antiga.
UPDATE `releases_incoming_headers`
SET `header` = NULL, `override_method` = 'DISABLED'
WHERE `name` = 'SETTINGS_SAVE_CHAT'
  AND `release_name` IN ('RELEASE63-201207040943-767851649', 'RELEASE63-201305221112-286302280');

CREATE TEMPORARY TABLE `v45_headers` (
    `release_name` VARCHAR(100) NOT NULL,
    `breed`        INT          NOT NULL,
    `compost`      INT          NULL,
    `toggle`       INT          NOT NULL,
    `status`       INT          NOT NULL,
    `level`        INT          NOT NULL,
    `breeding`     INT          NOT NULL,
    `result`       INT          NOT NULL
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `v45_headers` (`release_name`, `breed`, `compost`, `toggle`, `status`, `level`, `breeding`, `result`)
VALUES ('RELEASE63-201207040943-767851649', 2526, NULL, 1270, 1534, 979, 1910, 2864),
       ('RELEASE63-201305221112-286302280', 3434, 649, 3379, 266, 1977, 408, 2421),
       ('PRODUCTION-201611291003-338511768', 1638, 3835, 3379, 1907, 2824, 1746, 1553),
       ('PRODUCTION-202104091531-593308026', 1125, 2319, 3076, 928, 1757, 2107, 3533),
       ('PRODUCTION-202111191349-636893688', 2536, 2229, 1458, 281, 1432, 48, 2551),
       ('PRODUCTION-202311200305-397722618', 702, 1129, 2634, 336, 2025, 837, 2681),
       ('WIN63-202512101753-364126151', 954, 3585, 136, 453, 2012, 622, 2421),
       ('WIN63-202601062255-671620806', 1104, 57, 1093, 1345, 1610, 1577, 242),
       ('WIN63-202601121721-391685409', 3464, 2198, 1400, 249, 2560, 95, 1644),
       ('WIN63-202601221005-86019430', 3498, 1415, 3872, 952, 651, 3574, 3976),
       ('WIN63-202602091725-383015954', 1769, 3736, 2852, 1338, 616, 1047, 766),
       ('WIN63-202602131518-521997437', 1264, 336, 3619, 1345, 1196, 3728, 2867),
       ('WIN63-202602181049-129106954', 1011, 3564, 1176, 2575, 2500, 1630, 2876),
       ('WIN63-202604081729-823620372', 1180, 3061, 1901, 2835, 2286, 1950, 1314),
       ('WIN63-202608061514-667123007', 2916, 937, 1973, 3352, 3728, 2609, 3800),
       ('WIN63-202609021410-356326612', 469, 206, 1235, 3847, 3465, 249, 1252),
       ('WIN63-202609021434-290314188', 822, 170, 1773, 1276, 2865, 134, 635),
       ('WIN63-202609091217-117204808', 1505, 365, 375, 609, 358, 2621, 131),
       ('WIN63-202609161723-93809945', 2286, 2939, 3941, 1090, 3686, 2341, 3568),
       ('WIN63-202610121709-785561319', 3906, 3659, 2146, 2568, 3573, 378, 1422),
       ('WIN63-202610271147-806594867', 1042, 1158, 2448, 1494, 145, 2999, 336),
       ('WIN63-202611041140-327405090', 322, 1689, 3224, 1835, 415, 2641, 2194);

-- (tabela derivada: um LEFT JOIN ... ON logo antes do ON DUPLICATE KEY confunde o parser do MariaDB)
INSERT INTO `releases_incoming_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT x.`release_name`, x.`name`, x.`header`, x.`override_method`
FROM (
    SELECT y.`release_name`, y.`name`, y.`header`,
           CASE WHEN y.`header` IS NULL AND y.`release_name` LIKE 'RELEASE63-%' THEN 'DISABLED' END AS `override_method`
    FROM (
        SELECT r.`release_name`, n.`name`,
               CASE n.`name`
                   WHEN 'PET_BREED' THEN v.`breed`
                   WHEN 'PET_COMPOST' THEN v.`compost`
                   ELSE v.`toggle` END AS `header`
        FROM `releases` r
        CROSS JOIN (SELECT 'PET_BREED' AS `name` UNION ALL SELECT 'PET_COMPOST'
                    UNION ALL SELECT 'PET_TOGGLE_BREEDING') n
        LEFT JOIN `v45_headers` v ON v.`release_name` = r.`release_name`
    ) y
) x
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

INSERT INTO `releases_outgoing_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT x.`release_name`, x.`name`, x.`header`, x.`override_method`
FROM (
    SELECT r.`release_name`, n.`name`,
           CASE n.`name`
               WHEN 'PET_STATUS_UPDATE' THEN v.`status`
               WHEN 'PET_LEVEL_UPDATE' THEN v.`level`
               WHEN 'PET_BREEDING' THEN v.`breeding`
               ELSE v.`result` END AS `header`,
           CASE WHEN v.`release_name` IS NULL AND r.`release_name` LIKE 'RELEASE63-%' THEN 'DISABLED' END AS `override_method`
    FROM `releases` r
    CROSS JOIN (SELECT 'PET_STATUS_UPDATE' AS `name` UNION ALL SELECT 'PET_LEVEL_UPDATE'
                UNION ALL SELECT 'PET_BREEDING' UNION ALL SELECT 'PET_BREEDING_RESULT') n
    LEFT JOIN `v45_headers` v ON v.`release_name` = r.`release_name`
) x
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

DROP TEMPORARY TABLE `v45_headers`;
