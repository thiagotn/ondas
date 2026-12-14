package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.thiagotn.ondas.R
import com.thiagotn.ondas.dominio.Uso
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.fmtBytes
import com.thiagotn.ondas.offline.EstadoOffline
import com.thiagotn.ondas.ui.componentes.BottomSheet
import com.thiagotn.ondas.ui.componentes.Button
import com.thiagotn.ondas.ui.componentes.FieldError
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.Panel
import com.thiagotn.ondas.ui.componentes.PanelRow
import com.thiagotn.ondas.ui.componentes.PanelToggle
import com.thiagotn.ondas.ui.componentes.SectionComment
import com.thiagotn.ondas.ui.componentes.TextField
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.TomDoLink
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas

/** O que a pessoa faz na folha da conta. As três de cima abrem a sua própria folha, com os campos. */
class AcoesDaConta(
    val renomear: () -> Unit = {},
    val trocarSenha: () -> Unit = {},
    val apagar: () -> Unit = {},
    val alternarCatalogo: () -> Unit = {},
    val alternarBuffer: () -> Unit = {},
    val limparDownloads: () -> Unit = {},
    val sair: () -> Unit = {},
)

/**
 * A folha da conta, em duas metades que o comentário do meio separa: em cima, o que é da conta e a
 * segue para qualquer aparelho; embaixo, o que vale só neste.
 */
@Composable
fun ConteudoDaConta(usuario: Usuario?, uso: Uso?, buffer: Boolean, offline: EstadoOffline, acoes: AcoesDaConta) {
    Column(verticalArrangement = Arrangement.spacedBy(Espaco.e14)) {
        Panel {
            PanelRow(stringResource(R.string.conta_conta), usuario?.nome.orEmpty()) { Link(stringResource(R.string.conta_renomear), acoes.renomear) }
            // O nome é livre; esta linha é a que diz com qual conta se entrou.
            usuario?.email?.let { PanelRow(stringResource(R.string.conta_email), it) }
            PanelRow(stringResource(R.string.conta_plano), stringResource(if (usuario?.publico == false) R.string.plano_acervo else R.string.plano_completo))
            // Só aparece quando o servidor respondeu: sem rede, a linha some em vez de mostrar um número velho.
            uso?.let {
                val aviso = when {
                    !it.acima -> ""
                    it.bloqueia -> " · " + stringResource(R.string.conta_acervoBloqueado)
                    else -> " · " + stringResource(R.string.conta_acervoAcima)
                }
                PanelRow(stringResource(R.string.conta_acervo), stringResource(R.string.conta_acervoUso, fmtBytes(it.usadoBytes), fmtBytes(it.cotaBytes)) + aviso)
            }
            if (usuario?.podeEnviar == false) PanelRow(stringResource(R.string.conta_envio), stringResource(R.string.conta_envioFechado))
            PanelRow(stringResource(R.string.conta_senha), stringResource(R.string.conta_senhaOculta)) { Link(stringResource(R.string.conta_trocarSenha), acoes.trocarSenha) }
            PanelToggle(
                stringResource(R.string.conta_catalogo), stringResource(R.string.conta_catalogoPublico),
                usuario?.publico != false, { acoes.alternarCatalogo() }, ultima = true,
            )
        }
        SectionComment(stringResource(R.string.conta_aparelho))
        Panel {
            PanelToggle(stringResource(R.string.conta_buffer), stringResource(R.string.conta_bufferDesc), buffer, { acoes.alternarBuffer() })
            val n = offline.baixadas.size
            PanelRow(
                stringResource(R.string.conta_offline),
                plural(R.string.playlist_faixas__one, R.string.playlist_faixas__other, n) + " · " + fmtBytes(offline.bytes),
                ultima = true,
            ) {
                if (n > 0) Link(stringResource(R.string.conta_limparDownloads), acoes.limparDownloads, tom = TomDoLink.Perigo)
            }
        }
        Texto(stringResource(R.string.conta_sairNaoApaga), estilo = Ondas.tipo.meta, cor = Ondas.cores.neutro500)
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e16)) {
            Link(stringResource(R.string.ui_sair), acoes.sair)
            Link(stringResource(R.string.conta_apagarConta), acoes.apagar, tom = TomDoLink.Perigo)
        }
    }
}

/** Um campo de uma [FolhaDeCampos]: o rótulo curto à esquerda e a dica dentro. */
class Campo(val rotulo: String, val dica: String, val inicial: String = "")

/**
 * Uma folha que pede um ou dois valores e espera a resposta do servidor: renomear a conta, trocar a
 * senha, apagar a conta. O erro aparece junto aos campos e a folha continua aberta; se deu certo, fecha.
 */
@Composable
fun FolhaDeCampos(
    rotulo: String,
    nomeAcessivel: String,
    campos: List<Campo>,
    acao: String,
    aoConfirmar: (List<String>, aoTerminar: (Throwable?) -> Unit) -> Unit,
    aoFechar: () -> Unit,
    senha: Boolean = true,
    aviso: String? = null,
    valido: (List<String>) -> Boolean = { v -> v.all { it.isNotBlank() } },
) {
    var valores by remember { mutableStateOf(campos.map { it.inicial }) }
    var ocupado by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<Throwable?>(null) }
    val pode = !ocupado && valido(valores)
    val confirmar = {
        if (pode) {
            ocupado = true
            erro = null
            aoConfirmar(valores) { falha ->
                ocupado = false
                if (falha == null) aoFechar() else erro = falha
            }
        }
    }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    BottomSheet(rotulo, nomeAcessivel, aoFechar, Modifier.imePadding(), aviso = aviso != null) {
        aviso?.let { Texto(it, cor = Ondas.cores.neutro400) }
        campos.forEachIndexed { i, campo ->
            val ultimo = i == campos.lastIndex
            TextField(
                campo.rotulo, valores[i], { novo -> valores = valores.toMutableList().also { it[i] = novo } },
                if (i == 0) Modifier.focusRequester(foco) else Modifier,
                senha = senha, dica = campo.dica, acaoDoTeclado = if (ultimo) ImeAction.Done else ImeAction.Next,
                aoConfirmar = if (ultimo) confirmar else null,
            )
        }
        erro?.let { FieldError(LocalContext.current.textoDoErro(it)) }
        Spacer(Modifier.height(Espaco.e14))
        Button(acao, confirmar, habilitado = pode, bloco = true)
    }
}
