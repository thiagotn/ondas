package com.thiagotn.ondas.ui.tema

/** Um tema define quatro coisas; todo o resto é derivado em [resolverCores]. */
data class TemaDef(
    val id: String,
    val nome: String,
    val bg: String,
    val fg: String,
    val accent: String,
    val ansi: List<String>,
) {
    /** O único tema claro; decide a cor dos ícones das barras do sistema. */
    val claro: Boolean get() = id == "github-light"
}

/** Os nove temas, na ordem e com os valores de `packages/core/src/themes.ts`. */
val TEMAS: List<TemaDef> = listOf(
    TemaDef("nocturne", "Nocturne", "#161826", "#e9e9ed", "#9184d9",
        listOf("#292b31", "#d98484", "#84d9a0", "#d9c784", "#84a6d9", "#9184d9", "#84d0d9", "#cfd3e5")),
    TemaDef("catppuccin-mocha", "Catppuccin Mocha", "#1e1e2e", "#cdd6f4", "#cba6f7",
        listOf("#45475a", "#f38ba8", "#a6e3a1", "#f9e2af", "#89b4fa", "#f5c2e7", "#94e2d5", "#bac2de")),
    TemaDef("tokyonight", "TokyoNight", "#1a1b26", "#c0caf5", "#7aa2f7",
        listOf("#15161e", "#f7768e", "#9ece6a", "#e0af68", "#7aa2f7", "#bb9af7", "#7dcfff", "#a9b1d6")),
    TemaDef("dracula", "Dracula", "#282a36", "#f8f8f2", "#bd93f9",
        listOf("#21222c", "#ff5555", "#50fa7b", "#f1fa8c", "#bd93f9", "#ff79c6", "#8be9fd", "#f8f8f2")),
    TemaDef("gruvbox-dark", "Gruvbox Dark", "#282828", "#ebdbb2", "#fabd2f",
        listOf("#3c3836", "#fb4934", "#b8bb26", "#fabd2f", "#83a598", "#d3869b", "#8ec07c", "#a89984")),
    TemaDef("nord", "Nord", "#2e3440", "#d8dee9", "#88c0d0",
        listOf("#3b4252", "#bf616a", "#a3be8c", "#ebcb8b", "#81a1c1", "#b48ead", "#88c0d0", "#e5e9f0")),
    TemaDef("rose-pine", "Rosé Pine", "#191724", "#e0def4", "#ebbcba",
        listOf("#26233a", "#eb6f92", "#9ccfd8", "#f6c177", "#31748f", "#c4a7e7", "#ebbcba", "#e0def4")),
    TemaDef("solarized-dark", "Solarized Dark", "#002b36", "#93a1a1", "#268bd2",
        listOf("#073642", "#dc322f", "#859900", "#b58900", "#268bd2", "#d33682", "#2aa198", "#eee8d5")),
    TemaDef("github-light", "GitHub Light", "#ffffff", "#24292f", "#0969da",
        listOf("#24292f", "#cf222e", "#116329", "#9a6700", "#0969da", "#8250df", "#1b7c83", "#6e7781")),
)

const val TEMA_PADRAO = "catppuccin-mocha"

fun acharTema(id: String?): TemaDef = TEMAS.firstOrNull { it.id == id } ?: TEMAS.first { it.id == TEMA_PADRAO }

/** As paradas das duas rampas: `packages/core/src/theme/tokens.ts`. */
private val NEUTRO = listOf(100 to 100, 200 to 92, 300 to 82, 400 to 70, 500 to 57, 600 to 44, 700 to 30, 800 to 18, 900 to 9)

/** Accent 100–400 mistura com `fg`; 500 é o accent puro; 600–900 mistura com `bg`. */
private val DESTAQUE = listOf(
    Triple(100, 25, true), Triple(200, 45, true), Triple(300, 65, true), Triple(400, 85, true),
    Triple(500, 100, false), Triple(600, 78, false), Triple(700, 55, false), Triple(800, 35, false), Triple(900, 18, false),
)

/**
 * As cores do tema em hex, com as MESMAS chaves de `themeResolvedColors()` do core
 * (`bg`, `text`, `surface`, `accent`, `neutral-100`…, `accent-100`…, `ansi-0`…).
 * É este mapa que `TemasTest` compara com o core.
 */
fun resolverCores(t: TemaDef): Map<String, String> = buildMap {
    put("bg", t.bg)
    put("text", t.fg)
    put("surface", misturarOklab(t.fg, 6, t.bg))
    put("accent", t.accent)
    for ((k, p) in NEUTRO) put("neutral-$k", misturarOklab(t.fg, p, t.bg))
    for ((k, p, sobreFg) in DESTAQUE) put("accent-$k", misturarOklab(t.accent, p, if (sobreFg) t.fg else t.bg))
    t.ansi.forEachIndexed { i, c -> put("ansi-$i", c) }
}
