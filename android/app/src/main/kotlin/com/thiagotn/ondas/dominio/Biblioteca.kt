package com.thiagotn.ondas.dominio

import kotlinx.serialization.Serializable

// O porte do que a biblioteca usa de `view.ts`, `likes/fila.ts`, `playlists/ordem.ts` e
// `historico/fila.ts`. `CasosDaBibliotecaTest` exige as respostas do core.

/** Os recortes de `~/biblioteca`, na ordem em que aparecem. */
enum class Recorte { Liked, Playlists, History, Acervo, Shared, Offline }

/** Sem conta, só o que não é da conta: acervo, compartilhadas, playlists e histórico somem. */
fun recortesVisiveis(usuario: Usuario?): List<Recorte> =
    if (usuario != null) Recorte.entries else listOf(Recorte.Liked, Recorte.Offline)

fun recortePadrao(usuario: Usuario?): Recorte = if (usuario != null) Recorte.Acervo else Recorte.Liked

/** Uma playlist da conta: um nome e uma ORDEM de ids. Nenhum metadado de faixa mora aqui. */
@Serializable
data class Playlist(val id: String, val nome: String = "sem nome", val itens: List<String> = emptyList())

/** O que marca as faixas da biblioteca. */
data class Marcas(
    val curtidas: Set<String> = emptySet(),
    val baixadas: Set<String> = emptySet(),
    /** Os itens da playlist aberta, na ordem dela. */
    val playlist: List<String>? = null,
    val historico: List<ItemDoHistorico> = emptyList(),
)

/** As faixas de um recorte. Curtidas e offline seguem a ordem do catálogo; playlist e histórico, a sua. */
fun faixasDoRecorte(faixas: List<Faixa>, recorte: Recorte, marcas: Marcas): List<Faixa> = when (recorte) {
    Recorte.Acervo -> faixas.filter { it.origem == Origem.Acervo && it.dono == null }
    Recorte.Shared -> faixas.filter { it.origem == Origem.Acervo && it.dono != null }
    Recorte.Playlists -> faixas.associateBy { it.id }.let { porId -> marcas.playlist.orEmpty().mapNotNull { porId[it] } }
    Recorte.History -> faixasDoHistorico(marcas.historico, faixas)
    Recorte.Liked -> faixas.filter { it.id in marcas.curtidas }
    Recorte.Offline -> faixas.filter { it.id in marcas.baixadas }
}

/** Quantas marcas apontam para faixas que não estão no catálogo de hoje (para o texto de vazio não mentir). */
fun escondidasNoRecorte(recorte: Recorte, marcas: Marcas, faixas: List<Faixa>): Int {
    val ids: Collection<String> = when (recorte) {
        Recorte.Acervo, Recorte.Shared, Recorte.History -> return 0
        Recorte.Playlists -> marcas.playlist.orEmpty()
        Recorte.Liked -> marcas.curtidas
        Recorte.Offline -> marcas.baixadas
    }
    val naLista = faixas.map { it.id }.toSet()
    return ids.count { it !in naLista }
}

// ── curtidas: o que ainda não subiu ──

@Serializable
data class FilaDeCurtidas(val add: List<String> = emptyList(), val remove: List<String> = emptyList()) {
    val vazia: Boolean get() = add.isEmpty() && remove.isEmpty()
}

/** A última intenção por faixa é a que vale: curtir e descurtir a mesma não deixa as duas na fila. */
fun enfileirarCurtida(f: FilaDeCurtidas, id: String, curtir: Boolean): FilaDeCurtidas {
    val add = f.add - id
    val remove = f.remove - id
    return if (curtir) FilaDeCurtidas(add + id, remove) else FilaDeCurtidas(add, remove + id)
}

/** O que o servidor disse, com o que ainda não subiu por cima. */
fun aplicarFilaDeCurtidas(ids: List<String>, f: FilaDeCurtidas): List<String> {
    val fora = f.remove.toSet()
    val resultado = ids.filterTo(mutableListOf()) { it !in fora }
    val tem = resultado.toMutableSet()
    for (id in f.add) if (tem.add(id)) resultado += id
    return resultado
}

/** A fila de agora sem o que acabou de subir: o que a pessoa fez durante o envio continua nela. */
fun semOQueSubiu(atual: FilaDeCurtidas, enviada: FilaDeCurtidas): FilaDeCurtidas =
    FilaDeCurtidas(atual.add - enviada.add.toSet(), atual.remove - enviada.remove.toSet())

// ── playlists e histórico ──

/** Troca a faixa de lugar com a vizinha. Na ponta, ou sem a faixa, devolve a mesma ordem. */
fun moverNaOrdem(ids: List<String>, id: String, dir: Int): List<String> {
    val de = ids.indexOf(id)
    val para = de + dir
    if (de < 0 || para < 0 || para >= ids.size) return ids
    return ids.toMutableList().also { it[de] = it[para]; it[para] = id }
}

/** O histórico do servidor com o que ainda não subiu: uma linha por faixa, a mais recente primeiro. */
fun historicoComAFila(servidor: List<ItemDoHistorico>, fila: List<ItemDoHistorico>): List<ItemDoHistorico> {
    val porFaixa = LinkedHashMap<String, ItemDoHistorico>()
    for (item in servidor + fila) {
        val antes = porFaixa[item.trackId]
        if (antes == null || item.em >= antes.em) porFaixa[item.trackId] = item
    }
    return porFaixa.values.sortedByDescending { it.em }
}

/** As faixas do histórico. A que saiu do catálogo vira um retrato: aparece, mas não tem o que tocar. */
fun faixasDoHistorico(itens: List<ItemDoHistorico>, faixas: List<Faixa>): List<Faixa> {
    val porId = faixas.associateBy { it.id }
    return itens.map { porId[it.trackId] ?: Faixa(it.trackId, it.titulo, it.artista, "", it.dur, stream = "") }
}
