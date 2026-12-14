package com.thiagotn.ondas.app

import com.thiagotn.ondas.dados.AparenciaRepo
import com.thiagotn.ondas.dados.BibliotecaRepo
import com.thiagotn.ondas.dados.Historico
import com.thiagotn.ondas.dados.Preferencias
import com.thiagotn.ondas.dados.SessaoRepo
import com.thiagotn.ondas.offline.CHAVE_DO_BUFFER
import com.thiagotn.ondas.offline.OfflineRepo
import com.thiagotn.ondas.player.PlayerController
import com.thiagotn.ondas.player.Rede
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * O que continua valendo com a tela fechada: o histórico observa o player, a rede de volta retoma o
 * que parou e sobe as curtidas que ficaram na fila, e sair da conta cala a música. Vive com o processo, não com a Activity.
 */
@Singleton
class Maestro @Inject constructor(
    private val player: PlayerController,
    private val historico: Historico,
    private val biblioteca: BibliotecaRepo,
    private val sessao: SessaoRepo,
    private val rede: Rede,
    private val offline: OfflineRepo,
    private val prefs: Preferencias,
    private val aparencia: AparenciaRepo,
) {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun ligar() {
        escopo.launch { player.estado.collect { historico.observarPlayer(it, System.currentTimeMillis()) } }
        escopo.launch {
            // Cada troca de dono (entrar, sair, sessão vencida) recomeça o histórico; sair cala o player.
            sessao.estado.filter { it.restaurada }.map { it.usuario?.email ?: it.usuario?.nome }.distinctUntilChanged().collect { quem ->
                if (quem == null) player.encerrar()
                // Curtidas e playlists são da conta: quem sai as leva, quem entra as traz.
                escopo.launch { biblioteca.iniciar() }
                // A aparência segue a conta: quem entra traz o tema, o idioma e o fundo que escolheu em outro aparelho.
                escopo.launch { aparencia.aoChegarSessao(sessao.estado.value.usuario) }
                historico.iniciar()
            }
        }
        escopo.launch { offline.iniciar() }
        escopo.launch { aparencia.iniciar() }
        // O smart buffer: cada faixa que começa a tocar deixa a próxima guardada no aparelho.
        escopo.launch {
            player.estado.map { if (it.tocando) it.curId else null }.distinctUntilChanged().filterNotNull().collect {
                if (sessao.estado.value.usuario == null || prefs.ler(CHAVE_DO_BUFFER) == "0") return@collect
                player.alvoDoBuffer(offline.estado.value.baixadas.keys)?.let { offline.alternar(it, silencioso = true) }
            }
        }
        rede.aoVoltar {
            player.aoVoltarARede()
            escopo.launch { historico.subirPendente() }
            escopo.launch { biblioteca.sincronizar() }
            escopo.launch { aparencia.subirPendente() }
        }
    }

    /** A Activity voltou para a frente. */
    fun aoVoltarParaATela() = player.aoVoltarParaATela()

    /** A Activity saiu da frente: guarda a posição de agora. */
    fun aoSairDaTela() {
        escopo.launch { historico.despejar(player.estado.value, System.currentTimeMillis()) }
    }
}
