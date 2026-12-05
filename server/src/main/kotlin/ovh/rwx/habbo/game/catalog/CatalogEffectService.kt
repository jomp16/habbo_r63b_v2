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

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.catalog.CatalogPurchaseOkData
import ovh.rwx.habbo.game.currency.CurrencyService
import ovh.rwx.habbo.game.user.HabboSession

/**
 * Compra de efeito de avatar (produto `e`): não cria mobi nem entra no inventário de itens, entrega unidades em
 * [ovh.rwx.habbo.game.user.effect.HabboEffects]. Cobra pelo [CurrencyService] e estorna se a entrega falhar.
 */
class CatalogEffectService(private val purchaseService: CatalogPurchaseService) {

    fun purchaseEffect(habboSession: HabboSession, catalogItem: CatalogItem, requestedAmount: Int) {
        val definition = HabboServer.habboGame.effectManager.definitionOf(catalogItem.furnishing.itemName)
        if (definition == null) {
            habboSession.sendHabboResponse(Outgoing.CATALOG_PURCHASE_ERROR, 0)
            return
        }
        // o permanente é um só por usuário
        val amount = if (definition.permanent) 1 else requestedAmount.coerceIn(1, MAX_PER_PURCHASE)
        val effects = habboSession.habboEffects

        // oferta ativa, HC, moeda suportada e saldo: responde o erro certo ao cliente quando recusa
        if (!purchaseService.ensurePurchasable(habboSession, catalogItem, catalogItem.price, amount)) return
        if (effects.hasPermanent(definition)) {
            habboSession.sendHabboResponse(Outgoing.CATALOG_PURCHASE_ERROR, 0)
            return
        }

        if (!CurrencyService.tryCharge(habboSession, catalogItem.price, amount).ok) {
            habboSession.sendHabboResponse(Outgoing.CATALOG_PURCHASE_ERROR, 0)
            return
        }

        val delivered = try {
            effects.addPurchased(definition, amount)
        } catch (e: Throwable) {
            CurrencyService.refund(habboSession, catalogItem.price, amount)
            throw e
        }
        if (!delivered) {
            CurrencyService.refund(habboSession, catalogItem.price, amount)
            habboSession.sendHabboResponse(Outgoing.CATALOG_PURCHASE_ERROR, 0)
            return
        }

        habboSession.sendResponse(
            Outgoing.CATALOG_PURCHASE_OK,
            OutgoingR63A.CATALOG_PURCHASE_OK,
            CatalogPurchaseOkData(catalogItem, emptyList())
        )
    }

    private companion object {
        const val MAX_PER_PURCHASE = 100
    }
}
