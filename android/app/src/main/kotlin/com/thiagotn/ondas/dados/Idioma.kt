package com.thiagotn.ondas.dados

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** A fonte do sistema cresce até aqui; acima disso as linhas de faixa deixam de caber (regra do design system). */
private const val ESCALA_MAXIMA = 1.3f

/**
 * O idioma que a pessoa escolheu para o app. Mora num arquivo próprio e de leitura imediata, porque
 * a Activity precisa dele antes de existir tela (`attachBaseContext`).
 */
class IdiomaGuardado(contexto: Context) : IdiomaDoAparelho {
    private val arquivo = contexto.applicationContext.getSharedPreferences("idioma", Context.MODE_PRIVATE)

    override fun ler(): String? = arquivo.getString("codigo", null)

    // `commit`, não `apply`: a tela nasce de novo logo em seguida e precisa encontrar o valor.
    override fun gravar(codigo: String) {
        arquivo.edit().putString("codigo", codigo).commit()
    }
}

/**
 * O contexto em que a Activity desenha: no idioma escolhido (sem escolha, o do sistema) e com a
 * escala de fonte limitada.
 */
fun Context.comIdiomaEEscala(): Context {
    val config = Configuration(resources.configuration)
    IdiomaGuardado(this).ler()?.let {
        val local = Locale.forLanguageTag(it)
        Locale.setDefault(local)
        config.setLocale(local)
    }
    if (config.fontScale > ESCALA_MAXIMA) config.fontScale = ESCALA_MAXIMA
    return createConfigurationContext(config)
}

/** O idioma em que o app está de fato: o escolhido ou, sem escolha, o que o sistema resolveu entre os três. */
fun Context.idiomaEmUso(): String = when (resources.configuration.locales[0].language) {
    "en" -> "en"
    "es" -> "es"
    else -> "pt-BR"
}
