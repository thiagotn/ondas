package com.thiagotn.ondas.dominio

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

// O porte de `packages/core/src/historico/marcador.ts`: quando guardar onde a pessoa parou e
// quando uma faixa conta como ouvida. É aritmética sobre amostras do player, sem relógio nem rede.

/** Onde a pessoa parou. O JSON é o de `GET/PUT /api/playback`. */
@Serializable
data class Marcador(val trackId: String, val pos: Double, val dur: Double = 0.0, val em: Long)

/** Uma faixa que contou como ouvida. O JSON é o de `/api/history`. */
@Serializable
data class ItemDoHistorico(val trackId: String, val titulo: String, val artista: String, val dur: Int, val em: Long)

const val ESPELHAR_A_CADA_MS = 5_000L
const val SUBIR_A_CADA_MS = 15_000L
const val LIMIAR_DE_ESCUTA_S = 30.0

/** Um avanço maior que isto entre duas amostras é um salto (seek), não música ouvida. */
private const val SALTO_MAXIMO_S = 2.0

data class Amostra(val curId: String?, val t: Double, val dur: Double, val tocando: Boolean, val esperando: Boolean, val agora: Long)

data class Observador(
    val curId: String? = null,
    val t: Double = 0.0,
    val tocando: Boolean = false,
    /** Saiu som desta faixa ao menos uma vez. */
    val tocou: Boolean = false,
    /** Segundos realmente ouvidos (saltos não contam). */
    val ouvido: Double = 0.0,
    val contou: Boolean = false,
    /** Há posição nova que o aparelho ainda não guardou. */
    val sujo: Boolean = false,
    val espelhadoEm: Long = 0,
    val subidoEm: Long = 0,
)

enum class Efeito { Espelhar, Subir, Contar }

/** Metade da faixa nas curtas; trinta segundos nas demais. */
fun limiarDeEscuta(dur: Double): Double = if (dur > 0) min(LIMIAR_DE_ESCUTA_S, dur / 2) else LIMIAR_DE_ESCUTA_S

fun observar(estado: Observador, a: Amostra): Pair<Observador, Set<Efeito>> {
    if (a.curId != estado.curId) {
        return Observador(curId = a.curId, t = a.t, tocando = a.tocando, espelhadoEm = estado.espelhadoEm, subidoEm = estado.subidoEm) to emptySet()
    }
    if (a.curId == null) return estado to emptySet()
    val efeitos = mutableSetOf<Efeito>()
    var novo = estado.copy(t = a.t, tocando = a.tocando)
    val delta = a.t - estado.t
    if (a.tocando && !a.esperando && delta > 0 && delta <= SALTO_MAXIMO_S) {
        novo = novo.copy(ouvido = estado.ouvido + delta, sujo = true)
        if (!estado.tocou) {
            novo = novo.copy(tocou = true)
            efeitos += Efeito.Espelhar
            efeitos += Efeito.Subir
        } else {
            if (a.agora - estado.espelhadoEm >= ESPELHAR_A_CADA_MS) efeitos += Efeito.Espelhar
            if (a.agora - estado.subidoEm >= SUBIR_A_CADA_MS) efeitos += Efeito.Subir
        }
        if (!estado.contou && novo.ouvido >= limiarDeEscuta(a.dur)) {
            novo = novo.copy(contou = true)
            efeitos += Efeito.Contar
        }
    } else if (delta != 0.0 && estado.tocou) {
        // Um salto: a posição mudou de verdade e vale guardar já.
        novo = novo.copy(sujo = true)
        efeitos += Efeito.Espelhar
        efeitos += Efeito.Subir
    }
    if (estado.tocando && !a.tocando && estado.tocou) {
        efeitos += Efeito.Espelhar
        efeitos += Efeito.Subir
    }
    if (Efeito.Subir in efeitos) {
        efeitos += Efeito.Espelhar
        novo = novo.copy(subidoEm = a.agora)
    }
    if (Efeito.Espelhar in efeitos) novo = novo.copy(espelhadoEm = a.agora, sujo = false)
    return novo to efeitos
}

fun marcadorDaAmostra(a: Amostra): Marcador? =
    a.curId?.let { Marcador(it, max(0.0, a.t), max(0.0, a.dur), a.agora) }

/** No começo ou nos dez segundos finais, retomar é começar do zero. */
fun posicaoDeRetomada(pos: Double, dur: Double): Double = when {
    !(pos >= 5) -> 0.0
    dur > 0 && pos > dur - 10 -> 0.0
    else -> pos
}

enum class Restauracao { Armar, Esperar, Buscar, Nada }

/**
 * O que fazer com o marcador na abertura: armar a faixa (parada, no ponto) se ela está no catálogo;
 * esperar se o catálogo ainda está chegando; buscar se é pública e saiu do em-alta; nada se o
 * player já tem dono ou a faixa do acervo sumiu.
 */
fun decidirRestauracao(marcador: Marcador?, curId: String?, deeplink: Boolean, ids: Set<String>, atualizando: Boolean): Restauracao = when {
    marcador == null || deeplink || curId != null -> Restauracao.Nada
    marcador.trackId in ids -> Restauracao.Armar
    atualizando -> Restauracao.Esperar
    marcador.trackId.startsWith("acervo:") -> Restauracao.Nada
    else -> Restauracao.Buscar
}
