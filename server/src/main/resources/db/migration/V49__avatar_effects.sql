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

-- V49: efeitos de avatar vendidos pelo catálogo (produto `e`): tabelas, furnishings e headers das mensagens.
-- Só tabelas e linhas novas (expand-only), fora a padronização de um nome e a correção de um header descritas abaixo.
--
-- furnishing_effects: o que cada furnishing `avatar_effect<N>` entrega. A duração dos temporários não existe no catálogo
-- oficial (o cliente só mostra "%duration%"): 6 dias (518400 s), segundo a Habbox Wiki (Avatar Effects); o bastão de piñata
-- (24 h) não existe no nosso catálogo. Ajustável por linha, sem deploy (recarregar itens).
-- users_effects: UMA linha por unidade comprada. activated_at NULL = inativa no inventário; permanente = uma por usuário.
-- Quais efeitos são permanentes (186, 236, 247) é inferido da página `ny2015_permeffects`: a captura oficial não diz.

CREATE TABLE IF NOT EXISTS `furnishing_effects`
(
    `item_name`        VARCHAR(100) NOT NULL,
    `effect_id`        INT          NOT NULL,
    `sub_type`         INT          NOT NULL DEFAULT 0,
    `duration_seconds` INT          NOT NULL DEFAULT 518400,
    `permanent`        TINYINT(1)   NOT NULL DEFAULT 0,
    PRIMARY KEY (`item_name`),
    UNIQUE KEY `effect_id_sub_type` (`effect_id`, `sub_type`),
    CONSTRAINT `furnishing_effects_ibfk_1` FOREIGN KEY (`item_name`) REFERENCES `furnishings` (`item_name`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_520_ci;

CREATE TABLE IF NOT EXISTS `users_effects`
(
    `id`               INT        NOT NULL AUTO_INCREMENT,
    `user_id`          INT        NOT NULL,
    `effect_id`        INT        NOT NULL,
    `sub_type`         INT        NOT NULL DEFAULT 0,
    `duration_seconds` INT        NOT NULL,
    `permanent`        TINYINT(1) NOT NULL DEFAULT 0,
    `activated_at`     DATETIME   NULL     DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `user_id` (`user_id`),
    CONSTRAINT `users_effects_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_520_ci;

-- um furnishing por efeito vendido no catálogo oficial (ids das ofertas capturadas em 2026-12-04)
CREATE TEMPORARY TABLE `v49_effects`
(
    `effect_id` INT        NOT NULL,
    `permanent` TINYINT(1) NOT NULL DEFAULT 0
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `v49_effects` (`effect_id`, `permanent`)
VALUES (1, 0), (2, 0), (3, 0), (4, 0), (5, 0), (6, 0), (7, 0), (8, 0), (9, 0), (10, 0), (12, 0), (13, 0), (15, 0),
       (16, 0), (17, 0), (18, 0), (19, 0), (20, 0), (21, 0), (22, 0), (48, 0), (71, 0), (72, 0), (137, 0), (138, 0),
       (139, 0), (162, 0), (172, 0), (173, 0), (186, 1), (236, 1), (247, 1);

INSERT INTO `furnishings` (`item_name`, `type`, `stack_height`, `can_stack`, `allow_recycle`, `allow_trade`,
                           `allow_marketplace_sell`, `allow_gift`, `allow_inventory_stack`, `interaction_type`)
SELECT CONCAT('avatar_effect', e.`effect_id`), 'e', '0', 0, 0, 0, 0, 0, 0, 'default'
FROM `v49_effects` e
WHERE NOT EXISTS (SELECT 1 FROM `furnishings` f WHERE f.`item_name` = CONCAT('avatar_effect', e.`effect_id`));

-- permanente não tem duração (0): o cliente só recebe o flag
INSERT INTO `furnishing_effects` (`item_name`, `effect_id`, `sub_type`, `duration_seconds`, `permanent`)
SELECT CONCAT('avatar_effect', e.`effect_id`), e.`effect_id`, 0, IF(e.`permanent` = 1, 0, 518400), e.`permanent`
FROM `v49_effects` e
WHERE NOT EXISTS (SELECT 1 FROM `furnishing_effects` x WHERE x.`item_name` = CONCAT('avatar_effect', e.`effect_id`));

DROP TEMPORARY TABLE `v49_effects`;

-- Headers das mensagens de efeito, todos provados.
--   saída (servidor → cliente): AVATAR_EFFECT_ADDED, AVATAR_EFFECT_ACTIVATED, AVATAR_EFFECT_EXPIRED
--   entrada (cliente → servidor): AVATAR_EFFECT_ACTIVATE (o AVATAR_EFFECT, que seleciona, já existia)
-- O AvatarEffectSelectedMessageEvent (servidor → cliente) fica de fora: o cliente de 2011-2013 nem o registra e o
-- fluxo de selecionar já funciona com AVATAR_EFFECT + ROOM_USER_EFFECT.
--
-- PRODUCTION e WIN63: ids do cache Sulek (habboair-patcher/cache/flash-*.json: AvatarEffectAddedMessageEvent,
-- AvatarEffectActivatedMessageEvent, AvatarEffectExpiredMessageEvent, AvatarEffectActivatedComposer), conferidos contra os
-- headers de AVATAR_EFFECTS, ROOM_USER_EFFECT e AVATAR_EFFECT que o banco já tinha nas mesmas releases (batem).
-- RELEASE63 2011-10..2013-05 (fora do cache): provados no AS3 de cada release (Habbo_codigo_completo.txt + Messages.txt):
--   * ADDED/ACTIVATED/EXPIRED: os 3 handlers que usam o EffectsModel do mesmo registro do AVATAR_EFFECTS; o parser do
--     ADDED cria o Effect (type, duration), o do ACTIVATED lê (type, duration) e o do EXPIRED lê só (type);
--   * AVATAR_EFFECT_ACTIVATE: o compositor irmão do de seleção no EffectsModel (requestEffectActivated); o de SELEÇÃO é o
--     único construído com -1 (deselecionar). O mesmo método reproduz os valores do Sulek na PRODUCTION-201611291003 e o
--     habbo-timeline concorda onde a estrutura não é ambígua.
-- CORREÇÃO: na RELEASE63-201207040943 o AVATAR_EFFECT estava com 2144, que é o ATIVAR; o de selecionar (o do -1) é 2977.
-- R63A (pré-shuffle, números estáticos do HabboMessages.as da RELEASE63-35255): eventos 461/462/463 e compositor 373.

CREATE TEMPORARY TABLE `v49_headers`
(
    `release_name` VARCHAR(100) NOT NULL,
    `added`        INT          NOT NULL,
    `activated`    INT          NOT NULL,
    `expired`      INT          NOT NULL,
    `activate_in`  INT          NOT NULL
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `v49_headers` (`release_name`, `added`, `activated`, `expired`, `activate_in`)
VALUES ('RELEASE63-201110051250-692472661', 962, 3308, 2416, 3094),
       ('RELEASE63-201112130905-713192101', 1937, 395, 1941, 1203),
       ('RELEASE63-201204021456-654375178', 418, 3779, 506, 756),
       ('RELEASE63-201207040943-767851649', 772, 1225, 1727, 2144),
       ('RELEASE63-201305221112-286302280', 3925, 2789, 3521, 1148),
       ('PRODUCTION-201611291003-338511768', 2867, 1959, 2228, 2959),
       ('PRODUCTION-202104091531-593308026', 497, 205, 3044, 782),
       ('PRODUCTION-202111191349-636893688', 1464, 620, 1927, 2628),
       ('PRODUCTION-202311200305-397722618', 554, 940, 3082, 2413),
       ('WIN63-202512101753-364126151', 2912, 1609, 2530, 995),
       ('WIN63-202601062255-671620806', 1041, 1527, 3873, 1817),
       ('WIN63-202601121721-391685409', 399, 1548, 3925, 2862),
       ('WIN63-202601221005-86019430', 2685, 3815, 3867, 1193),
       ('WIN63-202602091725-383015954', 2019, 3577, 1424, 3358),
       ('WIN63-202602131518-521997437', 883, 638, 3988, 748),
       ('WIN63-202602181049-129106954', 3057, 794, 1905, 3546),
       ('WIN63-202604081729-823620372', 1300, 1640, 2215, 3188),
       ('WIN63-202608061514-667123007', 12, 2830, 3979, 3903),
       ('WIN63-202609021410-356326612', 2572, 2388, 3655, 1611),
       ('WIN63-202609021434-290314188', 217, 1825, 321, 296),
       ('WIN63-202609091217-117204808', 3908, 2071, 3701, 2036),
       ('WIN63-202609161723-93809945', 2618, 2125, 2568, 1848),
       ('WIN63-202610121709-785561319', 3835, 5, 2643, 1469),
       ('WIN63-202610271147-806594867', 35, 2044, 3795, 3529),
       ('WIN63-202611041140-327405090', 261, 514, 2133, 723);

-- 2012-07: o AVATAR_EFFECT (selecionar) é 2977; o 2144 que estava lá é o ativar. Antes do INSERT do ACTIVATE (2144).
UPDATE `releases_incoming_headers`
SET `header` = 2977
WHERE `release_name` = 'RELEASE63-201207040943-767851649'
  AND `name` = 'AVATAR_EFFECT'
  AND `header` = 2144;

INSERT INTO `releases_outgoing_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT v.`release_name`, n.`name`,
       CASE n.`name`
           WHEN 'AVATAR_EFFECT_ADDED' THEN v.`added`
           WHEN 'AVATAR_EFFECT_ACTIVATED' THEN v.`activated`
           WHEN 'AVATAR_EFFECT_EXPIRED' THEN v.`expired`
       END,
       NULL
FROM `releases` r
         JOIN `v49_headers` v ON v.`release_name` = r.`release_name`
         CROSS JOIN (SELECT 'AVATAR_EFFECT_ADDED' AS `name`
                     UNION ALL SELECT 'AVATAR_EFFECT_ACTIVATED'
                     UNION ALL SELECT 'AVATAR_EFFECT_EXPIRED') n
WHERE r.`release_name` IS NOT NULL
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

INSERT INTO `releases_incoming_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT r.`release_name`, 'AVATAR_EFFECT_ACTIVATE', v.`activate_in`, NULL
FROM `releases` r
         JOIN `v49_headers` v ON v.`release_name` = r.`release_name`
WHERE r.`release_name` IS NOT NULL
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

DROP TEMPORARY TABLE `v49_headers`;

-- release que não é uma das 25 acima (só existe no banco dev: o cliente classic-js, cujos headers são mapeados à parte):
-- o boot exige uma linha por release, então fica sem header (NULL, NULL = existe, ainda não provado)
INSERT INTO `releases_outgoing_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT r.`release_name`, n.`name`, NULL, NULL
FROM `releases` r
         CROSS JOIN (SELECT 'AVATAR_EFFECT_ADDED' AS `name`
                     UNION ALL SELECT 'AVATAR_EFFECT_ACTIVATED'
                     UNION ALL SELECT 'AVATAR_EFFECT_EXPIRED') n
WHERE NOT EXISTS (SELECT 1 FROM `releases_outgoing_headers` o WHERE o.`release_name` = r.`release_name` AND o.`name` = n.`name`);

INSERT INTO `releases_incoming_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT r.`release_name`, 'AVATAR_EFFECT_ACTIVATE', NULL, NULL
FROM `releases` r
WHERE NOT EXISTS (SELECT 1 FROM `releases_incoming_headers` i WHERE i.`release_name` = r.`release_name` AND i.`name` = 'AVATAR_EFFECT_ACTIVATE');

-- padroniza o nome com o do Outgoing (AVATAR_EFFECTS): o R63A tinha USER_AVATAR_EFFECTS
UPDATE `releases_outgoing_headers_r63a`
SET `name` = 'AVATAR_EFFECTS'
WHERE `name` = 'USER_AVATAR_EFFECTS';

INSERT INTO `releases_outgoing_headers_r63a` (`name`, `header`, `override_method`)
VALUES ('AVATAR_EFFECT_ADDED', 461, NULL),
       ('AVATAR_EFFECT_ACTIVATED', 462, NULL),
       ('AVATAR_EFFECT_EXPIRED', 463, NULL)
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

INSERT INTO `releases_incoming_headers_r63a` (`name`, `header`, `override_method`)
VALUES ('AVATAR_EFFECT_ACTIVATE', 373, NULL)
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);
