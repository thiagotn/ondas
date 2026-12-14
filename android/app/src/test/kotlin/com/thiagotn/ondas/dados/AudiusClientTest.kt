package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Origem
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AudiusClientTest {
    private val servidor = MockWebServer()

    @Before fun subir() = servidor.start()

    @After fun descer() = servidor.close()

    /** O formato que a API devolve hoje, com o `mirrors` (uma lista) dentro de `artwork`. */
    private val emAlta = """{"data":[
      {"id":"bpP18AM","title":"Baila","genre":"Hip-Hop/Rap","duration":252,"is_streamable":true,"is_available":true,"is_stream_gated":false,
       "user":{"name":"Rixx","id":"x"},"artwork":{"150x150":"https://c/150.jpg","480x480":"https://c/480.jpg","1000x1000":"https://c/1000.jpg","mirrors":["https://m1","https://m2"]},
       "campo_novo":{"a":1}},
      {"id":"g2","title":"Paga","genre":null,"duration":61,"is_stream_gated":true,"user":{"name":""},"artwork":null},
      {"id":"fora","title":"Sumiu","is_available":false},
      {"id":"mudo","title":"Sem stream","is_streamable":false},
      {"title":"sem id"},
      {"id":"torta","title":"Tipo errado","duration":"muito"}
    ]}"""

    @Test
    fun `le o em alta real, descarta o que nao toca e nao manda o cookie da sessao`() {
        val raiz = servidor.url("/").toString().trimEnd('/')
        servidor.enqueue(MockResponse.Builder().body("""{"data":["$raiz"],"env":"prod"}""").build())
        servidor.enqueue(MockResponse.Builder().body(emAlta).build())
        // O cliente do app carrega o cookie da sessão; o do Audius não pode levá-lo.
        val comSessao = OkHttpClient.Builder().cookieJar(object : CookieJar {
            override fun loadForRequest(url: HttpUrl) = listOf(Cookie.Builder().name("ondas_session").value("abc").domain(url.host).build())
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
        }).build()

        val faixas = runBlocking { AudiusClient(comSessao, raiz).emAlta(24) }

        assertNull(servidor.takeRequest().headers["Cookie"])
        val pedido = servidor.takeRequest()
        assertEquals("/v1/tracks/trending?app_name=ONDAS&limit=24", pedido.url.encodedPath + "?" + pedido.url.encodedQuery)
        assertNull(pedido.headers["Cookie"])

        assertEquals(listOf("bpP18AM", "g2"), faixas.map { it.id })
        val a = faixas[0]
        assertEquals("Rixx", a.artista)
        assertEquals("hiphoprap", a.genero)
        assertEquals(252, a.duracao)
        assertEquals("https://c/480.jpg", a.capa)
        assertEquals("https://c/150.jpg", a.capaMini)
        assertEquals("$raiz/v1/tracks/bpP18AM/stream?app_name=ONDAS", a.stream)
        assertEquals(false, a.premium)
        assertEquals(Origem.Audius, a.origem)
        val b = faixas[1]
        assertEquals("—", b.artista)
        assertEquals("outros", b.genero)
        assertEquals(true, b.premium)
        assertEquals("", b.capa)
    }
}
