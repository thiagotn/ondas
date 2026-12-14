package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.thiagotn.ondas.R
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.fmtBytes
import com.thiagotn.ondas.offline.EstadoOffline
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.Panel
import com.thiagotn.ondas.ui.componentes.PanelRow
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas

/**
 * O que a folha da conta mostra: quem é, o smart buffer e o que está guardado no aparelho. Renomear,
 * senha e o resto chegam com a fase 7.
 */
@Composable
fun ConteudoDaConta(usuario: Usuario?, buffer: Boolean, offline: EstadoOffline, aoAlternarBuffer: () -> Unit, aoLimparDownloads: () -> Unit, aoSair: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
        Column {
            Texto(usuario?.nome.orEmpty())
            usuario?.email?.let { Texto(it, cor = Ondas.cores.neutro400) }
        }
        Panel {
            PanelRow(stringResource(R.string.conta_buffer), stringResource(R.string.conta_bufferDesc)) {
                Link(if (buffer) "[x]" else "[ ]", aoAlternarBuffer, tom = if (buffer) TomDoLink.Forte else TomDoLink.Quieto)
            }
            val n = offline.baixadas.size
            PanelRow(
                stringResource(R.string.conta_offline),
                plural(R.string.playlist_faixas__one, R.string.playlist_faixas__other, n) + " · " + fmtBytes(offline.bytes),
                ultima = true,
            ) {
                if (n > 0) Link(stringResource(R.string.conta_limparDownloads), aoLimparDownloads, tom = TomDoLink.Perigo)
            }
        }
        Link(stringResource(R.string.ui_sair), aoSair, tom = TomDoLink.Perigo)
    }
}
