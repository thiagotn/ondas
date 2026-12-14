package com.thiagotn.ondas.ui.telas

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.Recado
import com.thiagotn.ondas.dados.ErroDaApi
import com.thiagotn.ondas.dominio.Fonte
import com.thiagotn.ondas.dominio.fmtMB
import com.thiagotn.ondas.offline.AvisoDoDownload
import com.thiagotn.ondas.ui.componentes.RotulosDaLinha

/**
 * O plural do core: só `1` é singular; zero é plural ("0 faixas"), contra o CLDR. Por isso cada
 * frase com plural são duas strings (`chave__one`, `chave__other`) e a escolha é esta.
 */
@Composable
fun plural(@StringRes um: Int, @StringRes outros: Int, n: Int): String = stringResource(if (n == 1) um else outros, n.toString())

/**
 * O texto de um erro, no idioma do app: `erro_<codigo>` dos recursos gerados do core (o `tErro` da
 * PWA). Sem código conhecido, a mensagem que o servidor mandou; falha de rede, "servidor indisponível".
 */
@SuppressLint("DiscouragedApi") // a chave nasce do código que a API devolve; não há como citá-la por R.string.
fun Context.textoDoErro(erro: Throwable): String {
    if (erro !is ErroDaApi) return getString(R.string.erro_servidor_indisponivel)
    val id = erro.codigo?.let { resources.getIdentifier("erro_$it", "string", packageName) } ?: 0
    if (id == 0) return erro.message ?: getString(R.string.erro_falha_entrar)
    return runCatching { getString(id, *erro.params.values.toTypedArray()) }.getOrElse { erro.message ?: getString(R.string.erro_falha_entrar) }
}

@Composable
fun textoDaFonte(fonte: Fonte): String = stringResource(
    when (fonte) {
        Fonte.Audius -> R.string.fonte_audius
        Fonte.Cache -> R.string.fonte_cache
        Fonte.DemoOffline -> R.string.fonte_demo_offline
        Fonte.Demo -> R.string.fonte_demo
        Fonte.Acervo -> R.string.fonte_acervo
    },
)

@Composable
fun rotulosDaLinha(): RotulosDaLinha {
    val curtir = stringResource(R.string.atalho_curtir)
    // O leitor de tela ouve o estado, não só o gesto: "baixar", "baixando 42%", "arquivo local".
    val baixar = stringResource(R.string.acao_baixar)
    return RotulosDaLinha(curtir, curtir, baixar, baixar, stringResource(R.string.buffer_local), "pro", stringResource(R.string.player_agoraTocando))
}

/** A capa pela rede. Enquanto não chega (ou se falha), `null`: a linha mostra a marca no lugar. */
@Composable
fun capa(url: String?): Painter? {
    if (url.isNullOrEmpty()) return null
    val pintor = rememberAsyncImagePainter(url)
    val estado by pintor.state.collectAsState()
    return if (estado is AsyncImagePainter.State.Success) pintor else null
}

@Composable
fun textoDoRecado(recado: Recado): String = when (recado) {
    is Recado.Frase -> stringResource(recado.id, *recado.valores.toTypedArray())
    is Recado.Plural -> stringResource(if (recado.n == 1) recado.um else recado.outros, recado.n.toString(), *recado.valores.toTypedArray())
    is Recado.Erro -> LocalContext.current.textoDoErro(recado.erro)
}

@Composable
fun textoDoDownload(aviso: AvisoDoDownload): String = when (aviso) {
    AvisoDoDownload.Salva -> stringResource(R.string.toast_salvaNoAparelho)
    AvisoDoDownload.BufferSalvo -> stringResource(R.string.toast_bufferSalvo)
    AvisoDoDownload.Removida -> stringResource(R.string.toast_removidaDoAparelho)
    AvisoDoDownload.ConecteParaBaixar -> stringResource(R.string.toast_conecteParaBaixar)
    AvisoDoDownload.SemEspaco -> stringResource(R.string.toast_semEspaco, "ondas whoami")
    AvisoDoDownload.Falha -> stringResource(R.string.toast_falhaDownload)
    is AvisoDoDownload.Apagados -> stringResource(R.string.toast_downloadsApagados, fmtMB(aviso.bytes))
}
