package com.thiagotn.ondas.ui.telas

import android.os.Build
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.thiagotn.ondas.R
import com.thiagotn.ondas.dominio.DESFOQUE_MAX
import com.thiagotn.ondas.dominio.DESFOQUE_PADRAO
import com.thiagotn.ondas.dominio.OPACIDADE_MAX
import com.thiagotn.ondas.dominio.Prefs
import com.thiagotn.ondas.dominio.fundoEfetivo
import com.thiagotn.ondas.ui.componentes.Link
import com.thiagotn.ondas.ui.componentes.OptionSetting
import com.thiagotn.ondas.ui.componentes.Slider
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * O fundo nunca fica mais transparente que isto no telefone: o texto precisa de contraste sobre
 * qualquer imagem. A conta pode guardar menos (a PWA vai até 0,30); aqui se mostra o piso.
 */
const val OPACIDADE_MINIMA_NA_TELA = 0.6

/** Transparência, desfoque e origem do fundo: os ajustes no pé do seletor de temas. */
@Composable
fun ColumnScope.AjustesDoFundo(prefs: Prefs, temImagem: Boolean, aoMudar: (Prefs) -> Unit, aoEscolherImagem: () -> Unit) {
    val opacidade = (prefs.opacity ?: OPACIDADE_MAX).coerceIn(OPACIDADE_MINIMA_NA_TELA, OPACIDADE_MAX)
    val desfoque = prefs.blur ?: DESFOQUE_PADRAO
    val faixa = OPACIDADE_MAX - OPACIDADE_MINIMA_NA_TELA
    Slider(
        "--opacity", ((opacidade - OPACIDADE_MINIMA_NA_TELA) / faixa).toFloat(),
        { f ->
            val nova = Math.round((OPACIDADE_MINIMA_NA_TELA + f * faixa) * 100) / 100.0
            if (nova != opacidade) aoMudar(Prefs(opacity = nova))
        },
        String.format(Locale.ROOT, "%.2f", opacidade),
    )
    // Esmaecido quando o fundo está opaco: o desfoque não tem o que desfocar.
    Slider(
        "--blur", desfoque / DESFOQUE_MAX.toFloat(),
        { f -> (f * DESFOQUE_MAX).roundToInt().let { if (it != desfoque) aoMudar(Prefs(blur = it)) } },
        desfoque.toString(), ligado = opacidade < OPACIDADE_MAX,
    )
    // `imagem` só é oferecida quando há uma neste aparelho; a conta pode pedi-la mesmo assim, e a tela mostra a capa.
    val modos = listOfNotNull("capa", "imagem".takeIf { temImagem }, "nenhum")
    val nomes = mapOf("capa" to R.string.tema_wallCapa, "imagem" to R.string.tema_wallImagem, "nenhum" to R.string.tema_wallNenhum)
    OptionSetting(
        "--wallpaper", modos.map { stringResource(nomes.getValue(it)) },
        modos.indexOf(fundoEfetivo(prefs.wall ?: "capa", temImagem)), { aoMudar(Prefs(wall = modos[it])) },
    )
    Link(stringResource(R.string.tema_enviarImagem), aoEscolherImagem)
}

/**
 * A imagem atrás do app, ou `null` quando não há o que mostrar: fundo opaco, modo `nenhum`, ou
 * nenhuma capa à mão. A capa é a da faixa que toca.
 */
@Composable
fun imagemDoFundo(prefs: Prefs, arquivo: File, versao: Long, capa: String?): (@Composable () -> Unit)? {
    if ((prefs.opacity ?: OPACIDADE_MAX) >= OPACIDADE_MAX) return null
    val modo = fundoEfetivo(prefs.wall ?: "capa", versao != 0L)
    val modelo: Any = when (modo) {
        "nenhum" -> return null
        "imagem" -> arquivo
        else -> capa?.takeIf { it.isNotEmpty() } ?: return null
    }
    val desfoque = prefs.blur ?: DESFOQUE_PADRAO
    return {
        // A troca da imagem mantém o caminho do arquivo: a chave faz a tela ler de novo.
        key(versao) {
            val pedido = ImageRequest.Builder(LocalContext.current).data(modelo)
                // Antes do Android 12 não há desfoque de camada: uma imagem pequena esticada faz as vezes dele.
                .apply { if (Build.VERSION.SDK_INT < 31 && desfoque > 0) size(96) }
                .build()
            AsyncImage(pedido, null, Modifier.fillMaxSize().blur(desfoque.dp), contentScale = ContentScale.Crop)
        }
    }
}
