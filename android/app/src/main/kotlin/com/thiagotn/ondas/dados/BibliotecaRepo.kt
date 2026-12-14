package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.FilaDeCurtidas
import com.thiagotn.ondas.dominio.Playlist
import com.thiagotn.ondas.dominio.aplicarFilaDeCurtidas
import com.thiagotn.ondas.dominio.enfileirarCurtida
import com.thiagotn.ondas.dominio.semOQueSubiu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Response

data class Biblioteca(val curtidas: Set<String> = emptySet(), val playlists: List<Playlist> = emptyList())

/** Uma escrita que não deu certo: a recusa da API (com código), a sessão vencida, ou a falta de rede. */
sealed interface Falha {
    data class Recusa(val erro: ErroDaApi) : Falha
    data object SessaoExpirada : Falha
    data object SemRede : Falha
}

private const val CHAVE_CURTIDAS = "likes"
private const val CHAVE_FILA = "likes-fila"

/**
 * Curtidas e playlists da conta: o porte de `app/likes.ts` e `app/playlists.ts` da PWA.
 *
 * Curtir é otimista e funciona sem rede: a marca muda na hora, a intenção entra numa fila guardada
 * no aparelho e sobe quando der. Playlist é escrita direta: sem rede, a tela é avisada e nada muda.
 */
class BibliotecaRepo(
    private val api: OndasApi,
    private val guarda: GuardaDeTexto,
    private val logado: () -> Boolean,
    private val aoExpirar: suspend () -> Unit,
    private val escopo: CoroutineScope,
    private val esperaMs: Long = 400,
) {
    private val _estado = MutableStateFlow(Biblioteca())
    val estado: StateFlow<Biblioteca> = _estado.asStateFlow()

    private var fila: FilaDeCurtidas? = null
    private var agendado: Job? = null
    private val subida = Mutex()
    private var ordemPendente: Pair<String, List<String>>? = null
    private var ordemAgendada: Job? = null

    private inline fun <reified T> ler(texto: String?): T? = texto?.let { runCatching { JsonDaApi.decodeFromString<T>(it) }.getOrNull() }

    private suspend fun filaAtual(): FilaDeCurtidas = fila ?: (ler<FilaDeCurtidas>(guarda.ler(CHAVE_FILA)) ?: FilaDeCurtidas()).also { fila = it }

    private suspend fun gravarFila(nova: FilaDeCurtidas) {
        fila = nova
        guarda.gravar(CHAVE_FILA, if (nova.vazia) null else JsonDaApi.encodeToString(nova))
    }

    private suspend fun gravarCurtidas(ids: List<String>) {
        _estado.update { it.copy(curtidas = ids.toSet()) }
        guarda.gravar(CHAVE_CURTIDAS, JsonDaApi.encodeToString(ids))
    }

    private suspend fun <T> pedir(bloco: suspend () -> Response<T>): Response<T>? = try {
        bloco()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Na entrada: o que o aparelho já sabe aparece na hora; o servidor confirma em seguida. */
    suspend fun iniciar() {
        if (!logado()) return esquecer()
        val guardadas = ler<List<String>>(guarda.ler(CHAVE_CURTIDAS)).orEmpty()
        _estado.update { it.copy(curtidas = aplicarFilaDeCurtidas(guardadas, filaAtual()).toSet()) }
        sincronizar()
        carregarPlaylists()
    }

    /** Sair da conta: curtidas e playlists são dela, não do aparelho. */
    suspend fun esquecer() {
        agendado?.cancel()
        ordemAgendada?.cancel()
        ordemPendente = null
        gravarFila(FilaDeCurtidas())
        guarda.gravar(CHAVE_CURTIDAS, null)
        _estado.value = Biblioteca()
    }

    // ── curtidas ──

    /** Curte ou descurte, na hora. `false` = visitante: curtir exige conta. */
    suspend fun alternarCurtida(id: String): Boolean {
        if (!logado()) return false
        val curtir = id !in _estado.value.curtidas
        _estado.update { it.copy(curtidas = if (curtir) it.curtidas + id else it.curtidas - id) }
        guarda.gravar(CHAVE_CURTIDAS, JsonDaApi.encodeToString(_estado.value.curtidas.toList()))
        gravarFila(enfileirarCurtida(filaAtual(), id, curtir))
        // Vários toques seguidos sobem num pedido só.
        agendado?.cancel()
        agendado = escopo.launch { delay(esperaMs); sincronizar() }
        return true
    }

    /** Sobe a fila (ou só lê, se ela está vazia) e adota o que o servidor responde. */
    suspend fun sincronizar() {
        if (!logado()) return
        subida.withLock {
            val enviada = filaAtual()
            val r = pedir { if (enviada.vazia) api.curtidas() else api.aplicarCurtidas(enviada) } ?: return
            if (r.code() == 401) return aoExpirar()
            if (!r.isSuccessful) return
            // O que a pessoa fez enquanto o pedido estava no ar continua na fila, e por cima da resposta.
            val sobrou = semOQueSubiu(filaAtual(), enviada)
            gravarFila(sobrou)
            gravarCurtidas(aplicarFilaDeCurtidas(r.body()?.ids.orEmpty(), sobrou))
        }
    }

    // ── playlists ──

    suspend fun carregarPlaylists() {
        if (!logado()) return
        val r = pedir { api.playlists() } ?: return
        if (r.code() == 401) return aoExpirar()
        if (r.isSuccessful) _estado.update { it.copy(playlists = r.body()?.playlists.orEmpty()) }
    }

    private suspend fun escrever(acao: suspend () -> Response<RespostaDePlaylists>): Falha? {
        val r = pedir(acao) ?: return Falha.SemRede
        if (r.code() == 401) { aoExpirar(); return Falha.SessaoExpirada }
        if (!r.isSuccessful) return Falha.Recusa(erroDe(r, "falha_playlist", "playlists responderam ${r.code()}"))
        _estado.update { it.copy(playlists = r.body()?.playlists.orEmpty()) }
        return null
    }

    suspend fun criarPlaylist(nome: String): Falha? = escrever { api.criarPlaylist(NomeDePlaylist(nome)) }

    suspend fun renomearPlaylist(id: String, nome: String): Falha? = escrever { api.renomearPlaylist(id, NomeDePlaylist(nome)) }

    suspend fun apagarPlaylist(id: String): Falha? = escrever { api.apagarPlaylist(id) }

    suspend fun adicionar(id: String, faixas: List<String>): Falha? = escrever { api.mudarItensDaPlaylist(id, MudancaDeItens(add = faixas)) }

    suspend fun remover(id: String, faixas: List<String>): Falha? = escrever { api.mudarItensDaPlaylist(id, MudancaDeItens(remove = faixas)) }

    /**
     * Apaga faixas do acervo, uma a uma, e para na primeira que falhar. Devolve as que saíram e, se
     * houve, a falha. A faixa leva junto as curtidas e os itens de playlist: a biblioteca é relida.
     */
    suspend fun apagarDoAcervo(ids: List<String>): Pair<List<String>, Falha?> {
        val apagadas = mutableListOf<String>()
        var falha: Falha? = null
        for (id in ids) {
            val r = pedir { api.removerDoAcervo(id) }
            falha = when {
                r == null -> Falha.SemRede
                r.code() == 401 -> { aoExpirar(); Falha.SessaoExpirada }
                !r.isSuccessful -> Falha.Recusa(erroDe(r, "falha_acervo", "o acervo respondeu ${r.code()}"))
                else -> null
            }
            if (falha != null) break
            apagadas += id
        }
        if (apagadas.isNotEmpty() && falha != Falha.SessaoExpirada) {
            sincronizar()
            carregarPlaylists()
        }
        return apagadas to falha
    }

    /**
     * A ordem nova vale na tela na hora e sobe depois de uma pausa: subir uma faixa cinco posições
     * são cinco toques e um pedido. `aoFalhar` é chamado se o servidor não aceitou; a lista volta a
     * ser a dele.
     */
    fun mover(id: String, ordem: List<String>, aoFalhar: (Falha) -> Unit) {
        _estado.update { b -> b.copy(playlists = b.playlists.map { if (it.id == id) it.copy(itens = ordem) else it }) }
        ordemPendente = id to ordem
        ordemAgendada?.cancel()
        ordemAgendada = escopo.launch {
            delay(esperaMs)
            val (alvo, nova) = ordemPendente ?: return@launch
            ordemPendente = null
            escrever { api.mudarItensDaPlaylist(alvo, MudancaDeItens(ordem = nova)) }?.let { aoFalhar(it); carregarPlaylists() }
        }
    }
}
