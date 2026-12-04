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

package ovh.rwx.habbo.communication

/**
 * Plataforma que o cliente declara no ClientHello (4000). Valores e nomes do AS3 (constantes da classe de
 * plataforma do AIR 2026); [HTML] só existe no classic-js (web/Electron). Não confundir com [HabboPlatform],
 * a família de protocolo que o emulador deduz da release.
 */
enum class ClientPlatform(val id: Int) {
    UNKNOWN(0),
    FLASH(1),
    IOS(2),
    ANDROID(3),
    WEBGL(4),
    MACOS(5),
    WIN(6),
    LINUX(7),
    HTML(8);

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: Int): ClientPlatform = byId[id] ?: UNKNOWN
    }
}

/** Categoria de dispositivo do ClientHello (4000); valores e nomes do AS3. O AIR desktop manda [DESKTOP]. */
enum class ClientDeviceCategory(val id: Int) {
    UNKNOWN(0),
    PHONE(1),
    TABLET(2),
    BROWSER(3),
    DESKTOP(4);

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: Int): ClientDeviceCategory = byId[id] ?: UNKNOWN
    }
}

/**
 * Features que o classic-js (web/Electron, 134) declara no fim do ClientHello. O conjunto guardado na sessão é de
 * strings (uma build nova pode declarar uma que ainda não conhecemos); este enum dá nome às conhecidas.
 */
enum class ClientFeature(val wireName: String) {
    AVATAR_COLLECTIBLES("avatar_collectibles"),
    PAID_NAME_CHANGE("paid_name_change"),
    PET_INVENTORY_LOCATIONS("pet_inventory_locations"),
    PRIVATE_MARKETPLACE_OFFERS("private_marketplace_offers"),
    ROOM_DIMMER_LIGHTS("room_dimmer_lights"),
}

/**
 * Tudo o que o cliente manda no ClientHello (4000), por era:
 * - 2013: `[release]`;
 * - Flash 2016–2021 e AIR: `[release, tipo, plataforma, dispositivo]` (tipo ex. "FLASH34");
 * - classic-js (web/Electron, 2026-12): + `[nº de features, ...features]` (ex. "avatar_collectibles").
 * Campos ausentes na era ficam no default. A release em si o decoder guarda em `HabboSession.release`.
 */
data class ClientHello(
    val release: String = "",
    val clientType: String = "",
    val platform: ClientPlatform = ClientPlatform.UNKNOWN,
    val deviceCategory: ClientDeviceCategory = ClientDeviceCategory.UNKNOWN,
    val features: Set<String> = emptySet(),
) {
    fun hasFeature(feature: String): Boolean = feature in features
    fun hasFeature(feature: ClientFeature): Boolean = feature.wireName in features

    companion object {
        /** Teto de sanidade da lista de features: o payload vem do cliente. */
        private const val MAX_FEATURES = 64
        private const val MAX_FEATURE_LENGTH = 64

        /** Lê o ClientHello do pedido; cada bloco só se houver bytes (clientes antigos mandam menos). */
        fun read(request: HabboRequest): ClientHello {
            val buf = request.byteBuf
            val release = request.readUTF()
            if (buf.readableBytes() < 2) return ClientHello(release)
            val clientType = request.readUTF()
            if (buf.readableBytes() < 8) return ClientHello(release, clientType)
            val platform = ClientPlatform.fromId(request.readInt())
            val device = ClientDeviceCategory.fromId(request.readInt())
            if (buf.readableBytes() < 4) return ClientHello(release, clientType, platform, device)
            val count = request.readInt()
            val features = LinkedHashSet<String>()
            if (count in 1..MAX_FEATURES) {
                repeat(count) {
                    if (buf.readableBytes() < 2) return ClientHello(release, clientType, platform, device, features)
                    request.readUTF().takeIf { it.isNotBlank() && it.length <= MAX_FEATURE_LENGTH }?.let(features::add)
                }
            }
            return ClientHello(release, clientType, platform, device, features)
        }
    }
}
