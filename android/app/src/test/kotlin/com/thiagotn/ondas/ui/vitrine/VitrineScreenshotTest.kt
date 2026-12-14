package com.thiagotn.ondas.ui.vitrine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.OndasTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Um screenshot por componente do design system, no tema escuro padrão e no único claro.
 * As referências ficam em `src/test/snapshots`; compare-as com os previews do artefato "ondas Android".
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h760dp-xhdpi")
class VitrineScreenshotTest(private val nome: String, private val tema: String) {

    @Test
    fun componente() {
        val mostra = MOSTRAS.first { it.nome == nome }
        captureRoboImage("src/test/snapshots/$nome.$tema.png") {
            OndasTheme(tema, movimento = false) {
                if (mostra.forma == Forma.Bloco) {
                    Box(Modifier.fillMaxWidth().background(Ondas.cores.bg).padding(16.dp)) { mostra.conteudo {} }
                } else {
                    Box(Modifier.fillMaxWidth().height(760.dp).background(Ondas.cores.bg)) { mostra.conteudo {} }
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}.{1}")
        fun casos(): List<Array<String>> =
            MOSTRAS.flatMap { m -> listOf("catppuccin-mocha", "github-light").map { arrayOf(m.nome, it) } }
    }
}
