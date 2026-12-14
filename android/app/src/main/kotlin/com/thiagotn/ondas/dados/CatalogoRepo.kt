package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Catalogo
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Fonte
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.faixasDemo
import com.thiagotn.ondas.dominio.mostraCatalogoPublico
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class CatalogoGuardado(val faixas: List<Faixa>, val salvoEm: Long)

/** Onde fica a última resposta boa do catálogo público. */
interface CacheDoCatalogo {
    suspend fun ler(): CatalogoGuardado?
    suspend fun gravar(guardado: CatalogoGuardado)
}

class CacheEmArquivo(private val arquivo: File) : CacheDoCatalogo {
    override suspend fun ler(): CatalogoGuardado? = withContext(Dispatchers.IO) {
        runCatching { JsonDaApi.decodeFromString<CatalogoGuardado>(arquivo.readText()) }.getOrNull()
    }

    override suspend fun gravar(guardado: CatalogoGuardado) {
        withContext(Dispatchers.IO) { runCatching { arquivo.writeText(JsonDaApi.encodeToString(guardado)) } }
    }
}

const val VALIDADE_DO_CACHE_MS = 24 * 60 * 60_000L

/**
 * O porte de `loadCatalog` (`packages/core/src/catalog/resolve.ts`): acervo e catálogo público em
 * paralelo; o público segue a cadeia ao vivo → cache (até 24h) → demo. O acervo vem na frente.
 */
class CatalogoRepo(
    private val api: OndasApi,
    private val publico: CatalogoPublico,
    private val cache: CacheDoCatalogo,
    private val base: String,
    private val aoExpirar: suspend () -> Unit,
    private val agora: () -> Long = System::currentTimeMillis,
) {
    suspend fun carregar(usuario: Usuario?): Catalogo = coroutineScope {
        if (!mostraCatalogoPublico(usuario)) {
            // Só o acervo: aqui a falha não tem reserva, e quem chama mostra o erro.
            val proprias = doAcervo(usuario, propagar = true)
            return@coroutineScope Catalogo(proprias, Fonte.Acervo, proprias.size)
        }
        val proprias = async { doAcervo(usuario, propagar = false) }
        val catalogo = doPublico()
        val minhas = proprias.await()
        if (minhas.isEmpty()) catalogo else catalogo.copy(faixas = minhas + catalogo.faixas, acervo = minhas.size)
    }

    /** Logado, o acervo da conta; visitante, as faixas que alguém abriu a qualquer pessoa. */
    private suspend fun doAcervo(usuario: Usuario?, propagar: Boolean): List<Faixa> = try {
        val r = if (usuario != null) api.acervo() else api.publicas()
        when {
            r.code() == 401 -> emptyList<Faixa>().also { if (usuario != null) aoExpirar() }
            !r.isSuccessful -> throw erroDe(r, "falha_ler_acervo", "acervo respondeu ${r.code()}")
            else -> r.body()?.tracks.orEmpty().mapNotNull { lerFaixaDoAcervo(it, base) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (propagar) throw e else emptyList()
    }

    private suspend fun doPublico(): Catalogo = try {
        val faixas = publico.emAlta(24)
        if (faixas.isEmpty()) error("catálogo vazio")
        cache.gravar(CatalogoGuardado(faixas, agora()))
        Catalogo(faixas, Fonte.Audius)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        val guardado = cache.ler()
        if (guardado != null && guardado.faixas.isNotEmpty() && agora() - guardado.salvoEm <= VALIDADE_DO_CACHE_MS) {
            Catalogo(guardado.faixas, Fonte.Cache)
        } else {
            Catalogo(faixasDemo(), Fonte.DemoOffline)
        }
    }
}
