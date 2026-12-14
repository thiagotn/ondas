package com.thiagotn.ondas.ui.tema

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Os tokens de cor do design system "ondas Android", com os mesmos nomes
 * (`color-neutral-500` → `neutro500`, `ansi-1` → `ansi[1]`).
 */
@Immutable
data class OndasCores(
    val tema: TemaDef,
    val bg: Color,
    val surface: Color,
    val text: Color,
    val accent: Color,
    /** Divisória translúcida (text a 16%), para linhas sobre o wallpaper. */
    val divider: Color,
    val neutro: Map<Int, Color>,
    val destaque: Map<Int, Color>,
    val ansi: List<Color>,
    /** Espuma da marca: accent 22% com branco. Sempre clara; nunca texto. */
    val foam: Color,
    val scrim: Color = Color(0x8C000000),
    val scrimLeve: Color = Color(0x33000000),
) {
    val neutro300 get() = neutro.getValue(300)
    val neutro400 get() = neutro.getValue(400)
    val neutro500 get() = neutro.getValue(500)
    val neutro600 get() = neutro.getValue(600)
    val neutro700 get() = neutro.getValue(700)
    val neutro800 get() = neutro.getValue(800)
    val neutro900 get() = neutro.getValue(900)
    val accent100 get() = destaque.getValue(100)
    val accent200 get() = destaque.getValue(200)
    val accent300 get() = destaque.getValue(300)
    val accent900 get() = destaque.getValue(900)

    /** Texto e ícone sobre preenchimento accent (o bloco PLAY). */
    val onAccent get() = bg

    // Os papéis fixos das ANSI. Estado nunca depende só da cor: sempre com palavra ou ícone.
    val danger get() = ansi[1]
    val success get() = ansi[2]
    val warning get() = ansi[3]
    val label get() = ansi[4]
    val artist get() = ansi[5]
    val progress get() = ansi[6]
}

fun corDeHex(hex: String): Color = Color(0xFF000000 or hex.removePrefix("#").toLong(16))

fun coresDe(t: TemaDef): OndasCores {
    val r = resolverCores(t)
    fun c(k: String) = corDeHex(r.getValue(k))
    val paradas = listOf(100, 200, 300, 400, 500, 600, 700, 800, 900)
    return OndasCores(
        tema = t,
        bg = c("bg"),
        surface = c("surface"),
        text = c("text"),
        accent = c("accent"),
        divider = c("text").copy(alpha = 0.16f),
        neutro = paradas.associateWith { c("neutral-$it") },
        destaque = paradas.associateWith { c("accent-$it") },
        ansi = List(8) { c("ansi-$it") },
        foam = corDeHex(misturarOklab(t.accent, 22, "#ffffff")),
    )
}
