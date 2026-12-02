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

package ovh.rwx.habbo.handoff

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule

/**
 * JSON do handoff. Estados de componentes (interactor, wired, jogo, tarefa) viajam como [JsonNode]: cada componente
 * define o próprio `data class` e converte com [encode]/[decode], sem o payload precisar conhecer os tipos.
 */
object HandoffCodec {
    val mapper: ObjectMapper = ObjectMapper()
        .registerKotlinModule()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

    fun encode(value: Any): JsonNode = mapper.valueToTree(value)

    inline fun <reified T> decode(node: JsonNode): T = mapper.treeToValue(node, T::class.java)

    /** Valores de variáveis wired e do contexto: Number/String/Boolean, preservando o tipo exato. */
    fun typed(value: Any): TypedValue = when (value) {
        is Int -> TypedValue("int", value.toString())
        is Long -> TypedValue("long", value.toString())
        is Double -> TypedValue("double", value.toString())
        is Float -> TypedValue("float", value.toString())
        is Short -> TypedValue("short", value.toString())
        is Byte -> TypedValue("byte", value.toString())
        is Boolean -> TypedValue("bool", value.toString())
        else -> TypedValue("string", value.toString())
    }

    fun untyped(value: TypedValue): Any = when (value.type) {
        "int" -> value.value.toInt()
        "long" -> value.value.toLong()
        "double" -> value.value.toDouble()
        "float" -> value.value.toFloat()
        "short" -> value.value.toShort()
        "byte" -> value.value.toByte()
        "bool" -> value.value.toBoolean()
        else -> value.value
    }
}
