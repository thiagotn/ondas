package com.thiagotn.ondas.ui.componentes

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho

/** Texto do ondas: sempre JetBrains Mono, sempre com a cor dita por quem chama. */
@Composable
fun Texto(
    texto: String,
    modifier: Modifier = Modifier,
    estilo: TextStyle = Ondas.tipo.body,
    cor: Color = Ondas.cores.text,
    umaLinha: Boolean = false,
    linhas: Int = if (umaLinha) 1 else Int.MAX_VALUE,
) {
    BasicText(
        text = texto,
        modifier = modifier,
        style = estilo.copy(color = cor),
        maxLines = linhas,
        overflow = if (linhas < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

@Composable
fun Texto(
    texto: AnnotatedString,
    modifier: Modifier = Modifier,
    estilo: TextStyle = Ondas.tipo.body,
    cor: Color = Ondas.cores.text,
    umaLinha: Boolean = false,
) {
    BasicText(
        text = texto,
        modifier = modifier,
        style = estilo.copy(color = cor),
        maxLines = if (umaLinha) 1 else Int.MAX_VALUE,
        overflow = if (umaLinha) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

/** Um trecho colorido dentro de um texto: `buildAnnotatedString { cor(c.danger, "error:") }`. */
fun AnnotatedString.Builder.cor(cor: Color, texto: String) = withStyle(SpanStyle(color = cor)) { append(texto) }

/** Largura de `n` caracteres no estilo dado. A JetBrains Mono avança 0,6em por glifo. */
@Composable
fun ch(n: Int, estilo: TextStyle = Ondas.tipo.body): Dp =
    // +2dp: o arredondamento para pixel não pode custar o último glifo.
    with(LocalDensity.current) { (estilo.fontSize * (n * 0.6f)).toDp() + 2.dp }

/** Ícone Phosphor numa cor só. Sem `descricao`, é enfeite e fica fora do leitor de tela. */
@Composable
fun Icone(
    icone: ImageVector,
    cor: Color,
    modifier: Modifier = Modifier,
    tamanho: Dp = Tamanho.icone,
    descricao: String? = null,
    girando: Boolean = false,
) {
    val giro = if (girando && Ondas.movimento) {
        val t = rememberInfiniteTransition(label = "giro")
        val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "giro")
        a
    } else {
        0f
    }
    Image(icone, descricao, modifier.size(tamanho).rotate(giro), colorFilter = ColorFilter.tint(cor))
}

/**
 * O toque do ondas: sem ripple. O estado pressionado é uma troca de fundo, como o design system pede.
 */
@Composable
fun Modifier.toque(
    pressionado: Color,
    habilitado: Boolean = true,
    forma: Shape = RoundedCornerShape(Raio.sm),
    papel: Role? = Role.Button,
    aoSegurar: (() -> Unit)? = null,
    aoTocar: () -> Unit,
): Modifier {
    val fonte = remember { MutableInteractionSource() }
    val apertado by fonte.collectIsPressedAsState()
    return this
        .clip(forma)
        .background(if (apertado) pressionado else Color.Transparent)
        .combinedClickable(
            interactionSource = fonte,
            indication = null,
            enabled = habilitado,
            role = papel,
            onLongClick = aoSegurar,
            onClick = aoTocar,
        )
}

/** Margem negativa: o conteúdo passa `h` de cada lado do que o pai lhe deu (como `margin: 0 -8px`). */
fun Modifier.sangrar(h: Dp): Modifier = layout { m, c ->
    val px = h.roundToPx()
    val p = m.measure(c.offset(horizontal = px * 2))
    layout((p.width - px * 2).coerceAtLeast(0), p.height) { p.place(-px, 0) }
}

/** Borda tracejada de 1dp: exclusiva dos avisos. */
fun Modifier.bordaTracejada(cor: Color, raio: Dp = Raio.sm): Modifier = drawBehind {
    val t = 1.dp.toPx()
    drawRoundRect(
        color = cor,
        topLeft = Offset(t / 2, t / 2),
        size = Size(size.width - t, size.height - t),
        cornerRadius = CornerRadius(raio.toPx()),
        style = Stroke(t, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
    )
}

/** Linha de 1dp numa das bordas, por dentro. */
fun Modifier.linha(cor: Color, emCima: Boolean = false, embaixo: Boolean = false, esquerda: Boolean = false, direita: Boolean = false, espessura: Dp = 1.dp): Modifier = drawBehind {
    val t = espessura.toPx()
    if (emCima) drawRect(cor, Offset.Zero, Size(size.width, t))
    if (embaixo) drawRect(cor, Offset(0f, size.height - t), Size(size.width, t))
    if (esquerda) drawRect(cor, Offset.Zero, Size(t, size.height))
    if (direita) drawRect(cor, Offset(size.width - t, 0f), Size(t, size.height))
}

/**
 * O quadro com o rótulo sentado sobre a borda: a base da BottomSheet (três lados) e do FullPlayer
 * (quatro). O rótulo é enfeite de terminal; quem usa dá o nome acessível do conteúdo.
 */
@Composable
internal fun Moldura(
    rotulo: String,
    corDaBorda: Color,
    corDoRotulo: Color,
    modifier: Modifier = Modifier,
    semBaseInferior: Boolean = false,
    recuoDoRotulo: Dp = 12.dp,
    sobreposto: @Composable (androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val fundo = Ondas.cores.bg
    Box(modifier.padding(top = 10.dp)) {
        Column(
            Modifier
                .background(fundo, if (semBaseInferior) RoundedCornerShape(topStart = Raio.sm, topEnd = Raio.sm) else RoundedCornerShape(Raio.sm))
                .drawBehind {
                    val t = 1.dp.toPx()
                    val extra = if (semBaseInferior) 24.dp.toPx() else 0f
                    clipRect {
                        drawRoundRect(
                            color = corDaBorda,
                            topLeft = Offset(t / 2, t / 2),
                            size = Size(size.width - t, size.height - t + extra),
                            cornerRadius = CornerRadius(Raio.sm.toPx()),
                            style = Stroke(t),
                        )
                    }
                },
            content = conteudo,
        )
        Texto(
            rotulo,
            Modifier
                .padding(start = recuoDoRotulo)
                .layout { m, c -> val p = m.measure(c); layout(p.width, 0) { p.place(0, -10.dp.roundToPx()) } }
                .background(fundo)
                .padding(horizontal = 6.dp)
                .clearAndSetSemantics { },
            cor = corDoRotulo,
            umaLinha = true,
        )
        sobreposto?.invoke(this)
    }
}
