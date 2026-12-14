package com.thiagotn.ondas.ui.telas

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.AppViewModel
import com.thiagotn.ondas.app.CadastroViewModel
import com.thiagotn.ondas.app.LoginViewModel
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.GENERO_TODOS
import com.thiagotn.ondas.dominio.faixasDaBusca
import com.thiagotn.ondas.dominio.faixasDaHome
import com.thiagotn.ondas.player.Aviso
import com.thiagotn.ondas.ui.componentes.AcaoDoTopo
import com.thiagotn.ondas.ui.componentes.AccountSheet
import com.thiagotn.ondas.ui.componentes.BottomNav
import com.thiagotn.ondas.ui.componentes.Destino
import com.thiagotn.ondas.ui.componentes.Gate
import com.thiagotn.ondas.ui.componentes.Icones
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.Splash
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.Toast
import com.thiagotn.ondas.ui.componentes.ThemePicker
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.componentes.TopBar
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.TEMAS
import com.thiagotn.ondas.ui.vitrine.Vitrine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private enum class Folha { Temas, Conta }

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
    var recado by remember { mutableStateOf<Aviso?>(null) }
    val usuario = sessao.usuario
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
    val acoes = remember(player) {
        AcoesDoPlayer(
            alternar = player::alternar, proxima = { player.passo(1) }, anterior = { player.passo(-1) },
            buscar = { player.buscarFracao(it.toDouble()) },
            alternarAleatorio = player::alternarAleatorio, alternarRepetir = player::alternarRepetir,
        )
    }

    // A fila do player são as linhas que estão na tela, na ordem em que aparecem.
    val naTela = remember(aba, genero, termo, catalogo.catalogo) {
        val todas = catalogo.catalogo?.faixas.orEmpty()
        when (aba) {
            0 -> faixasDaHome(todas, genero)
            1 -> faixasDaBusca(todas, termo)
            else -> emptyList()
        }.map { it.id }
    }
    LaunchedEffect(naTela) { player.definirFila(naTela) }
    // Visitante tocou numa faixa [pro]: o player recusou e a tela explica.
    LaunchedEffect(player) { player.barradas.collect { barrada = it } }
    LaunchedEffect(player) {
        player.avisos.collectLatest {
            recado = it
            delay(3_500)
            recado = null
        }
    }
    LaunchedEffect(tocando.faixa == null) { if (tocando.faixa == null) cheio = false }

    // Voltar numa aba que não é a primeira leva à primeira; na primeira, sai do app.
    BackHandler(enabled = aba != 0) { aba = 0 }
    // Um gênero que sumiu do catálogo novo não pode deixar a lista vazia sem saída.
    LaunchedEffect(catalogo.catalogo) {
        if (genero != GENERO_TODOS && catalogo.catalogo?.faixas?.none { it.genero == genero } == true) genero = GENERO_TODOS
    }

    Box(Modifier.fillMaxSize().background(Ondas.cores.bg)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                "ondas — ${caminhos[aba]}", stringResource(R.string.atalho_sobre), { if (BuildConfig.DEBUG) aoAbrirVitrine() },
                listOf(
                    AcaoDoTopo(Icones.Palette, stringResource(R.string.atalho_temas)) { folha = Folha.Temas },
                    AcaoDoTopo(Icones.User, stringResource(R.string.atalho_conta)) { if (usuario == null) app.sair() else folha = Folha.Conta },
                ),
            )
            Box(Modifier.weight(1f)) {
                when (aba) {
                    0 -> AbaEmAlta(catalogo, usuario, genero, { genero = it }, tocando.curId, aoTocar, app::sair)
                    1 -> AbaBuscar(catalogo, usuario, termo, { termo = it }, tocando.curId, aoTocar, app::sair)
                    else -> AbaBiblioteca(usuario, app::sair)
                }
            }
            recado?.let { Toast(textoDoAviso(it)) }
            BarraDoPlayer(tocando, acoes) { cheio = true }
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
            PlayerCheio(tocando, acoes) { cheio = false }
        }
        when (folha) {
            Folha.Temas -> ThemePicker("ondas +list-themes", stringResource(R.string.atalho_temas), TEMAS, temaId, app::mudarTema, { folha = null })
            Folha.Conta -> AccountSheet("ondas whoami", stringResource(R.string.conta_conta), { folha = null }) {
                Texto(usuario?.nome.orEmpty())
                usuario?.email?.let { Texto(it, cor = Ondas.cores.neutro400) }
                Link(stringResource(R.string.ui_sair), { folha = null; app.sair() }, tom = TomDoLink.Perigo)
            }
            null -> Unit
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
