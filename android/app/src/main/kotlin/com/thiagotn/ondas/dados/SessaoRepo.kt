package com.thiagotn.ondas.dados

import com.thiagotn.ondas.dominio.Usuario
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Quem está usando o app. `restaurada` vira verdadeiro depois da primeira consulta ao aparelho e ao
 * servidor; antes disso não se sabe se há sessão, e nada deve piscar a tela de login.
 */
data class Sessao(val restaurada: Boolean = false, val usuario: Usuario? = null, val visitante: Boolean = false) {
    /** Sem conta e sem ter escolhido seguir como visitante: a tela é a de login. */
    val pedeLogin: Boolean get() = restaurada && usuario == null && !visitante
}

sealed interface ResultadoDoPedido {
    /** 202: a conta existe mas ainda não entra. */
    data object EmAnalise : ResultadoDoPedido
    data class Aprovada(val usuario: Usuario) : ResultadoDoPedido
}

/** O porte de `HttpAuthService` (`packages/core/src/auth/http.ts`) no que a entrada no app usa. */
class SessaoRepo(
    private val api: OndasApi,
    private val guarda: GuardaDaSessao,
    private val esquecerCookies: () -> Unit,
) {
    private val _estado = MutableStateFlow(Sessao())
    val estado: StateFlow<Sessao> = _estado.asStateFlow()

    /**
     * Na abertura. O servidor decide quando responde; sem rede (ou com o servidor fora), vale o
     * espelho do aparelho: quem estava logado continua vendo a sua biblioteca offline.
     */
    suspend fun restaurar() {
        val local = guarda.lerUsuario()
        val visitante = guarda.lerVisitante()
        val usuario = try {
            val r = api.eu()
            when {
                r.code() == 401 -> null.also { guarda.gravarUsuario(null); esquecerCookies() }
                !r.isSuccessful -> local
                else -> lerUsuario(r.body())?.also { guarda.gravarUsuario(it) } ?: local
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            local
        }
        _estado.value = Sessao(restaurada = true, usuario = usuario, visitante = visitante && usuario == null)
    }

    suspend fun entrar(email: String, senha: String): Usuario {
        val r = api.entrar(PedidoDeLogin(email.trim(), senha))
        if (!r.isSuccessful) throw erroDe(r, "falha_entrar", "não foi possível entrar")
        val usuario = lerUsuario(r.body()) ?: throw ErroDaApi(r.code(), "resposta_inesperada", mensagem = "resposta inesperada do servidor")
        assumir(usuario)
        return usuario
    }

    suspend fun pedirConta(nome: String, email: String, senha: String, mensagem: String): ResultadoDoPedido {
        val r = api.pedirConta(PedidoDeCadastro(nome.trim(), email.trim(), senha, mensagem.trim().ifEmpty { null }))
        if (!r.isSuccessful) throw erroDe(r, "falha_criar_conta", "não foi possível criar a conta")
        if (r.code() == 202) return ResultadoDoPedido.EmAnalise
        val corpo = runCatching { JsonDaApi.parseToJsonElement(r.body()?.string().orEmpty()) as? kotlinx.serialization.json.JsonObject }.getOrNull()
        val usuario = (if (r.code() == 201) lerUsuario(corpo) else null)
            ?: throw ErroDaApi(r.code(), "resposta_inesperada", mensagem = "resposta inesperada do servidor")
        assumir(usuario)
        return ResultadoDoPedido.Aprovada(usuario)
    }

    private suspend fun assumir(usuario: Usuario) {
        guarda.gravarUsuario(usuario)
        guarda.gravarVisitante(false)
        _estado.value = Sessao(restaurada = true, usuario = usuario)
    }

    suspend fun seguirComoVisitante() {
        guarda.gravarVisitante(true)
        _estado.update { it.copy(visitante = true) }
    }

    /** Volta à tela de login: de visitante (`[entrar]`) ou saindo da conta. */
    suspend fun sair() {
        val logado = _estado.value.usuario != null
        guarda.gravarUsuario(null)
        guarda.gravarVisitante(false)
        _estado.value = Sessao(restaurada = true)
        if (logado) {
            // O aparelho já esqueceu; avisar o servidor é cortesia e pode falhar sem rede.
            runCatching { api.sair() }.onFailure { if (it is CancellationException) throw it }
            esquecerCookies()
        }
    }

    /** O servidor devolveu o usuário de novo (renomear, preferências): o estado e o espelho acompanham. */
    suspend fun adotar(usuario: Usuario) {
        if (_estado.value.usuario == null) return
        guarda.gravarUsuario(usuario)
        _estado.update { it.copy(usuario = usuario) }
    }

    /** Uma resposta que traz o usuário. 401 = a sessão venceu ou a conta sumiu: volta ao login. */
    private suspend fun usuarioDe(r: retrofit2.Response<kotlinx.serialization.json.JsonObject>, codigo: String, reserva: String): Usuario {
        if (r.code() == 401) expirou()
        if (!r.isSuccessful) throw erroDe(r, codigo, reserva)
        return lerUsuario(r.body())?.also { adotar(it) } ?: throw ErroDaApi(r.code(), "resposta_inesperada", mensagem = "resposta inesperada do servidor")
    }

    suspend fun renomear(nome: String): Usuario = usuarioDe(api.renomearConta(NomeDaConta(nome.trim())), "falha_conta", "não foi possível salvar a conta")

    /** Liga ou desliga o catálogo público na lista desta conta. Primeiro o servidor: se falha, nada muda na tela. */
    suspend fun definirPublico(publico: Boolean): Usuario = usuarioDe(api.mudarPrefs(PedidoDePrefs(publico = publico)), "falha_prefs", "não foi possível salvar a preferência")

    suspend fun trocarSenha(atual: String, nova: String) {
        val r = api.trocarSenha(TrocaDeSenha(atual, nova))
        if (r.code() == 401) expirou()
        if (!r.isSuccessful) throw erroDe(r, "falha_conta", "não foi possível salvar a conta")
    }

    /** Apaga a conta e tudo o que é dela. Não tem volta; o aparelho esquece a sessão. */
    suspend fun apagarConta(senha: String) {
        val r = api.apagarConta(SenhaParaApagar(senha))
        if (r.code() != 401 && !r.isSuccessful) throw erroDe(r, "falha_conta", "não foi possível apagar a conta")
        expirou()
    }

    /** `null` sem rede ou com o servidor fora: a linha some em vez de mostrar um número velho. */
    suspend fun uso(): com.thiagotn.ondas.dominio.Uso? = try {
        api.uso().takeIf { it.isSuccessful }?.body()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** O servidor respondeu 401 a quem se achava logado: a sessão venceu (30 dias, sem renovação). */
    suspend fun expirou() {
        if (_estado.value.usuario == null) return
        guarda.gravarUsuario(null)
        esquecerCookies()
        _estado.value = Sessao(restaurada = true)
    }
}
