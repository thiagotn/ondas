package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Playlist
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class BibliotecaRepoTest {
    private val servidor = MockWebServer()
    private val disco = mutableMapOf<String, String>()
    private val guarda = object : GuardaDeTexto {
        override suspend fun ler(chave: String) = disco[chave]
        override suspend fun gravar(chave: String, valor: String?) { if (valor == null) disco.remove(chave) else disco[chave] = valor }
    }
    private var logado = true
    private var expirou = 0

    private fun ok(corpo: String) = MockResponse.Builder().body(corpo).addHeader("Content-Type", "application/json").build()
    private fun pedido() = servidor.takeRequest(2, TimeUnit.SECONDS)!!

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    // O repositório usa o escopo do teste: a espera de 400 ms passa em tempo virtual.
    private fun kotlinx.coroutines.test.TestScope.repo() =
        BibliotecaRepo(criarApi(servidor.url("/"), OkHttpClient()), guarda, { logado }, { expirou++ }, this)

    // A espera passa em tempo virtual, mas a resposta HTTP chega por thread real: espera os trabalhos acabarem.
    private suspend fun kotlinx.coroutines.test.TestScope.assentar() {
        advanceUntilIdle()
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
    }

    @Test
    fun `curtir marca na hora, e varios toques sobem num pedido so com o corpo exato`() = runTest {
        val repo = repo()
        servidor.enqueue(ok("""{"ids":["a","c"]}"""))
        assertTrue(repo.alternarCurtida("a"))
        assertTrue(repo.alternarCurtida("b"))
        assertTrue(repo.alternarCurtida("b")) // desfez
        assertTrue(repo.alternarCurtida("c"))
        assertEquals(setOf("a", "c"), repo.estado.value.curtidas)
        assertEquals(0, servidor.requestCount)
        assentar()
        val p = pedido()
        assertEquals("PATCH /api/likes", p.method + " " + p.url.encodedPath)
        assertEquals("""{"add":["a","c"],"remove":["b"]}""", p.body?.utf8())
        assertEquals(1, servidor.requestCount)
        assertEquals(setOf("a", "c"), repo.estado.value.curtidas)
        assertNull(disco["likes-fila"])
    }

    @Test
    fun `sem rede a curtida fica na fila do aparelho e sobe depois`() = runTest {
        val repo = repo()
        val api = servidor.url("/")
        servidor.close()
        repo.alternarCurtida("a")
        assentar()
        assertEquals(setOf("a"), repo.estado.value.curtidas)
        assertEquals("""{"add":["a"]}""", disco["likes-fila"])
        assertEquals("""["a"]""", disco["likes"])
        assertTrue(api.port > 0)
    }

    @Test
    fun `ao abrir, o aparelho mostra o que sabe com a fila por cima, e o servidor confirma`() = runTest {
        disco["likes"] = """["x","y"]"""
        disco["likes-fila"] = """{"add":["z"],"remove":["y"]}"""
        servidor.enqueue(ok("""{"ids":["x","z","w"]}"""))
        servidor.enqueue(ok("""{"playlists":[{"id":"p1","nome":"manhã","itens":["x"]},{"id":"p2"}]}"""))
        val repo = repo()
        repo.iniciar()
        assertEquals("""{"add":["z"],"remove":["y"]}""", pedido().body?.utf8())
        assertEquals("GET /api/playlists", pedido().let { it.method + " " + it.url.encodedPath })
        assertEquals(setOf("x", "z", "w"), repo.estado.value.curtidas)
        // Playlist sem nome nem itens ganha a reserva.
        assertEquals(listOf(Playlist("p1", "manhã", listOf("x")), Playlist("p2", "sem nome", emptyList())), repo.estado.value.playlists)
    }

    @Test
    fun `visitante nao curte, e sair da conta apaga o que era dela`() = runTest {
        disco["likes"] = """["x"]"""
        logado = false
        val repo = repo()
        assertFalse(repo.alternarCurtida("a"))
        repo.iniciar()
        assertTrue(disco.isEmpty())
        assertTrue(repo.estado.value.curtidas.isEmpty())
        assertEquals(0, servidor.requestCount)
    }

    @Test
    fun `escritas de playlist mandam o corpo exato e adotam a lista do servidor`() = runTest {
        val repo = repo()
        val uma = """{"playlists":[{"id":"p1","nome":"manhã","itens":["a","b"]}]}"""
        repeat(5) { servidor.enqueue(ok(uma)) }
        assertNull(repo.criarPlaylist("manhã"))
        assertEquals("POST /api/playlists {\"nome\":\"manhã\"}", pedido().let { "${it.method} ${it.url.encodedPath} ${it.body?.utf8()}" })
        assertNull(repo.renomearPlaylist("p1", "tarde"))
        assertEquals("PATCH /api/playlists/p1 {\"nome\":\"tarde\"}", pedido().let { "${it.method} ${it.url.encodedPath} ${it.body?.utf8()}" })
        assertNull(repo.adicionar("p1", listOf("a", "b")))
        assertEquals("PATCH /api/playlists/p1/itens {\"add\":[\"a\",\"b\"]}", pedido().let { "${it.method} ${it.url.encodedPath} ${it.body?.utf8()}" })
        assertNull(repo.remover("p1", listOf("a")))
        assertEquals("""{"remove":["a"]}""", pedido().body?.utf8())
        assertNull(repo.apagarPlaylist("p1"))
        assertEquals("DELETE /api/playlists/p1", pedido().let { it.method + " " + it.url.encodedPath })
        assertEquals(listOf("a", "b"), repo.estado.value.playlists.single().itens)
    }

    @Test
    fun `recusa, sessao vencida e falta de rede chegam como falhas diferentes`() = runTest {
        val repo = repo()
        servidor.enqueue(MockResponse.Builder().code(409).body("""{"error":"já existe uma playlist com esse nome","code":"playlist_nome_em_uso"}""").build())
        servidor.enqueue(MockResponse.Builder().code(401).build())
        val recusa = repo.criarPlaylist("manhã") as Falha.Recusa
        assertEquals("playlist_nome_em_uso", recusa.erro.codigo)
        assertEquals(Falha.SessaoExpirada, repo.criarPlaylist("x"))
        assertEquals(1, expirou)
        servidor.close()
        assertEquals(Falha.SemRede, repo.criarPlaylist("y"))
    }

    @Test
    fun `mover vale na hora, sobe uma vez so e desfaz se o servidor recusar`() = runTest {
        val repo = repo()
        servidor.enqueue(ok("""{"playlists":[{"id":"p1","nome":"n","itens":["a","b","c"]}]}"""))
        repo.carregarPlaylists()
        pedido()
        servidor.enqueue(MockResponse.Builder().code(500).build())
        servidor.enqueue(ok("""{"playlists":[{"id":"p1","nome":"n","itens":["a","b","c"]}]}"""))
        val falhas = mutableListOf<Falha>()
        repo.mover("p1", listOf("b", "a", "c"), falhas::add)
        repo.mover("p1", listOf("b", "c", "a"), falhas::add)
        assertEquals(listOf("b", "c", "a"), repo.estado.value.playlists.single().itens)
        assentar()
        assertEquals("""{"ordem":["b","c","a"]}""", pedido().body?.utf8())
        assertEquals(1, falhas.size)
        assertEquals(listOf("a", "b", "c"), repo.estado.value.playlists.single().itens)
    }
}
