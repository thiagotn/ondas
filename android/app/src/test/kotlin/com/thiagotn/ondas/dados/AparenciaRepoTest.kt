package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.Usuario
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
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AparenciaRepoTest {
    private val servidor = MockWebServer()
    private val disco = mutableMapOf<String, String>()
    private val guarda = object : GuardaDeTexto {
        override suspend fun ler(chave: String) = disco[chave]
        override suspend fun gravar(chave: String, valor: String?) { if (valor == null) disco.remove(chave) else disco[chave] = valor }
    }
    private var idiomaGuardado: String? = null
    private val idioma = object : IdiomaDoAparelho {
        override fun ler() = idiomaGuardado
        override fun gravar(codigo: String) { idiomaGuardado = codigo }
    }
    private val temas = listOf("catppuccin-mocha", "nord", "dracula", "github-light")
    private var conta: Usuario? = Usuario("ana", "ana@ondas.test", prefs = Prefs())
    private var expirou = 0
    private var ouvinte: Job? = null

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    private fun usuarioJson(prefs: String) = MockResponse.Builder().body("""{"name":"ana","email":"ana@ondas.test","publico":true,"prefs":$prefs}""").addHeader("Content-Type", "application/json").build()
    private fun pedido() = servidor.takeRequest(2, TimeUnit.SECONDS)!!.let { "${it.method} ${it.url.encodedPath} ${it.body?.utf8().orEmpty()}" }

    private fun TestScope.repo() = AparenciaRepo(
        criarApi(servidor.url("/"), OkHttpClient()), guarda, idioma, temas, this, { conta }, { conta = it }, { expirou++ }, esperar = { },
    )

    private suspend fun TestScope.assentar() {
        advanceUntilIdle()
        coroutineContext[Job]!!.children.toList().forEach { if (it.isActive && it !== ouvinte) it.join() }
    }

    @Test
    fun `um gesto vale na hora, fica no disco e sobe so o campo que mudou`() = runTest {
        val repo = repo()
        servidor.enqueue(usuarioJson("""{"tema":"nord"}"""))
        repo.mudar(Prefs(tema = "nord"))
        assentar()
        assertEquals(Prefs(tema = "nord"), repo.escolhas.value)
        assertEquals("""PATCH /api/auth/prefs {"prefs":{"tema":"nord"}}""", pedido())
        assertEquals("""{"tema":"nord"}""", disco["aparencia"])
        assertNull(disco["prefs-pendente"])
        assertEquals(Prefs(tema = "nord"), conta?.prefs)
    }

    @Test
    fun `sem rede a mudanca fica na fila e sobe quando a rede volta`() = runTest {
        val repo = repo()
        servidor.close()
        repo.mudar(Prefs(opacity = 0.7, blur = 9))
        assentar()
        assertEquals(Prefs(opacity = 0.7, blur = 9), repo.escolhas.value)
        assertEquals("""{"opacity":0.7,"blur":9}""", disco["prefs-pendente"])
    }

    @Test
    fun `visitante e servidor antigo mudam so o aparelho`() = runTest {
        val repo = repo()
        conta = null
        repo.mudar(Prefs(tema = "dracula"))
        conta = Usuario("ana", "ana@ondas.test")
        repo.mudar(Prefs(wall = "nenhum"))
        assentar()
        assertEquals(Prefs(tema = "dracula", wall = "nenhum"), repo.escolhas.value)
        assertEquals(0, servidor.requestCount)
        assertNull(disco["prefs-pendente"])
    }

    @Test
    fun `a conta vence o aparelho, e o idioma dela faz a tela nascer de novo`() = runTest {
        disco["aparencia"] = """{"tema":"dracula"}"""
        disco["prefs-adotadas"] = "1"
        val repo = repo()
        val idiomas = mutableListOf<String>()
        ouvinte = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repo.idiomaMudou.toList(idiomas) }
        repo.aoChegarSessao(Usuario("ana", prefs = Prefs(tema = "nord", idioma = "es")))
        assentar()
        assertEquals(Prefs(tema = "nord", idioma = "es"), repo.escolhas.value)
        assertEquals("es", idiomaGuardado)
        assertEquals(listOf("es"), idiomas)
        assertEquals(0, servidor.requestCount)
    }

    @Test
    fun `no primeiro login o aparelho entrega o que ja tinha, uma vez so`() = runTest {
        disco["aparencia"] = """{"tema":"dracula"}"""
        idiomaGuardado = "en"
        val repo = repo()
        servidor.enqueue(usuarioJson("""{"tema":"dracula","idioma":"en"}"""))
        repo.aoChegarSessao(conta)
        assentar()
        assertEquals("""PATCH /api/auth/prefs {"prefs":{"tema":"dracula","idioma":"en"}}""", pedido())
        assertEquals("1", disco["prefs-adotadas"])
        // Outra conta entra neste aparelho, sem nada escolhido: o tema de quem saiu não é gravado nela.
        repo.aoChegarSessao(null)
        conta = Usuario("bia", prefs = Prefs())
        repo.aoChegarSessao(conta)
        assentar()
        assertEquals(1, servidor.requestCount)
    }

    @Test
    fun `a fila de quem saiu nao sobe para a proxima conta, e sessao vencida volta ao login`() = runTest {
        disco["prefs-pendente"] = """{"tema":"nord"}"""
        disco["prefs-adotadas"] = "1"
        val repo = repo()
        repo.aoChegarSessao(null)
        assertNull(disco["prefs-pendente"])
        servidor.enqueue(MockResponse.Builder().code(401).build())
        repo.mudar(Prefs(blur = 4))
        assentar()
        assertEquals(1, expirou)
    }
}
