package com.thiagotn.ondas.dominio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `casos.json` é gerado do core por `pnpm android:sync`: as entradas e o que o core respondeu.
 * Os portes em Kotlin têm de responder igual.
 */
class CasosDoCoreTest {
    private val casos = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString(),
    ).jsonObject

    private fun lista(nome: String): List<JsonObject> = casos.getValue(nome).jsonArray.map { it.jsonObject }.also { assertTrue(nome, it.isNotEmpty()) }

    private fun faixa(c: JsonObject) = Faixa("x", "", "", "", 0, stream = "", premium = c.getValue("premium").jsonPrimitive.booleanOrNull)

    @Test
    fun `slug do genero`() {
        for (c in lista("slugGenre")) {
            val entrada = c.getValue("entrada").let { if (it is JsonNull) null else it.jsonPrimitive.contentOrNull }
            assertEquals("entrada: $entrada", c.getValue("saida").jsonPrimitive.content, slugDoGenero(entrada))
        }
    }

    @Test
    fun `tempo formatado`() {
        for (c in lista("fmtTime")) {
            val entrada = c.getValue("entrada").jsonPrimitive.double
            assertEquals("entrada: $entrada", c.getValue("saida").jsonPrimitive.content, fmtTempo(entrada))
        }
    }

    @Test
    fun `faixa premium`() {
        for (c in lista("isPremium")) {
            assertEquals("$c", c.getValue("saida").jsonPrimitive.boolean, ehPremium(faixa(c), c.getValue("indice").jsonPrimitive.int))
        }
    }

    @Test
    fun `faixa trancada para visitante`() {
        for (c in lista("isLocked")) {
            val usuario = if (c.getValue("logado").jsonPrimitive.boolean) Usuario("a") else null
            assertEquals("$c", c.getValue("saida").jsonPrimitive.boolean, estaTrancada(faixa(c), c.getValue("indice").jsonPrimitive.int, usuario))
        }
    }

    @Test
    fun `quem pode enviar`() {
        for (c in lista("canUpload")) {
            val usuario = if (c.getValue("logado").jsonPrimitive.boolean) Usuario("a", podeEnviar = c.getValue("podeEnviar").jsonPrimitive.booleanOrNull) else null
            assertEquals("$c", c.getValue("saida").jsonPrimitive.boolean, podeEnviar(usuario))
        }
    }

    @Test
    fun `catalogo demo`() {
        val doCore = lista("demo").map { c ->
            listOf("id", "title", "artist", "genre").map { c.getValue(it).jsonPrimitive.content } + c.getValue("dur").jsonPrimitive.int.toString()
        }
        assertEquals(doCore, faixasDemo().map { listOf(it.id, it.titulo, it.artista, it.genero, it.duracao.toString()) })
    }
}
