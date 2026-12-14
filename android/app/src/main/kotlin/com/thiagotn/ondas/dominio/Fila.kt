package com.thiagotn.ondas.dominio

import kotlin.random.Random

// O porte de `packages/core/src/queue.ts` e `retomada.ts`. `CasosDoPlayerTest` exige as respostas do core.

/**
 * O que a fila precisa saber. `faixas` é o catálogo COMPLETO e é ele que dá o índice (as regras de
 * acesso dependem da posição global); `fila` são os ids das linhas na tela, e só decide o CAMINHO
 * por onde próxima, anterior e o fim da faixa andam. Sem fila, vale o catálogo inteiro.
 */
data class ContextoDaFila(
    val faixas: List<Faixa>,
    val usuario: Usuario?,
    val aleatorio: Boolean,
    val repetir: Boolean,
    /** Índice atual, ou -1 quando nada foi carregado. */
    val atual: Int,
    val fila: List<String>? = null,
)

/** A fila em índices do catálogo. Id que não está no catálogo some; fila que não casa com nada vira o catálogo. */
private fun caminho(ctx: ContextoDaFila): List<Int> {
    val todos = ctx.faixas.indices.toList()
    if (ctx.fila.isNullOrEmpty()) return todos
    val porId = ctx.faixas.withIndex().associate { (i, f) -> f.id to i }
    return ctx.fila.mapNotNull { porId[it] }.ifEmpty { todos }
}

/** Tocável: não trancada. Estar ou não sem rede não entra na conta (ver `queue.ts`). */
fun ehTocavel(ctx: ContextoDaFila, indice: Int): Boolean {
    val f = ctx.faixas.getOrNull(indice) ?: return false
    return !estaTrancada(f, indice, ctx.usuario)
}

fun primeiraTocavel(ctx: ContextoDaFila): Int = caminho(ctx).firstOrNull { ehTocavel(ctx, it) } ?: -1

/**
 * Próxima (`dir = 1`) ou anterior (`dir = -1`), pulando o que não toca; com aleatório, sorteia a
 * cada tentativa. Anda pela fila e devolve índice do catálogo; -1 quando não há destino. Faixa atual
 * fora da fila: a próxima entra pela primeira linha, a anterior pela última.
 */
fun passoDaFila(ctx: ContextoDaFila, dir: Int, sorteio: () -> Double = Random::nextDouble): Int {
    val indices = caminho(ctx)
    val n = indices.size
    if (n == 0) return -1
    var pos = indices.indexOf(ctx.atual)
    if (pos < 0) pos = if (dir == 1) -1 else 0
    repeat(n) {
        pos = if (ctx.aleatorio) (sorteio() * n).toInt() else (pos + dir + n) % n
        val i = indices[pos]
        if (ehTocavel(ctx, i)) return i
    }
    return -1
}

sealed interface AoTerminar {
    data object Reiniciar : AoTerminar
    data class Tocar(val indice: Int) : AoTerminar
    data object Parar : AoTerminar
}

/** Fim da faixa: repetir reinicia a mesma; senão, a próxima tocável. */
fun aoTerminar(ctx: ContextoDaFila, sorteio: () -> Double = Random::nextDouble): AoTerminar {
    if (ctx.repetir) return AoTerminar.Reiniciar
    val proxima = passoDaFila(ctx, 1, sorteio)
    return if (proxima < 0) AoTerminar.Parar else AoTerminar.Tocar(proxima)
}

/**
 * O alvo do smart buffer: a próxima faixa desbloqueada do caminho, a partir de `de`. -1 quando ela
 * já está no aparelho (não há o que baixar) ou quando não há próxima. Não olha o aleatório: o
 * sorteio só acontece na hora de tocar.
 */
fun alvoDoBuffer(ctx: ContextoDaFila, de: Int, baixadas: Set<String>): Int {
    val indices = caminho(ctx)
    val n = indices.size
    val atual = indices.indexOf(de)
    for (k in 1 until n) {
        val j = indices[(atual + k + n) % n]
        val f = ctx.faixas[j]
        if (estaTrancada(f, j, ctx.usuario)) continue
        return if (f.id in baixadas) -1 else j
    }
    return -1
}

/** Onde a faixa ficou na lista nova; -1 se saiu dela. O índice muda quando o acervo entra ou sai da frente. */
fun indiceDaFaixa(faixas: List<Faixa>, id: String?): Int = if (id == null) -1 else faixas.indexOfFirst { it.id == id }

// ── retomada ──

/** Depois disto, a pendência não é mais o que a pessoa queria (o telefone no bolso, não o esquecimento). */
const val JANELA_DE_RETOMADA_MS = 5 * 60_000L

/** A faixa que o player queria estar tocando, e desde quando espera. */
data class Pendencia(
    /** `true` = ir para a próxima; `false` = insistir nesta mesma. */
    val avancar: Boolean,
    val indice: Int,
    val em: Long,
)

/** `tocando` quer dizer som saindo: retomar o que já voltou sozinho reiniciaria a faixa do zero. */
fun valeRetomar(pendencia: Pendencia?, agora: Long, tocando: Boolean): Boolean =
    pendencia != null && !tocando && agora - pendencia.em <= JANELA_DE_RETOMADA_MS
