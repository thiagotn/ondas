package com.thiagotn.ondas.player

import com.thiagotn.ondas.dominio.AoTerminar
import com.thiagotn.ondas.dominio.ContextoDaFila
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Pendencia
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.alvoDoBuffer
import com.thiagotn.ondas.dominio.aoTerminar
import com.thiagotn.ondas.dominio.estaTrancada
import com.thiagotn.ondas.dominio.indiceDaFaixa
import com.thiagotn.ondas.dominio.passoDaFila
import com.thiagotn.ondas.dominio.primeiraTocavel
import com.thiagotn.ondas.dominio.valeRetomar
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/** O que toca o som. O `ExoMotor` é o de verdade; os testes usam um de mentira. */
interface Motor {
    var ouvinte: OuvinteDoMotor?

    /** Troca a faixa e para de tocar a anterior. Não começa sozinho: quem manda é [tocar]. */
    fun carregar(faixa: Faixa)
    fun tocar()
    fun pausar()
    fun buscar(segundos: Double)

    /** Larga a faixa: nada carregado. */
    fun parar()
    val pausado: Boolean
}

interface OuvinteDoMotor {
    fun tempo(t: Double)
    fun duracao(dur: Double)

    /** Fração da faixa já em buffer, de 0 a 1. */
    fun buffer(fracao: Double)
    fun esperando(esperando: Boolean)

    /** Som saindo (ou deixando de sair). */
    fun tocando(tocando: Boolean)
    fun terminou()
    fun erro()
}

data class EstadoDoPlayer(
    /** Posição da faixa no catálogo, ou -1. Muda quando o catálogo muda; a identidade é [faixa]. */
    val atual: Int = -1,
    val faixa: Faixa? = null,
    val t: Double = 0.0,
    val dur: Double = 0.0,
    val buf: Double = 0.0,
    val tocando: Boolean = false,
    val esperando: Boolean = false,
    val aleatorio: Boolean = false,
    val repetir: Boolean = false,
) {
    val curId: String? get() = faixa?.id
}

/** Os recados do player; a tela escolhe a frase (são as `toast.*` do core). */
enum class Aviso { StreamIndisponivel, SemRede, PlayerDesistiu, NadaParaTocar, Retomando, Continuando }

/** Tantas faixas seguidas sem tocar e o player para de pular: o problema não é a faixa. */
private const val LIMITE_DE_FALHAS = 3

/**
 * A regência do player: o porte do que `packages/web/src/app/controller.ts` faz com fila, fim de
 * faixa, falhas e retomada. Não conhece Android; tudo acontece na thread principal.
 */
class PlayerController(
    private val motor: Motor,
    private val temRede: () -> Boolean = { true },
    private val agora: () -> Long = System::currentTimeMillis,
    private val sorteio: () -> Double = Random::nextDouble,
    /** Chamado antes de o som começar: é a hora de subir o serviço de mídia. */
    private val aoComecar: () -> Unit = {},
    /** O endereço do arquivo da faixa no aparelho, se ela foi baixada. */
    private val arquivoLocal: (Faixa) -> String? = { null },
) : OuvinteDoMotor {
    private val _estado = MutableStateFlow(EstadoDoPlayer())

    /** A faixa carregada toca do arquivo guardado no aparelho. */
    private var doAparelho = false
    val estado: StateFlow<EstadoDoPlayer> = _estado.asStateFlow()

    private val _avisos = MutableSharedFlow<Aviso>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val avisos: SharedFlow<Aviso> = _avisos.asSharedFlow()

    private val _barradas = MutableSharedFlow<Faixa>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Faixas [pro] que um visitante tentou tocar: a tela abre o aviso. */
    val barradas: SharedFlow<Faixa> = _barradas.asSharedFlow()

    private var faixas: List<Faixa> = emptyList()
    private var usuario: Usuario? = null
    private var fila: List<String> = emptyList()
    private var falhasSeguidas = 0
    private var pendencia: Pendencia? = null

    /** Faixa carregada PARADA num ponto (a retomada da última sessão): o áudio só é pedido no play. */
    private var armado: Pair<String, Double>? = null

    init {
        motor.ouvinte = this
    }

    private fun contexto() = _estado.value.let { ContextoDaFila(faixas, usuario, it.aleatorio, it.repetir, it.atual, fila) }

    /** O que o smart buffer deve baixar agora: a próxima desbloqueada da fila, se ainda não está no aparelho. */
    fun alvoDoBuffer(baixadas: Set<String>): Faixa? = faixas.getOrNull(alvoDoBuffer(contexto(), _estado.value.atual, baixadas))

    /** O catálogo mudou (entrou, saiu, o acervo chegou): a faixa atual é reancorada pelo id. */
    fun definirCatalogo(novas: List<Faixa>, quem: Usuario?) {
        faixas = novas
        usuario = quem
        _estado.update { it.copy(atual = indiceDaFaixa(novas, it.curId)) }
    }

    /** As linhas que estão na tela, na ordem: é por elas que próxima e anterior andam. */
    fun definirFila(ids: List<String>) {
        fila = ids
    }

    private fun gestoDaPessoa() {
        falhasSeguidas = 0
        pendencia = null
    }

    private fun pararNaTela() = _estado.update { it.copy(tocando = false, esperando = false) }

    private fun tocarFaixa(indice: Int, inicio: Double = 0.0) {
        val faixa = faixas.getOrNull(indice) ?: return
        armado = null
        if (estaTrancada(faixa, indice, usuario)) {
            _barradas.tryEmit(faixa)
            return
        }
        // Baixada toca do arquivo: sem rede, e com o buffer inteiro desde o primeiro instante.
        val local = if (faixa.stream.isNotEmpty()) arquivoLocal(faixa) else null
        doAparelho = local != null
        _estado.update { it.copy(atual = indice, faixa = faixa, t = inicio, dur = faixa.duracao.toDouble(), buf = if (local != null) 1.0 else 0.0, tocando = true, esperando = true) }
        aoComecar()
        motor.carregar(if (local != null) faixa.copy(stream = local) else faixa)
        if (inicio > 0) motor.buscar(inicio)
        motor.tocar()
    }

    fun tocar(indice: Int) {
        gestoDaPessoa()
        tocarFaixa(indice)
    }

    fun tocar(faixa: Faixa) {
        val i = indiceDaFaixa(faixas, faixa.id)
        if (i >= 0) tocar(i)
    }

    fun alternar() {
        val e = _estado.value
        gestoDaPessoa()
        val a = armado
        when {
            e.atual < 0 || e.faixa == null -> primeiraTocavel(contexto()).let { if (it >= 0) tocarFaixa(it) }
            a != null && a.first == e.curId -> tocarFaixa(e.atual, a.second)
            motor.pausado -> { aoComecar(); motor.tocar() }
            else -> motor.pausar()
        }
    }

    /** O "play" de fora (fone, notificação): só age se está parado. */
    fun pedirPlay() {
        if (motor.pausado || armado != null) alternar()
    }

    fun pausar() = motor.pausar()

    private fun avancar(dir: Int) {
        val proxima = passoDaFila(contexto(), dir, sorteio)
        if (proxima >= 0) tocarFaixa(proxima)
    }

    fun passo(dir: Int) {
        gestoDaPessoa()
        avancar(dir)
    }

    private fun irPara(segundos: Double) {
        val a = armado
        if (a != null && a.first == _estado.value.curId) {
            armado = a.first to segundos
            _estado.update { it.copy(t = segundos) }
            return
        }
        _estado.update { it.copy(t = segundos) }
        motor.buscar(segundos)
    }

    fun buscarFracao(fracao: Double) {
        val dur = _estado.value.dur
        if (dur > 0) irPara(fracao.coerceIn(0.0, 1.0) * dur)
    }

    fun buscarPor(segundos: Double) {
        val e = _estado.value
        if (e.dur > 0) irPara((e.t + segundos).coerceIn(0.0, e.dur))
    }

    fun irParaSegundos(segundos: Double) = irPara(segundos.coerceAtLeast(0.0))

    fun alternarAleatorio() = _estado.update { it.copy(aleatorio = !it.aleatorio) }

    fun alternarRepetir() = _estado.update { it.copy(repetir = !it.repetir) }

    /**
     * Deixa a faixa carregada e parada em `pos`, sem pedir áudio. Não toma o lugar de quem já está
     * tocando, nem arma o que a pessoa não pode ouvir.
     */
    fun armar(id: String, pos: Double): Boolean {
        val indice = indiceDaFaixa(faixas, id)
        val faixa = faixas.getOrNull(indice) ?: return false
        val e = _estado.value
        if (e.tocando || e.esperando) return false
        if (estaTrancada(faixa, indice, usuario)) return false
        motor.parar()
        armado = id to pos
        _estado.update { it.copy(atual = indice, faixa = faixa, t = pos, dur = faixa.duracao.toDouble(), buf = 0.0, tocando = false, esperando = false) }
        return true
    }

    fun armadoEm(): String? = armado?.first?.takeIf { it == _estado.value.curId }

    /** Saiu da conta: o player se cala e esquece o que tocava. */
    fun encerrar() {
        motor.parar()
        armado = null
        pendencia = null
        falhasSeguidas = 0
        _estado.update { EstadoDoPlayer(aleatorio = it.aleatorio, repetir = it.repetir) }
    }

    private fun retomar(aviso: Aviso) {
        val alvo = pendencia
        pendencia = null
        if (alvo == null || !valeRetomar(alvo, agora(), _estado.value.tocando)) return
        val destino = if (!alvo.avancar && alvo.indice >= 0) alvo.indice else passoDaFila(contexto(), 1, sorteio)
        if (destino < 0) return
        _avisos.tryEmit(aviso)
        tocarFaixa(destino)
    }

    /** A rede voltou. */
    fun aoVoltarARede() {
        if (pendencia != null) retomar(Aviso.Retomando)
    }

    /** O app voltou para a frente. */
    fun aoVoltarParaATela() {
        if (pendencia != null) retomar(Aviso.Continuando)
    }

    // ── o que o motor conta ──

    override fun tempo(t: Double) = _estado.update { it.copy(t = t) }

    override fun duracao(dur: Double) {
        if (dur > 0) _estado.update { it.copy(dur = dur) }
    }

    // O arquivo do aparelho está inteiro ali: o quanto o motor já leu dele não é notícia para a tela.
    override fun buffer(fracao: Double) = _estado.update { it.copy(buf = if (doAparelho) 1.0 else fracao.coerceIn(0.0, 1.0)) }

    override fun esperando(esperando: Boolean) = _estado.update { it.copy(esperando = esperando) }

    override fun tocando(tocando: Boolean) {
        if (tocando) {
            falhasSeguidas = 0
            pendencia = null
        }
        _estado.update { it.copy(tocando = tocando, esperando = if (tocando) false else it.esperando && !motor.pausado) }
    }

    override fun terminou() {
        when (val acao = aoTerminar(contexto(), sorteio)) {
            AoTerminar.Reiniciar -> { motor.buscar(0.0); motor.tocar() }
            is AoTerminar.Tocar -> tocarFaixa(acao.indice)
            AoTerminar.Parar -> { pararNaTela(); _avisos.tryEmit(Aviso.NadaParaTocar) }
        }
    }

    override fun erro() {
        falhasSeguidas += 1
        if (falhasSeguidas >= LIMITE_DE_FALHAS) {
            // Desistir guarda o que se queria: quando a rede (ou a pessoa) voltar, segue dali.
            falhasSeguidas = 0
            pendencia = Pendencia(avancar = true, indice = _estado.value.atual, em = agora())
            pararNaTela()
            _avisos.tryEmit(if (temRede()) Aviso.PlayerDesistiu else Aviso.SemRede)
            return
        }
        _avisos.tryEmit(Aviso.StreamIndisponivel)
        avancar(1)
    }
}
