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

package ovh.rwx.habbo.game.catalog

import org.junit.Assert.assertEquals
import org.junit.Test
import ovh.rwx.habbo.communication.HabboVersion

class CatalogDiscountTest {
    private val flash2016 = HabboVersion.parse("PRODUCTION-201611291003-338511768")
    private val flash2021 = HabboVersion.parse("PRODUCTION-202104091531-593308026")
    private val air2026 = HabboVersion.parse("WIN63-202611041140-327405090")

    @Test
    fun `2021+ cobra cheio e entrega com bonus gratis`() {
        assertEquals(BulkPurchase(paid = 5, delivered = 5), CatalogDiscount.resolve(5, air2026))
        assertEquals(BulkPurchase(paid = 6, delivered = 7), CatalogDiscount.resolve(6, air2026))
        assertEquals(BulkPurchase(paid = 10, delivered = 11), CatalogDiscount.resolve(10, air2026))
        assertEquals(BulkPurchase(paid = 50, delivered = 66), CatalogDiscount.resolve(50, flash2021))
    }

    @Test
    fun `ate 2016 da desconto no preco e entrega a quantidade pedida`() {
        assertEquals(BulkPurchase(paid = 9, delivered = 10), CatalogDiscount.resolve(10, flash2016))
        assertEquals(BulkPurchase(paid = 34, delivered = 50), CatalogDiscount.resolve(50, flash2016))
    }

    @Test
    fun `oferta sem desconto em lote (LTD) nunca ganha bonus`() {
        assertEquals(BulkPurchase(paid = 10, delivered = 10), CatalogDiscount.resolve(10, air2026, allowDiscount = false))
    }
}
