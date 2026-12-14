package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.ImeAction
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.EstadoDoCatalogo
import com.thiagotn.ondas.dados.ErroDaApi
import com.thiagotn.ondas.dados.FaseDoEnvio
import com.thiagotn.ondas.dados.ItemDeEnvio
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.LinkAchado
import com.thiagotn.ondas.dominio.rotuloDoLink
import com.thiagotn.ondas.dominio.ItemDoHistorico
import com.thiagotn.ondas.dominio.Marcas
import com.thiagotn.ondas.dominio.Playlist
import com.thiagotn.ondas.dominio.Recorte
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.escondidasNoRecorte
import com.thiagotn.ondas.dominio.faixasDoRecorte
import com.thiagotn.ondas.dominio.mostraCatalogoPublico
import com.thiagotn.ondas.dominio.podeEnviar
import com.thiagotn.ondas.dominio.recortesVisiveis
import com.thiagotn.ondas.ui.componentes.BottomSheet
import com.thiagotn.ondas.ui.componentes.Button
import com.thiagotn.ondas.ui.componentes.EmptyLine
import com.thiagotn.ondas.ui.componentes.EstadoDoEnvio
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.LinkNotice
import com.thiagotn.ondas.ui.componentes.Panel
import com.thiagotn.ondas.ui.componentes.UploadPanel
import com.thiagotn.ondas.ui.componentes.UploadRow
import com.thiagotn.ondas.ui.componentes.linha
import com.thiagotn.ondas.ui.componentes.PlaylistIndexAction
import com.thiagotn.ondas.ui.componentes.PlaylistIndexItem
import com.thiagotn.ondas.ui.componentes.Segments
import com.thiagotn.ondas.ui.componentes.SelectionBar
import com.thiagotn.ondas.ui.componentes.TabScaffold
import com.thiagotn.ondas.ui.componentes.TextField
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas

/** O que a aba mostra: o recorte escolhido, as playlists da conta, a que está aberta e o histórico. */
data class EstadoDaBiblioteca(
    val recorte: Recorte,
    val playlists: List<Playlist> = emptyList(),
    val abertaId: String? = null,
    val historico: List<ItemDoHistorico> = emptyList(),
    /** A fila de envio para o acervo. */
    val envios: List<ItemDeEnvio> = emptyList(),
    /** Um link de música que chegou pelo "Compartilhar" e espera a decisão. */
    val link: LinkAchado? = null,
) {
    val aberta: Playlist? get() = if (recorte == Recorte.Playlists) playlists.firstOrNull { it.id == abertaId } else null

    /** Em `--playlists` sem nenhuma aberta, a tela é o índice: nomes de playlist, não faixas. */
    val noIndice: Boolean get() = recorte == Recorte.Playlists && aberta == null
}

class AcoesDaBiblioteca(
    val mudarRecorte: (Recorte) -> Unit = {},
    val abrirPlaylist: (String) -> Unit = {},
    val novaPlaylist: () -> Unit = {},
    val renomear: () -> Unit = {},
    val apagar: () -> Unit = {},
    val limparHistorico: () -> Unit = {},
    val escolherArquivos: () -> Unit = {},
    val colarLink: () -> Unit = {},
    val limparEnvios: () -> Unit = {},
    val aceitarLink: () -> Unit = {},
    val ignorarLink: () -> Unit = {},
)

private fun marcasDe(b: EstadoDaBiblioteca, curtidas: Set<String>, baixadas: Set<String>) = Marcas(curtidas, baixadas, b.aberta?.itens, b.historico)

/** As faixas que a aba mostra. É também a fila do player enquanto ela está na tela. */
fun faixasDaBiblioteca(todas: List<Faixa>, b: EstadoDaBiblioteca, curtidas: Set<String>, baixadas: Set<String>): List<Faixa> =
    if (b.noIndice) emptyList() else faixasDoRecorte(todas, b.recorte, marcasDe(b, curtidas, baixadas))

@Composable
fun nomeDoRecorte(recorte: Recorte): String = stringResource(
    when (recorte) {
        Recorte.Liked -> R.string.recorte_liked
        Recorte.Playlists -> R.string.recorte_playlists
        Recorte.History -> R.string.recorte_history
        Recorte.Acervo -> R.string.recorte_acervo
        Recorte.Shared -> R.string.recorte_shared
        Recorte.Offline -> R.string.recorte_offline
    },
)

/** O texto de lista vazia: o `emptyText` do core para a biblioteca. Diz por que está vazio e o que fazer. */
@Composable
private fun vazioDaBiblioteca(recorte: Recorte, usuario: Usuario?, publicoDesligado: Boolean, escondidas: Int, aberta: Boolean): String {
    val logado = usuario != null
    if (publicoDesligado && escondidas > 0) {
        return stringResource(
            if (escondidas == 1) R.string.vazio_publicoDesligado__one else R.string.vazio_publicoDesligado__other,
            escondidas.toString(), "ondas whoami",
        )
    }
    return when (recorte) {
        Recorte.Liked -> stringResource(if (logado) R.string.vazio_curtidas else R.string.vazio_curtidasSemConta)
        Recorte.Acervo -> when {
            !logado -> stringResource(R.string.vazio_acervoSemConta)
            podeEnviar(usuario) -> stringResource(R.string.vazio_acervo, stringResource(R.string.upload_adicionarArquivo).trim('[', ']'))
            else -> stringResource(R.string.vazio_acervoSemEnvio)
        }
        Recorte.Playlists -> when {
            !logado -> stringResource(R.string.vazio_playlistsSemConta)
            aberta && escondidas > 0 -> stringResource(
                if (escondidas == 1) R.string.vazio_playlistDecaida__one else R.string.vazio_playlistDecaida__other,
                escondidas.toString(), stringResource(R.string.cwd_home),
            )
            aberta -> stringResource(R.string.vazio_playlistAberta, "+ playlist")
            else -> stringResource(R.string.vazio_nenhumaPlaylist)
        }
        Recorte.History -> stringResource(if (logado) R.string.vazio_historico else R.string.vazio_historicoSemConta)
        Recorte.Shared -> stringResource(if (logado) R.string.vazio_compartilhadas else R.string.vazio_compartilhadasSemConta)
        Recorte.Offline -> stringResource(if (logado) R.string.vazio_offline else R.string.vazio_offlineSemConta)
    }
}

/** Uma ação que não tem volta pergunta antes: o rótulo vira a pergunta, com `[sim]` e `[não]`. */
@Composable
private fun AcaoComPergunta(acao: String, pergunta: String, aoConfirmar: () -> Unit, antes: @Composable RowScope.() -> Unit = {}) {
    var perguntando by remember { mutableStateOf(false) }
    PlaylistIndexAction {
        if (perguntando) {
            Texto(pergunta, cor = Ondas.cores.neutro500, umaLinha = true)
            Link(stringResource(R.string.ui_sim), { perguntando = false; aoConfirmar() }, Modifier.padding(start = Espaco.e10), tom = TomDoLink.Perigo)
            Link(stringResource(R.string.ui_nao), { perguntando = false }, Modifier.padding(start = Espaco.e6), tom = TomDoLink.Quieto)
        } else {
            antes()
            Link(acao, { perguntando = true }, tom = TomDoLink.Quieto)
        }
    }
}

/** `~/biblioteca`: os recortes da conta. Em `--playlists`, o índice; com uma aberta, as faixas dela na ordem dela. */
@Composable
fun AbaBiblioteca(estado: EstadoDoCatalogo, lista: Lista, bib: EstadoDaBiblioteca, acoes: AcoesDaBiblioteca) {
    val usuario = lista.usuario
    val todas = estado.catalogo?.faixas.orEmpty()
    val baixadas = lista.offline.baixadas.keys
    val faixas = faixasDaBiblioteca(todas, bib, lista.curtidas, baixadas)
    val aberta = bib.aberta
    val publicoDesligado = !mostraCatalogoPublico(usuario)
    // Marcas que apontam para faixas fora do catálogo de hoje: o texto de vazio e o comentário não podem mentir.
    val escondidas = if (publicoDesligado || aberta != null) escondidasNoRecorte(bib.recorte, marcasDe(bib, lista.curtidas, baixadas), todas) else 0
    val itens = plural(R.string.prompt_itens__one, R.string.prompt_itens__other, faixas.size)
    val comentario = "# " + when {
        aberta != null -> itens + if (escondidas > 0) " · " + stringResource(R.string.prompt_foraDaLista, escondidas.toString()) else ""
        bib.noIndice -> plural(R.string.prompt_playlists__one, R.string.prompt_playlists__other, bib.playlists.size)
        else -> itens
    }
    val comando = if (aberta != null) stringResource(R.string.cmd_lsPlaylist, aberta.nome) else stringResource(R.string.cmd_ls, nomeDoRecorte(bib.recorte))
    val vazio = vazioDaBiblioteca(bib.recorte, usuario, publicoDesligado, escondidas, aberta != null)
    Aba {
        TabScaffold(quem(usuario), stringResource(R.string.cwd_library), comentario, comando = comando, aviso = avisoDeVisitante(usuario, lista.aoEntrar))
        val visiveis = recortesVisiveis(usuario)
        val nomes = visiveis.map { "--" + nomeDoRecorte(it) }
        Segments(nomes, visiveis.indexOf(bib.recorte), { acoes.mudarRecorte(visiveis[it]) })
        when {
            bib.noIndice -> {
                Column {
                    bib.playlists.forEach { p ->
                        PlaylistIndexItem(p.nome, plural(R.string.playlist_faixas__one, R.string.playlist_faixas__other, p.itens.size), { acoes.abrirPlaylist(p.id) })
                    }
                    if (usuario != null) PlaylistIndexAction { Link(stringResource(R.string.playlist_nova), acoes.novaPlaylist) }
                }
                if (bib.playlists.isEmpty()) EmptyLine(vazio)
            }
            else -> {
                // Enviar é trabalho de acervo, e só de quem pode: os outros nem veem o painel.
                if (bib.recorte == Recorte.Acervo && podeEnviar(usuario)) PainelDeEnvio(bib, acoes)
                if (aberta != null) {
                    AcaoComPergunta(stringResource(R.string.playlist_apagarBotao), stringResource(R.string.playlist_apagar), acoes.apagar) {
                        Link(stringResource(R.string.playlist_renomear), acoes.renomear, Modifier.padding(end = Espaco.e10))
                    }
                }
                if (bib.recorte == Recorte.History && usuario != null && faixas.isNotEmpty()) {
                    AcaoComPergunta(stringResource(R.string.historico_limpar), stringResource(R.string.historico_limparPergunta), acoes.limparHistorico)
                }
                when {
                    faixas.isNotEmpty() -> Faixas(faixas, todas, lista)
                    estado.carregando -> EmptyLine(stringResource(R.string.lista_carregando))
                    else -> EmptyLine(vazio)
                }
            }
        }
    }
}

@Composable
private fun estadoDaLinha(item: ItemDeEnvio): EstadoDoEnvio = when (item.fase) {
    FaseDoEnvio.Preparando -> EstadoDoEnvio.Processando(stringResource(R.string.upload_preparando))
    FaseDoEnvio.Enviando -> EstadoDoEnvio.Enviando((item.fracao * 100).toInt())
    FaseDoEnvio.Baixando -> EstadoDoEnvio.Processando(stringResource(R.string.upload_baixando))
    FaseDoEnvio.Processando -> EstadoDoEnvio.Processando(stringResource(R.string.upload_processando))
    FaseDoEnvio.Pronto -> EstadoDoEnvio.Pronto(stringResource(R.string.upload_pronto))
    FaseDoEnvio.Erro -> EstadoDoEnvio.Erro(
        if ((item.erro as? ErroDaApi)?.status == 401) stringResource(R.string.upload_sessaoExpirou)
        else LocalContext.current.textoDoErro(item.erro ?: IllegalStateException()),
    )
}

/** O envio para o acervo: o link que chegou de outro app, as duas entradas e a fila. */
@Composable
private fun PainelDeEnvio(bib: EstadoDaBiblioteca, acoes: AcoesDaBiblioteca) {
    bib.link?.let {
        LinkNotice(
            stringResource(R.string.link_compartilhado), rotuloDoLink(it),
            stringResource(R.string.link_adicionar), stringResource(R.string.link_ignorar), acoes.aceitarLink, acoes.ignorarLink,
        )
    }
    UploadPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e10)) {
            Link(stringResource(R.string.upload_adicionarArquivo), acoes.escolherArquivos)
            Link(stringResource(R.string.upload_adicionarLink), acoes.colarLink)
            if (bib.envios.any { !it.emAndamento }) Link(stringResource(R.string.playlist_limpar), acoes.limparEnvios, tom = TomDoLink.Quieto)
        }
        if (bib.envios.isNotEmpty()) {
            Panel { bib.envios.forEachIndexed { i, item -> UploadRow(item.nome, estadoDaLinha(item), ultima = i == bib.envios.lastIndex) } }
        }
    }
}

/** A folha que pede um nome: playlist nova, ou o nome novo de uma que existe. */
@Composable
fun FolhaDoNome(
    rotulo: String, nomeAcessivel: String, inicial: String, dica: String, acao: String,
    aoConfirmar: (String) -> Unit, aoFechar: () -> Unit, campo: String = "name:",
) {
    var nome by remember { mutableStateOf(inicial) }
    val confirmar = { if (nome.isNotBlank()) aoConfirmar(nome.trim()) }
    // A folha só existe para digitar: o campo já nasce com o foco e o teclado aberto.
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    // O teclado não pode cobrir o campo: a folha sobe com ele.
    BottomSheet(rotulo, nomeAcessivel, aoFechar, Modifier.imePadding()) {
        TextField(campo, nome, { nome = it }, Modifier.focusRequester(foco), dica = dica, acaoDoTeclado = ImeAction.Done, aoConfirmar = confirmar)
        Spacer(Modifier.height(Espaco.e14))
        Button(acao, confirmar, habilitado = nome.isNotBlank(), bloco = true)
    }
}

/**
 * A barra das faixas marcadas. Fora de uma playlist, guarda as marcadas numa; dentro de uma, tira
 * dela e, com uma só marcada, sobe e desce a faixa na ordem.
 */
@Composable
fun BarraDeSelecao(
    n: Int, naPlaylist: Boolean, aoMover: (Int) -> Unit, aoAdicionar: () -> Unit, aoTirar: () -> Unit, aoLimpar: () -> Unit,
    /** Presente quando todas as marcadas são faixas que a própria conta enviou. */
    aoApagar: (() -> Unit)? = null,
) {
    // Apagar do acervo não tem volta: fica numa linha só sua, longe do toque distraído.
    if (aoApagar != null) {
        Row(Modifier.fillMaxWidth().background(Ondas.cores.surface).linha(Ondas.cores.neutro800, emCima = true).padding(horizontal = Espaco.e16)) {
            Link(stringResource(R.string.acervo_apagar), aoApagar, tom = TomDoLink.Perigo)
        }
    }
    SelectionBar(plural(R.string.playlist_marcadas__one, R.string.playlist_marcadas__other, n)) {
        if (naPlaylist) {
            if (n == 1) {
                Seta("↑", stringResource(R.string.playlist_subir)) { aoMover(-1) }
                Seta("↓", stringResource(R.string.playlist_descer)) { aoMover(1) }
            }
            Link(stringResource(R.string.playlist_remover), aoTirar)
        } else {
            Link(stringResource(R.string.playlist_adicionar), aoAdicionar)
        }
        Link(stringResource(R.string.playlist_limpar), aoLimpar, tom = TomDoLink.Quieto)
    }
}

/** Uma seta de mover: o desenho é o caractere, mas o leitor de tela ouve o que ela faz. */
@Composable
private fun Seta(desenho: String, descricao: String, aoTocar: () -> Unit) {
    Link(desenho, aoTocar, Modifier.clearAndSetSemantics { contentDescription = descricao; role = Role.Button; onClick { aoTocar(); true } })
}
