package com.thiagotn.ondas.ui.tema

import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Mistura de cores em OKLab: o porte de `packages/core/src/theme/oklab.ts`, que por sua vez é a
 * mesma conta de `color-mix(in oklab, a p%, b)` no CSS da PWA.
 *
 * Não é uma segunda fonte de verdade: `TemasTest` exige que o resultado bata, hex por hex, com o
 * que o core calcula (`temas.json`, gerado por `pnpm android:sync`).
 */
private fun hexParaRgb(hex: String): DoubleArray {
    val h = hex.trim().removePrefix("#")
    require(h.length == 6) { "cor hex inválida: $hex" }
    return DoubleArray(3) { h.substring(it * 2, it * 2 + 2).toInt(16) / 255.0 }
}

private fun rgbParaHex(rgb: DoubleArray): String =
    "#" + rgb.joinToString("") { (it.coerceIn(0.0, 1.0) * 255).roundToInt().toString(16).padStart(2, '0') }

private fun paraLinear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

private fun paraGama(c: Double) = if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1 / 2.4) - 0.055

private fun linearParaOklab(c: DoubleArray): DoubleArray {
    val (r, g, b) = c
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    return doubleArrayOf(
        0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s,
        1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
        0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
    )
}

private fun oklabParaLinear(c: DoubleArray): DoubleArray {
    val (L, a, b) = c
    val l = (L + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (L - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (L - 0.0894841775 * a - 1.291485548 * b).pow(3)
    return doubleArrayOf(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    )
}

/** `misturarOklab("#fff", 18, "#000")` = 18% da primeira cor, 82% da segunda. */
fun misturarOklab(a: String, pct: Int, b: String): String {
    val w = pct.coerceIn(0, 100) / 100.0
    val ca = linearParaOklab(hexParaRgb(a).map(::paraLinear).toDoubleArray())
    val cb = linearParaOklab(hexParaRgb(b).map(::paraLinear).toDoubleArray())
    val mix = DoubleArray(3) { ca[it] * w + cb[it] * (1 - w) }
    return rgbParaHex(oklabParaLinear(mix).map(::paraGama).toDoubleArray())
}
