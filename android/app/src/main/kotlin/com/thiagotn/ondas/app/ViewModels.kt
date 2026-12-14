package com.thiagotn.ondas.app

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.R
import android.net.Uri
import com.thiagotn.ondas.dados.AparenciaRepo
import com.thiagotn.ondas.dados.ArquivoParaEnviar
import com.thiagotn.ondas.dados.ImagemDeFundo
import com.thiagotn.ondas.dominio.OPACIDADE_AO_ENVIAR
import com.thiagotn.ondas.dominio.OPACIDADE_MAX
import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.Uso
import com.thiagotn.ondas.dados.Envios
import com.thiagotn.ondas.dados.BibliotecaRepo
import com.thiagotn.ondas.dados.CatalogoRepo
import com.thiagotn.ondas.dados.Falha
import com.thiagotn.ondas.dados.Historico
import com.thiagotn.ondas.dados.Preferencias
import com.thiagotn.ondas.dados.ResultadoDoPedido
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.dominio.Catalogo
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.ItemDoHistorico
import com.thiagotn.ondas.dominio.LinkAchado
import com.thiagotn.ondas.dominio.acharLink
import com.thiagotn.ondas.dominio.Playlist
import com.thiagotn.ondas.dominio.moverNaOrdem
import com.thiagotn.ondas.dominio.SENHA_MINIMA
import com.thiagotn.ondas.offline.CHAVE_DO_BUFFER
import com.thiagotn.ondas.offline.OfflineRepo
import com.thiagotn.ondas.player.PlayerController
import com.thiagotn.ondas.player.Rede
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** O host do próprio ondas: o link de uma faixa daqui não é oferecido de volta como "link de música". */
private val HOST_PROPRIO = BuildConfig.API_BASE.substringAfter("://").substringBefore('/')

/** Um recado de passagem. Guarda a chave e os valores, não o texto: quem escreve é a tela, no idioma dela. */
sealed interface Recado {
    data class Frase(@StringRes val id: Int, val valores: List<String> = emptyList()) : Recado

    /** O plural do core: só `1` é singular. O número é o primeiro valor da frase. */
    data class Plural(@StringRes val um: Int, @StringRes val outros: Int, val n: Int, val valores: List<String> = emptyList()) : Recado

    data class Erro(val erro: Throwable) : Recado
}

/** `carregando` = primeira carga, ainda sem nada; `atualizando` = há lista na tela e outra a caminho. */
data class EstadoDoCatalogo(val catalogo: Catalogo? = null, val carregando: Boolean = true, val atualizando: Boolean = false, val erro: Throwable? = null)

/** O estado que atravessa o app: quem está usando, o tema e o catálogo. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val sessaoRepo: SessaoRepo,
    private val catalogoRepo: CatalogoRepo,
    private val prefs: Preferencias,
    val player: PlayerController,
    private val historico: Historico,
    private val bibliotecaRepo: BibliotecaRepo,
    private val offlineRepo: OfflineRepo,
    private val envios: Envios,
    private val aparenciaRepo: AparenciaRepo,
    private val imagemDeFundo: ImagemDeFundo,
    rede: Rede,
) : ViewModel() {
    val sessao = sessaoRepo.estado

    /** Curtidas e playlists da conta. */
    val biblioteca = bibliotecaRepo.estado

    private val _ouvidas = MutableStateFlow<List<ItemDoHistorico>>(emptyList())

    /** O histórico da conta, do mais recente para o mais antigo. */
    val ouvidas: StateFlow<List<ItemDoHistorico>> = _ouvidas.asStateFlow()

    private val _recados = MutableSharedFlow<Recado>(extraBufferCapacity = 8)

    /** O que a tela diz de passagem: o que deu certo, o que não deu e por quê. */
    val recados: SharedFlow<Recado> = _recados.asSharedFlow()

    /** O que foi escolhido de aparência. `null` até o disco responder: a primeira tela já nasce no tema da pessoa. */
    val aparencia: StateFlow<Prefs?> = aparenciaRepo.escolhas

    /** O idioma trocou: a Activity nasce de novo para os textos mudarem. */
    val idiomaMudou = aparenciaRepo.idiomaMudou

    /** A imagem de fundo deste aparelho; a versão é `0` quando não há. */
    val arquivoDoFundo = imagemDeFundo.arquivo
    val versaoDoFundo = imagemDeFundo.versao

    private val _uso = MutableStateFlow<Uso?>(null)

    /** Quanto do acervo a conta ocupa. `null` enquanto o servidor não respondeu. */
    val uso: StateFlow<Uso?> = _uso.asStateFlow()

    private val _catalogo = MutableStateFlow(EstadoDoCatalogo())
    val catalogo: StateFlow<EstadoDoCatalogo> = _catalogo.asStateFlow()

    private var recarga: Job? = null

    init {
        viewModelScope.launch { sessaoRepo.restaurar() }
        viewModelScope.launch { aparenciaRepo.iniciar() }
        // O uso do acervo é de uma conta: outra que entre não vê o número da anterior.
        viewModelScope.launch { sessaoRepo.estado.map { it.usuario?.email }.distinctUntilChanged().collect { _uso.value = null } }
        // O catálogo depende de quem pergunta (acervo da conta, catálogo público ligado ou não); renomear a
        // conta ou trocar o tema dela muda o usuário, mas não a lista.
        viewModelScope.launch {
            sessaoRepo.estado.filter { it.restaurada && !it.pedeLogin }.map { it.usuario?.let { u -> listOf(u.email ?: u.nome, u.publico, u.podeEnviar) } }.distinctUntilChanged().collectLatest {
                _catalogo.value = EstadoDoCatalogo()
                _ouvidas.value = emptyList()
                carregar()
            }
        }
    }

    private suspend fun carregar() {
        try {
            val usuario = sessaoRepo.estado.value.usuario
            val catalogo = catalogoRepo.carregar(usuario)
            _catalogo.value = EstadoDoCatalogo(catalogo, carregando = false)
            // O player anda pelo catálogo, e a retomada da última sessão espera por ele.
            player.definirCatalogo(catalogo.faixas, usuario)
            historico.aoMudarFaixas(catalogo.faixas, atualizando = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _catalogo.update { it.copy(carregando = false, atualizando = false, erro = e) }
        }
    }

    fun recarregar() {
        if (recarga?.isActive == true || _catalogo.value.carregando) return
        _catalogo.update { it.copy(atualizando = true, erro = null) }
        recarga = viewModelScope.launch { carregar() }
    }

    // ── offline ──

    /** O que está no aparelho e o que está sendo baixado. */
    val offline = offlineRepo.estado
    val avisosDoDownload = offlineRepo.avisos

    /** Falso quando o aparelho está sem rede: a tela mostra a linha de status. */
    val online = rede.online

    private val _buffer = MutableStateFlow(true)

    /** O smart buffer: guardar no aparelho a próxima faixa da fila. */
    val buffer: StateFlow<Boolean> = _buffer.asStateFlow()

    // Depois do campo, não no `init` lá de cima: este bloco roda na hora e o campo precisa existir.
    init {
        viewModelScope.launch { _buffer.value = prefs.ler(CHAVE_DO_BUFFER) != "0" }
    }

    /** Baixa a faixa; se já está no aparelho, remove. */
    fun baixar(faixa: Faixa) = offlineRepo.alternar(faixa)

    fun limparDownloads() {
        viewModelScope.launch { offlineRepo.limpar() }
    }

    fun alternarBuffer() {
        val ligado = !_buffer.value
        _buffer.value = ligado
        viewModelScope.launch { prefs.gravar(CHAVE_DO_BUFFER, if (ligado) null else "0") }
    }

    // ── acervo: envio, link e remoção ──

    /** A fila de envio: arquivos e links a caminho do acervo. */
    val itensDeEnvio = envios.itens

    private val _link = MutableStateFlow<LinkAchado?>(null)

    /** Um link de música que chegou pelo "Compartilhar" e espera a pessoa decidir. */
    val linkRecebido: StateFlow<LinkAchado?> = _link.asStateFlow()

    // Depois dos campos: este bloco roda na hora.
    init {
        // Cada faixa que entra no acervo aparece na lista sem a pessoa pedir.
        viewModelScope.launch { envios.prontos.collect { recarregar() } }
    }

    fun enviar(arquivos: List<ArquivoParaEnviar>) = envios.enviar(arquivos)

    fun limparEnvios() = envios.limparConcluidos()

    /** O texto que outro app compartilhou. Sem link de faixa nele, a tela diz que não achou. */
    fun receberTexto(texto: String) {
        val link = acharLink(texto, HOST_PROPRIO)
        if (link == null) _recados.tryEmit(Recado.Frase(R.string.upload_semLink)) else _link.value = link
    }

    /** O link colado à mão em `[+ link]`. Devolve `false` se não havia link de faixa no texto. */
    fun adicionarLinkColado(texto: String): Boolean {
        val link = acharLink(texto, HOST_PROPRIO)
        if (link == null) {
            _recados.tryEmit(Recado.Frase(R.string.upload_semLink))
            return false
        }
        envios.adicionarLink(link)
        return true
    }

    fun aceitarLink() {
        val link = _link.value ?: return
        _link.value = null
        envios.adicionarLink(link)
        _recados.tryEmit(Recado.Frase(R.string.link_naFila))
    }

    /** `motivo`: a conta não pode enviar, e a tela explica por que o link não foi oferecido. */
    fun ignorarLink(motivo: Recado? = null) {
        _link.value = null
        motivo?.let(_recados::tryEmit)
    }

    /** Apaga faixas do acervo. A faixa leva junto o que apontava para ela: curtida, playlist, download. */
    fun apagarDoAcervo(ids: List<String>) {
        viewModelScope.launch {
            val (apagadas, falha) = bibliotecaRepo.apagarDoAcervo(ids)
            if (apagadas.isNotEmpty()) {
                val fora = apagadas.toSet()
                if (player.estado.value.curId in fora) player.encerrar()
                offlineRepo.esquecer(fora)
                // A lista perde as linhas na hora; a releitura confirma.
                _catalogo.update { e -> e.copy(catalogo = e.catalogo?.let { c -> c.copy(faixas = c.faixas.filter { it.id !in fora }, acervo = (c.acervo - fora.size).coerceAtLeast(0)) }) }
                recarregar()
            }
            _recados.emit(
                falha?.let { recadoDa(it, R.string.semRede_faixaNaoApagada) }
                    ?: Recado.Plural(R.string.toast_faixasApagadas__one, R.string.toast_faixasApagadas__other, apagadas.size),
            )
        }
    }

    // ── biblioteca ──

    fun curtir(id: String) {
        viewModelScope.launch { if (!bibliotecaRepo.alternarCurtida(id)) _recados.emit(Recado.Frase(R.string.toast_curtirExigeConta)) }
    }

    fun carregarHistorico() {
        viewModelScope.launch { historico.listar()?.let { _ouvidas.value = it } }
    }

    fun limparHistorico() {
        viewModelScope.launch {
            if (historico.limpar()) {
                _ouvidas.value = emptyList()
                _recados.emit(Recado.Frase(R.string.toast_historicoLimpo))
            } else {
                _recados.emit(Recado.Frase(R.string.semRede_historicoNaoLimpo))
            }
        }
    }

    private fun recadoDa(falha: Falha, @StringRes semRede: Int): Recado = when (falha) {
        is Falha.Recusa -> Recado.Erro(falha.erro)
        Falha.SessaoExpirada -> Recado.Frase(R.string.toast_sessaoExpirada)
        Falha.SemRede -> Recado.Frase(semRede)
    }

    /** Uma escrita de playlist: diz o que deu certo, ou por que não deu. */
    private fun escrever(@StringRes semRede: Int, feito: Recado, acao: suspend () -> Falha?) {
        viewModelScope.launch { _recados.emit(acao()?.let { recadoDa(it, semRede) } ?: feito) }
    }

    /** Cria a playlist e, se há faixas marcadas, já nasce com elas dentro. */
    fun criarPlaylist(nome: String, faixas: List<String>) {
        viewModelScope.launch {
            bibliotecaRepo.criarPlaylist(nome)?.let { return@launch _recados.emit(recadoDa(it, R.string.semRede_playlistNaoCriada)) }
            val nova = bibliotecaRepo.estado.value.playlists.firstOrNull { it.nome == nome }
            if (faixas.isEmpty() || nova == null) return@launch _recados.emit(Recado.Frase(R.string.toast_playlistCriada, listOf(nome)))
            _recados.emit(bibliotecaRepo.adicionar(nova.id, faixas)?.let { recadoDa(it, R.string.semRede_faixasNaoEntraram) } ?: paraPlaylist(faixas.size, nome))
        }
    }

    private fun paraPlaylist(n: Int, nome: String) = Recado.Plural(R.string.toast_faixasParaPlaylist__one, R.string.toast_faixasParaPlaylist__other, n, listOf(nome))

    fun adicionarAPlaylist(playlist: Playlist, faixas: List<String>) =
        escrever(R.string.semRede_faixasNaoEntraram, paraPlaylist(faixas.size, playlist.nome)) { bibliotecaRepo.adicionar(playlist.id, faixas) }

    fun tirarDaPlaylist(playlist: Playlist, faixas: List<String>) = escrever(
        R.string.semRede_faixasNaoSairam,
        Recado.Plural(R.string.toast_faixasTiradas__one, R.string.toast_faixasTiradas__other, faixas.size),
    ) { bibliotecaRepo.remover(playlist.id, faixas) }

    fun renomearPlaylist(playlist: Playlist, nome: String) =
        escrever(R.string.semRede_nomeNaoMudou, Recado.Frase(R.string.toast_playlistRenomeada, listOf(nome))) { bibliotecaRepo.renomearPlaylist(playlist.id, nome) }

    fun apagarPlaylist(playlist: Playlist) =
        escrever(R.string.semRede_playlistNaoApagada, Recado.Frase(R.string.toast_playlistApagada, listOf(playlist.nome))) { bibliotecaRepo.apagarPlaylist(playlist.id) }

    /** Sobe ou desce uma faixa na playlist. Na ponta, nada acontece. */
    fun moverNaPlaylist(playlist: Playlist, faixa: String, dir: Int) {
        val nova = moverNaOrdem(playlist.itens, faixa, dir)
        if (nova == playlist.itens) return
        bibliotecaRepo.mover(playlist.id, nova) { falha -> _recados.tryEmit(recadoDa(falha, R.string.semRede_ordemNaoSalva)) }
    }

    // ── aparência ──

    fun mudarTema(id: String) = aparenciaRepo.mudar(Prefs(tema = id))

    fun mudarAparencia(mudanca: Prefs) = aparenciaRepo.mudar(mudanca)

    /** A imagem escolhida vira o fundo; se ele estava opaco, ganha a transparência que a deixa aparecer. */
    fun escolherImagemDeFundo(uri: Uri) {
        viewModelScope.launch {
            if (!imagemDeFundo.guardar(uri)) return@launch _recados.emit(Recado.Frase(R.string.toast_falhaLerImagem))
            val opaco = (aparencia.value?.opacity ?: OPACIDADE_MAX) >= OPACIDADE_MAX
            aparenciaRepo.mudar(Prefs(wall = "imagem", opacity = if (opaco) OPACIDADE_AO_ENVIAR else null))
        }
    }

    // ── a conta administrando a si mesma ──

    fun carregarUso() {
        viewModelScope.launch { _uso.value = sessaoRepo.uso() }
    }

    /** Uma escrita na conta: `aoTerminar(null)` se deu certo, ou com o erro, que a folha mostra junto ao campo. */
    private fun naConta(feito: Recado?, aoTerminar: (Throwable?) -> Unit, acao: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                acao()
                feito?.let { _recados.emit(it) }
                aoTerminar(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aoTerminar(e)
            }
        }
    }

    fun renomearConta(nome: String, aoTerminar: (Throwable?) -> Unit) =
        naConta(Recado.Frase(R.string.toast_nomeSalvo), aoTerminar) { sessaoRepo.renomear(nome) }

    fun trocarSenha(atual: String, nova: String, aoTerminar: (Throwable?) -> Unit) =
        naConta(Recado.Frase(R.string.toast_senhaTrocada), aoTerminar) { sessaoRepo.trocarSenha(atual, nova) }

    /** Não tem volta. Os downloads ficam, como ao sair: são do aparelho. */
    fun apagarConta(senha: String, aoTerminar: (Throwable?) -> Unit) = naConta(null, aoTerminar) { sessaoRepo.apagarConta(senha) }

    /** Liga ou desliga o catálogo público na lista. Primeiro o servidor: se falha, a lista não muda sozinha. */
    fun alternarCatalogoPublico() {
        val usuario = sessao.value.usuario ?: return
        viewModelScope.launch {
            try {
                sessaoRepo.definirPublico(usuario.publico == false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _recados.emit(Recado.Frase(R.string.toast_falhaCatalogo))
            }
        }
    }

    fun sair() {
        viewModelScope.launch { sessaoRepo.sair() }
    }
}

data class EstadoDoLogin(val email: String = "", val senha: String = "", val erro: Throwable? = null, val ocupado: Boolean = false)

@HiltViewModel
class LoginViewModel @Inject constructor(private val sessao: SessaoRepo) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoDoLogin())
    val estado: StateFlow<EstadoDoLogin> = _estado.asStateFlow()

    fun mudarEmail(v: String) = _estado.update { it.copy(email = v, erro = null) }

    fun mudarSenha(v: String) = _estado.update { it.copy(senha = v, erro = null) }

    fun entrar() {
        val e = _estado.value
        if (e.ocupado) return
        _estado.update { it.copy(ocupado = true, erro = null) }
        viewModelScope.launch {
            try {
                sessao.entrar(e.email, e.senha)
                _estado.value = EstadoDoLogin()
            } catch (c: CancellationException) {
                throw c
            } catch (erro: Exception) {
                _estado.update { it.copy(ocupado = false, erro = erro) }
            }
        }
    }

    fun seguirComoVisitante() {
        viewModelScope.launch { sessao.seguirComoVisitante() }
    }
}

data class EstadoDoCadastro(
    val nome: String = "",
    val email: String = "",
    val senha: String = "",
    val mensagem: String = "",
    val erro: Throwable? = null,
    val ocupado: Boolean = false,
    /** O pedido entrou em análise: a tela troca o formulário pelo recado. */
    val recebido: Boolean = false,
) {
    val podeEnviar: Boolean get() = !ocupado && nome.isNotBlank() && email.isNotBlank() && senha.length >= SENHA_MINIMA
}

@HiltViewModel
class CadastroViewModel @Inject constructor(private val sessao: SessaoRepo) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoDoCadastro())
    val estado: StateFlow<EstadoDoCadastro> = _estado.asStateFlow()

    fun mudar(transforma: (EstadoDoCadastro) -> EstadoDoCadastro) = _estado.update { transforma(it).copy(erro = null) }

    fun recomecar() {
        _estado.value = EstadoDoCadastro()
    }

    fun enviar() {
        val e = _estado.value
        if (!e.podeEnviar) return
        _estado.update { it.copy(ocupado = true, erro = null) }
        viewModelScope.launch {
            try {
                val r = sessao.pedirConta(e.nome, e.email, e.senha, e.mensagem)
                // Aprovada na hora já saiu logada: a sessão mudou e esta tela some sozinha.
                _estado.value = EstadoDoCadastro(recebido = r is ResultadoDoPedido.EmAnalise)
            } catch (c: CancellationException) {
                throw c
            } catch (erro: Exception) {
                _estado.update { it.copy(ocupado = false, erro = erro) }
            }
        }
    }
}
