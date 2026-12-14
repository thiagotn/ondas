package com.thiagotn.ondas.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper

/** Se há rede, e o aviso de quando ela volta. O aviso chega na thread principal. */
class Rede(contexto: Context) {
    private val gerente = contexto.getSystemService(ConnectivityManager::class.java)
    private val principal = Handler(Looper.getMainLooper())
    private var caiu = false

    val tem: Boolean
        get() = gerente.getNetworkCapabilities(gerente.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    fun aoVoltar(acao: () -> Unit) {
        gerente.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) { caiu = true }

            override fun onAvailable(network: Network) {
                // O primeiro aviso é só o sistema contando que há rede; "voltar" exige ter caído.
                if (!caiu) return
                caiu = false
                principal.post(acao)
            }
        })
    }
}
