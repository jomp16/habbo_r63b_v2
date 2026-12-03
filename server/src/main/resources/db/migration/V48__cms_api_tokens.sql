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

-- =========================================================================
-- V48: tokens da API MCP do CMS (habbo-cms, POST /api/mcp)
--
-- cms_api_tokens: o Bearer do MCP do catálogo. Só o SHA-256 fica no banco (o valor aparece uma vez).
--   * token pessoal (POST /api/mcp/tokens): expires_at NULL, vale até ser revogado.
--   * token OAuth (/oauth/token, o Claude Code abre o navegador e recebe o token no callback): expires_at curto e
--     refresh_hash/refresh_expires_at para renovar sem abrir o navegador; o refresh gira a cada uso.
--   revoked_at != NULL = revogado. As escritas do MCP no catálogo rodam com o rank do dono do token.
-- Tabela nova: expand-only (seguro num deploy seamless).
-- =========================================================================

CREATE TABLE IF NOT EXISTS `cms_api_tokens`
(
    `id`                 int(11)      NOT NULL AUTO_INCREMENT,
    `user_id`            int(11)      NOT NULL,
    `name`               varchar(100) NOT NULL DEFAULT '',
    `token_hash`         char(64)     NOT NULL,
    `refresh_hash`       char(64)              DEFAULT NULL,
    `created_at`         datetime     NOT NULL DEFAULT current_timestamp(),
    `expires_at`         datetime              DEFAULT NULL,
    `refresh_expires_at` datetime              DEFAULT NULL,
    `last_used_at`       datetime              DEFAULT NULL,
    `revoked_at`         datetime              DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `token_hash` (`token_hash`),
    UNIQUE KEY `refresh_hash` (`refresh_hash`),
    KEY `user_id` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_520_ci;
