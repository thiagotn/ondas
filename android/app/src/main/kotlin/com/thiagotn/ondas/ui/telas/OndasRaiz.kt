package com.thiagotn.ondas.ui.telas

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.AppViewModel
import com.thiagotn.ondas.app.CadastroViewModel
import com.thiagotn.ondas.app.LoginViewModel
import com.thiagotn.ondas.app.Recado
import com.thiagotn.ondas.dados.ArquivoDoAparelho
import com.thiagotn.ondas.dados.idiomaEmUso
import com.thiagotn.ondas.dominio.OPACIDADE_MAX
import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.SENHA_MINIMA
import com.thiagotn.ondas.dominio.lerNotas
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.enderecoDaFaixa
import com.thiagotn.ondas.dominio.podeEnviar
import com.thiagotn.ondas.dominio.GENERO_TODOS
import com.thiagotn.ondas.dominio.Recorte
import com.thiagotn.ondas.dominio.recortePadrao
import com.thiagotn.ondas.dominio.recortesVisiveis
import com.thiagotn.ondas.dominio.faixasDaBusca
import com.thiagotn.ondas.dominio.faixasDaHome
import com.thiagotn.ondas.dominio.fmtTempo
import com.thiagotn.ondas.dominio.podeBaixar
import com.thiagotn.ondas.offline.AvisoDoDownload
import com.thiagotn.ondas.player.Aviso
import com.thiagotn.ondas.ui.componentes.AcaoDoTopo
import com.thiagotn.ondas.ui.componentes.AboutSheet
import com.thiagotn.ondas.ui.componentes.AccountSheet
import com.thiagotn.ondas.ui.componentes.GesturesSheet
import com.thiagotn.ondas.ui.componentes.LangPicker
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.OpcaoDeIdioma
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.componentes.Wallpaper
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.componentes.BottomNav
import com.thiagotn.ondas.ui.componentes.Destino
import com.thiagotn.ondas.ui.componentes.Gate
import com.thiagotn.ondas.ui.componentes.Icones
import com.thiagotn.ondas.ui.componentes.OpcaoDePlaylist
import com.thiagotn.ondas.ui.componentes.PlaylistPicker
import com.thiagotn.ondas.ui.componentes.Splash
import com.thiagotn.ondas.ui.componentes.StatusLine
import com.thiagotn.ondas.ui.componentes.Toast
import com.thiagotn.ondas.ui.componentes.ThemePicker
import com.thiagotn.ondas.ui.componentes.TopBar
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.TEMAS
import com.thiagotn.ondas.ui.vitrine.Vitrine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.merge

private enum class Folha { Temas, Conta, Escolher, Nomear, Renomear, Colar, Apagar, Sobre, Gestos, Idioma, Notas, RenomearConta, Senha, ApagarConta }

private const val BUGS = "https://github.com/thiagotn/ondas/issues/new/choose"
private const val AUTOR = "thiagotn"

/** Os três idiomas do app, cada um com o nome na própria língua. */
private val IDIOMAS_DO_APP = listOf(OpcaoDeIdioma("pt-BR", "português (brasil)"), OpcaoDeIdioma("en", "english"), OpcaoDeIdioma("es", "español"))

/**
 * O app inteiro abaixo do tema: abertura enquanto a sessão não é conhecida, a porta (login ou
 * pedido de conta) para quem não entrou, e as três abas para quem entrou ou segue como visitante.
 */
@Composable
fun OndasRaiz(temaId: String, app: AppViewModel) {
    val sessao by app.sessao.collectAsStateWithLifecycle()
    var pedindoConta by rememberSaveable { mutableStateOf(false) }
    var naVitrine by rememberSaveable { mutableStateOf(false) }

    when {
        naVitrine -> {
            BackHandler { naVitrine = false }
            Vitrine(temaId, app::mudarTema)
        }
        !sessao.restaurada -> Splash(stringResource(R.string.splash_tagline), 0.5f, stringResource(R.string.splash_carregando), {})
        sessao.pedeLogin && pedindoConta -> {
            val vm: CadastroViewModel = viewModel()
            val estado by vm.estado.collectAsStateWithLifecycle()
            TelaDeCadastro(estado, vm::mudar, vm::enviar) { vm.recomecar(); pedindoConta = false }
        }
        sessao.pedeLogin -> {
            val vm: LoginViewModel = viewModel()
            val estado by vm.estado.collectAsStateWithLifecycle()
            TelaDeLogin(estado, vm::mudarEmail, vm::mudarSenha, vm::entrar, vm::seguirComoVisitante) { pedindoConta = true }
        }
        else -> {
            LaunchedEffect(Unit) { pedindoConta = false }
            Abas(temaId, app, aoAbrirVitrine = { naVitrine = true })
        }
    }
}

@Composable
private fun Abas(temaId: String, app: AppViewModel, aoAbrirVitrine: () -> Unit) {
    val sessao by app.sessao.collectAsStateWithLifecycle()
    val catalogo by app.catalogo.collectAsStateWithLifecycle()
    var aba by rememberSaveable { mutableIntStateOf(0) }
    var genero by rememberSaveable { mutableStateOf(GENERO_TODOS) }
    var termo by rememberSaveable { mutableStateOf("") }
    var folha by rememberSaveable { mutableStateOf<Folha?>(null) }
    var barrada by remember { mutableStateOf<Faixa?>(null) }
    var cheio by rememberSaveable { mutableStateOf(false) }
    // Um recado de passagem: um `Aviso` do player ou um `Recado` da biblioteca.
    var recado by remember { mutableStateOf<Any?>(null) }
    val usuario = sessao.usuario
    val biblioteca by app.biblioteca.collectAsStateWithLifecycle()
    val ouvidas by app.ouvidas.collectAsStateWithLifecycle()
    val offline by app.offline.collectAsStateWithLifecycle()
    val online by app.online.collectAsStateWithLifecycle()
    val buffer by app.buffer.collectAsStateWithLifecycle()
    val aparencia by app.aparencia.collectAsStateWithLifecycle()
    val versaoDoFundo by app.versaoDoFundo.collectAsStateWithLifecycle()
    val uso by app.uso.collectAsStateWithLifecycle()
    // Visitante tocou em baixar: a tela explica que download é da conta.
    var semDownload by remember { mutableStateOf<Faixa?>(null) }
    var recorte by rememberSaveable { mutableStateOf(recortePadrao(usuario)) }
    var abertaId by rememberSaveable { mutableStateOf<String?>(null) }
    // As faixas marcadas (segurar uma linha): atravessam as abas, para marcar em ~/em-alta e guardar em --playlists.
    var marcadas by rememberSaveable { mutableStateOf(listOf<String>()) }
    val itensDeEnvio by app.itensDeEnvio.collectAsStateWithLifecycle()
    val linkRecebido by app.linkRecebido.collectAsStateWithLifecycle()
    val bib = EstadoDaBiblioteca(recorte, biblioteca.playlists, abertaId, ouvidas, itensDeEnvio, linkRecebido)
    val contexto = LocalContext.current
    val escolherImagem = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(app::escolherImagemDeFundo) }
    val escolherArquivos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { escolhidos ->
        if (escolhidos.isNotEmpty()) app.enviar(escolhidos.map { ArquivoDoAparelho(contexto.applicationContext, it) })
    }
    // Um link chegou de outro app: quem pode enviar é levado ao acervo, onde ele espera; quem não pode, ouve por quê.
    LaunchedEffect(linkRecebido, usuario) {
        if (linkRecebido == null) return@LaunchedEffect
        if (podeEnviar(usuario)) {
            aba = 2
            recorte = Recorte.Acervo
            abertaId = null
        } else {
            app.ignorarLink(Recado.Frase(if (usuario == null) R.string.vazio_acervoSemConta else R.string.erro_envio_nao_permitido))
        }
    }
    val aberta = if (aba == 2) bib.aberta else null
    val player = app.player
    val tocando by player.estado.collectAsStateWithLifecycle()
    val caminhos = listOf(R.string.cwd_home, R.string.cwd_search, R.string.cwd_library).map { stringResource(it) }
    // Na primeira vez que o som vai sair, o Android 13+ pergunta se o app pode mostrar a notificação de mídia.
    val pedirNotificacao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var jaPediu by rememberSaveable { mutableStateOf(false) }
    val aoTocar = { faixa: Faixa ->
        if (!jaPediu && Build.VERSION.SDK_INT >= 33) {
            jaPediu = true
            pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        player.tocar(faixa)
    }
    val acoes = remember(player, contexto) {
        AcoesDoPlayer(
            alternar = player::alternar, proxima = { player.passo(1) }, anterior = { player.passo(-1) },
            buscar = { player.buscarFracao(it.toDouble()) },
            alternarAleatorio = player::alternarAleatorio, alternarRepetir = player::alternarRepetir,
            curtir = { app.curtir(it.id) },
            baixar = { if (podeBaixar(app.sessao.value.usuario)) app.baixar(it) else semDownload = it },
            compartilhar = { faixa ->
                val envio = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, enderecoDaFaixa(faixa, BuildConfig.API_BASE))
                    .putExtra(Intent.EXTRA_SUBJECT, "${faixa.titulo} — ${faixa.artista}")
                contexto.startActivity(Intent.createChooser(envio, null))
            },
        )
    }

    // A fila do player são as linhas que estão na tela, na ordem em que aparecem.
    val naTela = remember(aba, genero, termo, catalogo.catalogo, bib, biblioteca.curtidas, offline.baixadas.keys) {
        val todas = catalogo.catalogo?.faixas.orEmpty()
        when (aba) {
            0 -> faixasDaHome(todas, genero)
            1 -> faixasDaBusca(todas, termo)
            else -> faixasDaBiblioteca(todas, bib, biblioteca.curtidas, offline.baixadas.keys)
        }.map { it.id }
    }
    val lista = Lista(
        usuario, tocando.curId, biblioteca.curtidas, marcadas.toSet(), offline, aoTocar,
        aoBaixar = { if (podeBaixar(usuario)) app.baixar(it) else semDownload = it },
        aoCurtir = { app.curtir(it.id) },
        aoMarcar = { f -> marcadas = if (f.id in marcadas) marcadas - f.id else marcadas + f.id },
        aoEntrar = app::sair,
    )
    val acoesDaBiblioteca = AcoesDaBiblioteca(
        // Tocar de novo em --playlists com uma aberta volta ao índice.
        mudarRecorte = { recorte = it; abertaId = null },
        abrirPlaylist = { abertaId = it },
        novaPlaylist = { folha = Folha.Nomear },
        renomear = { folha = Folha.Renomear },
        apagar = { aberta?.let(app::apagarPlaylist); abertaId = null; marcadas = emptyList() },
        limparHistorico = app::limparHistorico,
        escolherArquivos = { escolherArquivos.launch(arrayOf("audio/*")) },
        colarLink = { folha = Folha.Colar },
        limparEnvios = app::limparEnvios,
        aceitarLink = app::aceitarLink,
        ignorarLink = { app.ignorarLink() },
    )
    // Quem sai da conta com um recorte que é só dela volta para um que existe.
    LaunchedEffect(usuario == null) { if (recorte !in recortesVisiveis(usuario)) recorte = recortePadrao(usuario) }
    // O histórico é lido quando se olha para ele.
    LaunchedEffect(aba, recorte) { if (aba == 2 && recorte == Recorte.History) app.carregarHistorico() }
    LaunchedEffect(naTela) { player.definirFila(naTela) }
    // Visitante tocou numa faixa [pro]: o player recusou e a tela explica.
    LaunchedEffect(player) { player.barradas.collect { barrada = it } }
    LaunchedEffect(player) {
        merge(player.avisos, app.recados, app.avisosDoDownload).collectLatest {
            recado = it
            delay(3_500)
            recado = null
        }
    }
    LaunchedEffect(tocando.faixa == null) { if (tocando.faixa == null) cheio = false }

    // Voltar numa aba que não é a primeira leva à primeira; na primeira, sai do app.
    BackHandler(enabled = aba != 0) { aba = 0 }
    BackHandler(enabled = aberta != null) { abertaId = null }
    BackHandler(enabled = marcadas.isNotEmpty()) { marcadas = emptyList() }
    // Um gênero que sumiu do catálogo novo não pode deixar a lista vazia sem saída.
    LaunchedEffect(catalogo.catalogo) {
        if (genero != GENERO_TODOS && catalogo.catalogo?.faixas?.none { it.genero == genero } == true) genero = GENERO_TODOS
    }

    val prefs = aparencia ?: Prefs()
    // A capa do fundo é a da faixa que toca; sem nada tocando, a primeira da lista que tiver uma.
    val capaDoFundo = tocando.faixa?.capa?.takeIf { it.isNotEmpty() } ?: catalogo.catalogo?.faixas?.firstOrNull { it.capa.isNotEmpty() }?.capa
    Wallpaper(imagemDoFundo(prefs, app.arquivoDoFundo, versaoDoFundo, capaDoFundo), (prefs.opacity ?: OPACIDADE_MAX).toFloat()) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                "ondas — ${caminhos[aba]}", stringResource(R.string.atalho_sobre), { folha = Folha.Sobre },
                listOf(
                    AcaoDoTopo(Icones.Palette, stringResource(R.string.atalho_temas)) { folha = Folha.Temas },
                    AcaoDoTopo(Icones.User, stringResource(R.string.atalho_conta)) { if (usuario == null) app.sair() else folha = Folha.Conta },
                ),
            )
            Box(Modifier.weight(1f)) {
                when (aba) {
                    0 -> AbaEmAlta(catalogo, lista, genero, { genero = it })
                    1 -> AbaBuscar(catalogo, lista, termo, { termo = it })
                    else -> AbaBiblioteca(catalogo, lista, bib, acoesDaBiblioteca)
                }
            }
            // Só o que a própria conta enviou pode ser apagado do acervo.
            val saoMinhas = marcadas.isNotEmpty() && marcadas.all { id -> catalogo.catalogo?.faixas?.firstOrNull { it.id == id }?.let { it.origem == Origem.Acervo && it.dono == null } == true }
            if (marcadas.isNotEmpty()) {
                BarraDeSelecao(
                    marcadas.size, naPlaylist = aberta != null,
                    aoMover = { dir -> aberta?.let { app.moverNaPlaylist(it, marcadas.first(), dir) } },
                    aoAdicionar = { folha = Folha.Escolher },
                    aoTirar = { aberta?.let { app.tirarDaPlaylist(it, marcadas) }; marcadas = emptyList() },
                    aoLimpar = { marcadas = emptyList() },
                    aoApagar = if (saoMinhas) ({ folha = Folha.Apagar }) else null,
                )
            }
            when (val r = recado) {
                is Aviso -> Toast(textoDoAviso(r))
                is Recado -> Toast(textoDoRecado(r))
                is AvisoDoDownload -> Toast(textoDoDownload(r))
                else -> Unit
            }
            BarraDoPlayer(tocando, acoes) { cheio = true }
            // A linha de status só existe sem rede: é quando importa saber o que ainda toca.
            if (!online) {
                StatusLine(
                    "offline", false, usuario?.nome ?: stringResource(R.string.who_visitante),
                    tocando.faixa?.let { f ->
                        if (f.id in offline.baixadas) stringResource(R.string.buffer_curtoLocal)
                        else stringResource(R.string.buffer_curtoAdiante, fmtTempo((tocando.buf * tocando.dur - tocando.t).coerceAtLeast(0.0)))
                    },
                )
            }
            BottomNav(
                listOf(
                    Destino(Icones.Flame, Icones.FlameFill, caminhos[0]),
                    Destino(Icones.MagnifyingGlass, Icones.MagnifyingGlassFill, caminhos[1]),
                    Destino(Icones.Disc, Icones.DiscFill, caminhos[2]),
                ),
                aba,
                // Tocar de novo em ~/em-alta recarrega o catálogo.
                { if (it == aba && it == 0) app.recarregar() else aba = it },
            )
        }
        if (cheio) {
            BackHandler { cheio = false }
            PlayerCheio(tocando, acoes, offline, curtida = tocando.curId in biblioteca.curtidas) { cheio = false }
        }
        when (folha) {
            Folha.Temas -> ThemePicker("ondas +list-themes", stringResource(R.string.atalho_temas), TEMAS, temaId, app::mudarTema, { folha = null }) {
                AjustesDoFundo(prefs, versaoDoFundo != 0L, app::mudarAparencia) {
                    escolherImagem.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            Folha.Conta -> AccountSheet("ondas whoami", stringResource(R.string.conta_conta), { folha = null }) {
                // O uso é uma soma no servidor: só é pedido quando alguém abre esta folha.
                LaunchedEffect(Unit) { app.carregarUso() }
                ConteudoDaConta(
                    usuario, uso, buffer, offline,
                    AcoesDaConta(
                        renomear = { folha = Folha.RenomearConta }, trocarSenha = { folha = Folha.Senha }, apagar = { folha = Folha.ApagarConta },
                        alternarCatalogo = app::alternarCatalogoPublico, alternarBuffer = app::alternarBuffer, limparDownloads = app::limparDownloads,
                        sair = { folha = null; app.sair() },
                    ),
                )
            }
            Folha.RenomearConta -> FolhaDeCampos(
                "ondas whoami --rename", stringResource(R.string.conta_renomear),
                listOf(Campo("name:", stringResource(R.string.conta_nomeNovo), usuario?.nome.orEmpty())), stringResource(R.string.conta_salvar),
                aoConfirmar = { v, fim -> app.renomearConta(v[0], fim) }, aoFechar = { folha = Folha.Conta }, senha = false,
            )
            Folha.Senha -> FolhaDeCampos(
                "ondas passwd", stringResource(R.string.conta_trocarSenha),
                listOf(Campo("old:", stringResource(R.string.conta_senhaAtual)), Campo("new:", stringResource(R.string.conta_senhaNova, SENHA_MINIMA.toString()))),
                stringResource(R.string.conta_salvar),
                aoConfirmar = { v, fim -> app.trocarSenha(v[0], v[1], fim) }, aoFechar = { folha = Folha.Conta },
                valido = { v -> v[0].isNotEmpty() && v[1].length >= SENHA_MINIMA },
            )
            // Se deu certo não há para onde voltar: a sessão acabou e a tela é a de login.
            Folha.ApagarConta -> FolhaDeCampos(
                "ondas whoami --delete", stringResource(R.string.conta_apagarConta),
                listOf(Campo("pass:", stringResource(R.string.conta_apagarSenha))), stringResource(R.string.conta_apagarDeVez),
                aoConfirmar = { v, fim -> app.apagarConta(v[0], fim) }, aoFechar = { folha = Folha.Conta },
                aviso = stringResource(R.string.conta_apagarAviso),
            )
            Folha.Sobre -> AboutSheet(
                "ondas --about", stringResource(R.string.atalho_sobre),
                stringResource(R.string.sobre_texto1) + "\n\n" + stringResource(R.string.sobre_texto2, AUTOR),
                stringResource(R.string.sobre_versaoDoApp, BuildConfig.VERSION_NAME),
                stringResource(R.string.sobre_notas), { folha = Folha.Notas }, { folha = null },
            ) {
                Link(stringResource(R.string.sobre_reportar), { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BUGS))) })
                Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e16)) {
                    Link(stringResource(R.string.sobre_gestos), { folha = Folha.Gestos })
                    Link(stringResource(R.string.sobre_idioma), { folha = Folha.Idioma })
                    if (BuildConfig.DEBUG) Link("[vitrine]", { folha = null; aoAbrirVitrine() }, tom = TomDoLink.Quieto)
                }
            }
            Folha.Notas -> {
                // O arquivo vai dentro do APK; é lido uma vez, quando alguém abre a folha.
                val notas = remember { lerNotas(runCatching { contexto.assets.open("notas.json").use { it.readBytes().decodeToString() } }.getOrDefault("")) }
                FolhaDeNotas(notas, BuildConfig.VERSION_NAME, contexto.idiomaEmUso()) { folha = Folha.Sobre }
            }
            Folha.Gestos -> GesturesSheet(
                "ondas --help", stringResource(R.string.sobre_gestos),
                listOf(
                    R.string.gesto_toque to R.string.gesto_toque_faz, R.string.gesto_segurar to R.string.gesto_segurar_faz,
                    R.string.gesto_onda to R.string.gesto_onda_faz, R.string.gesto_mini_lados to R.string.gesto_mini_lados_faz,
                    R.string.gesto_mini_cima to R.string.gesto_mini_cima_faz, R.string.gesto_folha to R.string.gesto_folha_faz,
                    R.string.gesto_aba to R.string.gesto_aba_faz, R.string.gesto_voltar to R.string.gesto_voltar_faz,
                ).map { (gesto, faz) -> stringResource(gesto) to stringResource(faz) },
                { folha = Folha.Sobre },
            )
            Folha.Idioma -> LangPicker(
                "ondas +list-langs", stringResource(R.string.atalho_idiomas), IDIOMAS_DO_APP, contexto.idiomaEmUso(),
                aoEscolher = { codigo -> folha = null; app.mudarAparencia(Prefs(idioma = codigo)) }, aoFechar = { folha = Folha.Sobre },
            )
            Folha.Escolher -> PlaylistPicker(
                "ondas playlist --add", stringResource(R.string.atalho_porNaPlaylist),
                biblioteca.playlists.map { OpcaoDePlaylist(it.id, it.nome, plural(R.string.playlist_faixas__one, R.string.playlist_faixas__other, it.itens.size)) },
                stringResource(R.string.playlist_nova),
                aoEscolher = { id ->
                    biblioteca.playlists.firstOrNull { it.id == id }?.let { app.adicionarAPlaylist(it, marcadas) }
                    marcadas = emptyList()
                    folha = null
                },
                aoCriar = { folha = Folha.Nomear },
                aoFechar = { folha = null },
            )
            Folha.Nomear -> FolhaDoNome(
                "ondas playlist --new", stringResource(R.string.playlist_nome), "", stringResource(R.string.playlist_nome), stringResource(R.string.playlist_adicionar),
                aoConfirmar = { nome -> app.criarPlaylist(nome, marcadas); marcadas = emptyList(); folha = null },
                aoFechar = { folha = null },
            )
            Folha.Renomear -> FolhaDoNome(
                "ondas playlist --rename", stringResource(R.string.playlist_novoNome), aberta?.nome.orEmpty(), stringResource(R.string.playlist_novoNome),
                stringResource(R.string.playlist_renomear),
                aoConfirmar = { nome -> aberta?.let { app.renomearPlaylist(it, nome) }; folha = null },
                aoFechar = { folha = null },
            )
            Folha.Colar -> FolhaDoNome(
                "ondas add --link", stringResource(R.string.upload_adicionarLink), "", stringResource(R.string.upload_colarLink), stringResource(R.string.upload_adicionar),
                aoConfirmar = { texto -> if (app.adicionarLinkColado(texto)) folha = null },
                aoFechar = { folha = null }, campo = "link:",
            )
            Folha.Apagar -> Gate(
                "ondas rm", plural(R.string.acervo_apagarPergunta__one, R.string.acervo_apagarPergunta__other, marcadas.size), "",
                stringResource(R.string.ui_sim), stringResource(R.string.ui_nao),
                aoEntrar = { app.apagarDoAcervo(marcadas); marcadas = emptyList(); folha = null }, aoFechar = { folha = null },
            )
            null -> Unit
        }
        semDownload?.let { faixa ->
            Gate(
                stringResource(R.string.gate_titulo), stringResource(R.string.gate_download_titulo), stringResource(R.string.gate_download_corpo, faixa.titulo),
                stringResource(R.string.gate_entrarEnter), stringResource(R.string.gate_agoraNaoEsc),
                aoEntrar = { semDownload = null; app.sair() }, aoFechar = { semDownload = null },
            )
        }
        barrada?.let { faixa ->
            Gate(
                stringResource(R.string.gate_titulo), stringResource(R.string.gate_pro_titulo, faixa.titulo), stringResource(R.string.gate_pro_corpo),
                stringResource(R.string.gate_entrarEnter), stringResource(R.string.gate_agoraNaoEsc),
                aoEntrar = { barrada = null; app.sair() }, aoFechar = { barrada = null },
            )
        }
    }
    }
}
