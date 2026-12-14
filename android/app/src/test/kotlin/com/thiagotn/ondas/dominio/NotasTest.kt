package com.thiagotn.ondas.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NotasTest {
    // O mesmo arquivo que o Gradle põe dentro do APK como asset.
    private val notas = lerNotas(File("../release/notas.json").readText())

    @Test
    fun `as notas que vao no apk sao legiveis e tem os tres idiomas`() {
        assertTrue(notas.isNotEmpty())
        for (n in notas) for (idioma in IDIOMAS) {
            assertEquals(n.versao, n.itens.size, n.itensEm(idioma).size)
            assertTrue(n.versao, n.itensEm(idioma).all { it.isNotBlank() })
        }
    }

    @Test
    fun `idioma que a nota nao tem cai no portugues, e texto ilegivel nao derruba o app`() {
        val nota = Nota("1.0.0", "2026-01-01", listOf(mapOf("pt-BR" to "olá", "en" to "hi"), mapOf("pt-BR" to "só em português")))
        assertEquals(listOf("hi", "só em português"), nota.itensEm("en"))
        assertEquals(emptyList<Nota>(), lerNotas("isto não é json"))
    }
}
