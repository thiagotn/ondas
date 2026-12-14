package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.FilaDeCurtidas
import com.thiagotn.ondas.dominio.Playlist
import com.thiagotn.ondas.dominio.ItemDoHistorico
import com.thiagotn.ondas.dominio.Marcador
import com.thiagotn.ondas.dominio.Origem
import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.Uso
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.lerPrefs
import com.thiagotn.ondas.ui.tema.TEMAS
import com.thiagotn.ondas.dominio.slugDoGenero
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.DELETE
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.PUT

/**
 * O JSON da API. Ler é tolerante (campo novo no servidor não quebra o app); escrever é exato, porque
 * o servidor recusa campo a mais (`DisallowUnknownFields`): nada de `null` nem de valor padrão no corpo.
 */
val JsonDaApi = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = false
    isLenient = true
}

@Serializable
data class PedidoDeLogin(val email: String, val password: String)

@Serializable
data class PedidoDeCadastro(val name: String, val email: String, val password: String, val mensagem: String? = null)

@Serializable
data class PedidoDePrefs(val publico: Boolean? = null, val prefs: Prefs? = null)

@Serializable
data class NomeDaConta(val name: String)

@Serializable
data class TrocaDeSenha(val atual: String, val nova: String)

@Serializable
data class SenhaParaApagar(val senha: String)

@Serializable
data class PedidoDeVaga(val bytes: Long)

@Serializable
data class Vaga(val id: String? = null, val url: String? = null)

// Sem valores padrão: campo com padrão não é escrito, e os três vão sempre no corpo.
@Serializable
data class Finalizacao(val title: String, val artist: String, val nome: String)

@Serializable
data class PedidoDeLink(val url: String)

/** Um trabalho de ingestão: `status` é `ready`, `error` ou ainda em andamento; `tipo` `pagina` = baixando do site. */
@Serializable
data class Ingestao(val id: String? = null, val status: String? = null, val error: String? = null, val code: String? = null, val trackId: String? = null, val tipo: String? = null)

@Serializable
data class RespostaDeCurtidas(val ids: List<String>? = null)

@Serializable
data class RespostaDePlaylists(val playlists: List<Playlist>? = null)

@Serializable
data class NomeDePlaylist(val nome: String)

/** Só vai no corpo o que foi pedido: os campos ausentes ficam `null` e não são escritos. */
@Serializable
data class MudancaDeItens(val add: List<String>? = null, val remove: List<String>? = null, val ordem: List<String>? = null)

@Serializable
data class RespostaDoMarcador(val marcador: Marcador? = null)

@Serializable
data class PedidoDeHistorico(val itens: List<ItemDoHistorico> = emptyList())

@Serializable
data class ListaDeFaixas(val tracks: List<JsonObject>? = null)

/** As rotas de `api/internal/httpapi/server.go` que o app já usa. As demais entram com a fase que as usa. */
interface OndasApi {
    @POST("api/auth/login")
    suspend fun entrar(@Body pedido: PedidoDeLogin): Response<JsonObject>

    @POST("api/auth/logout")
    suspend fun sair(): Response<ResponseBody>

    @GET("api/auth/me")
    suspend fun eu(): Response<JsonObject>

    /** 202 = pedido em análise (sem corpo de usuário); 201 = conta aprovada, já logada. */
    @POST("api/auth/signup")
    suspend fun pedirConta(@Body pedido: PedidoDeCadastro): Response<ResponseBody>

    // ── a conta administrando a si mesma ──

    /** `publico` e `prefs` são independentes: vai só o que mudou. Devolve o usuário. */
    @PATCH("api/auth/prefs")
    suspend fun mudarPrefs(@Body pedido: PedidoDePrefs): Response<JsonObject>

    @PATCH("api/auth/conta")
    suspend fun renomearConta(@Body pedido: NomeDaConta): Response<JsonObject>

    @POST("api/auth/senha")
    suspend fun trocarSenha(@Body pedido: TrocaDeSenha): Response<ResponseBody>

    @POST("api/auth/conta/apagar")
    suspend fun apagarConta(@Body pedido: SenhaParaApagar): Response<ResponseBody>

    @GET("api/auth/uso")
    suspend fun uso(): Response<Uso>

    @GET("api/acervo")
    suspend fun acervo(): Response<ListaDeFaixas>

    @GET("api/publicas")
    suspend fun publicas(): Response<ListaDeFaixas>

    /** Onde a pessoa parou, em qualquer aparelho. 404 = nunca tocou nada. */
    @GET("api/playback")
    suspend fun marcador(): Response<RespostaDoMarcador>

    @PUT("api/playback")
    suspend fun gravarMarcador(@Body marcador: Marcador): Response<ResponseBody>

    @POST("api/history")
    suspend fun registrarHistorico(@Body pedido: PedidoDeHistorico): Response<ResponseBody>

    @GET("api/history")
    suspend fun historico(): Response<PedidoDeHistorico>

    @DELETE("api/history")
    suspend fun limparHistorico(): Response<ResponseBody>

    // ── acervo: envio, ingestão por link e remoção ──

    /** Pede onde pôr o arquivo: a API devolve um endereço do armazenamento, com prazo. */
    @POST("api/acervo/upload")
    suspend fun pedirVaga(@Body pedido: PedidoDeVaga): Response<Vaga>

    @POST("api/acervo/upload/{id}/finalizar")
    suspend fun finalizarEnvio(@Path("id") id: String, @Body pedido: Finalizacao): Response<Ingestao>

    @POST("api/acervo/ingest")
    suspend fun ingerir(@Body pedido: PedidoDeLink): Response<Ingestao>

    @GET("api/acervo/ingest/{id}")
    suspend fun statusDaIngestao(@Path("id") id: String): Response<Ingestao>

    @DELETE("api/acervo/{id}")
    suspend fun removerDoAcervo(@Path("id") id: String): Response<ResponseBody>

    @GET("api/likes")
    suspend fun curtidas(): Response<RespostaDeCurtidas>

    @PATCH("api/likes")
    suspend fun aplicarCurtidas(@Body fila: FilaDeCurtidas): Response<RespostaDeCurtidas>

    // Toda escrita em playlist devolve a lista inteira de playlists, já no estado novo.
    @GET("api/playlists")
    suspend fun playlists(): Response<RespostaDePlaylists>

    @POST("api/playlists")
    suspend fun criarPlaylist(@Body pedido: NomeDePlaylist): Response<RespostaDePlaylists>

    @PATCH("api/playlists/{id}")
    suspend fun renomearPlaylist(@Path("id") id: String, @Body pedido: NomeDePlaylist): Response<RespostaDePlaylists>

    @DELETE("api/playlists/{id}")
    suspend fun apagarPlaylist(@Path("id") id: String): Response<RespostaDePlaylists>

    @PATCH("api/playlists/{id}/itens")
    suspend fun mudarItensDaPlaylist(@Path("id") id: String, @Body mudanca: MudancaDeItens): Response<RespostaDePlaylists>
}

/** Uma recusa da API: `{error, code, params}`. O texto para a pessoa sai de `codigo`, no idioma do app. */
class ErroDaApi(
    val status: Int,
    val codigo: String?,
    val params: Map<String, String> = emptyMap(),
    mensagem: String,
) : Exception(mensagem)

private fun JsonElement?.texto(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotEmpty() }

/** O porte de `recusa()` em `packages/core/src/auth/http.ts`: o corpo manda; sem corpo, o status. */
fun erroDe(resposta: Response<*>, codigoDeReserva: String, mensagemDeReserva: String): ErroDaApi {
    val corpo = runCatching { JsonDaApi.parseToJsonElement(resposta.errorBody()?.string().orEmpty()) as? JsonObject }.getOrNull()
    val mensagem = corpo?.get("error").texto()
    if (mensagem != null) {
        val params = (corpo?.get("params") as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.content ?: v.toString() }.orEmpty()
        return ErroDaApi(resposta.code(), corpo?.get("code").texto(), params, mensagem)
    }
    return when {
        resposta.code() == 429 -> ErroDaApi(429, "muitas_tentativas", mensagem = "muitas tentativas — espere alguns minutos")
        resposta.code() >= 500 -> ErroDaApi(resposta.code(), "servidor_indisponivel", mensagem = "servidor indisponível — tente de novo")
        else -> ErroDaApi(resposta.code(), codigoDeReserva, mensagem = mensagemDeReserva)
    }
}

/** `leUsuario()` do core: sem nome, o que vem antes do `@`; sem os dois, não é um usuário. */
fun lerUsuario(bruto: JsonObject?): Usuario? {
    if (bruto == null) return null
    val email = bruto["email"].texto()
    val nome = bruto["name"].texto() ?: email?.substringBefore('@') ?: return null
    return Usuario(
        nome = nome,
        email = email,
        publico = (bruto["publico"] as? JsonPrimitive)?.booleanOrNull,
        podeEnviar = (bruto["podeEnviar"] as? JsonPrimitive)?.booleanOrNull,
        // A presença da chave é o que diz que este servidor guarda preferências.
        prefs = (bruto["prefs"] as? JsonObject)?.let { lerPrefs(it, TEMAS.map { t -> t.id }) },
    )
}

private const val MAX_PICOS = 800

/**
 * `valida()` de `catalog/acervo.ts`: faixa sem id ou sem stream é descartada, o resto ganha reserva.
 * Os endereços do acervo chegam relativos (`/api/acervo/…`) e saem daqui absolutos.
 */
fun lerFaixaDoAcervo(t: JsonObject, base: String): Faixa? {
    val id = t["id"].texto() ?: return null
    val stream = t["stream"].texto() ?: return null
    val absoluto = { caminho: String -> if (caminho.startsWith("/")) base.trimEnd('/') + caminho else caminho }
    return Faixa(
        id = id,
        titulo = t["title"].texto() ?: "sem título",
        artista = t["artist"].texto() ?: "acervo",
        genero = t["genre"].texto() ?: "acervo",
        duracao = (t["dur"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.toInt() ?: 0,
        capa = t["art"].texto()?.let(absoluto).orEmpty(),
        capaMini = t["artThumb"].texto()?.let(absoluto),
        stream = absoluto(stream),
        premium = false,
        origem = Origem.Acervo,
        dono = t["owner"].texto(),
        publica = (t["publica"] as? JsonPrimitive)?.booleanOrNull == true,
        picos = t["peaks"].texto()?.takeIf { it.length <= MAX_PICOS },
    )
}

// ── Audius: o catálogo público, chamado direto do app, sem passar pela API do ondas ──

@Serializable
internal data class AudiusUsuario(val name: String? = null)

@Serializable
internal data class AudiusFaixa(
    val id: String,
    val title: String = "",
    val genre: String? = null,
    val duration: Double? = null,
    val is_streamable: Boolean? = null,
    val is_available: Boolean? = null,
    val is_stream_gated: Boolean? = null,
    val user: AudiusUsuario? = null,
    /** Além dos tamanhos, o Audius manda aqui campos que não são texto (`mirrors`): lê-se só o que interessa. */
    val artwork: JsonObject? = null,
)

@Serializable
internal data class AudiusHosts(val data: List<String>? = null)

@Serializable
internal data class AudiusLista(val data: List<JsonObject>? = null)

/** Uma faixa fora do formato esperado é descartada sozinha; não derruba a lista. */
internal fun AudiusLista.faixas(): List<AudiusFaixa> =
    data.orEmpty().mapNotNull { runCatching { JsonDaApi.decodeFromJsonElement(AudiusFaixa.serializer(), it) }.getOrNull() }

internal const val AUDIUS_APP = "ONDAS"

internal fun AudiusFaixa.tocavel() = is_streamable != false && is_available != false

internal fun AudiusFaixa.paraFaixa(host: String): Faixa {
    val grande = artwork?.get("480x480").texto()
    val pequena = artwork?.get("150x150").texto()
    return Faixa(
        id = id,
        titulo = title,
        artista = user?.name?.takeIf { it.isNotEmpty() } ?: "—",
        genero = slugDoGenero(genre),
        duracao = duration?.toInt() ?: 0,
        capa = grande ?: pequena.orEmpty(),
        capaMini = pequena ?: grande.orEmpty(),
        stream = "$host/v1/tracks/$id/stream?app_name=$AUDIUS_APP",
        premium = is_stream_gated == true,
        origem = Origem.Audius,
    )
}

/** A API do ondas sobre um cliente HTTP (que carrega o pote de cookies) e um endereço base. */
fun criarApi(base: okhttp3.HttpUrl, http: okhttp3.OkHttpClient): OndasApi =
    retrofit2.Retrofit.Builder()
        .baseUrl(base)
        .client(http)
        .addConverterFactory(JsonDaApi.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(OndasApi::class.java)
