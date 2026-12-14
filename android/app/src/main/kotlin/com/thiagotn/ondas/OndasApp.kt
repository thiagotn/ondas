package com.thiagotn.ondas

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.thiagotn.ondas.app.Maestro
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

/** Onde fica o resumo da última queda, até a pessoa ler. */
fun bilheteDaQueda(contexto: android.content.Context) = java.io.File(contexto.filesDir, "queda.txt")

@HiltAndroidApp
class OndasApp : Application(), SingletonImageLoader.Factory {
    @Inject lateinit var http: Lazy<OkHttpClient>
    @Inject lateinit var maestro: Maestro

    override fun onCreate() {
        super.onCreate()
        // Uma queda deixa um bilhete: na próxima abertura o app diz o que houve em vez de fingir que nada aconteceu.
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, erro ->
            runCatching { bilheteDaQueda(this).writeText(erro.toString().take(300)) }
            anterior?.uncaughtException(thread, erro)
        }
        maestro.ligar()
    }

    /** As capas do acervo passam pela API e pedem o cookie da sessão: o Coil usa o cliente HTTP do app. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { http.get() })) }.build()
}
