package com.thiagotn.ondas.ui.vitrine

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.ui.componentes.AboutSheet
import com.thiagotn.ondas.ui.componentes.AccountSheet
import com.thiagotn.ondas.ui.componentes.BottomNav
import com.thiagotn.ondas.ui.componentes.BottomSheet
import com.thiagotn.ondas.ui.componentes.BufferPanel
import com.thiagotn.ondas.ui.componentes.Button
import com.thiagotn.ondas.ui.componentes.ControlButton
import com.thiagotn.ondas.ui.componentes.Controls
import com.thiagotn.ondas.ui.componentes.Desastre
import com.thiagotn.ondas.ui.componentes.DownloadDaLinha
import com.thiagotn.ondas.ui.componentes.EmptyLine
import com.thiagotn.ondas.ui.componentes.EntryField
import com.thiagotn.ondas.ui.componentes.EstadoDoEnvio
import com.thiagotn.ondas.ui.componentes.EstadoDoIcone
import com.thiagotn.ondas.ui.componentes.Gate
import com.thiagotn.ondas.ui.componentes.GenreChips
import com.thiagotn.ondas.ui.componentes.GesturesSheet
import com.thiagotn.ondas.ui.componentes.IconButton
import com.thiagotn.ondas.ui.componentes.Icones
import com.thiagotn.ondas.ui.componentes.LangPicker
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.LinkNotice
import com.thiagotn.ondas.ui.componentes.Lockup
import com.thiagotn.ondas.ui.componentes.ModoDoPlayer
import com.thiagotn.ondas.ui.componentes.OpcaoDeIdioma
import com.thiagotn.ondas.ui.componentes.OpcaoDePlaylist
import com.thiagotn.ondas.ui.componentes.OptionSetting
import com.thiagotn.ondas.ui.componentes.Panel
import com.thiagotn.ondas.ui.componentes.PanelRow
import com.thiagotn.ondas.ui.componentes.PanelToggle
import com.thiagotn.ondas.ui.componentes.PlaylistIndexAction
import com.thiagotn.ondas.ui.componentes.PlaylistIndexItem
import com.thiagotn.ondas.ui.componentes.PlaylistPicker
import com.thiagotn.ondas.ui.componentes.SearchBox
import com.thiagotn.ondas.ui.componentes.SectionComment
import com.thiagotn.ondas.ui.componentes.Segments
import com.thiagotn.ondas.ui.componentes.SelectionBar
import com.thiagotn.ondas.ui.componentes.Slider
import com.thiagotn.ondas.ui.componentes.Splash
import com.thiagotn.ondas.ui.componentes.StatusLine
import com.thiagotn.ondas.ui.componentes.TabScaffold
import com.thiagotn.ondas.ui.componentes.TextField
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.ThemePicker
import com.thiagotn.ondas.ui.componentes.Toast
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.componentes.TrackArt
import com.thiagotn.ondas.ui.componentes.TrackCover
import com.thiagotn.ondas.ui.componentes.TrackList
import com.thiagotn.ondas.ui.componentes.UploadPanel
import com.thiagotn.ondas.ui.componentes.UploadRow
import com.thiagotn.ondas.ui.componentes.VarianteDoBotao
import com.thiagotn.ondas.ui.componentes.WaveLogo
import com.thiagotn.ondas.ui.componentes.WaveTimes
import com.thiagotn.ondas.ui.componentes.Waveform
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.TEMAS
import com.thiagotn.ondas.ui.tema.TEMA_PADRAO

/** Como a mostra ocupa a tela: no fluxo da lista, ou por cima de tudo (sheets e telas inteiras). */
enum class Forma { Bloco, Sheet, Tela }

/** Um componente do design system na vitrine. `nome` e `grupo` são os do artefato "ondas Android". */
class Mostra(val nome: String, val grupo: String, val forma: Forma = Forma.Bloco, val conteudo: @Composable (fechar: () -> Unit) -> Unit)

/** O tema da vitrine e como trocá-lo: o ThemePicker da vitrine troca o tema de verdade. */
val LocalTemaDaVitrine = compositionLocalOf<Pair<String, (String) -> Unit>> { TEMA_PADRAO to {} }

@OptIn(ExperimentalLayoutApi::class)
val MOSTRAS: List<Mostra> = listOf(
    Mostra("HomeScreen", "Telas", Forma.Tela) { HomeDeAmostra() },
    Mostra("LoginScreen", "Telas", Forma.Tela) { LoginDeAmostra() },

    Mostra("BottomNav", "Navegação") {
        var aba by remember { mutableIntStateOf(0) }
        BottomNav(DESTINOS, aba, { aba = it })
    },
    Mostra("TopBar", "Navegação") { TopBarDeAmostra() },
    Mostra("TabScaffold", "Navegação") {
        TabScaffold("thiago", "~/biblioteca", "# 12 faixas · 3 baixadas", comando = "ls curtidas") { AvisoDeVisitante() }
    },
    Mostra("Segments", "Navegação") {
        var s by remember { mutableIntStateOf(0) }
        Segments(listOf("curtidas", "playlists", "historico", "acervo", "compartilhadas", "offline"), s, { s = it })
    },

    Mostra("Button", "Ações") {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espaco.e6)) {
                Button("[entrar]", {})
                Button("[agora não]", {}, variante = VarianteDoBotao.Secundario)
                Button("[salvar]", {}, habilitado = false)
            }
            FlowRow(Modifier.padding(start = Espaco.e6), horizontalArrangement = Arrangement.spacedBy(Espaco.e16)) {
                Link("[adicionar ao acervo]", {})
                Link("[ignorar]", {}, tom = TomDoLink.Quieto)
                Link("[+ playlist]", {}, tom = TomDoLink.Forte)
                Link("[apagar]", {}, tom = TomDoLink.Perigo)
            }
            Button("[entrar]", {}, bloco = true)
        }
    },
    Mostra("IconButton", "Ações") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            IconButton(Icones.Heart, "curtir", {})
            IconButton(Icones.HeartFill, "curtida", {}, estado = EstadoDoIcone.Curtida)
            IconButton(Icones.DownloadSimple, "baixar", {})
            IconButton(Icones.CircleNotch, "baixando", {}, estado = EstadoDoIcone.Baixando)
            IconButton(Icones.CheckCircleFill, "baixada", {}, estado = EstadoDoIcone.Baixada)
            IconButton(Icones.ShareNetwork, "compartilhar", {})
            IconButton(Icones.PlayFill, "tocar", {}, contorno = true)
        }
    },
    Mostra("ControlButton", "Ações") {
        Controls {
            ControlButton(Icones.SkipBackFill, "anterior", {})
            ControlButton(Icones.PauseFill, "pausar", {}, ligado = true)
            ControlButton(Icones.SkipForwardFill, "próxima", {})
            ControlButton(Icones.Heart, "curtir", {})
            ControlButton(Icones.DownloadSimple, "baixar", {})
            ControlButton(Icones.ShareNetwork, "enviar", {})
        }
    },
    Mostra("GenreChips", "Ações") {
        var g by remember { mutableIntStateOf(1) }
        GenreChips("--genero=", listOf("todos", "techno", "ambient", "lo-fi", "house", "jazz", "rock"), g, { g = it })
    },
    Mostra("SelectionBar", "Ações") {
        Column {
            TrackList {
                LinhaDeAmostra(0, selecionada = true, download = DownloadDaLinha.Nenhum)
                LinhaDeAmostra(1, download = DownloadDaLinha.Nenhum)
                LinhaDeAmostra(2, selecionada = true, download = DownloadDaLinha.Nenhum)
            }
            SelectionBar("2 marcadas") {
                Link("[+ playlist]", {}, tom = TomDoLink.Forte)
                Link("[limpar]", {}, tom = TomDoLink.Quieto)
            }
        }
    },

    Mostra("SearchBox", "Entrada") {
        var a by remember { mutableStateOf("maré") }
        var b by remember { mutableStateOf("") }
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            SearchBox(a, { a = it }, "buscar faixa ou artista", contagem = 3)
            SearchBox(b, { b = it }, "buscar faixa ou artista")
        }
    },
    Mostra("TextField", "Entrada") {
        var login by remember { mutableStateOf("thiago") }
        var senha by remember { mutableStateOf("123456") }
        var nome by remember { mutableStateOf("") }
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
                TextField("login:", login, { login = it })
                TextField("password:", senha, { senha = it }, senha = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e16), verticalAlignment = Alignment.CenterVertically) {
                EntryField(nome, { nome = it }, "nome novo", Modifier.weight(1f))
                Link("[salvar]", {}, tom = TomDoLink.Forte)
                Link("[cancelar]", {}, tom = TomDoLink.Quieto)
            }
        }
    },
    Mostra("Slider", "Entrada") {
        var o by remember { mutableFloatStateOf(0.8f) }
        Column {
            Slider("--opacidade", o, { o = it }, "${(o * 100).toInt()}%")
            Slider("--desfoque", 0.3f, {}, "12", ligado = false)
        }
    },

    Mostra("TrackRow", "Listas") {
        TrackList {
            LinhaDeAmostra(0)
            LinhaDeAmostra(1, atual = true, curtida = true)
            LinhaDeAmostra(2, pro = true, fora = true, download = DownloadDaLinha.Nenhum)
            LinhaDeAmostra(3, download = DownloadDaLinha.Baixando(42))
            LinhaDeAmostra(4, curtida = true, download = DownloadDaLinha.Baixada)
            LinhaDeAmostra(0, indisponivel = true, download = DownloadDaLinha.Nenhum)
        }
    },
    Mostra("TrackList", "Listas") {
        Column {
            TrackList {
                LinhaDeAmostra(0)
                LinhaDeAmostra(1)
                LinhaDeAmostra(2)
            }
            EmptyLine("vazio — o que você ouvir aparece aqui.")
            EmptyLine("grep: nenhum resultado para \"marée\"")
        }
    },
    Mostra("TrackArt", "Listas") {
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e16), verticalAlignment = Alignment.Bottom) {
            TrackArt(null)
            TrackCover(null, Modifier.width(200.dp))
        }
    },
    Mostra("PlaylistIndex", "Listas") {
        Column {
            PlaylistIndexItem("madrugada", "12 faixas", {})
            PlaylistIndexItem("para correr", "31 faixas", {})
            PlaylistIndexItem("só ambient", "1 faixa", {})
            PlaylistIndexAction { Link("[nova playlist…]", {}) }
        }
    },
    Mostra("Panel", "Listas") {
        var buffer by remember { mutableStateOf(true) }
        var catalogo by remember { mutableStateOf(false) }
        Panel {
            PanelRow("conta", "thiago") { Link("[renomear]", {}, tom = TomDoLink.Quieto) }
            PanelRow("plano", "grátis")
            PanelToggle("buffer", "pré-carregar a próxima faixa no aparelho", buffer, { buffer = it })
            PanelToggle("catálogo", "incluir o catálogo público (audius) na lista", catalogo, { catalogo = it }, ultima = true)
        }
    },

    Mostra("MiniPlayer", "Player") {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            MiniDeAmostra(ModoDoPlayer.Play)
            MiniDeAmostra(ModoDoPlayer.Pause)
            MiniDeAmostra(ModoDoPlayer.Buf)
        }
    },
    Mostra("FullPlayer", "Player", Forma.Tela) { fechar -> PlayerCheioDeAmostra(fechar) },
    Mostra("Waveform", "Player") {
        var t by remember { mutableFloatStateOf(0.38f) }
        Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Waveform(PICOS, 0.38f, 0.62f, "posição da faixa")
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                Waveform(PICOS, t, 0.62f, "posição da faixa", altura = 72.dp, eco = true, duracaoSeg = 363, aoBuscar = { t = it })
                WaveTimes(com.thiagotn.ondas.ui.componentes.formatarTempo((t * 363).toInt()), "6:03")
            }
            Waveform(null, 0f, 0f, "posição da faixa")
        }
    },
    Mostra("BufferPanel", "Player") {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            BufferPanel("buffer", "fonte", 0.375f, 0.25f, "stream · 42s em buffer à frente")
            BufferPanel("buffer", "fonte", 0.375f, 0.625f, "arquivo local — toca sem rede", local = true)
        }
    },

    Mostra("Toast", "Feedback") { Toast("sem rede — o player retoma quando ela voltar") },
    Mostra("Gate", "Feedback", Forma.Sheet) { fechar ->
        Gate(
            "permissão negada", "\"farol apagado\" é uma faixa",
            "entre gratuitamente para liberar o catálogo completo — ou continue ouvindo as faixas grátis.",
            "[entrar]", "[agora não]", fechar, fechar, comTagPro = true,
        )
    },
    Mostra("GuestNotice", "Feedback") { AvisoDeVisitante() },
    Mostra("LinkNotice", "Feedback") { LinkNotice("link recebido", "youtube.com/watch?v=…", "[adicionar ao acervo]", "[ignorar]", {}, {}) },
    Mostra("Splash", "Feedback", Forma.Tela) { fechar -> Splash(TAGLINE, 0.55f, "⠹ subindo a maré · carregando metadados", fechar) },
    Mostra("Desastre", "Feedback", Forma.Tela) { fechar ->
        Desastre(
            "a interface quebrou ao desenhar esta tela", "TypeError: Cannot read properties of undefined",
            "sua biblioteca e seus downloads continuam no aparelho.", "[recarregar]", fechar,
        )
    },
    Mostra("StatusLine", "Feedback") {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
            StatusLine("online", true, "visitante", "buf: +42s")
            StatusLine("offline", false, "thiago", "buf: local")
        }
    },

    Mostra("BottomSheet", "Sheets", Forma.Sheet) { fechar ->
        BottomSheet("ondas +comando", "comando", fechar, rodape = "deslize para baixo ou volte para fechar") {
            Texto("# o conteúdo vai aqui", cor = Ondas.cores.neutro500)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espaco.e6)) {
                Button("[aplicar]", fechar)
                Button("[fechar]", fechar, variante = VarianteDoBotao.Secundario)
            }
        }
    },
    Mostra("PlaylistPicker", "Sheets", Forma.Sheet) { fechar ->
        PlaylistPicker(
            "ondas +add-to-playlist", "adicionar à playlist",
            listOf(OpcaoDePlaylist("1", "madrugada", "12 faixas"), OpcaoDePlaylist("2", "para correr", "1 já está aqui"), OpcaoDePlaylist("3", "só ambient", "1 faixa")),
            "[nova playlist…]", { fechar() }, fechar, fechar,
        )
    },
    Mostra("ThemePicker", "Sheets", Forma.Sheet) { fechar ->
        val (tema, mudar) = LocalTemaDaVitrine.current
        var opacidade by remember { mutableFloatStateOf(0.8f) }
        var wall by remember { mutableIntStateOf(0) }
        ThemePicker("ondas +list-themes", "temas", TEMAS, tema, mudar, fechar) {
            Slider("--opacidade", opacidade, { opacidade = it }, "${(opacidade * 100).toInt()}%")
            OptionSetting("--wallpaper", listOf("capa-atual", "imagem", "nenhum"), wall, { wall = it })
        }
    },
    Mostra("LangPicker", "Sheets", Forma.Sheet) { fechar ->
        LangPicker(
            "ondas +list-langs", "idioma",
            listOf(OpcaoDeIdioma("pt-BR", "português (brasil)"), OpcaoDeIdioma("en", "english"), OpcaoDeIdioma("es", "español")),
            "pt-BR", { fechar() }, fechar,
        )
    },
    Mostra("AccountSheet", "Sheets", Forma.Sheet) { fechar ->
        var buffer by remember { mutableStateOf(true) }
        AccountSheet("ondas whoami", "conta", fechar) {
            Panel {
                PanelRow("conta", "thiago") { Link("[renomear]", {}, tom = TomDoLink.Quieto) }
                PanelRow("plano", "grátis")
                PanelRow("senha", "••••••••", ultima = true) { Link("[trocar senha]", {}, tom = TomDoLink.Quieto) }
            }
            SectionComment("# aparelho — vale só neste aparelho")
            Panel {
                PanelToggle("buffer", "pré-carregar a próxima faixa", buffer, { buffer = it })
                PanelRow("espaço", "182 MB · 14 faixas") { Link("[limpar downloads]", {}, tom = TomDoLink.Quieto) }
                PanelRow("idioma", "pt-BR", ultima = true)
            }
            SectionComment("sair não apaga os downloads deste aparelho.")
            Row(Modifier.fillMaxWidth().padding(horizontal = Espaco.e6), horizontalArrangement = Arrangement.SpaceBetween) {
                Link("[sair]", fechar, tom = TomDoLink.Perigo)
                Link("[apagar a conta]", {}, tom = TomDoLink.Perigo)
            }
        }
    },
    Mostra("AboutSheet", "Sheets", Forma.Sheet) { fechar ->
        AboutSheet(
            "ondas --about", "sobre",
            "ondas é um player de música com estética de terminal — a onda quebra, a lista é a tela, e tudo se faz com o polegar.",
            "v${BuildConfig.VERSION_NAME} · android", "[changelog]", {}, fechar,
        )
    },
    Mostra("GesturesSheet", "Sheets", Forma.Sheet) { fechar ->
        GesturesSheet(
            "ondas --help", "gestos",
            listOf(
                "toque" to "tocar a faixa", "segurar" to "marcar a faixa para playlists",
                "arrastar a onda" to "ir para outro ponto da faixa", "mini ← →" to "próxima e anterior",
                "mini ↑" to "abrir o player cheio", "player ↓" to "fechar o player cheio",
                "voltar" to "fechar o que estiver por cima; depois, limpar a seleção",
            ),
            fechar,
        )
    },
    Mostra("UploadPanel", "Sheets") {
        var link by remember { mutableStateOf("") }
        UploadPanel {
            Row(Modifier.padding(start = Espaco.e6), horizontalArrangement = Arrangement.spacedBy(Espaco.e16)) {
                Link("[+ arquivo]", {})
                Link("[+ link]", {})
            }
            Panel {
                UploadRow("terral.flac", EstadoDoEnvio.Enviando(52))
                UploadRow("sal-grosso.mp3", EstadoDoEnvio.Processando("processando…"))
                UploadRow("farol.mp3", EstadoDoEnvio.Pronto("pronto"))
                UploadRow("demo.wav", EstadoDoEnvio.Erro("error: arquivo acima do limite do plano"), ultima = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e16), verticalAlignment = Alignment.CenterVertically) {
                EntryField(link, { link = it }, "cole o link aqui", Modifier.weight(1f))
                Link("[adicionar]", {}, tom = TomDoLink.Forte)
            }
        }
    },

    Mostra("WaveLogo", "Marca") {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e16)) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
                WaveLogo(150.dp)
                WaveLogo(68.dp)
                WaveLogo(26.dp)
            }
            Lockup(TAGLINE)
        }
    },
    Mostra("Wallpaper", "Marca", Forma.Tela) { WallpaperDeAmostra() },
)

/**
 * A vitrine do design system: todos os componentes, com os dados dos previews do artefato.
 * É a tela do app enquanto as telas de verdade não existem (fase 2 em diante), e depois só do debug.
 */
@Composable
fun Vitrine(temaId: String, aoMudarTema: (String) -> Unit) {
    val c = Ondas.cores
    var aberta by remember { mutableStateOf<Mostra?>(null) }
    val temas = remember { MOSTRAS.first { it.nome == "ThemePicker" } }
    val linhas = remember { MOSTRAS.groupBy { it.grupo }.flatMap { (g, ms) -> listOf<Any>(g) + ms } }
    androidx.compose.runtime.CompositionLocalProvider(LocalTemaDaVitrine provides (temaId to aoMudarTema)) {
        Box(Modifier.fillMaxSize().background(c.bg)) {
            Column(Modifier.fillMaxSize()) {
                TopBarDeAmostra("ondas — vitrine", aoTema = { aberta = temas })
                LazyColumn(
                    Modifier.weight(1f).consumeWindowInsets(WindowInsets.safeDrawing),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(Espaco.e16),
                    verticalArrangement = Arrangement.spacedBy(Espaco.e14),
                ) {
                    items(linhas, key = { if (it is Mostra) it.nome else "g:$it" }) { linha ->
                        when (linha) {
                            is String -> Texto("── ${linha.lowercase()} ──", Modifier.padding(top = Espaco.e16), cor = c.accent)
                            is Mostra -> Column(verticalArrangement = Arrangement.spacedBy(Espaco.e8)) {
                                Texto("# ${linha.nome}", estilo = Ondas.tipo.meta, cor = c.neutro500)
                                if (linha.forma == Forma.Bloco) {
                                    linha.conteudo {}
                                } else {
                                    Link("[abrir]", { aberta = linha }, Modifier.padding(start = Espaco.e6))
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().background(c.bg).windowInsetsPadding(WindowInsets.navigationBars))
            }
            aberta?.let { m ->
                BackHandler { aberta = null }
                Box(Modifier.fillMaxSize()) { m.conteudo { aberta = null } }
            }
        }
    }
}
