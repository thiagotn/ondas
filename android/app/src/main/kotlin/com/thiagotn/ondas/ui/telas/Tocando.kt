package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import com.thiagotn.ondas.ui.componentes.IconButton
import com.thiagotn.ondas.ui.componentes.EstadoDoIcone
import com.thiagotn.ondas.R
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.decodificarPicos
import com.thiagotn.ondas.dominio.fmtTempo
import com.thiagotn.ondas.offline.EstadoOffline
import com.thiagotn.ondas.player.Aviso
import com.thiagotn.ondas.player.EstadoDoPlayer
import com.thiagotn.ondas.ui.componentes.BufferPanel
import com.thiagotn.ondas.ui.componentes.ControlButton
import com.thiagotn.ondas.ui.componentes.FullPlayer
import com.thiagotn.ondas.ui.componentes.LocalPlayerCompacto
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.tema.Ondas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.thiagotn.ondas.ui.componentes.Icones
import com.thiagotn.ondas.ui.componentes.MiniPlayer
import com.thiagotn.ondas.ui.componentes.ModoDoPlayer
import com.thiagotn.ondas.ui.componentes.WaveTimes
import com.thiagotn.ondas.ui.componentes.Waveform
import com.thiagotn.ondas.ui.tema.Espaco

/** O que a pessoa faz com o player, da barra mini ou do player cheio. */
class AcoesDoPlayer(
    val alternar: () -> Unit,
    val proxima: () -> Unit,
    val anterior: () -> Unit,
    val buscar: (Float) -> Unit,
    val alternarAleatorio: () -> Unit,
    val alternarRepetir: () -> Unit,
    val curtir: (Faixa) -> Unit = {},
    val baixar: (Faixa) -> Unit = {},
    val compartilhar: (Faixa) -> Unit = {},
)

/** Os picos da faixa (acervo) ou `null`: sem eles a onda sai lisa, como nas faixas do Audius. */
@Composable
private fun picosDe(faixa: Faixa): FloatArray? =
    remember(faixa.id, faixa.picos) { decodificarPicos(faixa.picos)?.map { it.toFloat() }?.toFloatArray() }

private val EstadoDoPlayer.fracao: Float get() = if (dur > 0) (t / dur).toFloat().coerceIn(0f, 1f) else 0f

private val EstadoDoPlayer.modo: ModoDoPlayer
    get() = when {
        esperando -> ModoDoPlayer.Buf
        tocando -> ModoDoPlayer.Play
        else -> ModoDoPlayer.Pause
    }

@Composable
fun textoDoAviso(aviso: Aviso): String = stringResource(
    when (aviso) {
        Aviso.StreamIndisponivel -> R.string.toast_streamIndisponivel
        Aviso.SemRede -> R.string.toast_semRede
        Aviso.PlayerDesistiu -> R.string.toast_playerDesistiu
        Aviso.NadaParaTocar -> R.string.toast_nadaParaTocar
        Aviso.Retomando -> R.string.toast_retomando
        Aviso.Continuando -> R.string.toast_continuando
    },
)

/** A barra do que está tocando, acima da navegação. Deslizar troca de faixa; tocar abre o player cheio. */
@Composable
fun BarraDoPlayer(estado: EstadoDoPlayer, acoes: AcoesDoPlayer, aoAbrir: () -> Unit) {
    val faixa = estado.faixa ?: return
    val parado = estado.modo == ModoDoPlayer.Pause
    MiniPlayer(
        titulo = faixa.titulo, artista = faixa.artista, modo = estado.modo,
        posicao = fmtTempo(estado.t), duracao = fmtTempo(estado.dur),
        picos = picosDe(faixa), tocado = estado.fracao, buffer = estado.buf.toFloat(),
        descricaoDoPlay = stringResource(if (parado) R.string.controle_tocar else R.string.controle_pausar),
        descricaoDaOnda = stringResource(R.string.player_posicao),
        aoAlternar = acoes.alternar, aoAbrir = aoAbrir, aoProxima = acoes.proxima, aoAnterior = acoes.anterior,
    )
}

/** O player em tela cheia: capa, onda com arrasto, controles e o painel do buffer. */
@Composable
fun PlayerCheio(estado: EstadoDoPlayer, acoes: AcoesDoPlayer, offline: EstadoOffline = EstadoOffline(), curtida: Boolean = false, aoFechar: () -> Unit) {
    val faixa = estado.faixa ?: return
    val baixada = faixa.id in offline.baixadas
    val baixando = offline.baixando[faixa.id]
    val parado = estado.modo == ModoDoPlayer.Pause
    val adiante = (estado.buf * estado.dur - estado.t).coerceAtLeast(0.0)
    FullPlayer(
        rotulo = stringResource(R.string.player_agoraTocando), rotuloDoTitulo = stringResource(R.string.player_titulo),
        titulo = faixa.titulo, artista = faixa.artista,
        rotuloDeFechar = stringResource(R.string.controle_fechar), aoFechar = aoFechar, capa = capa(faixa.capa),
        onda = {
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                Waveform(
                    picosDe(faixa), estado.fracao, estado.buf.toFloat(), stringResource(R.string.player_posicao),
                    altura = if (LocalPlayerCompacto.current) 48.dp else 72.dp, eco = !LocalPlayerCompacto.current, duracaoSeg = estado.dur.toInt(), aoBuscar = acoes.buscar,
                )
                WaveTimes(fmtTempo(estado.t), fmtTempo(estado.dur))
            }
        },
        controles = {
            ControlButton(Icones.SkipBackFill, stringResource(R.string.controle_anterior), acoes.anterior)
            ControlButton(
                if (parado) Icones.PlayFill else Icones.PauseFill,
                stringResource(if (parado) R.string.controle_tocar else R.string.controle_pausar),
                acoes.alternar, ligado = !parado,
            )
            ControlButton(Icones.SkipForwardFill, stringResource(R.string.controle_proxima), acoes.proxima)
            ControlButton(Icones.Shuffle, stringResource(R.string.atalho_aleatorio), acoes.alternarAleatorio, ligado = estado.aleatorio)
            ControlButton(Icones.Repeat, stringResource(R.string.atalho_repetir), acoes.alternarRepetir, ligado = estado.repetir)
        },
        buffer = {
            val compacto = LocalPlayerCompacto.current
            val fonte = when {
                baixada -> stringResource(R.string.buffer_local)
                baixando != null -> stringResource(R.string.buffer_baixando, (baixando * 100).toInt().toString())
                else -> stringResource(if (faixa.origem == Origem.Acervo || faixa.stream.isNotEmpty()) R.string.buffer_stream else R.string.buffer_previa, "${adiante.toInt()}s")
            }
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e8)) {
            // No arranjo compacto o painel some: a onda já mostra o que está em buffer, e a fonte vai ao lado das ações.
            if (!compacto) {
                BufferPanel(
                    stringResource(R.string.conta_buffer), stringResource(R.string.player_fonte),
                    estado.fracao, (estado.buf.toFloat() - estado.fracao).coerceAtLeast(0f), fonte, local = baixada,
                )
            }
            // O que se faz com a faixa que toca, sem voltar à lista.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espaco.e8), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    if (curtida) Icones.HeartFill else Icones.Heart, stringResource(if (curtida) R.string.acao_descurtir else R.string.acao_curtir),
                    { acoes.curtir(faixa) }, estado = if (curtida) EstadoDoIcone.Curtida else EstadoDoIcone.Repouso,
                )
                when {
                    baixada -> IconButton(Icones.CheckCircleFill, stringResource(R.string.acao_removerDoAparelho), { acoes.baixar(faixa) }, estado = EstadoDoIcone.Baixada)
                    baixando != null -> IconButton(Icones.CircleNotch, stringResource(R.string.acao_baixar), { }, estado = EstadoDoIcone.Baixando)
                    else -> IconButton(Icones.DownloadSimple, stringResource(R.string.acao_baixar), { acoes.baixar(faixa) })
                }
                IconButton(Icones.ShareNetwork, stringResource(R.string.atalho_compartilhar), { acoes.compartilhar(faixa) })
                if (compacto) {
                    Texto(
                        fonte, Modifier.weight(1f), estilo = Ondas.tipo.meta.copy(textAlign = TextAlign.End),
                        cor = if (baixada) Ondas.cores.success else Ondas.cores.neutro400, linhas = 2,
                    )
                }
            }
            }
        },
    )
}
