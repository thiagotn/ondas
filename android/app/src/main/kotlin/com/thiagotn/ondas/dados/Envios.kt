package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.LinkAchado
import com.thiagotn.ondas.dominio.PRAZO_DE_LINK_MS
import com.thiagotn.ondas.dominio.fmtBytes
import com.thiagotn.ondas.dominio.prazoDeAcompanhamento
import com.thiagotn.ondas.dominio.rotuloDoLink
import com.thiagotn.ondas.dominio.tituloDoArquivo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Response
import java.io.InputStream
import java.util.concurrent.TimeUnit

enum class FaseDoEnvio { Preparando, Enviando, Baixando, Processando, Pronto, Erro }

/** Uma linha da fila de envio. `fracao` só anda em `Enviando`. */
data class ItemDeEnvio(val id: String, val nome: String, val fase: FaseDoEnvio = FaseDoEnvio.Preparando, val fracao: Float = 0f, val erro: Throwable? = null) {
    val emAndamento: Boolean get() = fase != FaseDoEnvio.Pronto && fase != FaseDoEnvio.Erro
}

/** Um arquivo que a pessoa escolheu no aparelho. `abrir` pode ser chamado mais de uma vez. */
interface ArquivoParaEnviar {
    val nome: String
    val bytes: Long
    val tipo: String
    fun abrir(): InputStream
}

private const val INTERVALO_MS = 2_000L

/**
 * O envio para o acervo: o porte de `AcervoUploader` (core) e de `app/uploads.ts` (PWA).
 *
 * Um arquivo percorre quatro passos: pedir a vaga à API, mandar os bytes direto para o armazenamento
 * (o endereço da vaga; a API não vê o arquivo passar), finalizar, e acompanhar o processamento até
 * a faixa existir. Um link pula os dois do meio. Os arquivos sobem um de cada vez, na ordem.
 */
class Envios(
    private val api: OndasApi,
    http: OkHttpClient,
    private val escopo: CoroutineScope,
    private val podeEnviar: () -> Boolean,
    private val aoExpirar: suspend () -> Unit,
    /** A API disse que esta conta não pode enviar: a sessão é relida para a tela parar de oferecer. */
    private val aoPerderOEnvio: suspend () -> Unit,
    private val esperar: suspend (Long) -> Unit = { delay(it) },
    private val agora: () -> Long = System::currentTimeMillis,
) {
    // O arquivo pode ser grande e a rede do telefone, lenta: escrever não tem o prazo curto de um pedido à API.
    private val cliente = http.newBuilder().writeTimeout(120, TimeUnit.SECONDS).build()

    private val _itens = MutableStateFlow<List<ItemDeEnvio>>(emptyList())
    val itens: StateFlow<List<ItemDeEnvio>> = _itens.asStateFlow()

    private val _prontos = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** O id de cada faixa que acabou de entrar no acervo: é a hora de reler o catálogo. */
    val prontos: SharedFlow<String> = _prontos.asSharedFlow()

    private var sequencia = 0

    private fun mudar(id: String, mudanca: (ItemDeEnvio) -> ItemDeEnvio) = _itens.update { lista -> lista.map { if (it.id == id) mudanca(it) else it } }

    fun remover(id: String) = _itens.update { lista -> lista.filter { it.id != id } }

    fun limparConcluidos() = _itens.update { lista -> lista.filter { it.emAndamento } }

    private fun <T> corpo(r: Response<T>, reserva: String): T {
        if (!r.isSuccessful) throw erroDe(r, "falha_envio", "a API respondeu ${r.code()}")
        return r.body() ?: throw ErroDaApi(r.code(), null, mensagem = reserva)
    }

    // "arquivo grande demais: o limite é 50,0 MB", não "…é 52428800".
    private fun legivel(e: Throwable): Throwable {
        val limite = (e as? ErroDaApi)?.params?.get("limite")?.toLongOrNull() ?: return e
        return ErroDaApi(e.status, e.codigo, e.params + ("limite" to fmtBytes(limite)), e.message.orEmpty())
    }

    /** Marca a linha com o erro. Devolve `true` se a fila deve parar (a conta perdeu o envio). */
    private suspend fun falhou(id: String, e: Exception): Boolean {
        mudar(id) { it.copy(fase = FaseDoEnvio.Erro, erro = legivel(e)) }
        val daApi = e as? ErroDaApi ?: return false
        if (daApi.status == 401) aoExpirar()
        if (daApi.codigo != "envio_nao_permitido") return false
        aoPerderOEnvio()
        return true
    }

    fun enviar(arquivos: List<ArquivoParaEnviar>) {
        if (!podeEnviar() || arquivos.isEmpty()) return
        val novos = arquivos.map { ItemDeEnvio("env-${++sequencia}", tituloDoArquivo(it.nome).ifEmpty { it.nome }) }
        _itens.update { novos + it }
        escopo.launch {
            for ((i, arquivo) in arquivos.withIndex()) {
                val id = novos[i].id
                try {
                    enviarUm(arquivo, id)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    if (falhou(id, e)) {
                        // Os que nem começaram saem da fila: todos dariam o mesmo erro.
                        val resto = novos.drop(i + 1).map { it.id }.toSet()
                        _itens.update { lista -> lista.filter { it.id !in resto } }
                        break
                    }
                }
            }
        }
    }

    private suspend fun enviarUm(arquivo: ArquivoParaEnviar, id: String) {
        val vaga = corpo(api.pedirVaga(PedidoDeVaga(arquivo.bytes)), "a API não devolveu a vaga do envio")
        val vagaId = vaga.id?.takeIf { it.isNotEmpty() }
        val url = vaga.url?.takeIf { it.isNotEmpty() }
        if (vagaId == null || url == null) throw ErroDaApi(0, null, mensagem = "a API não devolveu a vaga do envio")
        mudar(id) { it.copy(fase = FaseDoEnvio.Enviando, fracao = 0f) }
        subirBytes(url, arquivo) { enviados ->
            mudar(id) { it.copy(fracao = if (arquivo.bytes > 0) minOf(1f, enviados.toFloat() / arquivo.bytes) else 0f) }
        }
        mudar(id) { it.copy(fase = FaseDoEnvio.Processando, fracao = 1f) }
        val trabalho = corpo(api.finalizarEnvio(vagaId, Finalizacao("", "", tituloDoArquivo(arquivo.nome))), "a API aceitou o envio mas não devolveu o job")
        val faixa = acompanhar(trabalho.id, prazoDeAcompanhamento(arquivo.bytes)) { }
        mudar(id) { it.copy(fase = FaseDoEnvio.Pronto) }
        _prontos.emit(faixa)
    }

    /** Um link de faixa (YouTube, SoundCloud, arquivo de áudio): o servidor busca, converte e guarda. */
    fun adicionarLink(link: LinkAchado) {
        if (!podeEnviar()) return
        val item = ItemDeEnvio("env-${++sequencia}", rotuloDoLink(link))
        _itens.update { listOf(item) + it }
        escopo.launch {
            try {
                val trabalho = corpo(api.ingerir(PedidoDeLink(link.url)), "a API aceitou o link mas não devolveu o job")
                val faseDe = { t: Ingestao -> if (t.tipo == "pagina") FaseDoEnvio.Baixando else FaseDoEnvio.Processando }
                mudar(item.id) { it.copy(fase = faseDe(trabalho), fracao = 1f) }
                val faixa = acompanhar(trabalho.id, PRAZO_DE_LINK_MS) { t -> mudar(item.id) { it.copy(fase = faseDe(t)) } }
                mudar(item.id) { it.copy(fase = FaseDoEnvio.Pronto) }
                _prontos.emit(faixa)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                falhou(item.id, e)
            }
        }
    }

    private suspend fun subirBytes(url: String, arquivo: ArquivoParaEnviar, aoProgredir: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val corpo = object : RequestBody() {
            override fun contentType(): MediaType? = arquivo.tipo.toMediaTypeOrNull()
            override fun contentLength(): Long = arquivo.bytes
            override fun writeTo(sink: BufferedSink) {
                arquivo.abrir().use { entrada ->
                    val pedaco = ByteArray(64 * 1024)
                    var enviados = 0L
                    var ultimoAviso = 0L
                    while (true) {
                        val n = entrada.read(pedaco)
                        if (n < 0) break
                        sink.write(pedaco, 0, n)
                        enviados += n
                        val t = System.currentTimeMillis()
                        if (t - ultimoAviso > 150) {
                            ultimoAviso = t
                            aoProgredir(enviados)
                        }
                    }
                }
            }
        }
        cliente.newCall(Request.Builder().url(url).put(corpo).build()).execute().use { r ->
            if (!r.isSuccessful) throw ErroDaApi(r.code, null, mensagem = "o envio do arquivo falhou (${r.code})")
        }
    }

    /** Pergunta de dois em dois segundos até a faixa existir, a ingestão falhar ou o prazo acabar. */
    private suspend fun acompanhar(trabalhoId: String?, prazoMs: Long, aCadaConsulta: (Ingestao) -> Unit): String {
        val id = trabalhoId?.takeIf { it.isNotEmpty() } ?: throw ErroDaApi(0, null, mensagem = "a API não devolveu o job")
        val limite = agora() + prazoMs
        while (true) {
            val t = corpo(api.statusDaIngestao(id), "a ingestão não respondeu")
            if (t.status == "ready") return t.trackId?.takeIf { it.isNotEmpty() } ?: throw ErroDaApi(0, null, mensagem = "a ingestão terminou sem id de faixa")
            if (t.status == "error") throw ErroDaApi(0, t.code?.takeIf { it.isNotEmpty() }, mensagem = t.error?.takeIf { it.isNotEmpty() } ?: "a ingestão falhou")
            aCadaConsulta(t)
            // O arquivo já subiu: a faixa deve aparecer sozinha. A linha diz isso em vez de girar para sempre.
            if (agora() + INTERVALO_MS >= limite) throw ErroDaApi(0, "acompanhamento_demorou", mensagem = "o arquivo subiu, mas o processamento está demorando")
            esperar(INTERVALO_MS)
        }
    }
}
