package com.thiagotn.ondas.ui.componentes

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Tamanho

private val RETO = RoundedCornerShape(0.dp)

/** Uma ação à direita da TopBar. No máximo duas. */
data class AcaoDoTopo(val icone: ImageVector, val descricao: String, val aoTocar: () -> Unit)

/** A barra do topo: a marca, o título da janela (`ondas — ~/aba`) e as ações globais. */
@Composable
fun TopBar(
    titulo: String,
    descricaoDaMarca: String,
    aoTocarNaMarca: () -> Unit,
    acoes: List<AcaoDoTopo>,
    modifier: Modifier = Modifier,
    fundo: Color = Ondas.cores.surface,
) {
    val c = Ondas.cores
    Column(modifier.fillMaxWidth().background(fundo)) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        Row(Modifier.height(Tamanho.topBar).linha(c.neutro800, embaixo = true)) {
            Box(
                Modifier
                    .size(Tamanho.topBar)
                    .toque(c.neutro900, forma = RETO, aoTocar = aoTocarNaMarca)
                    .linha(c.neutro800, direita = true)
                    .semantics { contentDescription = descricaoDaMarca },
                contentAlignment = Alignment.Center,
            ) { WaveLogo(26.dp) }
            Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = Espaco.e12), contentAlignment = Alignment.CenterStart) {
                Texto(titulo, Modifier.semantics { heading() }, estilo = Ondas.tipo.meta, cor = c.neutro500, umaLinha = true)
            }
            acoes.take(2).forEach { a ->
                Box(
                    Modifier
                        .size(Tamanho.topBar)
                        .toque(c.neutro900, forma = RETO, aoTocar = a.aoTocar)
                        .linha(c.neutro800, esquerda = true)
                        .semantics { contentDescription = a.descricao },
                    contentAlignment = Alignment.Center,
                ) { Icone(a.icone, c.neutro400) }
            }
        }
    }
}

/** Um destino da BottomNav: o ícone regular, o preenchido (ativa) e o caminho. */
data class Destino(val icone: ImageVector, val iconeAtivo: ImageVector, val rotulo: String)

/** As três abas, no pé da tela. Três destinos; não acrescente um quarto. */
@Composable
fun BottomNav(
    destinos: List<Destino>,
    ativo: Int,
    aoEscolher: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fundo: Color = Ondas.cores.surface,
) {
    val c = Ondas.cores
    Column(modifier.fillMaxWidth().background(fundo)) {
        Row(Modifier.height(Tamanho.bottomNav).linha(c.neutro800, emCima = true)) {
            destinos.forEachIndexed { i, d ->
                val ativa = i == ativo
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (ativa) c.bg else Color.Transparent)
                        .toque(c.neutro900, forma = RETO, papel = Role.Tab) { aoEscolher(i) }
                        .linha(if (ativa) c.accent else Color.Transparent, emCima = true, espessura = 2.dp)
                        .semantics(mergeDescendants = true) { selected = ativa },
                    verticalArrangement = Arrangement.spacedBy(Espaco.e2, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icone(if (ativa) d.iconeAtivo else d.icone, if (ativa) c.accent else c.neutro500, tamanho = Tamanho.iconeGrande)
                    Texto(d.rotulo, estilo = Ondas.tipo.meta, cor = if (ativa) c.text else c.neutro500, umaLinha = true)
                }
            }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

/** A linha de prompt: `quem@ondas ~/caminho ❯ comando █`. Só leitura no Android. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Prompt(quem: String, caminho: String, modifier: Modifier = Modifier, comando: String? = null) {
    val c = Ondas.cores
    val estilo = Ondas.tipo.prompt
    val aceso = if (Ondas.movimento) {
        val t = rememberInfiniteTransition(label = "cursor")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "cursor")
        v < 0.5f
    } else {
        true
    }
    FlowRow(
        modifier.semantics(mergeDescendants = true) { contentDescription = listOfNotNull(quem, caminho, comando).joinToString(", ") },
        horizontalArrangement = Arrangement.spacedBy(Espaco.e8),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Texto("$quem@ondas", Modifier.clearAndSetSemantics { }, estilo = estilo, cor = c.success)
        Texto(caminho, Modifier.clearAndSetSemantics { }, estilo = estilo, cor = c.label)
        Texto("❯", Modifier.clearAndSetSemantics { }, estilo = estilo, cor = c.accent)
        if (comando != null) Texto(comando, Modifier.clearAndSetSemantics { }, estilo = estilo)
        Box(Modifier.width(ch(1, estilo)).height(16.dp).background(if (aceso) c.accent else Color.Transparent))
    }
}

/** O cabeçalho comum de toda aba: prompt, comentário `# …` e, se houver, um aviso. */
@Composable
fun TabScaffold(
    quem: String,
    caminho: String,
    comentario: String,
    modifier: Modifier = Modifier,
    comando: String? = null,
    aviso: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
        Prompt(quem, caminho, comando = comando)
        Texto(comentario, cor = Ondas.cores.neutro500)
        aviso?.invoke()
    }
}

/** Os segmentos da biblioteca: uma fileira rolável de rótulos, um ativo. */
@Composable
fun Segments(segmentos: List<String>, ativo: Int, aoEscolher: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.sangrar(Espaco.e8).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segmentos.forEachIndexed { i, s -> Opcao(s, i == ativo, { aoEscolher(i) }, recuo = Espaco.e8) }
    }
}
