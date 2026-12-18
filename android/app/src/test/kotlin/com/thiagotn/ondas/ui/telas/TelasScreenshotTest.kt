package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.thiagotn.ondas.app.EstadoDoCadastro
import com.thiagotn.ondas.app.EstadoDoCatalogo
import com.thiagotn.ondas.app.EstadoDoLogin
import com.thiagotn.ondas.dados.ErroDaApi
import com.thiagotn.ondas.dominio.Catalogo
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Fonte
import com.thiagotn.ondas.dados.FaseDoEnvio
import com.thiagotn.ondas.dados.ItemDeEnvio
import com.thiagotn.ondas.dominio.ItemDoHistorico
import com.thiagotn.ondas.dominio.LinkAchado
import com.thiagotn.ondas.dominio.Nota
import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.Uso
import com.thiagotn.ondas.dominio.SiteDoLink
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.Playlist
import com.thiagotn.ondas.dominio.Recorte
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.faixasDemo
import com.thiagotn.ondas.offline.EstadoOffline
import com.thiagotn.ondas.player.EstadoDoPlayer
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.OndasTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val minha = Faixa("acervo:1", "gravação de ensaio", "thiago", "acervo", 187, stream = "s", premium = false, origem = Origem.Acervo)
private val demo = EstadoDoCatalogo(Catalogo(faixasDemo(), Fonte.DemoOffline), carregando = false)
private val comAcervo = EstadoDoCatalogo(Catalogo(listOf(minha) + faixasDemo(), Fonte.Audius, acervo = 1), carregando = false)

private val thiago = Lista(Usuario("thiago"))
private val playlists = listOf(Playlist("p1", "manhã de sábado", listOf("demo2", "sumiu", "demo5", "acervo:1")), Playlist("p2", "para correr", listOf("demo1")), Playlist("p3", "vazia"))

private val noAparelho = EstadoOffline(mapOf("acervo:1" to 4_500_000L, "demo2" to 3_200_000L), mapOf("demo1" to 0.42f))

private val semAcoes = AcoesDoPlayer({}, {}, {}, {}, {}, {})
private val comPicos = minha.copy(picos = "AEIMQUYcgkosw048_840wsokgcYUQMIEA".repeat(6))
private val tocandoAcervo = EstadoDoPlayer(atual = 0, faixa = comPicos, t = 71.0, dur = 187.0, buf = 0.62, tocando = true, aleatorio = true)
private val esperandoAudius = EstadoDoPlayer(atual = 3, faixa = faixasDemo()[3].copy(stream = "https://x/s"), t = 0.0, dur = 172.0, esperando = true, repetir = true)

private val TELAS: Map<String, @Composable () -> Unit> = mapOf(
    "Login" to { TelaDeLogin(EstadoDoLogin(), {}, {}, {}, {}, {}) },
    "LoginRecusado" to {
        TelaDeLogin(EstadoDoLogin("t@x.com", "12345678", ErroDaApi(401, "credenciais_invalidas", mensagem = "x")), {}, {}, {}, {}, {})
    },
    "Cadastro" to { TelaDeCadastro(EstadoDoCadastro(), {}, {}, {}) },
    "CadastroRecebido" to { TelaDeCadastro(EstadoDoCadastro(recebido = true), {}, {}, {}) },
    "EmAltaCarregando" to { AbaEmAlta(EstadoDoCatalogo(), Lista(null, null), "tudo", {}) },
    "EmAltaVisitante" to { AbaEmAlta(demo, Lista(null, null), "tudo", {}) },
    "EmAltaLogadoGenero" to { AbaEmAlta(comAcervo, Lista(Usuario("thiago"), "demo9"), "techno", {}) },
    "EmAltaSoAcervoVazio" to {
        AbaEmAlta(EstadoDoCatalogo(Catalogo(emptyList(), Fonte.Acervo), carregando = false), Lista(Usuario("thiago", publico = false), null), "tudo", {})
    },
    "BuscarSugestoes" to { AbaBuscar(demo, Lista(Usuario("thiago"), null), "", {}) },
    "BuscarResultados" to { AbaBuscar(demo, Lista(null, null), "#techno", {}) },
    "PlayerMini" to { Box(Modifier.fillMaxWidth()) { BarraDoPlayer(tocandoAcervo, semAcoes) {} } },
    "PlayerCheio" to { PlayerCheio(tocandoAcervo, semAcoes) {} },
    "PlayerCheioSemPicos" to { PlayerCheio(esperandoAudius, semAcoes) {} },
    "BibliotecaCurtidas" to { AbaBiblioteca(comAcervo, thiago.copy(curtidas = setOf("acervo:1", "demo3", "demo7")), EstadoDaBiblioteca(Recorte.Liked), AcoesDaBiblioteca()) },
    "BibliotecaVisitante" to { AbaBiblioteca(demo, Lista(null), EstadoDaBiblioteca(Recorte.Liked), AcoesDaBiblioteca()) },
    "BibliotecaPlaylists" to { AbaBiblioteca(comAcervo, thiago, EstadoDaBiblioteca(Recorte.Playlists, playlists), AcoesDaBiblioteca()) },
    "BibliotecaSemPlaylists" to { AbaBiblioteca(comAcervo, thiago, EstadoDaBiblioteca(Recorte.Playlists), AcoesDaBiblioteca()) },
    // Uma faixa marcada e uma que saiu do catálogo: a barra oferece mover e tirar, e o comentário conta a que falta.
    "PlaylistAberta" to {
        Column {
            Box(Modifier.weight(1f)) { AbaBiblioteca(comAcervo, thiago.copy(marcadas = setOf("demo5"), tocandoId = "demo2"), EstadoDaBiblioteca(Recorte.Playlists, playlists, "p1"), AcoesDaBiblioteca()) }
            BarraDeSelecao(1, naPlaylist = true, {}, {}, {}, {})
        }
    },
    "SelecaoForaDePlaylist" to {
        Column {
            Box(Modifier.weight(1f)) { AbaEmAlta(comAcervo, thiago.copy(marcadas = setOf("demo1", "demo2")), "tudo", {}) }
            BarraDeSelecao(2, naPlaylist = false, {}, {}, {}, {})
        }
    },
    // O histórico guarda o retrato do que saiu do catálogo: aparece, apagado.
    "BibliotecaHistorico" to {
        AbaBiblioteca(
            comAcervo, thiago,
            EstadoDaBiblioteca(Recorte.History, historico = listOf(ItemDoHistorico("demo4", "x", "y", 1, 3), ItemDoHistorico("saiu", "faixa que saiu do em-alta", "alguém", 201, 2), ItemDoHistorico("acervo:1", "x", "y", 1, 1))),
            AcoesDaBiblioteca(),
        )
    },
    "BibliotecaAcervoVazio" to { AbaBiblioteca(demo, Lista(Usuario("ana", podeEnviar = false)), EstadoDaBiblioteca(Recorte.Acervo), AcoesDaBiblioteca()) },
    // Uma baixada, uma a caminho: o recorte mostra só a que já está no aparelho.
    "BibliotecaOffline" to { AbaBiblioteca(comAcervo, thiago.copy(offline = noAparelho), EstadoDaBiblioteca(Recorte.Offline), AcoesDaBiblioteca()) },
    "EmAltaBaixando" to { AbaEmAlta(comAcervo, thiago.copy(offline = noAparelho), "tudo", {}) },
    "PlayerCheioLocal" to { PlayerCheio(tocandoAcervo, semAcoes, noAparelho, curtida = true) {} },
    "Conta" to { Box(Modifier.padding(16.dp)) { ConteudoDaConta(Usuario("thiago", "t@x.com"), Uso(31_457_280, 1_073_741_824), true, noAparelho, AcoesDaConta()) } },
    // Sem envio, com o catálogo público desligado, acima da cota e com o servidor recusando faixa nova.
    "ContaSemDownloads" to {
        Box(Modifier.padding(16.dp)) {
            ConteudoDaConta(Usuario("thiago", "t@x.com", publico = false, podeEnviar = false), Uso(2_147_483_648, 1_073_741_824, bloqueia = true), false, EstadoOffline(), AcoesDaConta())
        }
    },
    "AjustesDoFundo" to {
        Column(Modifier.padding(16.dp)) { AjustesDoFundo(Prefs(opacity = 0.8, blur = 12, wall = "imagem"), temImagem = true, {}, {}) }
    },
    // A conta pede `imagem`, este aparelho não tem uma: a tela marca `capa`. Fundo opaco: o desfoque esmaece.
    "AjustesDoFundoSemImagem" to {
        Column(Modifier.padding(16.dp)) { AjustesDoFundo(Prefs(wall = "imagem"), temImagem = false, {}, {}) }
    },
    "FolhaDeNotas" to {
        FolhaDeNotas(
            listOf(
                Nota("0.8.0", "2026-12-14", listOf(mapOf("pt-BR" to "as notas de cada versão ficam em `ondas --about`"))),
                Nota("0.7.0", "2026-12-10", listOf(mapOf("pt-BR" to "tema, idioma e fundo seguem a conta"), mapOf("pt-BR" to "a conta se administra pelo app"))),
            ),
            emUso = "0.8.0", idioma = "pt-BR", aoFechar = {},
        )
    },
    "FolhaDaSenha" to {
        FolhaDeCampos(
            "ondas passwd", "trocar senha", listOf(Campo("old:", "senha atual", "segredo-1"), Campo("new:", "senha nova (8+ caracteres)", "curta")), "[salvar]",
            aoConfirmar = { _, _ -> }, aoFechar = {},
        )
    },
    "FolhaDeApagarAConta" to {
        FolhaDeCampos(
            "ondas whoami --delete", "apagar a conta", listOf(Campo("pass:", "sua senha, para confirmar")), "[apagar de vez]",
            aoConfirmar = { _, _ -> }, aoFechar = {}, aviso = "apaga a conta, as curtidas, as playlists, o histórico e os arquivos enviados. não tem volta.",
        )
    },
    // O acervo de quem pode enviar: o link que chegou de outro app, as entradas e a fila em todos os estados.
    "AcervoEnviando" to {
        AbaBiblioteca(
            comAcervo, thiago,
            EstadoDaBiblioteca(
                Recorte.Acervo, link = LinkAchado("https://youtu.be/dQw4w9WgXcQ", SiteDoLink.Youtube, "youtube.com"),
                envios = listOf(
                    ItemDeEnvio("1", "ao vivo no quintal", FaseDoEnvio.Enviando, 0.42f),
                    ItemDeEnvio("2", "soundcloud.com/uma-faixa", FaseDoEnvio.Baixando),
                    ItemDeEnvio("3", "ensaio de terça", FaseDoEnvio.Pronto),
                    ItemDeEnvio("4", "gigante.wav", FaseDoEnvio.Erro, erro = ErroDaApi(413, "arquivo_grande_demais", mapOf("limite" to "50,0 MB"), "x")),
                ),
            ),
            AcoesDaBiblioteca(),
        )
    },
    "SelecaoDoAcervo" to {
        Column {
            Box(Modifier.weight(1f)) { AbaBiblioteca(comAcervo, thiago.copy(marcadas = setOf("acervo:1")), EstadoDaBiblioteca(Recorte.Acervo), AcoesDaBiblioteca()) }
            BarraDeSelecao(1, naPlaylist = false, {}, {}, {}, {}, aoApagar = {})
        }
    },
    "BuscarVazio" to { AbaBuscar(demo, Lista(null, null), "nada disso", {}) },
)

/** As telas da fase 2 com dados fixos, no tema escuro padrão e no claro. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h760dp-xhdpi")
class TelasScreenshotTest(private val nome: String, private val tema: String) {

    @Test
    fun tela() {
        captureRoboImage("src/test/snapshots/telas/$nome.$tema.png") {
            OndasTheme(tema, movimento = false) {
                Box(Modifier.fillMaxWidth().height(760.dp).background(Ondas.cores.bg)) { TELAS.getValue(nome)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}.{1}")
        fun casos(): List<Array<String>> = TELAS.keys.flatMap { n -> listOf("catppuccin-mocha", "github-light").map { arrayOf(n, it) } }
    }
}

/**
 * O player cheio numa tela curta: 366×415dp é a área útil de um aparelho de 2,8" (480×640 a 210dpi),
 * onde a capa em cima do título não cabe e o arranjo vira o compacto.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w366dp-h415dp-210dpi")
class TelaCurtaScreenshotTest(private val nome: String, private val tema: String) {

    @Test
    fun tela() {
        captureRoboImage("src/test/snapshots/telas/$nome.curta.$tema.png") {
            OndasTheme(tema, movimento = false) {
                Box(Modifier.fillMaxWidth().height(415.dp).background(Ondas.cores.bg)) { TELAS.getValue(nome)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}.{1}")
        fun casos(): List<Array<String>> =
            listOf("PlayerCheio", "PlayerCheioSemPicos", "PlayerCheioLocal").flatMap { n -> listOf("catppuccin-mocha", "github-light").map { arrayOf(n, it) } }
    }
}
