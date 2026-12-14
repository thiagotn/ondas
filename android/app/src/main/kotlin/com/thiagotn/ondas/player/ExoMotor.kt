package com.thiagotn.ondas.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.thiagotn.ondas.dominio.Faixa
import okhttp3.OkHttpClient

/** O que a sessão de mídia (notificação, tela de bloqueio, fone) pede e o ExoPlayer não decide sozinho. */
interface ComandosDaSessao {
    fun play()
    fun proxima()
    fun anterior()
}

private const val TIQUE_MS = 250L

/**
 * O motor de verdade: um ExoPlayer que busca o áudio pelo cliente HTTP do app (o cookie da sessão
 * vai junto para `/api/acervo/{id}/audio`, que responde 302 para o arquivo).
 *
 * Toca UMA faixa por vez; quem decide a próxima é o [PlayerController], porque a fila do ondas tem
 * regras que a playlist do ExoPlayer não tem. Faixa sem `stream` (catálogo demo) cai no playback
 * simulado: o relógio anda, sem som, como na PWA.
 */
@OptIn(UnstableApi::class)
class ExoMotor(contexto: Context, http: OkHttpClient) : Motor {
    override var ouvinte: OuvinteDoMotor? = null
    var comandos: ComandosDaSessao? = null

    private val exo: ExoPlayer = ExoPlayer.Builder(contexto)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(contexto, OkHttpDataSource.Factory(http))))
        // O sistema cuida do foco de áudio (ligação, outro app) e pausa quando o fone sai.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        // Tela apagada: CPU e Wi-Fi continuam acordados enquanto toca.
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val relogio = Handler(Looper.getMainLooper())
    private val tique = object : Runnable {
        override fun run() {
            if (simulado) {
                simT += TIQUE_MS / 1000.0
                if (simT >= simDur) {
                    simTocando = false
                    ouvinte?.tocando(false)
                    ouvinte?.terminou()
                    return
                }
                ouvinte?.tempo(simT)
            } else {
                contarPosicao()
            }
            relogio.postDelayed(this, TIQUE_MS)
        }
    }

    private var simulado = false
    private var simTocando = false
    private var simT = 0.0
    private var simDur = 0.0

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (simulado) return
                ouvinte?.tocando(isPlaying)
                relogio.removeCallbacks(tique)
                if (isPlaying) relogio.post(tique) else contarPosicao()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (simulado) return
                when (playbackState) {
                    Player.STATE_BUFFERING -> ouvinte?.esperando(true)
                    Player.STATE_READY -> {
                        ouvinte?.esperando(false)
                        exo.duration.takeIf { it != C.TIME_UNSET }?.let { ouvinte?.duracao(it / 1000.0) }
                    }
                    Player.STATE_ENDED -> ouvinte?.terminou()
                    else -> Unit
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (!simulado) ouvinte?.tempo(newPosition.positionMs / 1000.0)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!simulado) ouvinte?.erro()
            }
        })
    }

    private fun contarPosicao() {
        ouvinte?.tempo(exo.currentPosition / 1000.0)
        val dur = exo.duration
        if (dur != C.TIME_UNSET && dur > 0) ouvinte?.buffer(exo.bufferedPosition.toDouble() / dur)
    }

    override fun carregar(faixa: Faixa) {
        relogio.removeCallbacks(tique)
        simulado = faixa.stream.isEmpty()
        simTocando = false
        if (simulado) {
            exo.stop()
            exo.clearMediaItems()
            simT = 0.0
            simDur = faixa.duracao.toDouble().coerceAtLeast(1.0)
            return
        }
        val dados = MediaMetadata.Builder().setTitle(faixa.titulo).setArtist(faixa.artista)
            .setArtworkUri(faixa.capa.takeIf { it.isNotEmpty() }?.let(Uri::parse)).build()
        exo.setMediaItem(MediaItem.Builder().setMediaId(faixa.id).setUri(faixa.stream).setMediaMetadata(dados).build())
        exo.prepare()
    }

    override fun tocar() {
        if (simulado) {
            if (simTocando) return
            simTocando = true
            ouvinte?.esperando(false)
            ouvinte?.tocando(true)
            relogio.post(tique)
            return
        }
        // Depois de um erro o ExoPlayer fica parado até um novo prepare; depois do fim, até voltar ao começo.
        if (exo.playbackState == Player.STATE_IDLE && exo.mediaItemCount > 0) exo.prepare()
        exo.play()
    }

    override fun pausar() {
        if (simulado) {
            if (!simTocando) return
            simTocando = false
            relogio.removeCallbacks(tique)
            ouvinte?.tocando(false)
            return
        }
        exo.pause()
    }

    override fun buscar(segundos: Double) {
        if (simulado) {
            simT = segundos.coerceIn(0.0, simDur)
            ouvinte?.tempo(simT)
            return
        }
        exo.seekTo((segundos * 1000).toLong())
    }

    override fun parar() {
        relogio.removeCallbacks(tique)
        simulado = false
        simTocando = false
        exo.stop()
        exo.clearMediaItems()
    }

    override val pausado: Boolean get() = if (simulado) !simTocando else !exo.playWhenReady

    /**
     * O player como a sessão de mídia o vê: com "próxima" e "anterior" sempre à mão (o ExoPlayer,
     * com uma faixa só, diria que não há), e com o play passando pela regência.
     */
    val jogadorDaSessao: Player = object : ForwardingPlayer(exo) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
        override fun hasNextMediaItem(): Boolean = true
        override fun hasPreviousMediaItem(): Boolean = true
        override fun seekToNext() { comandos?.proxima() }
        override fun seekToNextMediaItem() { comandos?.proxima() }
        override fun seekToPrevious() { comandos?.anterior() }
        override fun seekToPreviousMediaItem() { comandos?.anterior() }
        override fun play() { comandos?.play() ?: super.play() }
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) play() else super.setPlayWhenReady(false)
        }
    }
}
