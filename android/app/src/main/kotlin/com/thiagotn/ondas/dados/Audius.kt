package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Faixa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A fonte do catálogo público: o que `CatalogoRepo` precisa dela. */
fun interface CatalogoPublico {
    suspend fun emAlta(limite: Int): List<Faixa>
}

/**
 * O porte de `catalog/audius.ts`. Usa um cliente HTTP PRÓPRIO, sem o pote de cookies da sessão:
 * o Audius é terceiro, e nada da conta do ondas viaja para lá.
 */
class AudiusClient(base: OkHttpClient, private val descoberta: String = "https://api.audius.co") : CatalogoPublico {
    private val http = base.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES).callTimeout(8, TimeUnit.SECONDS).build()

    @Volatile
    private var host: String? = null

    private fun ler(url: String): String {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("audius: ${r.code} em $url")
            return r.body.string()
        }
    }

    private fun resolverHost(): String = host ?: run {
        val hosts = JsonDaApi.decodeFromString<AudiusHosts>(ler(descoberta)).data.orEmpty()
        if (hosts.isEmpty()) throw IOException("audius: nenhum host disponível")
        hosts.random().also { host = it }
    }

    override suspend fun emAlta(limite: Int): List<Faixa> = withContext(Dispatchers.IO) {
        val h = resolverHost()
        val lista = JsonDaApi.decodeFromString<AudiusLista>(ler("$h/v1/tracks/trending?app_name=$AUDIUS_APP&limit=$limite"))
        lista.faixas().filter { it.tocavel() }.map { it.paraFaixa(h) }
    }
}
