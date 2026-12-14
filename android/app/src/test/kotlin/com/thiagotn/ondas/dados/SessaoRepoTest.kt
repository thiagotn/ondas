package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Usuario
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

private class GuardaFalsa(var usuario: Usuario? = null, var visitante: Boolean = false) : GuardaDaSessao {
    override suspend fun lerUsuario() = usuario
    override suspend fun gravarUsuario(usuario: Usuario?) { this.usuario = usuario }
    override suspend fun lerVisitante() = visitante
    override suspend fun gravarVisitante(visitante: Boolean) { this.visitante = visitante }
}

class SessaoRepoTest {
    private val servidor = MockWebServer()
    private var cookiesNoDisco: String? = null
    private lateinit var pote: PoteDeCookies
    private lateinit var api: OndasApi
    private val guarda = GuardaFalsa()
    private lateinit var repo: SessaoRepo

    private fun json(codigo: Int, corpo: String, vararg cabecalhos: Pair<String, String>) =
        MockResponse.Builder().code(codigo).body(corpo).addHeader("Content-Type", "application/json")
            .apply { cabecalhos.forEach { (k, v) -> addHeader(k, v) } }.build()

    @Before
    fun subir() {
        servidor.start()
        pote = PoteDeCookies(servidor.url("/"), { cookiesNoDisco }, { cookiesNoDisco = it })
        api = criarApi(servidor.url("/"), OkHttpClient.Builder().cookieJar(pote).build())
        repo = SessaoRepo(api, guarda, pote::limpar)
    }

    @After
    fun descer() = servidor.close()

    @Test
    fun `entrar manda o corpo exato, guarda o cookie e o devolve no pedido seguinte`() = runTest {
        servidor.enqueue(json(200, """{"name":"thiago","email":"t@x.com","podeEnviar":true}""", "Set-Cookie" to "ondas_session=abc; Path=/; Max-Age=2592000; HttpOnly"))
        servidor.enqueue(json(200, """{"tracks":[]}"""))

        val usuario = repo.entrar(" t@x.com ", "segredo-1")
        assertEquals(Usuario("thiago", "t@x.com", podeEnviar = true), usuario)
        assertEquals(usuario, repo.estado.value.usuario)
        assertEquals(usuario, guarda.usuario)

        val login = servidor.takeRequest()
        assertEquals("/api/auth/login", login.url.encodedPath)
        // O servidor recusa campo a mais: o corpo tem só os dois.
        assertEquals("""{"email":"t@x.com","password":"segredo-1"}""", login.body?.utf8())

        api.acervo()
        assertEquals("ondas_session=abc", servidor.takeRequest().headers["Cookie"])
        assertTrue(cookiesNoDisco!!.contains("ondas_session=abc"))
    }

    @Test
    fun `recusa do login traz o codigo da api`() = runTest {
        servidor.enqueue(json(401, """{"error":"credenciais inválidas","code":"credenciais_invalidas"}"""))
        try {
            repo.entrar("t@x.com", "errada")
            fail("devia ter recusado")
        } catch (e: ErroDaApi) {
            assertEquals("credenciais_invalidas", e.codigo)
            assertEquals(401, e.status)
        }
        assertNull(repo.estado.value.usuario)
    }

    @Test
    fun `recusa sem corpo cai no status`() = runTest {
        servidor.enqueue(MockResponse.Builder().code(429).build())
        servidor.enqueue(MockResponse.Builder().code(503).body("<html>").build())
        assertEquals("muitas_tentativas", runCatching { repo.entrar("a@b.c", "x") }.exceptionOrNull().let { (it as ErroDaApi).codigo })
        assertEquals("servidor_indisponivel", runCatching { repo.entrar("a@b.c", "x") }.exceptionOrNull().let { (it as ErroDaApi).codigo })
    }

    @Test
    fun `pedido de conta em analise nao loga, e a mensagem vazia nao vai no corpo`() = runTest {
        servidor.enqueue(MockResponse.Builder().code(202).build())
        assertEquals(ResultadoDoPedido.EmAnalise, repo.pedirConta(" ana ", "a@b.c", "12345678", "  "))
        assertEquals("""{"name":"ana","email":"a@b.c","password":"12345678"}""", servidor.takeRequest().body?.utf8())
        assertNull(repo.estado.value.usuario)
    }

    @Test
    fun `pedido de conta aprovado ja sai logado`() = runTest {
        servidor.enqueue(json(201, """{"email":"ana@b.c"}"""))
        val r = repo.pedirConta("ana", "ana@b.c", "12345678", "quero testar")
        // Sem nome na resposta, vale o que vem antes do @.
        assertEquals(ResultadoDoPedido.Aprovada(Usuario("ana", "ana@b.c")), r)
        assertTrue(servidor.takeRequest().body!!.utf8().contains(""""mensagem":"quero testar""""))
    }

    @Test
    fun `restaurar com 401 esquece o espelho e o cookie`() = runTest {
        guarda.usuario = Usuario("velho")
        cookiesNoDisco = "ondas_session=vencido; Path=/; Max-Age=1000"
        servidor.enqueue(json(401, """{"error":"sem sessão"}"""))
        repo.restaurar()
        assertEquals(Sessao(restaurada = true), repo.estado.value)
        assertNull(guarda.usuario)
        assertNull(cookiesNoDisco)
        assertTrue(repo.estado.value.pedeLogin)
    }

    @Test
    fun `restaurar sem rede vale o espelho do aparelho`() = runTest {
        guarda.usuario = Usuario("thiago")
        servidor.close()
        repo.restaurar()
        assertEquals(Usuario("thiago"), repo.estado.value.usuario)
        assertFalse(repo.estado.value.pedeLogin)
    }

    @Test
    fun `restaurar com servidor fora vale o espelho, e visitante continua visitante`() = runTest {
        guarda.visitante = true
        servidor.enqueue(MockResponse.Builder().code(502).build())
        repo.restaurar()
        assertEquals(Sessao(restaurada = true, usuario = null, visitante = true), repo.estado.value)
    }

    @Test
    fun `sair esquece no aparelho mesmo se o servidor nao responder`() = runTest {
        servidor.enqueue(json(200, """{"name":"thiago"}""", "Set-Cookie" to "ondas_session=abc; Path=/; Max-Age=1000"))
        repo.entrar("t@x.com", "x")
        servidor.close()
        repo.sair()
        assertTrue(repo.estado.value.pedeLogin)
        assertNull(guarda.usuario)
        assertNull(cookiesNoDisco)
    }

    @Test
    fun `o cookie da sessao nao viaja para outro host`() {
        servidor.enqueue(json(200, "{}", "Set-Cookie" to "ondas_session=abc; Path=/; Max-Age=1000"))
        OkHttpClient.Builder().cookieJar(pote).build().newCall(okhttp3.Request.Builder().url(servidor.url("/api/auth/me")).build()).execute().close()
        assertEquals(1, pote.loadForRequest(servidor.url("/api/acervo")).size)
        assertEquals(0, pote.loadForRequest("https://api.audius.co/v1/tracks".toHttpUrl()).size)
        // E um terceiro não planta cookie no pote.
        pote.saveFromResponse("https://api.audius.co/".toHttpUrl(), listOf(okhttp3.Cookie.Builder().name("x").value("y").domain("api.audius.co").build()))
        assertEquals(0, pote.loadForRequest("https://api.audius.co/".toHttpUrl()).size)
    }
}
