package com.thiagotn.ondas.app

import android.content.Context
import com.thiagotn.ondas.BuildConfig
import com.thiagotn.ondas.dados.AudiusClient
import com.thiagotn.ondas.dados.CacheEmArquivo
import com.thiagotn.ondas.dados.CatalogoRepo
import com.thiagotn.ondas.dados.OndasApi
import com.thiagotn.ondas.dados.PoteDeCookies
import com.thiagotn.ondas.dados.Preferencias
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.dados.criarApi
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
    fun catalogo(api: OndasApi, http: OkHttpClient, @ApplicationContext contexto: Context, sessao: SessaoRepo) =
        CatalogoRepo(api, AudiusClient(http), CacheEmArquivo(File(contexto.filesDir, "catalogo.json")), BuildConfig.API_BASE, sessao::expirou)
}
