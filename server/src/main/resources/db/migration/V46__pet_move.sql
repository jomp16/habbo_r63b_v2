-- MovePetMessageComposer (petId, x, y, rot): mover e girar plantas monstro no quarto.
-- WIN63 2026-08+: hash único 0741ea5c291c81a01bdd1077388ce10b no Messages.txt.
-- WIN63 2025-12..2026-04 e RELEASE63/PRODUCTION 2012-07..2023-11: call-site no RoomObjectEventHandler ao lado de MoveObject.
-- 2011-10, 2011-12 e 2012-04 não têm plantas monstro: DISABLED.

CREATE TEMPORARY TABLE `v46_headers` (
    `release_name` VARCHAR(100) NOT NULL,
    `move`         INT          NOT NULL
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_520_ci;

INSERT INTO `v46_headers` (`release_name`, `move`)
VALUES ('RELEASE63-201207040943-767851649', 501),
       ('RELEASE63-201305221112-286302280', 139),
       ('PRODUCTION-201611291003-338511768', 3449),
       ('PRODUCTION-202104091531-593308026', 3234),
       ('PRODUCTION-202111191349-636893688', 1081),
       ('PRODUCTION-202311200305-397722618', 883),
       ('WIN63-202512101753-364126151', 1698),
       ('WIN63-202601062255-671620806', 3116),
       ('WIN63-202601121721-391685409', 2761),
       ('WIN63-202601221005-86019430', 235),
       ('WIN63-202602091725-383015954', 1796),
       ('WIN63-202602131518-521997437', 2885),
       ('WIN63-202602181049-129106954', 382),
       ('WIN63-202604081729-823620372', 2443),
       ('WIN63-202608061514-667123007', 429),
       ('WIN63-202609021410-356326612', 1247),
       ('WIN63-202609021434-290314188', 3301),
       ('WIN63-202609091217-117204808', 1079),
       ('WIN63-202609161723-93809945', 636),
       ('WIN63-202610121709-785561319', 2281),
       ('WIN63-202610271147-806594867', 3443),
       ('WIN63-202611041140-327405090', 545);

INSERT INTO `releases_incoming_headers` (`release_name`, `name`, `header`, `override_method`)
SELECT x.`release_name`, x.`name`, x.`header`, x.`override_method`
FROM (
    SELECT r.`release_name`, 'PET_MOVE' AS `name`, v.`move` AS `header`,
           CASE WHEN v.`move` IS NULL AND r.`release_name` LIKE 'RELEASE63-%' THEN 'DISABLED' END AS `override_method`
    FROM `releases` r
    LEFT JOIN `v46_headers` v ON v.`release_name` = r.`release_name`
) x
ON DUPLICATE KEY UPDATE `header` = VALUES(`header`), `override_method` = VALUES(`override_method`);

DROP TEMPORARY TABLE `v46_headers`;
