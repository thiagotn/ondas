package com.thiagotn.ondas.player

import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Usuario
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class MotorFalso : Motor {
    override var ouvinte: OuvinteDoMotor? = null
    val chamadas = mutableListOf<String>()
    override var pausado = true
    var fonte = ""
    override fun carregar(faixa: Faixa) { chamadas += "carregar ${faixa.id}"; fonte = faixa.stream; pausado = true }
    override fun tocar() { chamadas += "tocar"; pausado = false }
    override fun pausar() { chamadas += "pausar"; pausado = true; ouvinte?.tocando(false) }
    override fun buscar(segundos: Double) { chamadas += "buscar $segundos" }
    override fun parar() { chamadas += "parar"; pausado = true }
    fun soa() = ouvinte!!.tocando(true)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerControllerTest {
    private val motor = MotorFalso()
    private var relogio = 1_000L
    private var rede = true
    private var servico = 0
    private val noAparelho = mutableMapOf<String, String>()
    private val player = PlayerController(motor, { rede }, { relogio }, { 0.0 }, { servico++ }, { noAparelho[it.id] })

    // Sem marca de premium, a 3ª (t2) é [pro] pela posição: trancada para visitante.
    private val catalogo = (0..4).map { Faixa("t$it", "faixa $it", "x", "g", 100 + it, stream = "s$it") }

    private fun carregado(usuario: Usuario? = Usuario("a")) = player.definirCatalogo(catalogo, usuario)

    @Test
    fun `tocar carrega, sobe o servico e so vira tocando quando o som sai`() {
        carregado()
        player.tocar(1)
        assertEquals(listOf("carregar t1", "tocar"), motor.chamadas)
        assertEquals(1, servico)
        val e = player.estado.value
        assertEquals("t1", e.curId)
        assertEquals(101.0, e.dur, 0.0)
        assertTrue(e.esperando)
        motor.soa()
        assertTrue(player.estado.value.tocando)
        assertFalse(player.estado.value.esperando)
    }

    @Test
    fun `faixa baixada toca do arquivo, com o buffer cheio, e a tela continua mostrando a faixa de verdade`() {
        carregado()
        noAparelho["t1"] = "file:///offline/t1"
        player.tocar(1)
        assertEquals("file:///offline/t1", motor.fonte)
        motor.ouvinte?.buffer(0.2) // o motor diz quanto leu do arquivo; a tela continua com o buffer cheio
        assertEquals(1.0, player.estado.value.buf, 0.0)
        assertEquals("s1", player.estado.value.faixa?.stream)
        player.tocar(0)
        assertEquals("s0", motor.fonte)
        assertEquals(0.0, player.estado.value.buf, 0.0)
    }

    @Test
    fun `o alvo do buffer e a proxima da fila que ainda nao esta no aparelho`() {
        carregado()
        player.definirFila(listOf("t3", "t1", "t0"))
        player.tocar(1)
        assertEquals("t0", player.alvoDoBuffer(emptySet())?.id)
        assertEquals(null, player.alvoDoBuffer(setOf("t0")))
    }

    @Test
    fun `visitante esbarra na faixa pro e o player nao muda`() = runTest(UnconfinedTestDispatcher()) {
        carregado(null)
        val barradas = mutableListOf<Faixa>()
        val job = launch { player.barradas.toList(barradas) }
        player.tocar(2)
        assertEquals(listOf("t2"), barradas.map { it.id })
        assertNull(player.estado.value.faixa)
        assertTrue(motor.chamadas.isEmpty())
        job.cancel()
    }

    @Test
    fun `proxima pula a trancada e anda pela fila da tela`() {
        carregado(null)
        player.tocar(1)
        player.passo(1) // t2 é [pro] para visitante: vai para t3
        assertEquals("t3", player.estado.value.curId)
        player.definirFila(listOf("t4", "t0"))
        player.passo(1) // t3 está fora da fila: entra pela primeira linha
        assertEquals("t4", player.estado.value.curId)
        player.passo(1)
        assertEquals("t0", player.estado.value.curId)
        player.passo(-1)
        assertEquals("t4", player.estado.value.curId)
    }

    @Test
    fun `alternar sem nada carregado toca a primeira, depois pausa e retoma`() {
        carregado()
        player.alternar()
        assertEquals("t0", player.estado.value.curId)
        motor.soa()
        player.alternar()
        assertEquals("pausar", motor.chamadas.last())
        assertFalse(player.estado.value.tocando)
        player.alternar()
        assertEquals("tocar", motor.chamadas.last())
    }

    @Test
    fun `fim da faixa - proxima, repetir e nada a frente`() = runTest(UnconfinedTestDispatcher()) {
        val avisos = mutableListOf<Aviso>()
        val job = launch { player.avisos.toList(avisos) }
        carregado()
        player.tocar(3)
        motor.soa()
        player.terminou()
        assertEquals("t4", player.estado.value.curId)
        player.alternarRepetir()
        motor.chamadas.clear()
        player.terminou()
        assertEquals(listOf("buscar 0.0", "tocar"), motor.chamadas)
        assertEquals("t4", player.estado.value.curId)
        // Visitante com um catálogo só de [pro]: não há para onde ir.
        player.alternarRepetir()
        player.definirCatalogo(listOf(Faixa("p", "paga", "x", "g", 10, stream = "s", premium = true)), null)
        player.terminou()
        assertEquals(listOf(Aviso.NadaParaTocar), avisos)
        assertFalse(player.estado.value.tocando)
        job.cancel()
    }

    @Test
    fun `erro pula a faixa, e na terceira falha seguida desiste e espera a rede`() = runTest(UnconfinedTestDispatcher()) {
        val avisos = mutableListOf<Aviso>()
        val job = launch { player.avisos.toList(avisos) }
        carregado()
        player.tocar(0)
        rede = false
        player.erro()
        assertEquals("t1", player.estado.value.curId)
        player.erro()
        assertEquals("t2", player.estado.value.curId)
        player.erro()
        assertEquals("t2", player.estado.value.curId)
        assertEquals(listOf(Aviso.StreamIndisponivel, Aviso.StreamIndisponivel, Aviso.SemRede), avisos)
        assertFalse(player.estado.value.tocando)

        // A rede volta dentro da janela: segue para a próxima, com o recado.
        relogio += 60_000
        rede = true
        player.aoVoltarARede()
        assertEquals("t3", player.estado.value.curId)
        assertEquals(Aviso.Retomando, avisos.last())
        // E não há mais pendência: voltar para a tela não mexe em nada.
        motor.soa()
        motor.chamadas.clear()
        player.aoVoltarParaATela()
        assertTrue(motor.chamadas.isEmpty())
        job.cancel()
    }

    @Test
    fun `a pendencia vence em cinco minutos, e um gesto da pessoa a apaga`() {
        carregado()
        player.tocar(0)
        repeat(3) { player.erro() }
        val parada = player.estado.value.curId
        relogio += 5 * 60_000 + 1
        player.aoVoltarARede()
        assertEquals(parada, player.estado.value.curId)

        repeat(3) { player.erro() }
        player.passo(-1) // a pessoa escolheu outra coisa
        val escolhida = player.estado.value.curId
        player.aoVoltarARede()
        assertEquals(escolhida, player.estado.value.curId)
    }

    @Test
    fun `som saindo zera a conta de falhas`() {
        carregado()
        player.tocar(0)
        player.erro()
        player.erro()
        motor.soa()
        player.erro() // seria a terceira; como tocou no meio, ainda pula
        assertEquals("t3", player.estado.value.curId)
    }

    @Test
    fun `armar deixa a faixa parada no ponto, e o play comeca dali`() {
        carregado()
        assertTrue(player.armar("t3", 42.0))
        assertEquals("t3", player.armadoEm())
        assertEquals(42.0, player.estado.value.t, 0.0)
        assertFalse(player.estado.value.tocando)
        assertEquals(listOf("parar"), motor.chamadas)
        player.buscarFracao(0.5) // mexer na onda com o player armado só muda o ponto
        assertEquals(listOf("parar"), motor.chamadas)
        player.pedirPlay()
        assertEquals(listOf("parar", "carregar t3", "buscar 51.5", "tocar"), motor.chamadas)
        assertNull(player.armadoEm())
    }

    @Test
    fun `armar nao toma o lugar de quem esta tocando nem arma faixa trancada`() {
        carregado(null)
        assertFalse(player.armar("t2", 10.0))
        assertFalse(player.armar("nao-existe", 10.0))
        player.tocar(0)
        motor.soa()
        assertFalse(player.armar("t1", 10.0))
        assertEquals("t0", player.estado.value.curId)
    }

    @Test
    fun `quando o catalogo muda a faixa atual e reancorada pelo id`() {
        carregado()
        player.tocar(1)
        val minha = Faixa("acervo:1", "minha", "eu", "acervo", 50, stream = "m", premium = false)
        player.definirCatalogo(listOf(minha) + catalogo, Usuario("a"))
        assertEquals(2, player.estado.value.atual)
        assertEquals("t1", player.estado.value.curId)
        player.definirCatalogo(listOf(minha), Usuario("a"))
        assertEquals(-1, player.estado.value.atual)
        assertEquals("t1", player.estado.value.curId) // continua tocando o que tocava
    }

    @Test
    fun `buscar respeita a duracao e encerrar cala o player`() {
        carregado()
        player.tocar(0)
        player.tempo(90.0)
        player.buscarPor(30.0)
        assertEquals("buscar 100.0", motor.chamadas.last())
        player.buscarPor(-500.0)
        assertEquals("buscar 0.0", motor.chamadas.last())
        player.alternarAleatorio()
        player.encerrar()
        assertEquals("parar", motor.chamadas.last())
        assertNull(player.estado.value.faixa)
        assertTrue(player.estado.value.aleatorio)
    }
}
