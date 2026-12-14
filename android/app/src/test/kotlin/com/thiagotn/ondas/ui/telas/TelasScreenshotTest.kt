package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.thiagotn.ondas.app.EstadoDoCadastro
import com.thiagotn.ondas.app.EstadoDoCatalogo
import com.thiagotn.ondas.app.EstadoDoLogin
import com.thiagotn.ondas.dados.ErroDaApi
import com.thiagotn.ondas.dominio.Catalogo
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.Fonte
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.faixasDemo
import com.thiagotn.ondas.player.EstadoDoPlayer
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.OndasTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val minha = Faixa("acervo:1", "gravação de ensaio", "thiago", "acervo", 187, stream = "s", premium = false, origem = Origem.Acervo)
private val demo = EstadoDoCatalogo(Catalogo(faixasDemo(), Fonte.DemoOffline), carregando = false)
private val comAcervo = EstadoDoCatalogo(Catalogo(listOf(minha) + faixasDemo(), Fonte.Audius, acervo = 1), carregando = false)

private val semAcoes = AcoesDoPlayer({}, {}, {}, {}, {}, {})
private val comPicos = minha.copy(picos = "AEIMQUYcgkosw048_840wsokgcYUQMIEA".repeat(6))
private val tocandoAcervo = EstadoDoPlayer(atual = 0, faixa = comPicos, t = 71.0, dur = 187.0, buf = 0.62, tocando = true, aleatorio = true)
private val esperandoAudius = EstadoDoPlayer(atual = 3, faixa = faixasDemo()[3].copy(stream = "https://x/s"), t = 0.0, dur = 172.0, esperando = true, repetir = true)

private val TELAS: Map<String, @Composable () -> Unit> = mapOf(
    "Login" to { TelaDeLogin(EstadoDoLogin(), {}, {}, {}, {}, {}) },
    "LoginRecusado" to {
        TelaDeLogin(EstadoDoLogin("t@x.com", "12345678", ErroDaApi(401, "credenciais_invalidas", mensagem = "x")), {}, {}, {}, {}, {})
    },
    "Cadastro" to { TelaDeCadastro(EstadoDoCadastro(), {}, {}, {}) },
    "CadastroRecebido" to { TelaDeCadastro(EstadoDoCadastro(recebido = true), {}, {}, {}) },
    "EmAltaCarregando" to { AbaEmAlta(EstadoDoCatalogo(), null, "tudo", {}, null, {}, {}) },
    "EmAltaVisitante" to { AbaEmAlta(demo, null, "tudo", {}, null, {}, {}) },
    "EmAltaLogadoGenero" to { AbaEmAlta(comAcervo, Usuario("thiago"), "techno", {}, "demo9", {}, {}) },
    "EmAltaSoAcervoVazio" to {
        AbaEmAlta(EstadoDoCatalogo(Catalogo(emptyList(), Fonte.Acervo), carregando = false), Usuario("thiago", publico = false), "tudo", {}, null, {}, {})
    },
    "BuscarSugestoes" to { AbaBuscar(demo, Usuario("thiago"), "", {}, null, {}, {}) },
    "BuscarResultados" to { AbaBuscar(demo, null, "#techno", {}, null, {}, {}) },
    "PlayerMini" to { Box(Modifier.fillMaxWidth()) { BarraDoPlayer(tocandoAcervo, semAcoes) {} } },
    "PlayerCheio" to { PlayerCheio(tocandoAcervo, semAcoes) {} },
    "PlayerCheioSemPicos" to { PlayerCheio(esperandoAudius, semAcoes) {} },
    "BuscarVazio" to { AbaBuscar(demo, null, "nada disso", {}, null, {}, {}) },
)

/** As telas da fase 2 com dados fixos, no tema escuro padrão e no claro. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h760dp-xhdpi")
class TelasScreenshotTest(private val nome: String, private val tema: String) {

    @Test
    fun tela() {
        captureRoboImage("src/test/snapshots/telas/$nome.$tema.png") {
            OndasTheme(tema, movimento = false) {
                Box(Modifier.fillMaxWidth().height(760.dp).background(Ondas.cores.bg)) { TELAS.getValue(nome)() }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}.{1}")
        fun casos(): List<Array<String>> = TELAS.keys.flatMap { n -> listOf("catppuccin-mocha", "github-light").map { arrayOf(n, it) } }
    }
}
