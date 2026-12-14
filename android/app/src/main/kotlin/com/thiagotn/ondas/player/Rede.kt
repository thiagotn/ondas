package com.thiagotn.ondas.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A rede do aparelho: se há, e o aviso de quando ela volta depois de ter caído. */
class Rede(contexto: Context) {
    private val gerente = contexto.getSystemService(ConnectivityManager::class.java)
    private val principal = Handler(Looper.getMainLooper())
    private var caiu = false
    private val aoVoltar = mutableListOf<() -> Unit>()

    val tem: Boolean
        get() = gerente.getNetworkCapabilities(gerente.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private val _online = MutableStateFlow(tem)

    /** Para a tela: a linha de status só aparece quando isto é falso. */
    val online: StateFlow<Boolean> = _online.asStateFlow()

    init {
        gerente.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                principal.post {
                    caiu = true
                    _online.value = tem
                }
            }

            override fun onAvailable(network: Network) {
                principal.post {
                    _online.value = true
                    if (!caiu) return@post
                    caiu = false
                    aoVoltar.forEach { it() }
                }
            }
        })
    }

    /** `acao` roda na thread principal cada vez que a rede volta depois de ter caído. */
    fun aoVoltar(acao: () -> Unit) {
        aoVoltar += acao
    }
}
