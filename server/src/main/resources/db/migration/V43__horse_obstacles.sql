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

-- Obstáculos de hipismo ("Pulo de Cavalo", "Pulo na água", "Cerca", "Círculo em Chamas"): o cavalo montado pula
-- (HorseObstacleItemInteractor). Altura, tamanho e estados vêm do swf; aqui só o tipo de interação.
UPDATE furnishings
SET interaction_type = 'obstacle'
WHERE item_name IN ('obstacle_oxer', 'obstacle_oxer2', 'obstacle_oxer3', 'obstacle_water', 'obstacle_water2',
                    'obstacle_water3', 'obstacle_bush', 'obstacle_fring');
