package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.min
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Opacidade
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho
import kotlin.math.abs
import kotlin.math.roundToInt

/** `84` → `1:24`. O mesmo formato de `packages/core/src/format.ts`. */
fun formatarTempo(segundos: Int): String = "${segundos.coerceAtLeast(0) / 60}:${(segundos.coerceAtLeast(0) % 60).toString().padStart(2, '0')}"

/**
 * A forma de onda, que é também a barra de progresso e de busca. Barras de 2dp a cada 4dp, três
 * tons. `picos` nulo ou vazio desenha todas na altura mínima, nunca um trilho liso.
 *
 * Com `aoBuscar`, arrastar na horizontal (ou tocar) busca; o gesto vertical continua da tela.
 */
@Composable
fun Waveform(
    picos: FloatArray?,
    tocado: Float,
    buffer: Float,
    descricao: String,
    modifier: Modifier = Modifier,
    altura: Dp = Tamanho.ondaMini,
    eco: Boolean = false,
    duracaoSeg: Int = 0,
    aoBuscar: ((Float) -> Unit)? = null,
) {
    val c = Ondas.cores
    val haptica = LocalHapticFeedback.current
    val buscar by rememberUpdatedState(aoBuscar)
    var arrasto by remember { mutableStateOf<Float?>(null) }
    val posicao = arrasto ?: tocado.coerceIn(0f, 1f)
    BoxWithConstraints(modifier.fillMaxWidth().height(altura)) {
        val larguraPx = constraints.maxWidth
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = descricao
                    stateDescription = formatarTempo((tocado * duracaoSeg).roundToInt())
                    progressBarRangeInfo = ProgressBarRangeInfo(tocado.coerceIn(0f, 1f), 0f..1f)
                    if (aoBuscar != null) setProgress { buscar?.invoke(it.coerceIn(0f, 1f)); true }
                }
                .then(
                    if (aoBuscar == null) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(Unit) { detectTapGestures { buscar?.invoke((it.x / size.width).coerceIn(0f, 1f)) } }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { arrasto = (it.x / size.width).coerceIn(0f, 1f) },
                                    onDragCancel = { arrasto = null },
                                    onDragEnd = {
                                        arrasto?.let { buscar?.invoke(it) }
                                        arrasto = null
                                        haptica.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                ) { toque, _ ->
                                    toque.consume()
                                    arrasto = (toque.position.x / size.width).coerceIn(0f, 1f)
                                }
                            }
                    },
                ),
        ) {
            val passo = 4.dp.toPx()
            val traco = 2.dp.toPx()
            val n = (size.width / passo).toInt()
            val h = size.height
            val meio = if (eco) h * 0.62f else h / 2
            val amplitude = if (eco) h * 0.6f else h / 2
            val folga = 2.dp.toPx()
            for (i in 0 until n) {
                val x = i * passo + passo / 4 + traco / 2
                val bruto = if (picos == null || picos.isEmpty()) 0f else picos[(i * picos.size / n).coerceAtMost(picos.size - 1)]
                val p = bruto.coerceIn(0.08f, 1f)
                val f = i.toFloat() / n
                val tinta = if (f < posicao) c.accent else if (f < buffer) c.neutro500 else c.neutro800
                drawLine(tinta, Offset(x, meio - p * amplitude), Offset(x, if (eco) meio else meio + p * amplitude), traco)
                if (eco) {
                    drawLine(tinta.copy(alpha = Opacidade.ecoDaOnda), Offset(x, meio + folga), Offset(x, meio + folga + p * (h - meio - folga)), traco)
                }
            }
            if (arrasto != null) drawRect(c.accent, Offset(size.width * posicao, 0f), androidx.compose.ui.geometry.Size(1.dp.toPx(), h))
        }
        if (arrasto != null) {
            // O balão do tempo, centrado no cursor e acima da onda.
            Box(
                Modifier
                    .layout { m, _ ->
                        val p = m.measure(Constraints())
                        layout(0, 0) { p.place((larguraPx * posicao).roundToInt() - p.width / 2, -p.height - 4.dp.roundToPx()) }
                    }
                    .background(c.accent, RoundedCornerShape(Raio.sm))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
                    .clearAndSetSemantics { },
            ) {
                Texto(formatarTempo((posicao * duracaoSeg).roundToInt()), estilo = Ondas.tipo.status, cor = c.onAccent, umaLinha = true)
            }
        }
    }
}

/** Posição e duração sob a onda grande. */
@Composable
fun WaveTimes(posicao: String, duracao: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
        Texto(posicao, estilo = Ondas.tipo.meta, cor = Ondas.cores.accent)
        Texto(duracao, estilo = Ondas.tipo.meta, cor = Ondas.cores.neutro500)
    }
}

enum class ModoDoPlayer(val texto: String) { Play("PLAY"), Pause("PAUSE"), Buf("BUF") }

/**
 * A faixa que está tocando, acima da BottomNav. Tocar ou deslizar para cima abre o player cheio;
 * deslizar para os lados pula de faixa. O bloco de modo é o único preenchimento sólido de accent.
 */
@Composable
fun MiniPlayer(
    titulo: String,
    artista: String,
    modo: ModoDoPlayer,
    posicao: String,
    duracao: String,
    picos: FloatArray?,
    tocado: Float,
    buffer: Float,
    descricaoDoPlay: String,
    descricaoDaOnda: String,
    aoAlternar: () -> Unit,
    aoAbrir: () -> Unit,
    aoProxima: () -> Unit,
    aoAnterior: () -> Unit,
    modifier: Modifier = Modifier,
    fundo: Color = Ondas.cores.surface,
) {
    val c = Ondas.cores
    val abrir by rememberUpdatedState(aoAbrir)
    val proxima by rememberUpdatedState(aoProxima)
    val anterior by rememberUpdatedState(aoAnterior)
    Row(
        modifier
            .fillMaxWidth()
            .background(fundo)
            .linha(c.neutro800, emCima = true)
            .height(Tamanho.miniPlayer)
            .pointerInput(Unit) {
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        when {
                            abs(dx) > 48.dp.toPx() && abs(dx) > abs(dy) -> if (dx < 0) proxima() else anterior()
                            dy < -32.dp.toPx() -> abrir()
                        }
                    },
                ) { _, d -> dx += d.x; dy += d.y }
            }
            .toque(c.neutro900, forma = RoundedCornerShape(0.dp), aoTocar = aoAbrir)
            .padding(end = Espaco.e4),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.fillMaxHeight().background(if (modo == ModoDoPlayer.Play) c.accent else c.neutro500).padding(horizontal = Espaco.e10),
            contentAlignment = Alignment.Center,
        ) { Texto(modo.texto, estilo = Ondas.tipo.mode, cor = c.onAccent) }
        Column(Modifier.weight(1f)) {
            Texto(buildAnnotatedString { append(titulo); cor(c.neutro500, " — $artista") }, umaLinha = true)
            Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e8), verticalAlignment = Alignment.CenterVertically) {
                Texto(posicao, Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.meta, cor = c.neutro500)
                Waveform(picos, tocado, buffer, descricaoDaOnda, Modifier.weight(1f))
                Texto(duracao, Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.meta, cor = c.neutro500)
            }
        }
        IconButton(
            when (modo) {
                ModoDoPlayer.Play -> Icones.PauseFill
                ModoDoPlayer.Pause -> Icones.PlayFill
                ModoDoPlayer.Buf -> Icones.CircleNotch
            },
            descricaoDoPlay,
            aoAlternar,
            contorno = true,
            girando = modo == ModoDoPlayer.Buf,
        )
    }
}

/** De onde vem o áudio e quanto dele já está no aparelho, em caracteres. `tocado + adiante <= 1`. */
@Composable
fun BufferPanel(
    rotuloDoBuffer: String,
    rotuloDaFonte: String,
    tocado: Float,
    adiante: Float,
    fonte: String,
    modifier: Modifier = Modifier,
    local: Boolean = false,
) {
    val c = Ondas.cores
    val total = 24
    val nTocado = (tocado.coerceIn(0f, 1f) * total).roundToInt()
    val nAdiante = (adiante.coerceIn(0f, 1f) * total).roundToInt().coerceAtMost(total - nTocado)
    Column(
        modifier.fillMaxWidth().border(1.dp, c.neutro800, RoundedCornerShape(Raio.sm)).padding(horizontal = Espaco.e12, vertical = Espaco.e10),
        verticalArrangement = Arrangement.spacedBy(Espaco.e6),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e10)) {
            Texto(rotuloDoBuffer, Modifier.widthIn(min = ch(8, Ondas.tipo.meta)), estilo = Ondas.tipo.meta, cor = c.label)
            Texto(
                buildAnnotatedString {
                    cor(c.accent, "█".repeat(nTocado))
                    cor(c.neutro500, "▒".repeat(nAdiante))
                    cor(c.neutro800, "░".repeat(total - nTocado - nAdiante))
                },
                Modifier.clearAndSetSemantics { },
                estilo = Ondas.tipo.meta,
                umaLinha = true,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e10)) {
            Texto(rotuloDaFonte, Modifier.widthIn(min = ch(8, Ondas.tipo.meta)), estilo = Ondas.tipo.meta, cor = c.label)
            Texto(fonte, estilo = Ondas.tipo.meta, cor = if (local) c.success else c.text, umaLinha = true)
        }
    }
}

/**
 * Verdadeiro dentro de um [FullPlayer] que não tem altura para o arranjo inteiro (tela pequena, tela
 * dividida, paisagem). Quem preenche a onda, os controles e o buffer lê isto para encolher junto.
 */
val LocalPlayerCompacto = staticCompositionLocalOf { false }

/** Abaixo disto (com a fonte em 100%) a capa em cima do título não cabe sem amassar o resto. */
private val ALTURA_DO_ARRANJO_INTEIRO = 500.dp

/** O que onda, controles e ações ocupam no arranjo compacto; o que sobra da altura vai para a capa. */
private val RESERVA_DO_COMPACTO = 250.dp

/**
 * O player em tela cheia, num quadro rotulado. Cabe numa tela sem rolar: quem cede espaço é a capa.
 * Sem altura para ela em cima do título, o arranjo vira o compacto ([LocalPlayerCompacto]): a capa
 * vai para o lado do título, e se nem assim couber o conteúdo rola em vez de se sobrepor.
 * Fecha por `[fechar]`, pelo gesto de voltar (de quem hospeda) e deslizando para baixo.
 */
@Composable
fun FullPlayer(
    rotulo: String,
    rotuloDoTitulo: String,
    titulo: String,
    artista: String,
    rotuloDeFechar: String,
    aoFechar: () -> Unit,
    capa: Painter?,
    onda: @Composable () -> Unit,
    controles: @Composable RowScope.() -> Unit,
    buffer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    fundo: Color = Ondas.cores.bg,
) {
    val c = Ondas.cores
    val fechar by rememberUpdatedState(aoFechar)
    Box(
        modifier
            .fillMaxSize()
            .background(fundo)
            .safeDrawingPadding()
            .padding(Espaco.e12)
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy > 96.dp.toPx()) fechar() }) { _, d -> dy += d }
            },
    ) {
        Moldura(
            rotulo,
            corDaBorda = c.neutro700,
            corDoRotulo = c.accent,
            modifier = Modifier.fillMaxSize(),
            recuoDoRotulo = 14.dp,
            sobreposto = {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .layout { m, k -> val p = m.measure(k); layout(p.width, 0) { p.place(-10.dp.roundToPx(), -24.dp.roundToPx()) } }
                        .sizeIn(minWidth = Tamanho.toque, minHeight = Tamanho.toque)
                        .toque(Color.Transparent, aoTocar = aoFechar)
                        .semantics { contentDescription = semColchetes(rotuloDeFechar) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.height(28.dp).background(c.bg, RoundedCornerShape(Raio.sm)).border(1.dp, c.neutro700, RoundedCornerShape(Raio.sm)).padding(horizontal = Espaco.e8),
                        contentAlignment = Alignment.Center,
                    ) { Texto(rotuloDeFechar, Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.meta, cor = c.neutro400) }
                }
            },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(start = Espaco.e12, end = Espaco.e12, top = 20.dp, bottom = Espaco.e12)) {
                val escalaDaFonte = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val compacto = maxHeight < ALTURA_DO_ARRANJO_INTEIRO * escalaDaFonte
                CompositionLocalProvider(LocalPlayerCompacto provides compacto) {
                    if (compacto) {
                        val rolagem = rememberScrollState()
                        val ladoDaCapa = (maxHeight - RESERVA_DO_COMPACTO * escalaDaFonte).coerceIn(56.dp, 112.dp)
                        Column(
                            // Só rola quando falta altura: parada, a rolagem deixa o deslizar-para-fechar passar.
                            Modifier.fillMaxSize().verticalScroll(rolagem, enabled = rolagem.maxValue > 0),
                            verticalArrangement = Arrangement.spacedBy(Espaco.e10),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e12), verticalAlignment = Alignment.CenterVertically) {
                                TrackCover(capa, Modifier.size(ladoDaCapa))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                                    SelectionContainer { Texto(titulo, Modifier.semantics { heading() }, estilo = Ondas.tipo.title, linhas = 2) }
                                    Texto(artista, cor = c.artist, linhas = 2)
                                }
                            }
                            onda()
                            Controls(conteudo = controles)
                            buffer()
                        }
                    } else {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Espaco.e12)) {
                            // O lado da capa é o menor entre a largura e a altura que sobrou: ela nunca passa da caixa.
                            BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TrackCover(capa, Modifier.size(min(maxWidth, maxHeight)))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                                SectionComment(rotuloDoTitulo, Modifier.clearAndSetSemantics { })
                                SelectionContainer { Texto(titulo, Modifier.semantics { heading() }, estilo = Ondas.tipo.title) }
                                Texto(artista, cor = c.artist, umaLinha = true)
                            }
                            onda()
                            Controls(conteudo = controles)
                            buffer()
                        }
                    }
                }
            }
        }
    }
}
