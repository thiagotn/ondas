package com.thiagotn.ondas.dominio

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.Normalizer
import kotlin.math.ceil

// O porte de `link.ts`, `share.ts` e das duas funções puras de `acervo/upload.ts`.
// `CasosDoLinkTest` exige as respostas do core.

enum class SiteDoLink { Youtube, Soundcloud, Midia }

/** Um link que o acervo sabe ingerir: de uma FAIXA, não de playlist, canal ou perfil. */
data class LinkAchado(val url: String, val site: SiteDoLink, val host: String)

private val HOSTS_YOUTUBE = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be", "www.youtu.be")
private val CAMINHOS_DE_VIDEO = setOf("shorts", "live", "embed", "v")
private val HOSTS_SOUNDCLOUD = setOf("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com")
private const val HOST_CURTO_SOUNDCLOUD = "on.soundcloud.com"
private val RESERVADOS_SOUNDCLOUD = setOf(
    "likes", "sets", "reposts", "tracks", "albums", "comments", "following", "followers", "popular-tracks", "toptracks", "stats", "insights", "groups",
)
private val ID_DE_VIDEO = Regex("^[A-Za-z0-9_-]{11}$")
private val EXTENSAO_DE_AUDIO = Regex("\\.(mp3|m4a|aac|flac|opus|ogg|wav)$", RegexOption.IGNORE_CASE)
private val PRIMEIRA_URL = Regex("https?://[^\\s<>\"'`]+", RegexOption.IGNORE_CASE)
private val PONTUACAO_NO_FIM = Regex("[).,;:!?\\]]+$")

private fun HttpUrl.partes() = encodedPathSegments.filter { it.isNotEmpty() }

/**
 * A primeira URL do texto, se for de uma faixa que o acervo ingere. `hostProprio` é o do próprio
 * ondas: o link de uma faixa daqui não é oferecido de volta (compartilhar do ondas para o ondas).
 */
fun acharLink(texto: String?, hostProprio: String = ""): LinkAchado? {
    val achado = PRIMEIRA_URL.find(texto.orEmpty().take(4096)) ?: return null
    val bruta = achado.value.replace(PONTUACAO_NO_FIM, "")
    val u = bruta.toHttpUrlOrNull() ?: return null
    val host = u.host.lowercase()
    val partes = u.partes()
    if (hostProprio.isNotEmpty() && host == hostProprio.lowercase().replace(Regex(":\\d+$"), "") && lerCaminhoDaFaixa(u.encodedPath) != null) return null
    if (host in HOSTS_YOUTUBE) {
        val primeiro = partes.getOrNull(0).orEmpty().lowercase()
        val video = when {
            host == "youtu.be" || host == "www.youtu.be" -> partes.getOrNull(0).orEmpty()
            primeiro in CAMINHOS_DE_VIDEO -> partes.getOrNull(1).orEmpty()
            primeiro == "watch" -> u.queryParameter("v").orEmpty()
            else -> ""
        }
        return if (ID_DE_VIDEO.matches(video)) LinkAchado(bruta, SiteDoLink.Youtube, "youtube.com") else null
    }
    if (host in HOSTS_SOUNDCLOUD) {
        if (partes.size != 2 || partes[1].lowercase() in RESERVADOS_SOUNDCLOUD) return null
        return LinkAchado(bruta, SiteDoLink.Soundcloud, "soundcloud.com")
    }
    if (host == HOST_CURTO_SOUNDCLOUD) return if (partes.size == 1) LinkAchado(bruta, SiteDoLink.Soundcloud, "soundcloud.com") else null
    return if (EXTENSAO_DE_AUDIO.containsMatchIn(u.encodedPath)) LinkAchado(bruta, SiteDoLink.Midia, host) else null
}

/** O nome curto do link na fila de envio: `youtube.com/<id>`, `soundcloud.com/<faixa>`. */
fun rotuloDoLink(link: LinkAchado): String {
    val u = link.url.toHttpUrlOrNull() ?: return link.host
    val partes = u.partes()
    val caminho = if (link.site == SiteDoLink.Youtube) u.queryParameter("v") ?: partes.lastOrNull().orEmpty() else partes.lastOrNull().orEmpty()
    return if (caminho.isNotEmpty()) "${link.host}/$caminho" else link.host
}

// ── o endereço de uma faixa ──

private const val PREFIXO_DO_CAMINHO = "/t/"
private const val PREFIXO_ACERVO = "acervo:"
private val ID_PUBLICO = Regex("^[A-Za-z0-9]{3,32}$")
private val ID_PRIVADO = Regex("^[0-9a-f]{32}$")

fun slugificar(texto: String, max: Int = 60): String {
    val bruto = Normalizer.normalize(texto, Normalizer.Form.NFD)
        .replace(Regex("[\\u0300-\\u036f]"), "").lowercase()
        .replace(Regex("[^a-z0-9]+"), "-").trim('-')
    if (bruto.isEmpty()) return "faixa"
    if (bruto.length <= max) return bruto
    val cortado = bruto.take(max)
    val ultimo = cortado.lastIndexOf('-')
    return (if (ultimo > 0) cortado.take(ultimo) else cortado).trimEnd('-')
}

/** `/t/<artista-titulo>-<id>` para faixa pública; `/t/_<uuid sem traços>` para faixa do acervo. */
fun caminhoDaFaixa(faixa: Faixa): String {
    if (faixa.origem == Origem.Acervo || faixa.id.startsWith(PREFIXO_ACERVO)) {
        return PREFIXO_DO_CAMINHO + "_" + faixa.id.drop(PREFIXO_ACERVO.length).replace("-", "").lowercase()
    }
    return PREFIXO_DO_CAMINHO + slugificar("${faixa.artista} ${faixa.titulo}") + "-" + faixa.id
}

fun enderecoDaFaixa(faixa: Faixa, origem: String): String = origem.trimEnd('/') + caminhoDaFaixa(faixa)

/** O id da faixa num caminho `/t/…`; `null` se não é um. */
fun lerCaminhoDaFaixa(caminho: String?): String? {
    val c = caminho.orEmpty()
    if (!c.startsWith(PREFIXO_DO_CAMINHO)) return null
    val seg = c.drop(PREFIXO_DO_CAMINHO.length).trimEnd('/')
    if (seg.isEmpty() || seg.contains('/') || seg.length > 120) return null
    if (seg.startsWith("_")) {
        val hex = seg.drop(1).lowercase()
        if (!ID_PRIVADO.matches(hex)) return null
        return PREFIXO_ACERVO + listOf(hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20)).joinToString("-")
    }
    val token = seg.substringAfterLast('-')
    return token.takeIf { ID_PUBLICO.matches(it) }
}

// ── envio ──

/** O título que o arquivo sugere: sem pasta, sem extensão, `_` vira espaço. */
fun tituloDoArquivo(nome: String): String = nome
    .replace(Regex("^.*[\\\\/]"), "")
    .replace(Regex("\\.[A-Za-z0-9]{1,5}$"), "")
    .replace(Regex("_+"), " ").replace(Regex("\\s+"), " ").trim()

private const val PRAZO_PADRAO_MS = 240_000L
private const val BYTES_POR_PRAZO = 60L * 1024 * 1024
const val PRAZO_DE_LINK_MS = 900_000L

/** Quanto esperar o processamento de um arquivo: 4 min a cada 60 MB, até 15 min. */
fun prazoDeAcompanhamento(bytes: Long): Long {
    val blocos = maxOf(1L, ceil(bytes.toDouble() / BYTES_POR_PRAZO).toLong())
    return minOf(blocos * PRAZO_PADRAO_MS, PRAZO_DE_LINK_MS)
}
