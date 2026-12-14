package com.thiagotn.ondas.dominio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O alvo do smart buffer contra o `prefetchTarget` do core (`casos.json`, de `pnpm android:sync`). */
class CasosDoBufferTest {
    @Test
    fun `alvo do buffer`() {
        val fila = Json.parseToJsonElement(javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString())
            .jsonObject.getValue("fila").jsonObject
        val catalogo = fila.getValue("premium").jsonArray.mapIndexed { i, p -> Faixa("t$i", "", "", "", 0, stream = "", premium = (p as? JsonPrimitive)?.booleanOrNull) }
        val casos = fila.getValue("buffer").jsonArray.map { it.jsonObject }
        assertTrue(casos.size > 50)
        for (c in casos) {
            val lista = c.getValue("fila").let { if (it is JsonNull) null else it.jsonArray.map { id -> id.jsonPrimitive.content } }
            val de = c.getValue("de").jsonPrimitive.int
            val ctx = ContextoDaFila(catalogo, if (c.getValue("logado").jsonPrimitive.boolean) Usuario("a") else null, aleatorio = false, repetir = false, atual = de, fila = lista)
            val baixadas = c.getValue("baixadas").jsonArray.map { it.jsonPrimitive.content }.toSet()
            assertEquals("$c", c.getValue("saida").jsonPrimitive.int, alvoDoBuffer(ctx, de, baixadas))
        }
    }
}
