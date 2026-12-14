package com.thiagotn.ondas.ui.vitrine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.componentes.AcaoDoTopo
import com.thiagotn.ondas.ui.componentes.BottomNav
import com.thiagotn.ondas.ui.componentes.BufferPanel
import com.thiagotn.ondas.ui.componentes.Button
import com.thiagotn.ondas.ui.componentes.ControlButton
import com.thiagotn.ondas.ui.componentes.Destino
import com.thiagotn.ondas.ui.componentes.DownloadDaLinha
import com.thiagotn.ondas.ui.componentes.FieldError
import com.thiagotn.ondas.ui.componentes.FullPlayer
import com.thiagotn.ondas.ui.componentes.GenreChips
import com.thiagotn.ondas.ui.componentes.GuestNotice
import com.thiagotn.ondas.ui.componentes.Icones
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.Lockup
import com.thiagotn.ondas.ui.componentes.MiniPlayer
import com.thiagotn.ondas.ui.componentes.ModoDoPlayer
import com.thiagotn.ondas.ui.componentes.RotulosDaLinha
import com.thiagotn.ondas.ui.componentes.TabScaffold
import com.thiagotn.ondas.ui.componentes.TextField
import com.thiagotn.ondas.ui.componentes.Toast
import com.thiagotn.ondas.ui.componentes.TopBar
import com.thiagotn.ondas.ui.componentes.TrackList
import com.thiagotn.ondas.ui.componentes.TrackRow
import com.thiagotn.ondas.ui.componentes.VarianteDoBotao
import com.thiagotn.ondas.ui.componentes.Wallpaper
import com.thiagotn.ondas.ui.componentes.WaveTimes
import com.thiagotn.ondas.ui.componentes.Waveform
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Os dados de exemplo dos previews do design system. Só a vitrine usa: texto fixo, em pt-BR.

internal const val TAGLINE = "a grande onda · streaming independente"

internal val ROTULOS = RotulosDaLinha("curtir", "descurtir", "baixar", "baixando", "baixada", "pro", "tocando agora")

private val FAIXAS = listOf(
    listOf("maré baixa", "coletivo sal", "ambient", "4:12"),
    listOf("ressaca", "ana luz", "techno", "6:03"),
    listOf("farol apagado", "os náufragos", "rock", "3:27"),
    listOf("sal grosso", "dj cabo frio", "house", "5:48"),
    listOf("terral", "ana luz", "lo-fi", "2:59"),
)

/** Os mesmos picos determinísticos do preview do design system. */
internal val PICOS: FloatArray by lazy {
    var semente = 7L
    FloatArray(200) { i ->
        semente = (semente * 1103515245L + 12345L) and 0x7fffffffL
        val sorte = semente.toFloat() / 0x7fffffff
        val envelope = 0.35f + 0.65f * abs(sin(i / 9f) * cos(i / 23f))
        (envelope * (0.5f + sorte * 0.5f)).coerceAtLeast(0.08f)
    }
}

internal val DESTINOS = listOf(
    Destino(Icones.Flame, Icones.FlameFill, "~/em-alta"),
    Destino(Icones.MagnifyingGlass, Icones.MagnifyingGlassFill, "~/buscar"),
    Destino(Icones.Disc, Icones.DiscFill, "~/biblioteca"),
)

@Composable
internal fun LinhaDeAmostra(
    i: Int,
    atual: Boolean = false,
    selecionada: Boolean = false,
    curtida: Boolean = false,
    pro: Boolean = false,
    fora: Boolean = false,
    indisponivel: Boolean = false,
    download: DownloadDaLinha = DownloadDaLinha.Disponivel,
    aoTocar: () -> Unit = {},
) {
    val (t, a, g, d) = FAIXAS[i % FAIXAS.size]
    TrackRow(
        numero = i + 1, titulo = t, artista = a, genero = g, duracao = d, rotulos = ROTULOS, aoTocar = aoTocar,
        atual = atual, selecionada = selecionada, curtida = curtida, pro = pro, foraDeAlcance = fora,
        indisponivel = indisponivel, download = download, aoSegurar = {}, aoCurtir = {}, aoBaixar = {},
    )
}

@Composable
internal fun TopBarDeAmostra(titulo: String = "ondas — ~/em-alta", aoTema: () -> Unit = {}) {
    TopBar(
        titulo, "sobre", {},
        listOf(AcaoDoTopo(Icones.Palette, "temas", aoTema), AcaoDoTopo(Icones.User, "conta") {}),
    )
}

@Composable
internal fun MiniDeAmostra(modo: ModoDoPlayer, aoAlternar: () -> Unit = {}, aoAbrir: () -> Unit = {}) {
    MiniPlayer(
        titulo = "ressaca", artista = "ana luz", modo = modo, posicao = "1:24", duracao = "6:03",
        picos = PICOS, tocado = 0.38f, buffer = 0.62f,
        descricaoDoPlay = if (modo == ModoDoPlayer.Play) "pausar" else "tocar", descricaoDaOnda = "posição da faixa",
        aoAlternar = aoAlternar, aoAbrir = aoAbrir, aoProxima = {}, aoAnterior = {},
    )
}

/** A casca do app montada: a referência de composição de toda tela de aba. */
@Composable
internal fun HomeDeAmostra() {
    var aba by remember { mutableIntStateOf(0) }
    var genero by remember { mutableIntStateOf(1) }
    var modo by remember { mutableStateOf(ModoDoPlayer.Play) }
    Column(Modifier.fillMaxSize().background(Ondas.cores.bg)) {
        TopBarDeAmostra()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Espaco.e16, end = Espaco.e16, top = Espaco.e16, bottom = Espaco.e24),
            verticalArrangement = Arrangement.spacedBy(Espaco.e14),
        ) {
            TabScaffold("visitante", "~/em-alta", "# o que está tocando agora, por gênero")
            GenreChips("--genero=", listOf("todos", "techno", "ambient", "lo-fi", "house", "jazz", "rock"), genero, { genero = it })
            TrackList {
                LinhaDeAmostra(0, curtida = true, download = DownloadDaLinha.Baixada)
                LinhaDeAmostra(1, atual = true)
                LinhaDeAmostra(2, pro = true, fora = true, download = DownloadDaLinha.Nenhum)
                LinhaDeAmostra(3, download = DownloadDaLinha.Baixando(42))
            }
        }
        Toast("rede de volta — retomando")
        MiniDeAmostra(modo, aoAlternar = { modo = if (modo == ModoDoPlayer.Play) ModoDoPlayer.Pause else ModoDoPlayer.Play })
        BottomNav(DESTINOS, aba, { aba = it })
    }
}

@Composable
internal fun LoginDeAmostra() {
    var login by remember { mutableStateOf("thiago") }
    var senha by remember { mutableStateOf("12345678") }
    Column(
        Modifier.fillMaxSize().background(Ondas.cores.bg).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Lockup(TAGLINE)
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            TextField("login:", login, { login = it })
            TextField("password:", senha, { senha = it }, senha = true)
        }
        FieldError("error: login ou senha incorretos")
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            Button("[entrar]", {}, bloco = true)
            Button("continuar como visitante — só faixas grátis", {}, variante = VarianteDoBotao.Secundario, bloco = true)
        }
        Link("[pedir uma conta]", {}, Modifier.padding(start = Espaco.e6))
    }
}

@Composable
internal fun PlayerCheioDeAmostra(aoFechar: () -> Unit) {
    var tocado by remember { mutableStateOf(0.38f) }
    var tocando by remember { mutableStateOf(true) }
    var curtida by remember { mutableStateOf(true) }
    FullPlayer(
        rotulo = "agora-tocando", rotuloDoTitulo = "titulo", titulo = "ressaca", artista = "ana luz",
        rotuloDeFechar = "[fechar]", aoFechar = aoFechar, capa = null,
        onda = {
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                Waveform(PICOS, tocado, 0.62f, "posição da faixa", altura = 72.dp, eco = true, duracaoSeg = 363, aoBuscar = { tocado = it })
                WaveTimes(com.thiagotn.ondas.ui.componentes.formatarTempo((tocado * 363).toInt()), "6:03")
            }
        },
        controles = {
            ControlButton(Icones.SkipBackFill, "anterior", {})
            ControlButton(if (tocando) Icones.PauseFill else Icones.PlayFill, if (tocando) "pausar" else "tocar", { tocando = !tocando }, ligado = tocando)
            ControlButton(Icones.SkipForwardFill, "próxima", {})
            ControlButton(if (curtida) Icones.HeartFill else Icones.Heart, if (curtida) "curtida" else "curtir", { curtida = !curtida }, ligado = curtida)
            ControlButton(Icones.DownloadSimple, "baixar", {})
            ControlButton(Icones.ShareNetwork, "enviar", {})
        },
        buffer = { BufferPanel("buffer", "fonte", tocado, 0.25f, "stream · 42s em buffer à frente") },
    )
}

/** O fundo com wallpaper: aqui o degradê de reserva (as ANSI do tema), no lugar de uma capa. */
@Composable
internal fun WallpaperDeAmostra() {
    val c = Ondas.cores
    Wallpaper(
        imagem = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c.ansi[4], c.ansi[5], c.ansi[1], c.ansi[3])))) },
        opacidadeDoFundo = 0.8f,
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar("ondas — ~/em-alta", "sobre", {}, emptyList(), fundo = c.surface.copy(alpha = 0.8f))
            Column(Modifier.weight(1f).padding(Espaco.e16), verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
                TabScaffold("thiago", "~/em-alta", "# o que está tocando agora")
                TrackList {
                    LinhaDeAmostra(0)
                    LinhaDeAmostra(1, atual = true)
                    LinhaDeAmostra(2)
                }
            }
            BottomNav(DESTINOS, 0, {}, fundo = c.surface.copy(alpha = 0.8f))
        }
    }
}

@Composable
internal fun AvisoDeVisitante() {
    GuestNotice("aviso:", "sessão de visitante — faixas [pro] e downloads exigem login.", "[entrar]", {})
}

@Composable
internal fun Lado(conteudo: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espaco.e6)) { conteudo() }
}
