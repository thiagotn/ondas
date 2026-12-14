package com.thiagotn.ondas.dominio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os portes da biblioteca contra o que o core respondeu (`casos.json`, de `pnpm android:sync`). */
class CasosDaBibliotecaTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val casos = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString(),
    ).jsonObject

    private fun lista(nome: String): List<JsonObject> = casos.getValue(nome).jsonArray.map { it.jsonObject }.also { assertTrue(nome, it.isNotEmpty()) }
    private fun JsonElement.textos() = jsonArray.map { it.jsonPrimitive.content }
    private fun JsonElement.fila() = json.decodeFromJsonElement(FilaDeCurtidas.serializer(), this)
    private fun JsonElement.itens() = jsonArray.map { json.decodeFromJsonElement(ItemDoHistorico.serializer(), it) }
    private fun nome(r: Recorte) = r.name.lowercase()

    @Test
    fun `fila de curtidas`() {
        for (c in lista("curtidasEnfileirar")) {
            val f = c.getValue("ops").jsonArray.map { it.jsonObject }
                .fold(FilaDeCurtidas()) { f, op -> enfileirarCurtida(f, op.getValue("id").jsonPrimitive.content, op.getValue("curtir").jsonPrimitive.boolean) }
            assertEquals("$c", c.getValue("saida").fila(), f)
        }
        for (c in lista("curtidasAplicar")) assertEquals("$c", c.getValue("saida").textos(), aplicarFilaDeCurtidas(c.getValue("ids").textos(), c.getValue("fila").fila()))
        for (c in lista("curtidasSobra")) assertEquals("$c", c.getValue("saida").fila(), semOQueSubiu(c.getValue("atual").fila(), c.getValue("enviada").fila()))
    }

    @Test
    fun `mover na ordem da playlist`() {
        for (c in lista("moverNaOrdem")) {
            assertEquals("$c", c.getValue("saida").textos(), moverNaOrdem(c.getValue("ids").textos(), c.getValue("id").jsonPrimitive.content, c.getValue("dir").jsonPrimitive.int))
        }
    }

    @Test
    fun `historico com o que ainda nao subiu`() {
        for (c in lista("historicoComAFila")) assertEquals("$c", c.getValue("saida").itens(), historicoComAFila(c.getValue("servidor").itens(), c.getValue("fila").itens()))
    }

    @Test
    fun `recortes da biblioteca`() {
        val b = casos.getValue("biblioteca").jsonObject
        val faixas = b.getValue("faixas").jsonArray.map { it.jsonObject }.map { f ->
            Faixa(
                f.getValue("id").jsonPrimitive.content, "", "", "g", 10, stream = "s",
                origem = if (f.getValue("acervo").jsonPrimitive.boolean) Origem.Acervo else Origem.Audius,
                dono = f.getValue("dono").let { if (it is JsonNull) null else it.jsonPrimitive.content },
            )
        }
        val marcas = Marcas(b.getValue("curtidas").textos().toSet(), b.getValue("baixadas").textos().toSet(), b.getValue("playlist").textos(), b.getValue("historico").itens())
        assertEquals(b.getValue("ordem").textos(), Recorte.entries.map(::nome))
        val recortes = b.getValue("recortes").jsonArray.map { it.jsonObject }
        assertEquals(Recorte.entries.size, recortes.size)
        for (c in recortes) {
            val r = Recorte.entries.first { nome(it) == c.getValue("seg").jsonPrimitive.content }
            assertEquals("visíveis em $r", c.getValue("visiveis").textos(), faixasDoRecorte(faixas, r, marcas).map { it.id })
            assertEquals("escondidas em $r", c.getValue("escondidas").jsonPrimitive.int, escondidasNoRecorte(r, marcas, faixas))
        }
        for ((quem, usuario) in listOf("visitante" to null, "logado" to Usuario("a"))) {
            val esperado = b.getValue(quem).jsonObject
            assertEquals(quem, esperado.getValue("recortes").textos(), recortesVisiveis(usuario).map(::nome))
            assertEquals(quem, esperado.getValue("padrao").jsonPrimitive.content, nome(recortePadrao(usuario)))
        }
    }
}
