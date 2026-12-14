package com.thiagotn.ondas.app

import android.content.Context
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.dados.AudiusClient
import com.thiagotn.ondas.dados.BibliotecaRepo
import com.thiagotn.ondas.dados.CacheEmArquivo
import com.thiagotn.ondas.dados.AparenciaRepo
import com.thiagotn.ondas.dados.CatalogoRepo
import com.thiagotn.ondas.dados.IdiomaGuardado
import com.thiagotn.ondas.dados.ImagemDeFundo
import com.thiagotn.ondas.ui.tema.TEMAS
import com.thiagotn.ondas.dados.Envios
import com.thiagotn.ondas.dados.Historico
import com.thiagotn.ondas.dados.PlayerDoHistorico
import com.thiagotn.ondas.dados.OndasApi
import com.thiagotn.ondas.dados.PoteDeCookies
import com.thiagotn.ondas.dados.Preferencias
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.dados.criarApi
import com.thiagotn.ondas.dominio.podeEnviar
import com.thiagotn.ondas.offline.OfflineRepo
import com.thiagotn.ondas.offline.OfflineStore
import com.thiagotn.ondas.player.ComandosDaSessao
import com.thiagotn.ondas.player.ExoMotor
import com.thiagotn.ondas.player.LigacaoComOServico
import com.thiagotn.ondas.player.PlayerController
import com.thiagotn.ondas.player.Rede
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Singleton

/** As peças únicas do app. Um cliente HTTP só: o mesmo pote de cookies serve à API, às capas e (fase 3) ao player. */
@Module
@InstallIn(SingletonComponent::class)
object Modulo {
    @Provides @Singleton
    fun escopo(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides @Singleton
    fun preferencias(@ApplicationContext contexto: Context, escopo: CoroutineScope) = Preferencias(contexto, escopo)

    @Provides @Singleton
    fun pote(prefs: Preferencias) = PoteDeCookies(BuildConfig.API_BASE.toHttpUrl(), prefs::lerCookies, prefs::gravarCookies)

    @Provides @Singleton
    fun http(pote: PoteDeCookies): OkHttpClient = OkHttpClient.Builder().cookieJar(pote).build()

    @Provides @Singleton
    fun api(http: OkHttpClient): OndasApi = criarApi(BuildConfig.API_BASE.toHttpUrl(), http)

    @Provides @Singleton
    fun sessao(api: OndasApi, prefs: Preferencias, pote: PoteDeCookies) = SessaoRepo(api, prefs, pote::limpar)

    @Provides @Singleton
    fun idioma(@ApplicationContext contexto: Context) = IdiomaGuardado(contexto)

    @Provides @Singleton
    fun fundo(@ApplicationContext contexto: Context) = ImagemDeFundo(File(contexto.filesDir, "fundo.jpg"), contexto.contentResolver)

    // Na thread principal, como a biblioteca: o gesto, a fila e a resposta nunca se atropelam.
    @Provides @Singleton
    fun aparencia(api: OndasApi, prefs: Preferencias, idioma: IdiomaGuardado, sessao: SessaoRepo) = AparenciaRepo(
        api, prefs, idioma, TEMAS.map { it.id }, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        usuario = { sessao.estado.value.usuario }, aoReceber = sessao::adotar, aoExpirar = sessao::expirou,
    )

    @Provides @Singleton
    fun catalogo(api: OndasApi, http: OkHttpClient, @ApplicationContext contexto: Context, sessao: SessaoRepo) =
        CatalogoRepo(api, AudiusClient(http), CacheEmArquivo(File(contexto.filesDir, "catalogo.json")), BuildConfig.API_BASE, sessao::expirou)

    @Provides @Singleton
    fun rede(@ApplicationContext contexto: Context) = Rede(contexto)

    @Provides @Singleton
    fun envios(api: OndasApi, http: OkHttpClient, sessao: SessaoRepo) = Envios(
        api, http, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        podeEnviar = { podeEnviar(sessao.estado.value.usuario) }, aoExpirar = sessao::expirou, aoPerderOEnvio = sessao::restaurar,
    )

    @Provides @Singleton
    fun offlineStore(@ApplicationContext contexto: Context, http: OkHttpClient) = OfflineStore(File(contexto.filesDir, "offline"), http)

    // No escopo do processo: sair da tela com a música tocando não interrompe um download.
    @Provides @Singleton
    fun offline(store: OfflineStore, rede: Rede) = OfflineRepo(store, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { rede.tem }

    @Provides @Singleton
    fun motor(@ApplicationContext contexto: Context, http: OkHttpClient) = ExoMotor(contexto, http)

    @Provides @Singleton
    fun player(motor: ExoMotor, rede: Rede, offline: OfflineRepo, @ApplicationContext contexto: Context): PlayerController {
        val servico = LigacaoComOServico(contexto)
        val player = PlayerController(motor, temRede = { rede.tem }, aoComecar = servico::ligar, arquivoLocal = offline::arquivoLocal)
        motor.comandos = object : ComandosDaSessao {
            override fun play() = player.pedirPlay()
            override fun proxima() = player.passo(1)
            override fun anterior() = player.passo(-1)
        }
        return player
    }

    // Na thread principal: curtir, agendar a subida e adotar a resposta nunca se atropelam.
    @Provides @Singleton
    fun biblioteca(api: OndasApi, prefs: Preferencias, sessao: SessaoRepo) = BibliotecaRepo(
        api, prefs, logado = { sessao.estado.value.usuario != null }, aoExpirar = sessao::expirou,
        escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    @Provides @Singleton
    fun historico(api: OndasApi, prefs: Preferencias, player: PlayerController, sessao: SessaoRepo): Historico {
        val doPlayer = object : PlayerDoHistorico {
            override fun armar(id: String, pos: Double) = player.armar(id, pos)
            override fun armadoEm() = player.armadoEm()
            override fun curId() = player.estado.value.curId
        }
        return Historico(api, prefs, doPlayer, logado = { sessao.estado.value.usuario != null }, aoExpirar = sessao::expirou)
    }
}
