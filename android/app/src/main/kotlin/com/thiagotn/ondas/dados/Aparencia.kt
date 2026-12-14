package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.decidirPrefs
import com.thiagotn.ondas.dominio.lerPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** O idioma escolhido neste aparelho. Fica fora do resto porque a Activity o lê antes de existir tela. */
interface IdiomaDoAparelho {
    /** `null` = ninguém escolheu: vale o idioma do sistema. */
    fun ler(): String?
    fun gravar(codigo: String)
}

private const val CHAVE_ESCOLHAS = "aparencia"
private const val CHAVE_PENDENTE = "prefs-pendente"
private const val CHAVE_ADOTADAS = "prefs-adotadas"

/** Arrastar o slider de transparência é um pedido, não trinta. */
private const val ESPERA_MS = 800L

/**
 * A aparência segue a conta: tema, idioma e os ajustes do fundo. O porte de `app/prefs.ts` (PWA).
 *
 * O servidor é o dono; o aparelho guarda só o que foi ESCOLHIDO nele (o padrão em vigor não conta) e
 * uma fila com o que mudou aqui e ainda não subiu. Não há leitura própria: as preferências chegam
 * dentro do usuário que o login e a abertura já devolvem, e `decidirPrefs` diz o que fazer com elas.
 * A imagem de fundo não passa por aqui: é do aparelho que a escolheu.
 */
class AparenciaRepo(
    private val api: OndasApi,
    private val guarda: GuardaDeTexto,
    private val idioma: IdiomaDoAparelho,
    private val temas: Collection<String>,
    private val escopo: CoroutineScope,
    private val usuario: () -> Usuario?,
    private val aoReceber: suspend (Usuario) -> Unit,
    private val aoExpirar: suspend () -> Unit,
    private val esperar: suspend (Long) -> Unit = { delay(it) },
) {
    private val _escolhas = MutableStateFlow<Prefs?>(null)

    /** O que foi escolhido neste aparelho, ou veio da conta. `null` até o disco responder. */
    val escolhas: StateFlow<Prefs?> = _escolhas.asStateFlow()

    private val _idiomaMudou = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** O idioma trocou (por gesto ou pela conta): a tela precisa nascer de novo para os textos mudarem. */
    val idiomaMudou: SharedFlow<String> = _idiomaMudou.asSharedFlow()

    private var pendente = Prefs()
    private var agendado: Job? = null
    private val subida = Mutex()
    private val carga = Mutex()
    private var carregado = false

    private fun ler(texto: String?): Prefs = lerPrefs(runCatching { JsonDaApi.parseToJsonElement(texto.orEmpty()) }.getOrNull(), temas)
    private fun escrever(p: Prefs): String? = if (p.vazio) null else JsonDaApi.encodeToString(Prefs.serializer(), p)

    suspend fun iniciar() = carga.withLock {
        if (carregado) return@withLock
        pendente = ler(guarda.ler(CHAVE_PENDENTE))
        _escolhas.value = ler(guarda.ler(CHAVE_ESCOLHAS)).copy(idioma = idioma.ler())
        carregado = true
    }

    /** Vale na tela e no disco. O idioma tem o seu lugar próprio, e avisa a tela se mudou. */
    private suspend fun aplicar(p: Prefs) {
        if (p.vazio) return
        val antes = _escolhas.value ?: Prefs()
        val depois = antes + p
        _escolhas.value = depois
        guarda.gravar(CHAVE_ESCOLHAS, escrever(depois.copy(idioma = null)))
        if (p.idioma != null && p.idioma != antes.idioma) {
            idioma.gravar(p.idioma)
            _idiomaMudou.emit(p.idioma)
        }
    }

    private suspend fun enfileirar(p: Prefs) {
        pendente += p
        guarda.gravar(CHAVE_PENDENTE, escrever(pendente))
    }

    /**
     * Um gesto de quem usa. Sem conta vale só neste aparelho, como sempre; com conta num servidor de
     * antes das preferências, também: a fila cresceria para uma rota que a recusa.
     */
    fun mudar(p: Prefs) {
        escopo.launch {
            iniciar()
            val limpa = ler(escrever(p))
            if (limpa.vazio) return@launch
            // O idioma faz a tela nascer de novo: a fila precisa estar no disco antes disso.
            val conta = usuario()
            if (conta?.prefs != null) enfileirar(limpa)
            aplicar(limpa)
            if (conta?.prefs == null) return@launch
            agendado?.cancel()
            agendado = escopo.launch {
                if (limpa.idioma == null) esperar(ESPERA_MS)
                subirPendente()
            }
        }
    }

    /**
     * A sessão chegou (abertura ou login), ou foi embora. Decide, campo a campo, o que desta conta se
     * aplica aqui e o que daqui sobe para ela.
     */
    suspend fun aoChegarSessao(conta: Usuario?) {
        iniciar()
        if (conta == null) {
            // A fila era de quem saiu: não pode subir para a próxima conta que entrar neste aparelho.
            agendado?.cancel()
            if (!pendente.vazio) {
                pendente = Prefs()
                guarda.gravar(CHAVE_PENDENTE, null)
            }
            return
        }
        val daConta = conta.prefs ?: return
        val adotado = guarda.ler(CHAVE_ADOTADAS) != null
        val d = decidirPrefs(daConta, _escolhas.value ?: Prefs(), pendente, adotado)
        // A marca nunca volta atrás, nem ao sair: sem ela, o tema de quem saiu seria gravado na próxima conta.
        if (!adotado) guarda.gravar(CHAVE_ADOTADAS, "1")
        if (!d.subir.vazio) enfileirar(d.subir)
        aplicar(d.aplicar)
        if (!pendente.vazio) subirPendente()
    }

    /** Sobe a fila. Chamada pela espera depois do gesto, quando a sessão chega e quando a rede volta. */
    suspend fun subirPendente() = subida.withLock {
        iniciar()
        val enviada = pendente
        if (enviada.vazio || usuario()?.prefs == null) return@withLock
        val r = try {
            api.mudarPrefs(PedidoDePrefs(prefs = enviada))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock // sem rede: a fila fica para a próxima
        }
        when {
            r.code() == 401 -> aoExpirar()
            // Uma recusa não se resolve tentando de novo: a fila é descartada, o aparelho segue como está.
            r.code() in 400..499 -> { pendente = pendente.semOQueSubiu(enviada); guarda.gravar(CHAVE_PENDENTE, escrever(pendente)) }
            r.isSuccessful -> {
                pendente = pendente.semOQueSubiu(enviada)
                guarda.gravar(CHAVE_PENDENTE, escrever(pendente))
                lerUsuario(r.body())?.let { aoReceber(it) }
            }
        }
    }
}
