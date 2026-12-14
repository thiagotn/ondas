package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.LinkAchado
import com.thiagotn.ondas.dominio.SiteDoLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class EnviosTest {
    private val servidor = MockWebServer()
    private var pode = true
    private var expirou = 0
    private var perdeu = 0
    private var relogio = 0L
    private var ouvinte: Job? = null

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    private fun ok(corpo: String) = MockResponse.Builder().body(corpo).addHeader("Content-Type", "application/json").build()
    private fun recusa(status: Int, corpo: String) = MockResponse.Builder().code(status).body(corpo).build()
    private fun pedido() = servidor.takeRequest(2, TimeUnit.SECONDS)!!.let { "${it.method} ${it.url.encodedPath} ${it.body?.utf8().orEmpty()}".trim() }

    private fun arquivo(nome: String, conteudo: String = "0123456789") = object : ArquivoParaEnviar {
        override val nome = nome
        override val bytes = conteudo.length.toLong()
        override val tipo = "audio/mpeg"
        override fun abrir() = conteudo.byteInputStream()
    }

    // Cada espera entre consultas adianta o relógio do teste em vez de dormir.
    private fun TestScope.envios() = Envios(
        criarApi(servidor.url("/"), OkHttpClient()), OkHttpClient(), this, { pode }, { expirou++ }, { perdeu++ },
        esperar = { relogio += it }, agora = { relogio },
    )

    private suspend fun TestScope.assentar() {
        advanceUntilIdle()
        coroutineContext[Job]!!.children.toList().forEach { if (it.isActive && it !== ouvinte) it.join() }
    }

    @Test
    fun `um arquivo pede a vaga, sobe os bytes, finaliza e acompanha ate a faixa existir`() = runTest {
        val envios = envios()
        val prontos = mutableListOf<String>()
        ouvinte = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { envios.prontos.toList(prontos) }
        servidor.enqueue(ok("""{"id":"v1","url":"${servidor.url("/r2/v1")}"}"""))
        servidor.enqueue(MockResponse.Builder().build())
        servidor.enqueue(ok("""{"id":"j1","status":"queued"}"""))
        servidor.enqueue(ok("""{"id":"j1","status":"processing"}"""))
        servidor.enqueue(ok("""{"id":"j1","status":"ready","trackId":"acervo:9"}"""))
        envios.enviar(listOf(arquivo("/musicas/01_minha_faixa.mp3")))
        assertEquals("01 minha faixa", envios.itens.value.single().nome)
        assentar()
        assertEquals("""POST /api/acervo/upload {"bytes":10}""", pedido())
        val put = servidor.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("PUT /r2/v1 0123456789", "${put.method} ${put.url.encodedPath} ${put.body?.utf8()}")
        assertEquals("audio/mpeg", put.headers["Content-Type"])
        assertNull(put.headers["Cookie"])
        assertEquals("""POST /api/acervo/upload/v1/finalizar {"title":"","artist":"","nome":"01 minha faixa"}""", pedido())
        assertEquals("GET /api/acervo/ingest/j1", pedido())
        assertEquals("GET /api/acervo/ingest/j1", pedido())
        assertEquals(FaseDoEnvio.Pronto, envios.itens.value.single().fase)
        assertEquals(listOf("acervo:9"), prontos)
        assertEquals(2_000L, relogio)
        envios.limparConcluidos()
        assertTrue(envios.itens.value.isEmpty())
    }

    @Test
    fun `a recusa chega com codigo e o limite legivel, e o arquivo seguinte sobe mesmo assim`() = runTest {
        val envios = envios()
        servidor.enqueue(recusa(413, """{"error":"arquivo grande demais","code":"arquivo_grande_demais","params":{"limite":52428800}}"""))
        servidor.enqueue(ok("""{"id":"v2","url":"${servidor.url("/r2/v2")}"}"""))
        servidor.enqueue(MockResponse.Builder().code(403).build())
        envios.enviar(listOf(arquivo("a.mp3"), arquivo("b.mp3")))
        assentar()
        // O mais novo fica em cima; os dois terminaram em erro, cada um com o seu.
        val (a, b) = envios.itens.value
        assertEquals(FaseDoEnvio.Erro, a.fase)
        val grande = a.erro as ErroDaApi
        assertEquals("arquivo_grande_demais", grande.codigo)
        assertTrue(grande.params.getValue("limite").endsWith("MB"))
        assertEquals(403, (b.erro as ErroDaApi).status)
        assertEquals(0, expirou)
    }

    @Test
    fun `conta sem envio para a fila, tira os que nem comecaram e rele a sessao`() = runTest {
        val envios = envios()
        servidor.enqueue(recusa(403, """{"error":"o envio não está liberado","code":"envio_nao_permitido"}"""))
        envios.enviar(listOf(arquivo("a.mp3"), arquivo("b.mp3"), arquivo("c.mp3")))
        assentar()
        assertEquals(listOf("a"), envios.itens.value.map { it.nome })
        assertEquals(1, perdeu)
        assertEquals(1, servidor.requestCount)
        pode = false
        envios.enviar(listOf(arquivo("d.mp3")))
        assertEquals(1, envios.itens.value.size)
    }

    @Test
    fun `o link e ingerido pelo servidor, e a linha diz quando ele esta baixando do site`() = runTest {
        val envios = envios()
        servidor.enqueue(ok("""{"id":"j2","status":"queued","tipo":"pagina"}"""))
        servidor.enqueue(ok("""{"id":"j2","status":"error","error":"não deu","code":"ingest_sem_audio"}"""))
        envios.adicionarLink(LinkAchado("https://youtu.be/dQw4w9WgXcQ", SiteDoLink.Youtube, "youtube.com"))
        assertEquals("youtube.com/dQw4w9WgXcQ", envios.itens.value.single().nome)
        assentar()
        assertEquals("""POST /api/acervo/ingest {"url":"https://youtu.be/dQw4w9WgXcQ"}""", pedido())
        val item = envios.itens.value.single()
        assertEquals(FaseDoEnvio.Erro, item.fase)
        assertEquals("ingest_sem_audio", (item.erro as ErroDaApi).codigo)
    }

    @Test
    fun `processamento que nao termina no prazo vira aviso, e sessao vencida volta ao login`() = runTest {
        val envios = envios()
        servidor.enqueue(ok("""{"id":"j3","status":"queued"}"""))
        // 15 min de prazo, uma consulta a cada 2 s.
        repeat(450) { servidor.enqueue(ok("""{"id":"j3","status":"processing"}""")) }
        envios.adicionarLink(LinkAchado("https://x.com/a.mp3", SiteDoLink.Midia, "x.com"))
        assentar()
        assertEquals("acompanhamento_demorou", (envios.itens.value.first().erro as ErroDaApi).codigo)
        servidor.enqueue(recusa(401, ""))
        envios.adicionarLink(LinkAchado("https://x.com/b.mp3", SiteDoLink.Midia, "x.com"))
        assentar()
        assertEquals(1, expirou)
    }
}
