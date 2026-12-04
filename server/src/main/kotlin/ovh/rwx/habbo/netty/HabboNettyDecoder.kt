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

package ovh.rwx.habbo.netty

import io.netty.buffer.ByteBuf
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.ByteToMessageDecoder
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.HabboPlatform
import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.HabboVersion
import ovh.rwx.habbo.communication.ProtocolEra
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.encryption.decoder.HabboBase64
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.game.user.HabboSessionManager
import ovh.rwx.habbo.kotlin.ip

class HabboNettyDecoder : ByteToMessageDecoder() {
    private val log: Logger = LoggerFactory.getLogger(javaClass)

    fun drainPendingBytes(): ByteArray {
        val buf = internalBuffer()
        val readable = buf.readableBytes()
        if (readable <= 0) return ByteArray(0)
        return ByteArray(readable).also { buf.readBytes(it) }
    }

    companion object {
        // A detecção de era é empírica: o cliente pré-shuffle não reporta a versão na conexão
        // (só nas misc client variables, via flash.client.url), então a família é inferida pelo
        // framing. Cada era ancora na sua última build verificada (ver ProtocolEra para as
        // fronteiras exatas empíricas) até as misc variables refinarem a versão por cliente.
    }

    /**
     * Trata a versão na fronteira do wire: clientes pós-shuffle carregam data de build na
     * release string (pacote 4000) e parseiam na hora — não depende do roteamento do
     * RELEASE_CHECK nem da ordem dos pacotes seguintes. Eras pré-shuffle ancoram na
     * última build da família até o MiscClientVariablesHandler refinar por cliente.
     */
    private fun updateHabboVersion(habboSession: HabboSession) {
        habboSession.habboVersion = if (habboSession.isPreShuffle) {
            habboSession.protocolEra.anchorVersion
        } else if (HabboVersion.isClassicJs(habboSession.release)) {
            // sem data no 4000, mas o handshake (INIT_CRYPTO já ramifica por data) vem antes das misc client variables:
            // vale a data do AIR mais novo carregado (o classic-js é o AS3 do AIR compilado para JS) até o
            // MiscClientVariablesHandler ler o flash.client.url; release e plataforma ficam marcadas para ele.
            val newestAir = HabboServer.habboHandler.releases
                .filter { it.startsWith("WIN63-") || it.startsWith("MAC63-") }
                .mapNotNull { runCatching { HabboVersion.parse(it) }.getOrNull() }
                .maxOrNull()
            (newestAir ?: habboSession.protocolEra.anchorVersion)
                .copy(platform = HabboPlatform.AIR, releaseString = habboSession.release)
        } else {
            runCatching { HabboVersion.parse(habboSession.release) }.getOrDefault(habboSession.protocolEra.anchorVersion)
        }
    }

    override fun decode(ctx: ChannelHandlerContext, msg: ByteBuf, out: MutableList<Any>) {
        if (msg.readableBytes() < 1) return

        msg.markReaderIndex()
        val delimiter = msg.readByte()

        msg.resetReaderIndex()

        if (delimiter != 0.toByte() && delimiter != 60.toByte() && delimiter != 64.toByte()) {
            msg.readerIndex(msg.readableBytes())
            msg.discardSomeReadBytes()

            log.warn("Invalid delimiter! Excepted 60 or 0, got {}.", delimiter)

            ctx.disconnect()

            return
        }

        if (delimiter == 60.toByte()) {
            // flash policy
            msg.readerIndex(msg.readableBytes())
            msg.discardSomeReadBytes()

            ctx.writeAndFlush(
                """<?xml version="1.0"?>
<!DOCTYPE cross-domain-policy SYSTEM "/xml/dtds/cross-domain-policy.dtd">
<cross-domain-policy>
<allow-access-from domain="*" to-ports="*" />
</cross-domain-policy>""" + '\u0000' // Flash exige o policy terminado em NUL (0x00)
            )
                .addListener(ChannelFutureListener.CLOSE)

            return
        } else {
            val habboSession: HabboSession = ctx.channel().attr(HabboSessionManager.habboSessionAttributeKey).get()

            msg.markReaderIndex()
            val messageLength: Int
            val headerId: Int
            val size: Int

            if (delimiter == 64.toByte()) {
                if (msg.readableBytes() < 5) return

                // R63A
                val messageLengthBytes = ByteArray(3)
                val headerIdBytes = ByteArray(2)

                msg.readBytes(messageLengthBytes)
                msg.readBytes(headerIdBytes)

                messageLength = HabboBase64.decode(messageLengthBytes)
                headerId = HabboBase64.decode(headerIdBytes)
                size = messageLength - 2
            } else {
                if (msg.readableBytes() < 6) return
                // R63B
                messageLength = msg.readInt()
                headerId = msg.readUnsignedShort()
                size = messageLength - 2
            }

            if (msg.readableBytes() < size) {
                log.warn(
                    "Received message length less than excepted message length {} < {}! Waiting for new bytes!",
                    msg.readableBytes(),
                    size
                )

                msg.resetReaderIndex()

                return
            }
            val habboRequest = HabboRequest(headerId, msg.readSlice(size).retain())

            if (headerId == 4000) {
                habboRequest.byteBuf.markReaderIndex()

                habboSession.release = habboRequest.readUTF()

                habboRequest.byteBuf.resetReaderIndex()

                // If Nitro client, then hardcode release to "PRODUCTION-201611291003-338511768"
                if (habboSession.release.startsWith("NITRO")) {
                    log.info("Changing ${habboSession.release} to PRODUCTION-201611291003-338511768")
                    habboSession.release = "PRODUCTION-201611291003-338511768"
                } else if (habboSession.release == "development") {
                    habboSession.release = "R63A"
                }

                habboSession.protocolEra = if (habboSession.release == "R63A") {
                    // "development": cliente pré-shuffle com encoder moderno (2011-08-17 → 2011-10-04)
                    ProtocolEra.PRE_SHUFFLE_MODERN
                } else {
                    // Release string com data de build: era embaralhada (≥ 2011-10-05)
                    ProtocolEra.SHUFFLED
                }

                updateHabboVersion(habboSession)
            } else if (!habboSession.releaseInitialized && headerId == 206) {
                // Init crypto: chave da tabela estática pré-shuffle (lookup no banco, não conceito de era)
                habboSession.release = "R63A"

                // Framing decide a família pré-shuffle: delimiter '@' (64) = Wedgie B64,
                // caso contrário = encoder moderno com headers fixos.
                habboSession.protocolEra =
                    if (delimiter == 64.toByte()) ProtocolEra.WEDGIE_PRE_SHUFFLE else ProtocolEra.PRE_SHUFFLE_MODERN

                updateHabboVersion(habboSession)
            }

            out += habboRequest

            if (log.isDebugEnabled) {
                val username =
                    if (habboSession.authenticated) habboSession.userInformation.username else habboSession.channel.ip()

                val incoming: String = if (!habboSession.isPreShuffle) {
                    if (headerId == 4000) Incoming.RELEASE_CHECK.name
                    else HabboServer.habboHandler.incomingNames[habboSession.release]?.find { it.first == headerId }?.second?.name
                        ?: "null"
                } else {
                    if (headerId == 4000) IncomingR63A.RELEASE_CHECK.name
                    else HabboServer.habboHandler.incomingNamesR63A[habboSession.release]?.find { it.first == headerId }?.second?.name
                        ?: "null"
                }

                log.trace(
                    "({}) - GOT  --> [{}][{}] -- {}",
                    username,
                    headerId.toString().padEnd(4),
                    incoming.padEnd(HabboServer.habboHandler.largestNameSize),
                    habboRequest.toString()
                )
            }
        }
    }
}