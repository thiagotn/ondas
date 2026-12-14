package com.thiagotn.ondas.offline

import com.thiagotn.ondas.dominio.Faixa
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A chave da preferência do smart buffer. Ligado é o padrão: só o desligado fica gravado (`"0"`). */
const val CHAVE_DO_BUFFER = "buffer"

/** O que está no aparelho (id → bytes) e o que está a caminho (id → progresso de 0 a 1). */
data class EstadoOffline(val baixadas: Map<String, Long> = emptyMap(), val baixando: Map<String, Float> = emptyMap()) {
    val bytes: Long get() = baixadas.values.sum()
}

/** O que a tela diz de passagem sobre um download. */
sealed interface AvisoDoDownload {
    data object Salva : AvisoDoDownload
    data object BufferSalvo : AvisoDoDownload
    data object Removida : AvisoDoDownload
    data object ConecteParaBaixar : AvisoDoDownload
    data object SemEspaco : AvisoDoDownload
    data object Falha : AvisoDoDownload
    data class Apagados(val bytes: Long) : AvisoDoDownload
}

/**
 * Baixar, remover e o smart buffer: o porte de `download` em `controller.ts`.
 *
 * O download roda no escopo do processo, não no da tela: sair do app com a música tocando não o
 * interrompe. O smart buffer é o mesmo download, calado: sem aviso de falha, porque ninguém pediu.
 */
class OfflineRepo(private val store: OfflineStore, private val escopo: CoroutineScope, private val temRede: () -> Boolean) {
    private val _estado = MutableStateFlow(EstadoOffline())
    val estado: StateFlow<EstadoOffline> = _estado.asStateFlow()

    private val _avisos = MutableSharedFlow<AvisoDoDownload>(extraBufferCapacity = 8)
    val avisos: SharedFlow<AvisoDoDownload> = _avisos.asSharedFlow()

    /** Na abertura: a tela passa a saber o que já está no aparelho. */
    suspend fun iniciar() {
        val noDisco = withContext(Dispatchers.IO) { store.reconciliar() }
        _estado.update { it.copy(baixadas = noDisco) }
    }

    /** O endereço do arquivo da faixa, para o player tocar sem rede. */
    fun arquivoLocal(faixa: Faixa): String? = if (faixa.id in _estado.value.baixadas) store.local(faixa.id)?.toURI()?.toString() else null

    private fun saiuDaFila(id: String) = _estado.update { it.copy(baixando = it.baixando - id) }

    /**
     * Baixa a faixa; se ela já está no aparelho, remove. `silencioso` é o smart buffer: nunca remove,
     * tenta mesmo sem rede aparente e não avisa quando falha.
     */
    fun alternar(faixa: Faixa, silencioso: Boolean = false) {
        val id = faixa.id
        val e = _estado.value
        if (id in e.baixadas) {
            if (silencioso) return
            escopo.launch {
                withContext(Dispatchers.IO) { store.remover(id) }
                _estado.update { it.copy(baixadas = it.baixadas - id) }
                _avisos.emit(AvisoDoDownload.Removida)
            }
            return
        }
        if (id in e.baixando) return
        if (!silencioso && !temRede()) {
            _avisos.tryEmit(AvisoDoDownload.ConecteParaBaixar)
            return
        }
        _estado.update { it.copy(baixando = it.baixando + (id to 0f)) }
        escopo.launch {
            try {
                val bytes = if (faixa.stream.isEmpty()) {
                    // Faixa do catálogo demo: não há áudio para baixar, só o gesto.
                    for (passo in 1..8) {
                        delay(160)
                        _estado.update { it.copy(baixando = it.baixando + (id to passo / 8f)) }
                    }
                    withContext(Dispatchers.IO) { store.marcar(id) }
                    faixa.duracao * 16_000L
                } else {
                    store.baixar(id, faixa.stream) { p -> _estado.update { if (id in it.baixando) it.copy(baixando = it.baixando + (id to p)) else it } }
                }
                _estado.update { it.copy(baixando = it.baixando - id, baixadas = it.baixadas + (id to bytes)) }
                _avisos.emit(if (silencioso) AvisoDoDownload.BufferSalvo else AvisoDoDownload.Salva)
            } catch (c: CancellationException) {
                saiuDaFila(id)
                throw c
            } catch (_: SemEspaco) {
                saiuDaFila(id)
                if (!silencioso) _avisos.emit(AvisoDoDownload.SemEspaco)
            } catch (_: Exception) {
                saiuDaFila(id)
                if (!silencioso) _avisos.emit(AvisoDoDownload.Falha)
            }
        }
    }

    /** A faixa deixou de existir (foi apagada do acervo): o arquivo dela sai, sem aviso. */
    suspend fun esquecer(ids: Collection<String>) {
        val noAparelho = ids.filter { it in _estado.value.baixadas }
        if (noAparelho.isEmpty()) return
        withContext(Dispatchers.IO) { noAparelho.forEach(store::remover) }
        _estado.update { it.copy(baixadas = it.baixadas - noAparelho.toSet()) }
    }

    /** Apaga tudo o que foi baixado e diz quanto espaço voltou. */
    suspend fun limpar() {
        val antes = _estado.value.bytes
        withContext(Dispatchers.IO) { store.limpar() }
        _estado.update { it.copy(baixadas = emptyMap()) }
        _avisos.emit(AvisoDoDownload.Apagados(antes))
    }
}
