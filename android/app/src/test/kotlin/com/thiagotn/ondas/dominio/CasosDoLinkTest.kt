package com.thiagotn.ondas.dominio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os portes de link, endereço de faixa e envio contra o core (`casos.json`, de `pnpm android:sync`). */
class CasosDoLinkTest {
    private val elos = Json.parseToJsonElement(javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString())
        .jsonObject.getValue("elos").jsonObject

    private fun lista(nome: String): List<JsonObject> = elos.getValue(nome).jsonArray.map { it.jsonObject }.also { assertTrue(nome, it.isNotEmpty()) }
    private fun JsonObject.texto(chave: String) = getValue(chave).let { if (it is JsonNull) null else it.jsonPrimitive.content }

    @Test
    fun `achar o link de musica num texto`() {
        val proprio = elos.getValue("proprio").jsonPrimitive.content
        for (c in lista("links")) {
            val achado = acharLink(c.texto("texto"), proprio)
            val esperado = c.getValue("saida").let { if (it is JsonNull) null else it.jsonObject }
            assertEquals("$c", esperado?.texto("url"), achado?.url)
            assertEquals("$c", esperado?.texto("site"), achado?.site?.name?.lowercase())
            assertEquals("$c", esperado?.texto("host"), achado?.host)
            assertEquals("$c", c.texto("rotulo"), achado?.let(::rotuloDoLink))
        }
    }

    @Test
    fun `endereco da faixa, ida e volta`() {
        for (c in lista("slug")) assertEquals("$c", c.texto("saida"), slugificar(c.texto("entrada")!!))
        for (c in lista("caminho")) {
            val faixa = Faixa(c.texto("id")!!, c.texto("titulo")!!, c.texto("artista")!!, "", 0, stream = "", origem = if (c.getValue("acervo").jsonPrimitive.boolean) Origem.Acervo else Origem.Audius)
            assertEquals("$c", c.texto("saida"), caminhoDaFaixa(faixa))
        }
        for (c in lista("lerCaminho")) assertEquals("$c", c.texto("saida"), lerCaminhoDaFaixa(c.texto("entrada")))
    }

    @Test
    fun `titulo do arquivo e prazo de acompanhamento`() {
        for (c in lista("titulo")) assertEquals("$c", c.texto("saida"), tituloDoArquivo(c.texto("entrada")!!))
        for (c in lista("prazo")) assertEquals("$c", c.getValue("saida").jsonPrimitive.long, prazoDeAcompanhamento(c.getValue("entrada").jsonPrimitive.long))
    }
}
