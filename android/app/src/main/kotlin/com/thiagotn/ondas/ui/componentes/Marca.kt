package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Ondas

// Os traços de design_handoff_ondas_brand_onda/assets/logo-mark.svg e logo-mark-mini.svg, sem alteração.
private fun caminho(d: String): Path = PathParser().parsePathString(d).toPath()

private val ONDA by lazy { caminho("M0 44 C4 30 10 8 28 6 C36.5 5 43.5 9.5 45.6 17.6 C41.5 13.6 36.5 12.6 32.5 14.6 C27.5 17.4 25.6 24 27 30 C29 37.5 37 42.5 48 44 Z") }
private val RISCO_1 by lazy { caminho("M8.5 44 C11.5 32 16.5 19.5 27.5 14.6") }
private val RISCO_2 by lazy { caminho("M16 44 C17 35 19 27.5 23.6 21.6") }
private val ESPUMA by lazy { caminho("M18.5 10.4 C24 7 30 5.4 35.2 6.3 C40.5 7.3 44.3 11.2 45.6 17.6 C42.6 14 39.4 12.3 35.4 11.6 C29.8 10.7 24.5 12 18.5 10.4 Z") }

/** cx, cy, r das gotas de espuma da marca completa. */
private val GOTAS = listOf(
    Triple(24.4f, 11.5f, 1.8f), Triple(29.4f, 11.4f, 1.8f), Triple(34.2f, 12.1f, 1.8f), Triple(38.7f, 13.6f, 1.7f),
    Triple(42.3f, 16f, 1.6f), Triple(45.9f, 21.2f, 1.4f), Triple(43.3f, 23.8f, 1.1f), Triple(46.7f, 25.6f, 1f),
)

/**
 * A marca: a grande onda com o sol atrás, nas cores do tema. Abaixo de 32dp vira a versão mini
 * (sem riscos, espuma simplificada). Sem `descricao`, é enfeite.
 */
@Composable
fun WaveLogo(
    largura: Dp,
    modifier: Modifier = Modifier,
    mini: Boolean = largura < 32.dp,
    descricao: String? = null,
) {
    val c = Ondas.cores
    val altoDoQuadro = if (mini) 47f else 46f
    Canvas(
        modifier
            .size(largura, largura * (altoDoQuadro / 48f))
            .then(if (descricao != null) Modifier.semantics { contentDescription = descricao } else Modifier),
    ) {
        scale(size.width / 48f, pivot = Offset.Zero) {
            clipRect(0f, 0f, 48f, 44f) { drawCircle(c.danger, 17f, Offset(29.5f, 20f)) }
            translate(0f, 8.8f) {
                scale(0.8f, pivot = Offset.Zero) {
                    drawPath(ONDA, c.accent)
                    if (!mini) {
                        val risco = Stroke(1.5f, cap = StrokeCap.Round)
                        drawPath(RISCO_1, c.bg, style = risco)
                        drawPath(RISCO_2, c.bg, style = risco)
                    }
                    drawPath(ESPUMA, c.foam)
                    if (mini) {
                        drawCircle(c.foam, 2.2f, Offset(45.6f, 22f))
                    } else {
                        GOTAS.forEach { (x, y, r) -> drawCircle(c.foam, r, Offset(x, y)) }
                    }
                }
            }
            drawRect(c.accent, Offset(0f, 42.6f), Size(48f, altoDoQuadro - 42.6f))
        }
    }
}

/** A marca com o nome e a tagline ao lado: login. */
@Composable
fun Lockup(tagline: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        WaveLogo(68.dp)
        Column {
            Texto("ondas", estilo = Ondas.tipo.headline)
            Texto(tagline, estilo = Ondas.tipo.meta, cor = Ondas.cores.neutro500)
        }
    }
}
