package com.thiagotn.ondas.dominio

import java.text.Normalizer
import kotlin.math.floor

// O porte do que as abas ~/em-alta e ~/buscar usam de `packages/core/src/view.ts` e `format.ts`.

const val GENERO_TODOS = "tudo"

/** `"Hip-Hop/Rap"` → `"hiphoprap"`. Como no core, o acento decomposto é descartado junto com o resto. */
fun slugDoGenero(genero: String?): String =
    Normalizer.normalize((genero?.takeIf { it.isNotEmpty() } ?: "outros").lowercase(), Normalizer.Form.NFD)
        .replace(Regex("[^a-z0-9]"), "")

/** `84.0` → `"1:24"`. */
/** `12,3 MB`, com uma casa, no formato de número do idioma do aparelho. */
fun fmtMB(bytes: Long): String = String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / 1_048_576.0)

/** MB até 1 GB; daí em diante, GB. */
fun fmtBytes(bytes: Long): String =
    if (bytes >= 1_073_741_824L) String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / 1_073_741_824.0) else fmtMB(bytes)

fun fmtTempo(segundos: Double): String {
    val v = floor(if (segundos.isNaN()) 0.0 else segundos).toLong().coerceAtLeast(0)
    return "${v / 60}:${(v % 60).toString().padStart(2, '0')}"
}

/** `tudo` e os oito primeiros gêneros, na ordem em que aparecem. */
fun opcoesDeGenero(faixas: List<Faixa>): List<String> = listOf(GENERO_TODOS) + faixas.map { it.genero }.distinct().take(8)

fun faixasDaHome(faixas: List<Faixa>, genero: String): List<Faixa> =
    faixas.filter { genero == GENERO_TODOS || it.genero == genero }

/** Sem termo, as oito primeiras como sugestão. O `#` inicial (`#techno`) é só açúcar. */
fun faixasDaBusca(faixas: List<Faixa>, termo: String): List<Faixa> {
    val q = termo.trim().lowercase().removePrefix("#")
    if (q.isEmpty()) return faixas.take(8)
    return faixas.filter { "${it.titulo} ${it.artista} ${it.genero}".lowercase().contains(q) }
}

/** O termo como a busca o entende; vazio = ainda são sugestões. */
fun termoDigitado(termo: String): String = termo.trim().removePrefix("#")

/** O catálogo de reserva, quando nem a API nem o cache respondem (`catalog/demo.ts`). */
fun faixasDemo(): List<Faixa> = listOf(
    Triple("Maré Baixa", "Lia Sombra", "ambient" to 214), Triple("Concreto Molhado", "Turbo Vício", "techno" to 356),
    Triple("Neon na Chuva", "Kaio Ruas", "synthwave" to 241), Triple("Fio de Cobre", "Bruma", "lofi" to 172),
    Triple("Último Trem", "Vera Noir", "house" to 298), Triple("Sal & Ferrugem", "Os Alfaiates", "indie" to 203),
    Triple("Céu de Sódio", "Lia Sombra", "ambient" to 265), Triple("Pressão 808", "MC Lunar", "hiphop" to 187),
    Triple("Calçada Fria", "Bruma", "lofi" to 149), Triple("Ponto Cego", "Turbo Vício", "techno" to 412),
    Triple("Dobra", "Kaio Ruas", "electronic" to 230), Triple("Fim de Turno", "Vera Noir", "house" to 322),
).mapIndexed { i, (titulo, artista, resto) ->
    Faixa(id = "demo$i", titulo = titulo, artista = artista, genero = resto.first, duracao = resto.second, stream = "")
}
