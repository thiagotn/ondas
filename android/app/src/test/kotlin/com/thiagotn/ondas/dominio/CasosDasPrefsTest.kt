package com.thiagotn.ondas.dominio

import com.thiagotn.ondas.ui.tema.TEMAS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** As preferências que seguem a conta contra o core (`casos.json`, de `pnpm android:sync`). */
class CasosDasPrefsTest {
    private val casos = Json.parseToJsonElement(javaClass.classLoader!!.getResourceAsStream("casos.json")!!.readBytes().decodeToString())
        .jsonObject.getValue("prefs").jsonObject
    private val temas = TEMAS.map { it.id }

    // A saída do core já é limpa: lê-la com a mesma peneira dá o valor esperado.
    private fun esperada(e: JsonElement) = lerPrefs(e, temas)

    @Test
    fun `os limites do fundo sao os do core`() {
        val l = casos.getValue("limites").jsonObject
        assertEquals(l.getValue("opacidadeMin").jsonPrimitive.double, OPACIDADE_MIN, 0.0)
        assertEquals(l.getValue("opacidadeMax").jsonPrimitive.double, OPACIDADE_MAX, 0.0)
        assertEquals(l.getValue("desfoqueMax").jsonPrimitive.double, DESFOQUE_MAX.toDouble(), 0.0)
        assertEquals(l.getValue("opacidadeAoEnviar").jsonPrimitive.double, OPACIDADE_AO_ENVIAR, 0.0)
    }

    @Test
    fun `a peneira descarta o que nao conhece e arredonda como os sliders`() {
        val lista = casos.getValue("ler").jsonArray.also { assertTrue(it.size > 5) }
        for (c in lista) {
            val saida = c.jsonObject.getValue("saida").jsonObject
            val lida = lerPrefs(c.jsonObject.getValue("entrada"), temas)
            assertEquals("$c", saida.keys, JsonDeTeste.encodeToJsonElement(Prefs.serializer(), lida).jsonObject.keys)
            assertEquals("$c", esperada(saida), lida)
        }
    }

    @Test
    fun `quem vence entre a conta e o aparelho`() {
        val lista = casos.getValue("decidir").jsonArray.also { assertTrue(it.size > 5) }
        for (c in lista) {
            val o = c.jsonObject
            val conta = o.getValue("conta").let { if (it is JsonNull) null else lerPrefs(it, temas) }
            val d = decidirPrefs(conta, lerPrefs(o.getValue("local"), temas), lerPrefs(o.getValue("pendente"), temas), o.getValue("adotado").jsonPrimitive.boolean)
            val saida = o.getValue("saida").jsonObject
            assertEquals("$c", esperada(saida.getValue("subir")), d.subir)
            assertEquals("$c", esperada(saida.getValue("aplicar")), d.aplicar)
        }
    }

    @Test
    fun `imagem sem imagem neste aparelho aparece como capa`() {
        for (c in casos.getValue("wall").jsonArray) {
            val o = c.jsonObject
            assertEquals("$c", o.getValue("saida").jsonPrimitive.content, fundoEfetivo(o.getValue("wall").jsonPrimitive.content, o.getValue("img").jsonPrimitive.content.isNotEmpty()))
        }
    }

    @Test
    fun `o que subiu sai da fila, o que mudou no caminho fica`() {
        val fila = Prefs(tema = "nord", opacity = 0.5, blur = 3)
        assertEquals(Prefs(opacity = 0.5), fila.semOQueSubiu(Prefs(tema = "nord", opacity = 0.7, blur = 3)))
        assertEquals(Prefs(tema = "nord", opacity = 0.5, blur = 9, wall = "capa"), fila + Prefs(blur = 9, wall = "capa"))
        assertTrue(fila.semOQueSubiu(fila).vazio)
    }
}

private val JsonDeTeste = Json { explicitNulls = false; encodeDefaults = false }
