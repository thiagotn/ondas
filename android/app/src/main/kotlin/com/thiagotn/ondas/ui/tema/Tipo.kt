package com.thiagotn.ondas.ui.tema

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.thiagotn.ondas.R

/** Uma família só: JetBrains Mono completa (não o recorte latino), pesos 400, 500 e 700. */
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private fun estilo(tamanho: Int, peso: FontWeight = FontWeight.Normal, altura: Float = 1.5f, espaco: Float = 0f) = TextStyle(
    fontFamily = JetBrainsMono,
    fontSize = tamanho.sp,
    fontWeight = peso,
    lineHeight = (tamanho * altura).sp,
    letterSpacing = espaco.em,
    // Números que mudam (tempo, contagem) não podem dançar: algarismos tabulares.
    fontFeatureSettings = "tnum",
)

/** Os onze estilos do design system. 500 só na marca; 700 só em [mode]. */
@Immutable
data class OndasTipo(
    val display: TextStyle = estilo(30, FontWeight.Medium, 1.25f, -0.02f),
    val headline: TextStyle = estilo(24, FontWeight.Medium, 1.25f, -0.02f),
    val title: TextStyle = estilo(22, FontWeight.Medium, 1.25f),
    val input: TextStyle = estilo(16),
    val lead: TextStyle = estilo(15),
    val prompt: TextStyle = estilo(14),
    val body: TextStyle = estilo(13),
    val meta: TextStyle = estilo(12),
    val mode: TextStyle = estilo(12, FontWeight.Bold, espaco = 0.04f),
    val status: TextStyle = estilo(11),
    val caption: TextStyle = estilo(10),
)
