package com.thiagotn.ondas.ui.tema

import android.provider.Settings
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

private val LocalCores = staticCompositionLocalOf<OndasCores> { error("fora de OndasTheme") }
private val LocalTipo = staticCompositionLocalOf { OndasTipo() }
private val LocalMovimento = staticCompositionLocalOf { true }

/** O acesso aos tokens: `Ondas.cores.accent`, `Ondas.tipo.body`. */
object Ondas {
    val cores: OndasCores
        @Composable @ReadOnlyComposable get() = LocalCores.current
    val tipo: OndasTipo
        @Composable @ReadOnlyComposable get() = LocalTipo.current

    /** Falso quando o sistema está com animações desligadas: nada pisca, gira ou desliza. */
    val movimento: Boolean
        @Composable @ReadOnlyComposable get() = LocalMovimento.current
}

/**
 * O tema do app. Não há Material por baixo: sem ripple, sem Switch, sem Snackbar: os componentes
 * do design system são desenhados sobre o Foundation.
 */
@Composable
fun OndasTheme(temaId: String = TEMA_PADRAO, movimento: Boolean? = null, conteudo: @Composable () -> Unit) {
    val cores = remember(temaId) { coresDe(acharTema(temaId)) }
    val resolver = LocalContext.current.contentResolver
    val comMovimento = movimento ?: remember {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    CompositionLocalProvider(
        LocalCores provides cores,
        LocalMovimento provides comMovimento,
        LocalTextSelectionColors provides TextSelectionColors(cores.accent, cores.accent.copy(alpha = 0.3f)),
        content = conteudo,
    )
}
