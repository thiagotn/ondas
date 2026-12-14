package com.thiagotn.ondas.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thiagotn.ondas.dados.CatalogoRepo
import com.thiagotn.ondas.dados.Historico
import com.thiagotn.ondas.dados.Preferencias
import com.thiagotn.ondas.dados.ResultadoDoPedido
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.dominio.Catalogo
import com.thiagotn.ondas.dominio.SENHA_MINIMA
import com.thiagotn.ondas.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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
) : ViewModel() {
    val sessao = sessaoRepo.estado

    /** `null` até o disco responder: a primeira tela já nasce no tema da pessoa. */
    val tema: StateFlow<String?> = prefs.tema.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _catalogo = MutableStateFlow(EstadoDoCatalogo())
    val catalogo: StateFlow<EstadoDoCatalogo> = _catalogo.asStateFlow()

    private var recarga: Job? = null

    init {
        viewModelScope.launch { sessaoRepo.restaurar() }
        // O catálogo depende de quem pergunta (acervo da conta, catálogo público ligado ou não).
        viewModelScope.launch {
            sessaoRepo.estado.filter { it.restaurada && !it.pedeLogin }.map { it.usuario }.distinctUntilChanged().collectLatest {
                _catalogo.value = EstadoDoCatalogo()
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

    fun mudarTema(id: String) {
        viewModelScope.launch { prefs.gravarTema(id) }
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
