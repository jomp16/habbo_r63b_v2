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

-- De onde veio o mascote. O ACH_PetLover ("Por ter um Zoológico") conta só mascote COMPRADO na Habbo Loja: filhote de
-- cruzamento e mascote de pack não contam (docs/PLAN_PET_BREEDING.md). Até aqui o único jeito de ganhar mascote era o
-- catálogo, então as linhas existentes são 'catalog'.
--
-- Valores: 'catalog' (Habbo Loja), 'breeding' (caixa de cruzamento). VARCHAR e não ENUM: uma origem nova (pack,
-- presente, staff) não pede outro ALTER. Expand-only (seguro no deploy seamless) e idempotente.
ALTER TABLE `users_pets`
    ADD COLUMN IF NOT EXISTS `origin` VARCHAR(16) NOT NULL DEFAULT 'catalog' AFTER `rot`;
