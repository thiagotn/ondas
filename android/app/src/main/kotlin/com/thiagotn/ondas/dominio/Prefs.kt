package com.thiagotn.ondas.dominio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// O porte de `packages/core/src/prefs.ts`. `CasosDasPrefsTest` exige as respostas do core.

const val OPACIDADE_MIN = 0.3
const val OPACIDADE_MAX = 1.0
const val DESFOQUE_MAX = 40

/** O desfoque de quem nunca mexeu nele (`blur: 16` no store da PWA). */
const val DESFOQUE_PADRAO = 16

/** A opacidade que o fundo ganha quando a pessoa escolhe uma imagem e ele ainda estava opaco. */
const val OPACIDADE_AO_ENVIAR = 0.8

val IDIOMAS = listOf("pt-BR", "en", "es")
val FUNDOS = listOf("capa", "imagem", "nenhum")

/**
 * A aparência que segue a conta. Campo ausente tem sentido: "a conta nunca escolheu". A imagem de
 * fundo não está aqui: é um arquivo e fica no aparelho que a escolheu; o que viaja é `wall`, o modo.
 */
@Serializable
data class Prefs(
    val tema: String? = null,
    val idioma: String? = null,
    val opacity: Double? = null,
    val blur: Int? = null,
    val wall: String? = null,
) {
    val vazio: Boolean get() = this == Prefs()

    /** O que `outra` traz por cima do que há aqui. */
    operator fun plus(outra: Prefs) = Prefs(outra.tema ?: tema, outra.idioma ?: idioma, outra.opacity ?: opacity, outra.blur ?: blur, outra.wall ?: wall)

    /** Tira daqui os campos que em `enviada` têm o mesmo valor: o que subiu sai da fila; o que mudou no caminho, fica. */
    fun semOQueSubiu(enviada: Prefs) = Prefs(
        tema.takeIf { it != enviada.tema }, idioma.takeIf { it != enviada.idioma }, opacity.takeIf { it != enviada.opacity },
        blur.takeIf { it != enviada.blur }, wall.takeIf { it != enviada.wall },
    )
}

private fun JsonElement?.textoCru(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.numero(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

/**
 * A peneira do que vem de fora. Valor desconhecido é descartado, não trocado por um padrão: um tema
 * que este app não tem precisa significar "não sei", ou seria aplicado errado e subido por cima do certo.
 */
fun lerPrefs(bruto: JsonElement?, temas: Collection<String>): Prefs {
    val b = bruto as? JsonObject ?: return Prefs()
    return Prefs(
        tema = b["tema"].textoCru()?.takeIf { it in temas },
        idioma = b["idioma"].textoCru()?.takeIf { it in IDIOMAS },
        opacity = b["opacity"].numero()?.let { Math.round(it.coerceIn(OPACIDADE_MIN, OPACIDADE_MAX) * 100) / 100.0 },
        blur = b["blur"].numero()?.let { Math.round(it).toInt().coerceIn(0, DESFOQUE_MAX) },
        wall = b["wall"].textoCru()?.takeIf { it in FUNDOS },
    )
}

/** O fundo que a tela mostra: `imagem` sem imagem neste aparelho aparece como `capa`, sem mudar a preferência. */
fun fundoEfetivo(wall: String, temImagem: Boolean): String = if (wall == "imagem" && !temImagem) "capa" else wall

data class DecisaoDePrefs(val subir: Prefs = Prefs(), val aplicar: Prefs = Prefs())

/**
 * Quem vence, campo a campo, entre a conta e o aparelho, quando a sessão chega.
 *
 * - `conta` nula: o servidor é de antes das preferências; nada sobe, nada se aplica.
 * - campo em `pendente`: mudou aqui e ainda não subiu; vence a conta, e sobe.
 * - a conta tem o campo: ela vence.
 * - a conta não tem, o aparelho tem uma escolha, e este aparelho nunca adotou: sobe a do aparelho.
 */
fun decidirPrefs(conta: Prefs?, local: Prefs, pendente: Prefs, adotado: Boolean): DecisaoDePrefs {
    if (conta == null) return DecisaoDePrefs()
    fun <T> campo(p: T?, c: T?, l: T?): Pair<T?, T?> = when {
        p != null -> p to null
        c != null -> null to c.takeIf { it != l }
        !adotado && l != null -> l to null
        else -> null to null
    }
    val tema = campo(pendente.tema, conta.tema, local.tema)
    val idioma = campo(pendente.idioma, conta.idioma, local.idioma)
    val opacity = campo(pendente.opacity, conta.opacity, local.opacity)
    val blur = campo(pendente.blur, conta.blur, local.blur)
    val wall = campo(pendente.wall, conta.wall, local.wall)
    return DecisaoDePrefs(
        subir = Prefs(tema.first, idioma.first, opacity.first, blur.first, wall.first),
        aplicar = Prefs(tema.second, idioma.second, opacity.second, blur.second, wall.second),
    )
}
