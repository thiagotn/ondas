package com.thiagotn.ondas.dados

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.ui.tema.TEMA_PADRAO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private val Context.armazem by preferencesDataStore("ondas")

/** O que a sessão guarda no aparelho entre uma abertura e outra. */
interface GuardaDaSessao {
    suspend fun lerUsuario(): Usuario?
    suspend fun gravarUsuario(usuario: Usuario?)
    suspend fun lerVisitante(): Boolean
    suspend fun gravarVisitante(visitante: Boolean)
}

/** Textos pequenos guardados por chave (o `kv` da PWA): o espelho do marcador, a fila do histórico. */
interface GuardaDeTexto {
    suspend fun ler(chave: String): String?
    suspend fun gravar(chave: String, valor: String?)
}

/** O que o app guarda no aparelho: o espelho do usuário, o modo visitante, o tema e os cookies. */
class Preferencias(private val contexto: Context, private val escopo: CoroutineScope) : GuardaDaSessao, GuardaDeTexto {
    override suspend fun ler(chave: String): String? = contexto.armazem.data.first()[stringPreferencesKey("kv.$chave")]

    override suspend fun gravar(chave: String, valor: String?) {
        contexto.armazem.edit { if (valor == null) it.remove(stringPreferencesKey("kv.$chave")) else it[stringPreferencesKey("kv.$chave")] = valor }
    }

    private val chaveUsuario = stringPreferencesKey("usuario")
    private val chaveVisitante = booleanPreferencesKey("visitante")
    private val chaveTema = stringPreferencesKey("tema")
    private val chaveCookies = stringPreferencesKey("cookies")

    val tema: Flow<String> = contexto.armazem.data.map { it[chaveTema] ?: TEMA_PADRAO }

    suspend fun gravarTema(id: String) {
        contexto.armazem.edit { it[chaveTema] = id }
    }

    override suspend fun lerUsuario(): Usuario? =
        contexto.armazem.data.first()[chaveUsuario]?.let { runCatching { JsonDaApi.decodeFromString<Usuario>(it) }.getOrNull() }

    override suspend fun gravarUsuario(usuario: Usuario?) {
        contexto.armazem.edit { if (usuario == null) it.remove(chaveUsuario) else it[chaveUsuario] = JsonDaApi.encodeToString(usuario) }
    }

    override suspend fun lerVisitante(): Boolean = contexto.armazem.data.first()[chaveVisitante] == true

    override suspend fun gravarVisitante(visitante: Boolean) {
        contexto.armazem.edit { it[chaveVisitante] = visitante }
    }

    /** Chamado pelo OkHttp, numa thread de rede e uma vez só: pode esperar o disco. */
    fun lerCookies(): String? = runBlocking { contexto.armazem.data.first()[chaveCookies] }

    fun gravarCookies(texto: String?) {
        escopo.launch { contexto.armazem.edit { if (texto == null) it.remove(chaveCookies) else it[chaveCookies] = texto } }
    }
}
