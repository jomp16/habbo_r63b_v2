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

-- Coelhos: raças (paletas) dos quatro tipos de mascote coelho. Expand-only, idempotente.
--
-- Paletas conferidas nos SWFs de RELEASE63-201305221112-286302280 (binary data de cada asset):
--   * 17 bunnyeaster (Coelho Branco): 5 paletas (bunnyeaster, 02, 03, 04, 05), como o pintinho (10) -> paletas 0-4.
--   * 18 bunnyevil, 19 bunnydepressed, 20 bunnylove: uma paleta só (sem arquivos de paleta extras) -> paleta 0.
-- Raça do asset = paleta (nos tipos sem padrões como o cavalo), então breed_id = palette_id.
-- A página do catálogo e as ofertas ficam em scripts/sql/pets_bunnies_catalog.sql (DML avulso, rodado em prod).

INSERT INTO `pet_breeds` (`pet_type`, `breed_id`, `palette_id`, `sellable`, `rare`)
VALUES (17, 0, 0, 1, 0), (17, 1, 1, 1, 0), (17, 2, 2, 1, 0), (17, 3, 3, 1, 0), (17, 4, 4, 1, 0),
       (18, 0, 0, 1, 0),
       (19, 0, 0, 1, 0),
       (20, 0, 0, 1, 0)
ON DUPLICATE KEY UPDATE `sellable` = VALUES(`sellable`);
