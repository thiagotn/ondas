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

@HiltAndroidApp
class OndasApp : Application(), SingletonImageLoader.Factory {
    @Inject lateinit var http: Lazy<OkHttpClient>
    @Inject lateinit var maestro: Maestro

    override fun onCreate() {
        super.onCreate()
        maestro.ligar()
    }

    /** As capas do acervo passam pela API e pedem o cookie da sessão: o Coil usa o cliente HTTP do app. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { http.get() })) }.build()
}
