package com.thiagotn.ondas

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thiagotn.ondas.app.AppViewModel
import com.thiagotn.ondas.ui.telas.OndasRaiz
import com.thiagotn.ondas.ui.tema.OndasTheme
import com.thiagotn.ondas.ui.tema.acharTema
import com.thiagotn.ondas.app.Maestro
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var maestro: Maestro
    private val app: AppViewModel by viewModels()

    /** O texto que outro app mandou pelo "Compartilhar". O que fazer com ele é decisão do app, não daqui. */
    private fun receber(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val texto = listOfNotNull(intent.getStringExtra(Intent.EXTRA_TEXT), intent.getStringExtra(Intent.EXTRA_SUBJECT)).joinToString(" ")
        app.receberTexto(texto)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receber(intent)
    }

    override fun onStart() {
        super.onStart()
        maestro.aoVoltarParaATela()
    }

    override fun onStop() {
        maestro.aoSairDaTela()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Só na primeira criação: girar a tela não oferece o mesmo link de novo.
        if (savedInstanceState == null) receber(intent)
        setContent {
            val guardado by app.tema.collectAsStateWithLifecycle()
            // Até o disco dizer o tema da pessoa, nada é desenhado: o fundo da janela já é o da marca.
            val temaId = guardado ?: return@setContent
            // As barras do sistema acompanham o tema: ícones escuros só no tema claro.
            LaunchedEffect(temaId) {
                val estilo = if (acharTema(temaId).claro) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = estilo, navigationBarStyle = estilo)
            }
            OndasTheme(temaId) { OndasRaiz(temaId, app) }
        }
    }
}
