package com.thiagotn.ondas.dados

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * O pote de cookies da sessão. O app usa o MESMO cookie `ondas_session` da PWA: o backend não mudou.
 *
 * Só guarda o que a API do ondas manda (`base`), e só devolve a quem casa com o cookie: pedidos a
 * outros hosts (Audius, R2) saem sem ele. `ler` é chamado uma vez, na primeira requisição; `gravar`
 * a cada mudança, com o texto a persistir (`null` = nada a guardar).
 */
class PoteDeCookies(
    private val base: HttpUrl,
    private val ler: () -> String?,
    private val gravar: (String?) -> Unit,
) : CookieJar {
    private var cookies: List<Cookie>? = null

    private fun carregados(): List<Cookie> = cookies ?: ler().orEmpty().lines()
        .mapNotNull { Cookie.parse(base, it) }
        .also { cookies = it }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val agora = System.currentTimeMillis()
        return carregados().filter { it.expiresAt > agora && it.matches(url) }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (url.host != base.host || cookies.isEmpty()) return
        val agora = System.currentTimeMillis()
        val nomes = cookies.map { it.name }.toSet()
        // Um cookie que chega já vencido é o servidor mandando apagar (logout).
        val novos = carregados().filter { it.name !in nomes } + cookies.filter { it.expiresAt > agora }
        this.cookies = novos
        gravar(novos.filter { it.persistent }.joinToString("\n").ifEmpty { null })
    }

    /** Esquece a sessão sem falar com o servidor: o 401 já disse que ela não vale. */
    @Synchronized
    fun limpar() {
        cookies = emptyList()
        gravar(null)
    }
}
