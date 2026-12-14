package com.thiagotn.ondas.dominio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os portes que o player usa, contra o que o core respondeu (`casos.json`, de `pnpm android:sync`). */
class CasosDoPlayerTest {
    private val casos = Json.parseToJsonElement(
        javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString(),
    ).jsonObject

    private fun lista(nome: String): List<JsonObject> = casos.getValue(nome).jsonArray.map { it.jsonObject }.also { assertTrue(nome, it.isNotEmpty()) }
    private fun JsonObject.txt(k: String): String? = getValue(k).let { if (it is JsonNull) null else it.jsonPrimitive.contentOrNull }
    private fun JsonObject.bool(k: String) = getValue(k).jsonPrimitive.boolean
    private fun JsonObject.num(k: String) = getValue(k).jsonPrimitive.double
    private fun JsonElement.doubles() = jsonArray.map { it.jsonPrimitive.double }
    private fun iguais(esperado: List<Double>, obtido: List<Double>, msg: String) {
        assertEquals(msg, esperado.size, obtido.size)
        esperado.zip(obtido).forEach { (e, o) -> assertEquals(msg, e, o, 1e-9) }
    }

    @Test
    fun `fila - proxima, anterior, primeira e fim da faixa`() {
        val f = casos.getValue("fila").jsonObject
        val sorteios = f.getValue("sorteios").doubles()
        val catalogo = f.getValue("premium").jsonArray.mapIndexed { i, p -> Faixa("t$i", "", "", "", 0, stream = "", premium = (p as? JsonPrimitive)?.booleanOrNull) }
        val lista = f.getValue("casos").jsonArray.map { it.jsonObject }
        assertTrue(lista.size > 50)
        for (c in lista) {
            val ctx = ContextoDaFila(
                catalogo, if (c.bool("logado")) Usuario("a") else null, c.bool("shuffle"), c.bool("repeat"), c.getValue("cur").jsonPrimitive.int,
                (c.getValue("fila") as? JsonArray)?.map { it.jsonPrimitive.content },
            )
            fun sorteador(): () -> Double { var i = 0; return { sorteios[i++ % sorteios.size] } }
            assertEquals("proxima $c", c.getValue("proxima").jsonPrimitive.int, passoDaFila(ctx, 1, sorteador()))
            assertEquals("anterior $c", c.getValue("anterior").jsonPrimitive.int, passoDaFila(ctx, -1, sorteador()))
            assertEquals("primeira $c", c.getValue("primeira").jsonPrimitive.int, primeiraTocavel(ctx))
            val fim = when (val r = aoTerminar(ctx, sorteador())) {
                AoTerminar.Reiniciar -> "restart"
                AoTerminar.Parar -> "stop"
                is AoTerminar.Tocar -> r.indice.toString()
            }
            assertEquals("fim $c", c.getValue("aoTerminar").jsonPrimitive.content, fim)
        }
    }

    @Test
    fun `vale retomar`() {
        for (c in lista("valeRetomar")) {
            val p = (c.getValue("pendencia") as? JsonObject)?.let { Pendencia(it.txt("tipo") == "avancar", it.getValue("index").jsonPrimitive.int, it.getValue("em").jsonPrimitive.long) }
            assertEquals("$c", c.bool("saida"), valeRetomar(p, c.getValue("agora").jsonPrimitive.long, c.bool("tocando")))
        }
    }

    @Test
    fun `picos da forma de onda`() {
        for (c in lista("decodificarPicos")) {
            val esperado = (c.getValue("saida") as? JsonArray)?.doubles()
            val obtido = decodificarPicos(c.txt("entrada"))
            if (esperado == null) assertEquals(null, obtido) else iguais(esperado, obtido!!, c.txt("entrada")!!.take(12))
        }
        for (c in lista("reamostrarPicos")) {
            iguais(c.getValue("saida").doubles(), reamostrarPicos(c.getValue("picos").doubles(), c.getValue("barras").jsonPrimitive.int), "barras ${c.getValue("barras")}")
        }
        for (c in lista("barCount")) assertEquals("$c", c.getValue("saida").jsonPrimitive.int, contagemDeBarras(c.getValue("entrada").jsonPrimitive.int))
        assertEquals(casos.getValue("nivelLiso").jsonPrimitive.double, NIVEL_LISO, 0.0)
    }

    @Test
    fun `observador do marcador, amostra a amostra`() {
        var estado = Observador()
        for ((n, c) in lista("observar").withIndex()) {
            val a = c.getValue("amostra").jsonObject
            val amostra = Amostra(a.txt("curId"), a.num("t"), a.num("dur"), a.bool("playing"), a.bool("waiting"), a.getValue("agora").jsonPrimitive.long)
            val (novo, efeitos) = observar(estado, amostra)
            estado = novo
            assertEquals("efeitos na amostra $n", c.getValue("efeitos").jsonArray.map { it.jsonPrimitive.content }, efeitos.map { it.name.lowercase() }.sorted())
            val e = c.getValue("estado").jsonObject
            assertEquals("curId $n", e.txt("curId"), novo.curId)
            assertEquals("ouvido $n", e.num("ouvido"), novo.ouvido, 1e-9)
            assertEquals("tocou $n", e.bool("tocou"), novo.tocou)
            assertEquals("contou $n", e.bool("contou"), novo.contou)
            assertEquals("sujo $n", e.bool("sujo"), novo.sujo)
            assertEquals("espelhadoEm $n", e.getValue("espelhadoEm").jsonPrimitive.long, novo.espelhadoEm)
            assertEquals("subidoEm $n", e.getValue("subidoEm").jsonPrimitive.long, novo.subidoEm)
        }
    }

    @Test
    fun `limiar de escuta e posicao de retomada`() {
        for (c in lista("limiarDeEscuta")) assertEquals("$c", c.num("saida"), limiarDeEscuta(c.num("entrada")), 0.0)
        for (c in lista("posicaoDeRetomada")) assertEquals("$c", c.num("saida"), posicaoDeRetomada(c.num("pos"), c.num("dur")), 0.0)
    }

    @Test
    fun `decidir a restauracao`() {
        for (c in lista("decidirRestauracao")) {
            val m = c.txt("marcador")?.let { Marcador(it, 30.0, 200.0, 5) }
            val r = decidirRestauracao(m, c.txt("curId"), c.bool("deeplink"), setOf("t0", "t1"), c.bool("atualizando"))
            assertEquals("$c", c.txt("saida"), r.name.lowercase())
        }
    }
}
