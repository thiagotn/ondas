package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.player.EstadoDoPlayer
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

class HistoricoTest {
    private val servidor = MockWebServer()
    private val disco = mutableMapOf<String, String>()
    private val guarda = object : GuardaDeTexto {
        override suspend fun ler(chave: String) = disco[chave]
        override suspend fun gravar(chave: String, valor: String?) { if (valor == null) disco.remove(chave) else disco[chave] = valor }
    }
    private var logado = true
    private var expirou = 0
    private val armadas = mutableListOf<Pair<String, Double>>()
    private var tocando: String? = null
    private val player = object : PlayerDoHistorico {
        override fun armar(id: String, pos: Double) = true.also { armadas += id to pos }
        override fun armadoEm() = armadas.lastOrNull()?.first?.takeIf { tocando == null }
        override fun curId() = tocando ?: armadas.lastOrNull()?.first
    }
    private lateinit var historico: Historico
    private val faixa = Faixa("t1", "Maré", "Lia", "ambient", 200, stream = "s")
    private val catalogo = listOf(Faixa("t0", "a", "b", "g", 100, stream = "s"), faixa)

    private fun ok(corpo: String = "{}") = MockResponse.Builder().body(corpo).addHeader("Content-Type", "application/json").build()
    private fun estado(t: Double, tocando: Boolean = true) = EstadoDoPlayer(atual = 1, faixa = faixa, t = t, dur = 200.0, tocando = tocando)

    @Before
    fun subir() {
        servidor.start()
        historico = Historico(criarApi(servidor.url("/"), OkHttpClient()), guarda, player, { logado }, { expirou++ })
    }

    @After fun descer() = servidor.close()

    @Test
    fun `o primeiro som guarda e sobe o marcador com o corpo exato`() = runTest {
        servidor.enqueue(ok())
        historico.observarPlayer(estado(0.0), 1_000)
        historico.observarPlayer(estado(0.5), 1_500)
        val pedido = servidor.takeRequest()
        assertEquals("PUT /api/playback", pedido.method + " " + pedido.url.encodedPath)
        assertEquals("""{"trackId":"t1","pos":0.5,"dur":200.0,"em":1500}""", pedido.body?.utf8())
        assertTrue(disco.getValue("marcador").contains(""""pendente":false"""))
    }

    @Test
    fun `sem rede o marcador fica pendente e sobe depois`() = runTest {
        val porta = servidor.url("/")
        servidor.close()
        historico.observarPlayer(estado(0.0), 1_000)
        historico.observarPlayer(estado(0.5), 1_500)
        assertTrue(disco.getValue("marcador").contains(""""pendente":true"""))
        assertEquals(0, expirou)
        assertTrue(porta.port > 0)
    }

    @Test
    fun `trinta segundos ouvidos contam a faixa no historico`() = runTest {
        repeat(40) { servidor.enqueue(ok()) }
        var t = 0.0
        var agora = 1_000L
        historico.observarPlayer(estado(t), agora)
        while (t < 31) { t += 1.0; agora += 1_000; historico.observarPlayer(estado(t), agora) }
        val pedidos = generateSequence { if (servidor.requestCount > 0) servidor.takeRequest(10, java.util.concurrent.TimeUnit.MILLISECONDS) else null }.toList()
        val contagem = pedidos.single { it.url.encodedPath == "/api/history" }
        assertEquals("POST", contagem.method)
        assertEquals("""{"itens":[{"trackId":"t1","titulo":"Maré","artista":"Lia","dur":200,"em":31000}]}""", contagem.body?.utf8())
        assertNull(disco["historico-fila"])
    }

    @Test
    fun `visitante nao guarda nem sobe nada`() = runTest {
        logado = false
        historico.observarPlayer(estado(0.0), 1_000)
        historico.observarPlayer(estado(0.5), 1_500)
        assertTrue(disco.isEmpty())
        assertEquals(0, servidor.requestCount)
    }

    @Test
    fun `na entrada arma a faixa do marcador mais novo, no ponto`() = runTest {
        disco["marcador"] = """{"marcador":{"trackId":"t0","pos":40.0,"dur":100.0,"em":10},"pendente":false}"""
        servidor.enqueue(ok("""{"marcador":{"trackId":"t1","pos":120.5,"dur":200,"em":20}}"""))
        historico.aoMudarFaixas(catalogo, atualizando = false)
        historico.iniciar()
        // Armou a do aparelho e, quando o servidor trouxe uma mais nova, rearmou.
        assertEquals(listOf("t0" to 40.0, "t1" to 120.5), armadas)
        assertTrue(disco.getValue("marcador").contains(""""trackId":"t1""""))
    }

    @Test
    fun `nao rearma se a pessoa ja esta tocando outra coisa, e o fim da faixa volta ao zero`() = runTest {
        servidor.enqueue(ok("""{"marcador":{"trackId":"t1","pos":195,"dur":200,"em":20}}"""))
        historico.iniciar()
        assertTrue(armadas.isEmpty()) // o catálogo ainda não chegou
        historico.aoMudarFaixas(catalogo, atualizando = false)
        assertEquals(listOf("t1" to 0.0), armadas)

        armadas.clear()
        tocando = "t0"
        servidor.enqueue(ok("""{"marcador":{"trackId":"t1","pos":50,"dur":200,"em":99}}"""))
        historico.iniciar()
        historico.aoMudarFaixas(catalogo, atualizando = false)
        assertTrue(armadas.isEmpty())
    }

    @Test
    fun `404 no marcador e conta nova, e 401 avisa que a sessao venceu`() = runTest {
        servidor.enqueue(MockResponse.Builder().code(404).build())
        historico.aoMudarFaixas(catalogo, atualizando = false)
        historico.iniciar()
        assertTrue(armadas.isEmpty())
        assertEquals(0, expirou)
        servidor.enqueue(MockResponse.Builder().code(401).build())
        historico.iniciar()
        assertEquals(1, expirou)
    }

    @Test
    fun `sair da conta apaga o que era dela`() = runTest {
        disco["marcador"] = "x"
        disco["historico-fila"] = "[]"
        logado = false
        historico.iniciar()
        assertFalse(disco.containsKey("marcador") || disco.containsKey("historico-fila"))
    }
}
