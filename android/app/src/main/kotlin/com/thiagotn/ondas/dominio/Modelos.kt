package com.thiagotn.ondas.dominio

import kotlinx.serialization.Serializable

/** De onde a faixa vem. As do Audius tocam direto de lá; as do acervo passam pela API do ondas. */
@Serializable
enum class Origem { Audius, Acervo }

/** Uma faixa, com os campos de `Track` em `packages/core/src/types.ts`. */
@Serializable
data class Faixa(
    val id: String,
    val titulo: String,
    val artista: String,
    val genero: String,
    /** Em segundos. */
    val duracao: Int,
    val capa: String = "",
    val capaMini: String? = null,
    val stream: String,
    /** `null` = a fonte não diz; vale a regra de posição de [ehPremium]. */
    val premium: Boolean? = null,
    val origem: Origem = Origem.Audius,
    /** Quem compartilhou a faixa comigo; `null` nas minhas. */
    val dono: String? = null,
    val publica: Boolean = false,
    /** Os 200 picos da forma de onda, em base64url. */
    val picos: String? = null,
)

@Serializable
data class Usuario(
    val nome: String,
    val email: String? = null,
    /** `false` = só o acervo, sem o catálogo público. */
    val publico: Boolean? = null,
    val podeEnviar: Boolean? = null,
    /** A aparência que segue a conta. `null` = o servidor é de antes das preferências (ou o espelho é antigo). */
    val prefs: Prefs? = null,
)

/** Quanto do acervo a conta ocupa, contra o que o plano dela dá. `bloqueia`: passar da cota recusa faixa nova. */
@Serializable
data class Uso(val usadoBytes: Long = 0, val cotaBytes: Long = 0, val bloqueia: Boolean = false) {
    val acima: Boolean get() = usadoBytes > cotaBytes
}

enum class Fonte { Audius, Cache, DemoOffline, Demo, Acervo }

data class Catalogo(
    val faixas: List<Faixa>,
    val fonte: Fonte,
    /** Quantas das primeiras faixas vieram do acervo. */
    val acervo: Int = 0,
)

/** O tamanho mínimo de senha que o servidor aceita (`SENHA_MINIMA` em `packages/core/src/ports/auth.ts`). */
const val SENHA_MINIMA = 8
