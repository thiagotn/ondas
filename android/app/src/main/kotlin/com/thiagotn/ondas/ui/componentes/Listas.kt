package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Opacidade
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho

private val FORMA = RoundedCornerShape(Raio.sm)

/** A capa pequena (40dp, na linha). Sem imagem, a marca mini sobre `surface`. Nunca recebe toque. */
@Composable
fun TrackArt(imagem: Painter?, modifier: Modifier = Modifier, tamanho: Dp = Tamanho.capa) {
    Box(modifier.size(tamanho).clip(FORMA).background(Ondas.cores.surface), contentAlignment = Alignment.Center) {
        if (imagem != null) {
            Image(imagem, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            WaveLogo(tamanho * 0.65f, mini = true)
        }
    }
}

/** A capa grande do player: quadrada, com borda. Sem imagem, a marca completa a 72% da largura. */
@Composable
fun TrackCover(imagem: Painter?, modifier: Modifier = Modifier) {
    val c = Ondas.cores
    BoxWithConstraints(
        modifier.aspectRatio(1f).clip(FORMA).background(c.surface).border(1.dp, c.neutro800, FORMA),
        contentAlignment = Alignment.Center,
    ) {
        if (imagem != null) {
            Image(imagem, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            WaveLogo(maxWidth * 0.72f, mini = false)
        }
    }
}

sealed interface DownloadDaLinha {
    /** Não oferece download (faixa fora de alcance, modo de seleção). */
    data object Nenhum : DownloadDaLinha
    data object Disponivel : DownloadDaLinha
    data class Baixando(val porcento: Int) : DownloadDaLinha
    data object Baixada : DownloadDaLinha
}

/** Os textos que o leitor de tela e os botões da linha usam; vêm dos recursos do app. */
data class RotulosDaLinha(
    val curtir: String,
    val descurtir: String,
    val baixar: String,
    val baixando: String,
    val baixada: String,
    val pro: String,
    val tocandoAgora: String,
)

/**
 * Uma faixa na lista. Toque toca; segurar entra no modo de seleção. O TalkBack lê a linha como uma
 * coisa só e oferece curtir e baixar como ações dela.
 */
@Composable
fun TrackRow(
    numero: Int,
    titulo: String,
    artista: String,
    genero: String,
    duracao: String,
    rotulos: RotulosDaLinha,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    capa: Painter? = null,
    atual: Boolean = false,
    selecionada: Boolean = false,
    curtida: Boolean = false,
    pro: Boolean = false,
    foraDeAlcance: Boolean = false,
    indisponivel: Boolean = false,
    download: DownloadDaLinha = DownloadDaLinha.Disponivel,
    aoSegurar: (() -> Unit)? = null,
    aoCurtir: (() -> Unit)? = null,
    aoBaixar: (() -> Unit)? = null,
) {
    val c = Ondas.cores
    val leitura = buildString {
        append(titulo).append(", ").append(artista)
        if (atual) append(", ").append(rotulos.tocandoAgora)
        if (pro) append(", ").append(rotulos.pro)
        when (download) {
            is DownloadDaLinha.Baixada -> append(", ").append(rotulos.baixada)
            is DownloadDaLinha.Baixando -> append(", ").append(rotulos.baixando).append(' ').append(download.porcento).append('%')
            else -> Unit
        }
    }
    val acoes = buildList {
        if (aoCurtir != null) add(CustomAccessibilityAction(if (curtida) rotulos.descurtir else rotulos.curtir) { aoCurtir(); true })
        if (aoBaixar != null && download == DownloadDaLinha.Disponivel) add(CustomAccessibilityAction(rotulos.baixar) { aoBaixar(); true })
    }
    Row(
        modifier
            .sangrar(Espaco.e8)
            .fillMaxWidth()
            .alpha(if (indisponivel) Opacidade.indisponivel else if (foraDeAlcance) Opacidade.foraDeAlcance else 1f)
            .heightIn(min = Tamanho.linha)
            .background(if (atual) c.accent900 else if (selecionada) c.neutro900 else Color.Transparent, FORMA)
            .toque(c.neutro900, habilitado = !indisponivel, aoSegurar = aoSegurar, aoTocar = aoTocar)
            .drawBehind { if (selecionada) drawRect(c.accent, Offset.Zero, Size(2.dp.toPx(), size.height)) }
            .clearAndSetSemantics {
                contentDescription = leitura
                role = Role.Button
                selected = selecionada
                if (!indisponivel) {
                    onClick { aoTocar(); true }
                    if (aoSegurar != null) onLongClick { aoSegurar(); true }
                    customActions = acoes
                }
            }
            .padding(start = Espaco.e8, top = Espaco.e4, bottom = Espaco.e4),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(
            if (selecionada) "[x]" else if (atual) "▶" else numero.toString().padStart(2, '0'),
            Modifier.width(ch(3)),
            estilo = Ondas.tipo.body.copy(textAlign = TextAlign.End),
            cor = if (selecionada) c.success else if (atual) c.accent else c.neutro600,
            umaLinha = true,
        )
        TrackArt(capa)
        Column(Modifier.weight(1f)) {
            Texto(titulo, cor = if (atual) c.accent300 else c.text, umaLinha = true)
            Texto(
                buildAnnotatedString { cor(c.artist, artista); if (genero.isNotEmpty()) append(" · $genero"); append(" · $duracao") },
                estilo = Ondas.tipo.meta,
                cor = c.neutro500,
                umaLinha = true,
            )
        }
        if (pro) Texto("[pro]", estilo = Ondas.tipo.meta, cor = c.warning)
        when (download) {
            is DownloadDaLinha.Baixada -> Texto("[off]", estilo = Ondas.tipo.meta, cor = c.success)
            is DownloadDaLinha.Baixando -> Texto("[${download.porcento.toString().padStart(3)}%]", estilo = Ondas.tipo.meta, cor = c.progress)
            else -> Unit
        }
        Row {
            if (aoCurtir != null) {
                IconButton(
                    if (curtida) Icones.HeartFill else Icones.Heart,
                    if (curtida) rotulos.descurtir else rotulos.curtir,
                    aoCurtir,
                    estado = if (curtida) EstadoDoIcone.Curtida else EstadoDoIcone.Repouso,
                )
            }
            when (download) {
                DownloadDaLinha.Nenhum -> Unit
                DownloadDaLinha.Disponivel -> if (aoBaixar != null) IconButton(Icones.DownloadSimple, rotulos.baixar, aoBaixar)
                is DownloadDaLinha.Baixando -> IconButton(Icones.CircleNotch, rotulos.baixando, { }, estado = EstadoDoIcone.Baixando)
                DownloadDaLinha.Baixada -> IconButton(Icones.CheckCircleFill, rotulos.baixada, { aoBaixar?.invoke() }, estado = EstadoDoIcone.Baixada)
            }
        }
    }
}

/** A lista de faixas: linhas coladas, sem divisória. Para listas longas, use as linhas num LazyColumn. */
@Composable
fun TrackList(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), content = conteudo)
}

/** O estado vazio (ou `carregando…`): sempre uma frase, à esquerda, sem ilustração. */
@Composable
fun EmptyLine(frase: String, modifier: Modifier = Modifier) {
    Texto(frase, modifier.padding(vertical = Espaco.e16), cor = Ondas.cores.neutro500)
}

/** Um item do índice de playlists. Para a ação de criar, ponha um [Link] dentro de [PlaylistIndexAction]. */
@Composable
fun PlaylistIndexItem(nome: String, contagem: String, aoTocar: () -> Unit, modifier: Modifier = Modifier, ultimo: Boolean = false) {
    val c = Ondas.cores
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.linhaCompacta)
            .toque(c.neutro900, aoTocar = aoTocar)
            .linha(c.neutro800, embaixo = !ultimo)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Espaco.e8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto("▸", Modifier.width(ch(2)).clearAndSetSemantics { }, cor = c.neutro500)
        Texto(nome, Modifier.weight(1f), umaLinha = true)
        Texto(contagem, cor = c.neutro500, umaLinha = true)
    }
}

@Composable
fun PlaylistIndexAction(modifier: Modifier = Modifier, conteudo: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = Tamanho.linhaCompacta).padding(start = Espaco.e6), verticalAlignment = Alignment.CenterVertically, content = conteudo)
}

/** Um quadro de linhas rótulo–valor. */
@Composable
fun Panel(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().border(1.dp, Ondas.cores.neutro800, FORMA), content = conteudo)
}

/** Uma linha do [Panel]. `acao` é um [Link] opcional à direita. */
@Composable
fun PanelRow(
    rotulo: String,
    valor: String,
    modifier: Modifier = Modifier,
    ultima: Boolean = false,
    acao: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = Ondas.cores
    Row(
        modifier.fillMaxWidth().heightIn(min = Tamanho.linhaCompacta).linha(c.neutro800, embaixo = !ultima).padding(horizontal = Espaco.e12),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.widthIn(min = ch(9)), cor = c.label, umaLinha = true)
        Texto(valor, Modifier.weight(1f).padding(vertical = Espaco.e6), cor = c.neutro300)
        acao?.invoke(this)
    }
}

/** Liga/desliga em texto: `[x]` ou `[ ]`, e a linha inteira é o alvo. Não há Switch no ondas. */
@Composable
fun PanelToggle(
    rotulo: String,
    descricao: String,
    ligado: Boolean,
    aoMudar: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    ultima: Boolean = false,
) {
    val c = Ondas.cores
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.linhaCompacta)
            .toque(c.neutro900, forma = RoundedCornerShape(0.dp), papel = Role.Switch) { aoMudar(!ligado) }
            .linha(c.neutro800, embaixo = !ultima)
            .semantics(mergeDescendants = true) { toggleableState = if (ligado) ToggleableState.On else ToggleableState.Off }
            .padding(horizontal = Espaco.e12),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.widthIn(min = ch(9)), cor = c.label, umaLinha = true)
        Texto(
            buildAnnotatedString { cor(if (ligado) c.success else c.neutro500, if (ligado) "[x]" else "[ ]") },
            Modifier.clearAndSetSemantics { },
        )
        Texto(descricao, Modifier.weight(1f).padding(vertical = Espaco.e6), cor = c.neutro300)
    }
}

/** O título de uma seção dentro de uma sheet: um comentário `# …`. */
@Composable
fun SectionComment(texto: String, modifier: Modifier = Modifier) {
    Texto(texto, modifier, estilo = Ondas.tipo.meta, cor = Ondas.cores.neutro500)
}
