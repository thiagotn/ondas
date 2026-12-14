package com.thiagotn.ondas.offline

import com.thiagotn.ondas.dominio.Faixa
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.toList
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineTest {
    @get:Rule val disco = TemporaryFolder()
    private val servidor = MockWebServer()
    private val audio = ByteArray(200_000) { (it % 251).toByte() }
    private var rede = true

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    private fun pasta() = File(disco.root, "offline")
    private fun store(primeiroByteMs: Long = 15_000, entrePedacosMs: Long = 20_000) = OfflineStore(pasta(), OkHttpClient(), primeiroByteMs, entrePedacosMs)
    private fun corpo() = MockResponse.Builder().body(Buffer().write(audio)).addHeader("Content-Type", "audio/mpeg").build()
    private fun faixa(id: String, stream: String = servidor.url("/audio/$id").toString()) = Faixa(id, "t", "a", "g", 100, stream = stream)

    // O download roda em thread real: depois do tempo virtual, espera os trabalhos acabarem.
    private suspend fun TestScope.assentar() {
        advanceUntilIdle()
        coroutineContext[Job]!!.children.toList().forEach { if (it.isActive && it !== ouvinte) it.join() }
    }
    private var ouvinte: Job? = null
    private fun TestScope.ouvir(repo: OfflineRepo): List<AvisoDoDownload> {
        val avisos = mutableListOf<AvisoDoDownload>()
        ouvinte = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repo.avisos.toList(avisos) }
        return avisos
    }

    @Test
    fun `baixa seguindo o redirecionamento, avisa o progresso e guarda o arquivo inteiro`() = runTest {
        servidor.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/r2/arquivo").build())
        servidor.enqueue(corpo())
        val store = store()
        val progresso = mutableListOf<Float>()
        val bytes = store.baixar("acervo:12", servidor.url("/api/acervo/12/audio").toString(), progresso::add)
        assertEquals(audio.size.toLong(), bytes)
        assertEquals(1f, progresso.last())
        assertArrayEquals(audio, store.local("acervo:12")!!.readBytes())
        assertEquals("/r2/arquivo", servidor.takeRequest().let { servidor.takeRequest().url.encodedPath })
        // O id com `:` volta inteiro do nome do arquivo.
        assertEquals(mapOf("acervo:12" to audio.size.toLong()), store.reconciliar())
    }

    @Test
    fun `download recusado nao deixa nada no aparelho`() = runTest {
        servidor.enqueue(MockResponse.Builder().code(404).build())
        val store = store()
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { store.baixar("a", servidor.url("/x").toString()) } }
        assertNull(store.local("a"))
        assertTrue(pasta().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `servidor que nao responde e conexao que para no meio sao abandonados`() = runTest {
        servidor.enqueue(MockResponse.Builder().headersDelay(3, TimeUnit.SECONDS).body("x").build())
        val calado = store(primeiroByteMs = 200)
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { calado.baixar("a", servidor.url("/x").toString()) } }
        servidor.enqueue(MockResponse.Builder().body(Buffer().write(audio)).throttleBody(50_000, 3, TimeUnit.SECONDS).build())
        val travado = store(entrePedacosMs = 300)
        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { travado.baixar("b", servidor.url("/y").toString()) } }
        assertTrue(pasta().listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `ao abrir, o que esta na pasta e o indice, e a sobra de um download interrompido sai`() = runTest {
        pasta().mkdirs()
        File(pasta(), "p1").writeBytes(ByteArray(10))
        File(pasta(), "acervo%3A3.part").writeBytes(ByteArray(99))
        val repo = OfflineRepo(store(), this) { rede }
        repo.iniciar()
        assertEquals(mapOf("p1" to 10L), repo.estado.value.baixadas)
        assertFalse(File(pasta(), "acervo%3A3.part").exists())
        assertTrue(repo.arquivoLocal(faixa("p1"))!!.startsWith("file:"))
        assertNull(repo.arquivoLocal(faixa("outra")))
    }

    @Test
    fun `baixar marca a faixa e avisa, e o segundo toque remove do aparelho`() = runTest {
        servidor.enqueue(corpo())
        val repo = OfflineRepo(store(), this) { rede }
        val avisos = ouvir(repo)
        repo.alternar(faixa("p1"))
        assertEquals(setOf("p1"), repo.estado.value.baixando.keys)
        repo.alternar(faixa("p1")) // já está a caminho: o toque repetido não começa outro
        assentar()
        assertEquals(1, servidor.requestCount)
        assertEquals(mapOf("p1" to audio.size.toLong()), repo.estado.value.baixadas)
        assertTrue(repo.estado.value.baixando.isEmpty())
        repo.alternar(faixa("p1"))
        assentar()
        assertTrue(repo.estado.value.baixadas.isEmpty())
        assertTrue(pasta().listFiles().orEmpty().isEmpty())
        assertEquals(listOf(AvisoDoDownload.Salva, AvisoDoDownload.Removida), avisos)
    }

    @Test
    fun `sem rede o pedido nem comeca, e a falha de um download pedido e avisada`() = runTest {
        val repo = OfflineRepo(store(), this) { rede }
        val avisos = ouvir(repo)
        rede = false
        repo.alternar(faixa("p1"))
        assertEquals(0, servidor.requestCount)
        rede = true
        servidor.enqueue(MockResponse.Builder().code(500).build())
        repo.alternar(faixa("p1"))
        assentar()
        assertTrue(repo.estado.value.baixando.isEmpty())
        assertEquals(listOf(AvisoDoDownload.ConecteParaBaixar, AvisoDoDownload.Falha), avisos)
    }

    @Test
    fun `o smart buffer e calado na falha, diz quando salvou e nunca remove`() = runTest {
        val repo = OfflineRepo(store(), this) { rede }
        val avisos = ouvir(repo)
        servidor.enqueue(MockResponse.Builder().code(500).build())
        repo.alternar(faixa("p1"), silencioso = true)
        assentar()
        assertTrue(avisos.isEmpty())
        servidor.enqueue(corpo())
        repo.alternar(faixa("p1"), silencioso = true)
        assentar()
        repo.alternar(faixa("p1"), silencioso = true)
        assentar()
        assertEquals(setOf("p1"), repo.estado.value.baixadas.keys)
        assertEquals(listOf<AvisoDoDownload>(AvisoDoDownload.BufferSalvo), avisos)
    }

    @Test
    fun `faixa sem audio fica so com a marca, e limpar devolve o espaco`() = runTest {
        servidor.enqueue(corpo())
        val repo = OfflineRepo(store(), this) { rede }
        val avisos = ouvir(repo)
        repo.alternar(faixa("demo1", stream = ""))
        repo.alternar(faixa("p1"))
        assentar()
        assertEquals(1_600_000L, repo.estado.value.baixadas["demo1"])
        // A marca não é um arquivo de áudio: o player não a recebe como fonte.
        assertNull(repo.arquivoLocal(faixa("demo1", stream = "")))
        repo.limpar()
        assertTrue(repo.estado.value.baixadas.isEmpty())
        assertTrue(pasta().listFiles().orEmpty().isEmpty())
        assertEquals(AvisoDoDownload.Apagados(1_600_000L + audio.size), avisos.last())
    }
}
