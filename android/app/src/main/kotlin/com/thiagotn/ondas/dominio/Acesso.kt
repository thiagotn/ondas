package com.thiagotn.ondas.dominio

// O porte de `packages/core/src/access.ts`. `CasosDoCoreTest` exige as mesmas respostas do core.

const val PREMIUM_A_CADA = 3

/** A fonte manda quando diz; sem marca, uma faixa a cada três é [pro] pela posição na lista. */
fun ehPremium(faixa: Faixa, indice: Int, aCada: Int = PREMIUM_A_CADA): Boolean =
    faixa.premium ?: (aCada > 0 && indice % aCada == aCada - 1)

/** Só o visitante esbarra em faixa [pro]. */
fun estaTrancada(faixa: Faixa, indice: Int, usuario: Usuario?, aCada: Int = PREMIUM_A_CADA): Boolean =
    usuario == null && ehPremium(faixa, indice, aCada)

fun podeBaixar(usuario: Usuario?): Boolean = usuario != null

fun podeEnviar(usuario: Usuario?): Boolean = usuario != null && usuario.podeEnviar != false

/** O visitante sempre vê o catálogo público; a conta pode desligá-lo. */
fun mostraCatalogoPublico(usuario: Usuario?): Boolean = usuario?.publico != false
