package com.thiagotn.ondas.app

import com.thiagotn.ondas.dados.Historico
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.player.PlayerController
import com.thiagotn.ondas.player.Rede
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * O que continua valendo com a tela fechada: o histórico observa o player, a rede de volta retoma o
 * que parou, e sair da conta cala a música. Vive com o processo, não com a Activity.
 */
@Singleton
class Maestro @Inject constructor(
    private val player: PlayerController,
    private val historico: Historico,
    private val sessao: SessaoRepo,
    private val rede: Rede,
) {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun ligar() {
        escopo.launch { player.estado.collect { historico.observarPlayer(it, System.currentTimeMillis()) } }
        escopo.launch {
            // Cada troca de dono (entrar, sair, sessão vencida) recomeça o histórico; sair cala o player.
            sessao.estado.filter { it.restaurada }.map { it.usuario?.email ?: it.usuario?.nome }.distinctUntilChanged().collect { quem ->
                if (quem == null) player.encerrar()
                historico.iniciar()
            }
        }
        rede.aoVoltar {
            player.aoVoltarARede()
            escopo.launch { historico.subirPendente() }
        }
    }

    /** A Activity voltou para a frente. */
    fun aoVoltarParaATela() = player.aoVoltarParaATela()

    /** A Activity saiu da frente: guarda a posição de agora. */
    fun aoSairDaTela() {
        escopo.launch { historico.despejar(player.estado.value, System.currentTimeMillis()) }
    }
}
