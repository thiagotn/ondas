package com.thiagotn.ondas.offline

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** O aparelho não tem onde guardar a faixa. */
class SemEspaco(causa: Throwable? = null) : IOException("sem espaço no aparelho", causa)

private const val SOBRA = ".part"

/**
 * As faixas guardadas no aparelho: um arquivo por faixa em `filesDir/offline`. O índice É a pasta:
 * não há tabela ao lado para divergir dela.
 *
 * O download usa o cliente HTTP do app (o cookie da sessão acompanha o áudio do acervo e o 302 para
 * o arquivo é seguido) e tem os dois vigias da PWA: 15 s até a resposta começar e 20 s entre
 * pedaços. Sem eles, uma conexão que morre calada deixaria a linha em `baixando` para sempre.
 */
class OfflineStore(
    private val pasta: File,
    http: OkHttpClient,
    private val esperaPrimeiroByteMs: Long = 15_000,
    esperaEntrePedacosMs: Long = 20_000,
) {
    private val cliente = http.newBuilder().readTimeout(esperaEntrePedacosMs, TimeUnit.MILLISECONDS).build()

    // O id tem `:` (`acervo:12`); o nome do arquivo é o id escapado.
    private fun arquivo(id: String) = File(pasta, URLEncoder.encode(id, "UTF-8"))

    /** O que há no aparelho, id → bytes. O resto de um download interrompido sai aqui. */
    fun reconciliar(): Map<String, Long> {
        pasta.mkdirs()
        val arquivos = pasta.listFiles().orEmpty()
        arquivos.filter { it.name.endsWith(SOBRA) }.forEach { it.delete() }
        return arquivos.filter { it.isFile && !it.name.endsWith(SOBRA) }.associate { URLDecoder.decode(it.name, "UTF-8") to it.length() }
    }

    /** O arquivo de áudio da faixa, se ela está no aparelho. A marca de uma faixa sem áudio (demo) não conta. */
    fun local(id: String): File? = arquivo(id).takeIf { it.isFile && it.length() > 0 }

    /** Faixa sem áudio (catálogo demo): fica só a marca de que foi "baixada". */
    fun marcar(id: String) {
        pasta.mkdirs()
        arquivo(id).createNewFile()
    }

    fun remover(id: String) {
        arquivo(id).delete()
    }

    fun limpar() {
        pasta.listFiles().orEmpty().forEach { it.delete() }
    }

    private suspend fun Call.resposta(): Response = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = c.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) = c.resume(response) { _, r, _ -> r.close() }
        })
    }

    /**
     * Baixa para um arquivo provisório e só o troca de nome no fim: o que existe na pasta com o nome
     * da faixa está sempre inteiro. Devolve os bytes gravados. `aoProgresso` recebe de 0 a 1.
     */
    suspend fun baixar(id: String, url: String, aoProgresso: (Float) -> Unit = {}): Long = withContext(Dispatchers.IO) {
        pasta.mkdirs()
        val destino = arquivo(id)
        val parte = File(pasta, destino.name + SOBRA)
        val chamada = cliente.newCall(Request.Builder().url(url).build())
        // O corpo é lido em chamadas que bloqueiam: cancelar a corrotina precisa derrubar a conexão.
        val aoCancelar = currentCoroutineContext().job.invokeOnCompletion { chamada.cancel() }
        try {
            val resposta = withTimeoutOrNull(esperaPrimeiroByteMs) { chamada.resposta() }
                ?: throw IOException("o servidor não respondeu a tempo")
            var recebidos = 0L
            resposta.use { r ->
                if (!r.isSuccessful) throw IOException("download falhou (${r.code})")
                val total = r.body.contentLength()
                if (total > 0 && pasta.usableSpace < total) throw SemEspaco()
                var ultimoAviso = 0L
                parte.outputStream().use { saida ->
                    val entrada = r.body.byteStream()
                    val pedaco = ByteArray(64 * 1024)
                    while (true) {
                        val n = entrada.read(pedaco)
                        if (n < 0) break
                        saida.write(pedaco, 0, n)
                        recebidos += n
                        ensureActive()
                        val agora = System.currentTimeMillis()
                        if (agora - ultimoAviso > 150) {
                            ultimoAviso = agora
                            // Sem tamanho anunciado, a barra anda como se a faixa tivesse 6 MB e para em 95%.
                            aoProgresso(if (total > 0) recebidos.toFloat() / total else minOf(0.95f, recebidos / 6e6f))
                        }
                    }
                }
            }
            if (!parte.renameTo(destino)) throw IOException("não deu para guardar o arquivo")
            aoProgresso(1f)
            recebidos
        } catch (e: Throwable) {
            parte.delete()
            if (e is IOException && e !is SemEspaco && generateSequence<Throwable>(e) { it.cause }.any { it.message?.contains("ENOSPC") == true }) throw SemEspaco(e)
            throw e
        } finally {
            aoCancelar.dispose()
        }
    }
}
