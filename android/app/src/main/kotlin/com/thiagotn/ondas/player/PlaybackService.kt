package com.thiagotn.ondas.player

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.thiagotn.ondas.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * O que mantém a música tocando com o app fora da tela: a sessão de mídia do sistema (notificação,
 * tela de bloqueio, fone, Bluetooth). O player é o do app e sobrevive ao serviço; aqui só a sessão
 * nasce e morre.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject lateinit var motor: ExoMotor
    private var sessao: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val abrirOApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        sessao = MediaSession.Builder(this, motor.jogadorDaSessao).setSessionActivity(abrirOApp).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = sessao

    override fun onDestroy() {
        sessao?.release()
        sessao = null
        super.onDestroy()
    }
}

/** Sobe o serviço na primeira vez que o som vai sair: ligar um controlador a ele é o que o inicia. */
class LigacaoComOServico(private val contexto: Context) {
    private var ligacao: ListenableFuture<MediaController>? = null

    fun ligar() {
        if (ligacao != null) return
        ligacao = MediaController.Builder(contexto, SessionToken(contexto, ComponentName(contexto, PlaybackService::class.java))).buildAsync()
    }
}
