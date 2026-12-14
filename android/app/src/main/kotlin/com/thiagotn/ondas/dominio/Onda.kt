package com.thiagotn.ondas.dominio

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// O porte do que o app usa de `packages/core/src/waveform.ts`. O desenho em si é do componente Waveform.

const val PICOS_POR_FAIXA = 200

/** O alfabeto dos picos: um caractere por pico, 64 níveis. O mesmo do Go e do TypeScript. */
private const val ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

/** A altura de uma faixa sem picos (Audius): barras iguais, baixas. */
const val NIVEL_LISO = 0.34

/** Os picos de 0 a 1; caractere fora do alfabeto vale 0. `null` quando não há o que desenhar. */
fun decodificarPicos(s: String?): List<Double>? {
    if (s.isNullOrEmpty()) return null
    return s.map { c -> ALFABETO.indexOf(c).let { if (it < 0) 0.0 else it / (ALFABETO.length - 1.0) } }
}

/** Encaixa os picos em `barras` colunas, ficando com o MAIOR de cada trecho: o ataque não some. */
fun reamostrarPicos(picos: List<Double>, barras: Int): List<Double> {
    if (barras <= 0 || picos.isEmpty()) return emptyList()
    return List(barras) { i ->
        val ini = floor(i.toDouble() * picos.size / barras).toInt()
        val fim = max(ini + 1, floor((i + 1.0) * picos.size / barras).toInt())
        var maior = 0.0
        var j = ini
        while (j < fim && j < picos.size) { maior = max(maior, picos[j]); j++ }
        maior
    }
}

/** Quantas barras cabem: uma a cada 3 unidades de largura, entre 12 e os 200 picos que existem. */
fun contagemDeBarras(largura: Int): Int = min(PICOS_POR_FAIXA, max(12, largura / 3))
