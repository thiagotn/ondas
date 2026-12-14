package com.thiagotn.ondas

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.thiagotn.ondas.dados.comIdiomaEEscala
import com.thiagotn.ondas.ui.componentes.Desastre
import com.thiagotn.ondas.ui.tema.TEMA_PADRAO
import kotlinx.coroutines.launch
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

    // O idioma escolhido e o teto da escala de fonte valem desde o primeiro desenho.
    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.comIdiomaEEscala())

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
        // O idioma mudou (por gesto, ou porque a conta trouxe outro): a tela nasce de novo, no idioma novo.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { app.idiomaMudou.collect { recreate() } } }
        val bilhete = bilheteDaQueda(this)
        var queda by mutableStateOf(runCatching { bilhete.takeIf { it.isFile }?.readText() }.getOrNull())
        setContent {
            val aparencia by app.aparencia.collectAsStateWithLifecycle()
            // Até o disco dizer o tema da pessoa, nada é desenhado: o fundo da janela já é o da marca.
            val temaId = (aparencia ?: return@setContent).tema ?: TEMA_PADRAO
            // As barras do sistema acompanham o tema: ícones escuros só no tema claro.
            LaunchedEffect(temaId) {
                val estilo = if (acharTema(temaId).claro) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = estilo, navigationBarStyle = estilo)
            }
            OndasTheme(temaId) {
                val detalhe = queda
                if (detalhe == null) {
                    OndasRaiz(temaId, app)
                } else {
                    Desastre(
                        stringResource(R.string.desastre_titulo), detalhe, stringResource(R.string.desastre_consolo), stringResource(R.string.desastre_continuar),
                        aoRecarregar = { bilhete.delete(); queda = null },
                    )
                }
            }
        }
    }
}
