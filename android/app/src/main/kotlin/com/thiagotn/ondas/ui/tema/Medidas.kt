package com.thiagotn.ondas.ui.tema

import androidx.compose.ui.unit.dp

/** Os passos de espaço do design system (`space-*`), em dp. */
object Espaco {
    val e2 = 2.dp
    val e4 = 4.dp
    val e6 = 6.dp
    val e8 = 8.dp
    val e10 = 10.dp
    val e12 = 12.dp
    val e14 = 14.dp
    val e16 = 16.dp
    val e24 = 24.dp
}

/** Raios (`radius-*`). Na dúvida, [sm]: é o raio do ondas. */
object Raio {
    val xs = 2.dp
    val sm = 4.dp
    val lg = 14.dp
}

/** Alturas e alvos (`size-*`). Todo controle tem [toque] de área, mesmo desenhado menor. */
object Tamanho {
    val toque = 48.dp
    val topBar = 48.dp
    val bottomNav = 64.dp
    val miniPlayer = 56.dp
    val linha = 56.dp
    val linhaCompacta = 48.dp
    val status = 28.dp
    val capa = 40.dp
    val icone = 20.dp
    val iconeGrande = 24.dp
    val ondaMini = 20.dp
    val ondaCheia = 72.dp
}

/** Opacidades de estado (`opacity-*`). */
object Opacidade {
    const val indisponivel = 0.4f
    const val foraDeAlcance = 0.65f
    const val ajusteDesligado = 0.45f
    const val ecoDaOnda = 0.32f
}
