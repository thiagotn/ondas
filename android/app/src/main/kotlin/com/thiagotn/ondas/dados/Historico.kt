package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Amostra
import com.thiagotn.ondas.dominio.Efeito
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.ItemDoHistorico
import com.thiagotn.ondas.dominio.Marcador
import com.thiagotn.ondas.dominio.Observador
import com.thiagotn.ondas.dominio.Restauracao
import com.thiagotn.ondas.dominio.decidirRestauracao
import com.thiagotn.ondas.dominio.historicoComAFila
import com.thiagotn.ondas.dominio.marcadorDaAmostra
import com.thiagotn.ondas.dominio.observar
import com.thiagotn.ondas.dominio.posicaoDeRetomada
import com.thiagotn.ondas.player.EstadoDoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
data class EspelhoDoMarcador(val marcador: Marcador, val pendente: Boolean)

/** O que o histórico pede ao player: é assim que ele não precisa conhecê-lo. */
interface PlayerDoHistorico {
    fun armar(id: String, pos: Double): Boolean
    fun armadoEm(): String?
    fun curId(): String?
}

const val MAX_NA_FILA_DO_HISTORICO = 50
private const val CHAVE_MARCADOR = "marcador"
private const val CHAVE_FILA = "historico-fila"

/**
 * Onde a pessoa parou e o que ela ouviu: o porte de `packages/web/src/app/historico.ts`. Só vale
 * para quem tem conta. O aparelho guarda primeiro (espelho) e o servidor depois; sem rede, o que
 * não subiu fica pendente e sobe na próxima chance.
 */
class Historico(
    private val api: OndasApi,
    private val guarda: GuardaDeTexto,
    private val player: PlayerDoHistorico,
    private val logado: () -> Boolean,
    private val aoExpirar: suspend () -> Unit,
) {
    private var observador = Observador()
    private var espelho: EspelhoDoMarcador? = null
    private var fila: List<ItemDoHistorico>? = null
    private val subida = Mutex()
    private val subidaDoHistorico = Mutex()

    // A restauração da última sessão: o candidato (o marcador mais novo) e se já foi decidida.
    private var candidato: Marcador? = null
    private var resolvido = true
    private var faixas: List<Faixa> = emptyList()
    private var atualizando = false

    private suspend fun espelhar(novo: EspelhoDoMarcador) {
        espelho = novo
        guarda.gravar(CHAVE_MARCADOR, JsonDaApi.encodeToString(novo))
    }

    private suspend fun <T> pedir(bloco: suspend () -> T): T? = try {
        bloco()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // sem rede: fica pendente
    }

    /** Cada mudança do player passa por aqui. `faixa` é a que está tocando, para o retrato do histórico. */
    suspend fun observarPlayer(e: EstadoDoPlayer, agora: Long) {
        val a = Amostra(e.curId, e.t, e.dur, e.tocando, e.esperando, agora)
        val (novo, efeitos) = observar(observador, a)
        observador = novo
        if (efeitos.isEmpty() || !logado()) return
        if (Efeito.Espelhar in efeitos) marcadorDaAmostra(a)?.let { espelhar(EspelhoDoMarcador(it, pendente = true)) }
        if (Efeito.Subir in efeitos) subirMarcador()
        if (Efeito.Contar in efeitos) e.faixa?.let { contar(ItemDoHistorico(it.id, it.titulo, it.artista, it.duracao, agora)) }
    }

    private suspend fun subirMarcador() {
        if (!logado()) return
        subida.withLock {
            val enviado = espelho?.takeIf { it.pendente }?.marcador ?: return
            val r = pedir { api.gravarMarcador(enviado) } ?: return
            if (r.code() == 401) return aoExpirar()
            // Só deixa de estar pendente se nada mais novo foi espelhado enquanto este subia.
            if (r.isSuccessful && espelho?.marcador?.em == enviado.em) espelhar(EspelhoDoMarcador(enviado, pendente = false))
        }
    }

    private suspend fun filaAtual(): List<ItemDoHistorico> =
        fila ?: (guarda.ler(CHAVE_FILA)?.let { runCatching { JsonDaApi.decodeFromString<List<ItemDoHistorico>>(it) }.getOrNull() } ?: emptyList()).also { fila = it }

    private suspend fun gravarFila(nova: List<ItemDoHistorico>) {
        fila = nova
        guarda.gravar(CHAVE_FILA, if (nova.isEmpty()) null else JsonDaApi.encodeToString(nova))
    }

    private suspend fun contar(item: ItemDoHistorico) {
        gravarFila((filaAtual() + item).takeLast(MAX_NA_FILA_DO_HISTORICO))
        subirHistorico()
    }

    private suspend fun subirHistorico() {
        if (!logado()) return
        subidaDoHistorico.withLock {
            val enviada = filaAtual()
            if (enviada.isEmpty()) return
            val r = pedir { api.registrarHistorico(PedidoDeHistorico(enviada)) } ?: return
            if (r.code() == 401) return aoExpirar()
            if (r.isSuccessful) gravarFila(filaAtual() - enviada.toSet())
        }
    }

    /** O que a conta ouviu, com o que ainda não subiu por cima. `null` = não deu para ler (sem rede). */
    suspend fun listar(): List<ItemDoHistorico>? {
        if (!logado()) return emptyList()
        val r = pedir { api.historico() } ?: return null
        if (r.code() == 401) { aoExpirar(); return emptyList() }
        if (!r.isSuccessful) return null
        return historicoComAFila(r.body()?.itens.orEmpty(), filaAtual())
    }

    /** Apaga o histórico da conta. `false` = não deu (sem rede). */
    suspend fun limpar(): Boolean {
        val r = pedir { api.limparHistorico() } ?: return false
        if (r.code() == 401) { aoExpirar(); return false }
        if (r.isSuccessful) gravarFila(emptyList())
        return r.isSuccessful
    }

    /** A rede voltou, ou o app abriu: sobe o que ficou para trás. */
    suspend fun subirPendente() {
        subirMarcador()
        subirHistorico()
    }

    /** O app vai para o fundo: guarda a posição de agora, sem esperar o próximo intervalo. */
    suspend fun despejar(e: EstadoDoPlayer, agora: Long) {
        if (!logado()) return
        if (observador.tocou && observador.sujo) {
            marcadorDaAmostra(Amostra(e.curId, e.t, e.dur, e.tocando, e.esperando, agora))?.let {
                espelhar(EspelhoDoMarcador(it, pendente = true))
                observador = observador.copy(sujo = false, espelhadoEm = agora, subidoEm = agora)
            }
        }
        subirMarcador()
    }

    /** Na entrada (abrir o app logado, ou logar): o marcador mais novo entre o aparelho e o servidor. */
    suspend fun iniciar() {
        if (!logado()) return esquecer()
        resolvido = false
        candidato = null
        espelho = guarda.ler(CHAVE_MARCADOR)?.let { runCatching { JsonDaApi.decodeFromString<EspelhoDoMarcador>(it) }.getOrNull() }
        espelho?.let { candidato = it.marcador; restaurar() }
        val r = pedir { api.marcador() } ?: return
        if (r.code() == 401) return aoExpirar()
        val servidor = if (r.isSuccessful) r.body()?.marcador else null
        val local = candidato
        if (servidor == null) {
            if (local == null) resolvido = true
        } else if (local == null || servidor.em > local.em) {
            candidato = servidor
            espelhar(EspelhoDoMarcador(servidor, pendente = false))
            // Já armou o do aparelho e o do servidor é mais novo: rearma, se a pessoa ainda não tocou nada.
            if (!resolvido || player.armadoEm() != null) { resolvido = false; restaurar() }
        }
        subirPendente()
    }

    /** O catálogo chegou ou mudou: talvez a faixa do marcador agora esteja nele. */
    fun aoMudarFaixas(novas: List<Faixa>, atualizando: Boolean) {
        faixas = novas
        this.atualizando = atualizando
        restaurar()
    }

    private fun restaurar() {
        val m = candidato
        if (resolvido || !logado() || m == null || faixas.isEmpty()) return
        val curId = player.curId()
        val ocupado = curId != null && curId != player.armadoEm()
        when (decidirRestauracao(m, if (ocupado) curId else null, false, faixas.map { it.id }.toSet(), atualizando)) {
            Restauracao.Esperar -> return
            Restauracao.Armar -> player.armar(m.trackId, posicaoDeRetomada(m.pos, m.dur))
            // Buscar uma faixa pública que saiu do em-alta ainda não é feito no app: fica sem retomada.
            Restauracao.Buscar, Restauracao.Nada -> Unit
        }
        resolvido = true
    }

    /** Saiu da conta: o que era dela não fica no aparelho. */
    suspend fun esquecer() {
        observador = Observador()
        espelho = null
        candidato = null
        resolvido = true
        fila = emptyList()
        guarda.gravar(CHAVE_MARCADOR, null)
        guarda.gravar(CHAVE_FILA, null)
    }
}
