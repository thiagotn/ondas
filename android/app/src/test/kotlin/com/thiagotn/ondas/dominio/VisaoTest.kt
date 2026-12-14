package com.thiagotn.ondas.dominio

import org.junit.Assert.assertEquals
import org.junit.Test

class VisaoTest {
    private fun f(id: String, titulo: String, artista: String, genero: String) = Faixa(id, titulo, artista, genero, 100, stream = "s")
    private val faixas = listOf(
        f("1", "Maré Baixa", "Lia", "ambient"), f("2", "Concreto", "Turbo", "techno"),
        f("3", "Neon", "Kaio", "synthwave"), f("4", "Ponto Cego", "Turbo", "techno"),
    ) + (5..12).map { f("$it", "faixa $it", "x", "g$it") }

    @Test
    fun `home filtra por genero e tudo mostra tudo`() {
        assertEquals(faixas, faixasDaHome(faixas, GENERO_TODOS))
        assertEquals(listOf("2", "4"), faixasDaHome(faixas, "techno").map { it.id })
    }

    @Test
    fun `opcoes de genero sao tudo mais os oito primeiros, sem repetir`() {
        assertEquals(listOf("tudo", "ambient", "techno", "synthwave", "g5", "g6", "g7", "g8", "g9"), opcoesDeGenero(faixas))
    }

    @Test
    fun `busca sem termo sugere as oito primeiras`() {
        assertEquals(8, faixasDaBusca(faixas, "  ").size)
        assertEquals("", termoDigitado(" # "))
    }

    @Test
    fun `busca casa titulo, artista e genero, sem diferenciar caixa e com cerquilha`() {
        assertEquals(listOf("1"), faixasDaBusca(faixas, "MARÉ").map { it.id })
        assertEquals(listOf("2", "4"), faixasDaBusca(faixas, "turbo").map { it.id })
        assertEquals(listOf("2", "4"), faixasDaBusca(faixas, "#techno").map { it.id })
        assertEquals(emptyList<String>(), faixasDaBusca(faixas, "nada disso").map { it.id })
    }
}
