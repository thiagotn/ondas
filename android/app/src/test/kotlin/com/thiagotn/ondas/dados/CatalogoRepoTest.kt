package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Fonte
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.Usuario
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class CatalogoRepoTest {
    private val servidor = MockWebServer()
    private var agora = 1_000_000_000L
    private var expirou = 0
    private var guardado: CatalogoGuardado? = null
    private val cache = object : CacheDoCatalogo {
        override suspend fun ler() = guardado
        override suspend fun gravar(guardado: CatalogoGuardado) { this@CatalogoRepoTest.guardado = guardado }
    }
    private val aoVivo = listOf(Faixa("a1", "ao vivo", "x", "techno", 60, stream = "https://h/s"))

    private fun repo(publico: CatalogoPublico) =
        CatalogoRepo(criarApi(servidor.url("/"), OkHttpClient()), publico, cache, "https://music.exemplo", { expirou++ }, { agora })

    private fun json(codigo: Int, corpo: String) = MockResponse.Builder().code(codigo).body(corpo).addHeader("Content-Type", "application/json").build()

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    @Test
    fun `visitante recebe as publicas na frente do catalogo ao vivo, e o cache e gravado`() = runTest {
        servidor.enqueue(json(200, """{"tracks":[{"id":"acervo:1","title":"minha","stream":"/api/publicas/1/audio","art":"/api/publicas/1/art","dur":12.7,"peaks":"abc"},{"title":"sem id"}]}"""))
        val c = repo { aoVivo }.carregar(null)
        assertEquals("/api/publicas", servidor.takeRequest().url.encodedPath)
        assertEquals(Fonte.Audius, c.fonte)
        assertEquals(1, c.acervo)
        assertEquals(listOf("acervo:1", "a1"), c.faixas.map { it.id })
        val minha = c.faixas.first()
        // Endereços relativos da API saem absolutos; faixa do acervo nunca é [pro]; sem artista, a reserva.
        assertEquals("https://music.exemplo/api/publicas/1/audio", minha.stream)
        assertEquals("https://music.exemplo/api/publicas/1/art", minha.capa)
        assertEquals(Origem.Acervo, minha.origem)
        assertEquals(false, minha.premium)
        assertEquals("acervo", minha.artista)
        assertEquals(12, minha.duracao)
        assertEquals(aoVivo, guardado!!.faixas)
    }

    @Test
    fun `logado le o acervo da conta`() = runTest {
        servidor.enqueue(json(200, """{"tracks":[]}"""))
        val c = repo { aoVivo }.carregar(Usuario("thiago"))
        assertEquals("/api/acervo", servidor.takeRequest().url.encodedPath)
        assertEquals(0, c.acervo)
        assertEquals(aoVivo, c.faixas)
    }

    @Test
    fun `sem a api publica, vale o cache de ate 24h`() = runTest {
        guardado = CatalogoGuardado(aoVivo, agora - VALIDADE_DO_CACHE_MS)
        servidor.enqueue(json(200, """{"tracks":[]}"""))
        val c = repo { throw IOException("sem rede") }.carregar(null)
        assertEquals(Fonte.Cache, c.fonte)
        assertEquals(aoVivo, c.faixas)
    }

    @Test
    fun `cache vencido ou ausente cai no demo`() = runTest {
        guardado = CatalogoGuardado(aoVivo, agora - VALIDADE_DO_CACHE_MS - 1)
        servidor.enqueue(json(200, """{"tracks":[]}"""))
        servidor.enqueue(json(200, """{"tracks":[]}"""))
        assertEquals(Fonte.DemoOffline, repo { throw IOException("sem rede") }.carregar(null).fonte)
        guardado = null
        val c = repo { emptyList() }.carregar(null)
        assertEquals(Fonte.DemoOffline, c.fonte)
        assertEquals(12, c.faixas.size)
    }

    @Test
    fun `falha do acervo nao derruba o catalogo publico`() = runTest {
        servidor.enqueue(json(500, """{"error":"banco indisponível","code":"banco_indisponivel"}"""))
        val c = repo { aoVivo }.carregar(Usuario("thiago"))
        assertEquals(aoVivo, c.faixas)
        assertEquals(0, expirou)
    }

    @Test
    fun `401 no acervo de quem se achava logado avisa que a sessao venceu`() = runTest {
        servidor.enqueue(json(401, """{"error":"sem sessão"}"""))
        val c = repo { aoVivo }.carregar(Usuario("thiago"))
        assertEquals(1, expirou)
        assertEquals(aoVivo, c.faixas)
    }

    @Test
    fun `catalogo publico desligado mostra so o acervo, sem chamar o audius`() = runTest {
        servidor.enqueue(json(200, """{"tracks":[{"id":"acervo:9","stream":"/api/acervo/9/audio","owner":"ana"}]}"""))
        var chamou = false
        val c = repo { chamou = true; aoVivo }.carregar(Usuario("thiago", publico = false))
        assertEquals(Fonte.Acervo, c.fonte)
        assertEquals(listOf("acervo:9"), c.faixas.map { it.id })
        assertEquals("ana", c.faixas.first().dono)
        assertTrue(!chamou)
        assertNull(guardado)
    }
}
