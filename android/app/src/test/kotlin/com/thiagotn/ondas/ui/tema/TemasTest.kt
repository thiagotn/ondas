package com.thiagotn.ondas.ui.tema

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * O Kotlin não é uma segunda fonte de verdade para as cores. `temas.json` é gerado do core por
 * `pnpm android:sync`; aqui se exige que a lista de temas e a conta em OKLab deem o mesmo.
 */
class TemasTest {
    private val core = javaClass.classLoader!!.getResourceAsStream("temas.json").let {
        assertNotNull("temas.json ausente: rode `pnpm android:sync`", it)
        Json.parseToJsonElement(it!!.readBytes().decodeToString()).jsonObject
    }
    private val temasDoCore = core.getValue("temas").jsonArray.map { it.jsonObject }

    @Test
    fun `os temas sao os do core, na mesma ordem`() {
        assertEquals(temasDoCore.map { it.getValue("id").jsonPrimitive.content }, TEMAS.map { it.id })
        assertEquals(core.getValue("padrao").jsonPrimitive.content, TEMA_PADRAO)
    }

    @Test
    fun `cada tema tem os valores de base do core`() {
        for (esperado in temasDoCore) {
            val t = acharTema(esperado.getValue("id").jsonPrimitive.content)
            assertEquals(esperado.getValue("name").jsonPrimitive.content, t.nome)
            assertEquals(esperado.getValue("bg").jsonPrimitive.content, t.bg)
            assertEquals(esperado.getValue("fg").jsonPrimitive.content, t.fg)
            assertEquals(esperado.getValue("accent").jsonPrimitive.content, t.accent)
            assertEquals(esperado.getValue("ansi").jsonArray.map { it.jsonPrimitive.content }, t.ansi)
        }
    }

    @Test
    fun `as cores derivadas batem com o core, hex por hex`() {
        for (esperado in temasDoCore) {
            val id = esperado.getValue("id").jsonPrimitive.content
            val doCore = esperado.getValue("cores").jsonObject.mapValues { it.value.jsonPrimitive.content }
            assertEquals("tema $id", doCore, resolverCores(acharTema(id)))
        }
    }

    @Test
    fun `mistura em oklab nos extremos devolve as proprias cores`() {
        assertEquals("#cdd6f4", misturarOklab("#cdd6f4", 100, "#1e1e2e"))
        assertEquals("#1e1e2e", misturarOklab("#cdd6f4", 0, "#1e1e2e"))
    }
}
