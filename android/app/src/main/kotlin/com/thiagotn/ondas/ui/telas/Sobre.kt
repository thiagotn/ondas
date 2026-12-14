package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.thiagotn.ondas.R
import com.thiagotn.ondas.dominio.Nota
import com.thiagotn.ondas.ui.componentes.BottomSheet
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas

/** As notas de cada versão do app, da mais nova para a mais velha, com a que está instalada marcada. */
@Composable
fun FolhaDeNotas(notas: List<Nota>, emUso: String, idioma: String, aoFechar: () -> Unit) {
    val c = Ondas.cores
    BottomSheet("ondas --changelog", stringResource(R.string.sobre_notas), aoFechar) {
        Texto("# " + plural(R.string.prompt_changelog__one, R.string.prompt_changelog__other, notas.size), estilo = Ondas.tipo.meta, cor = c.neutro500)
        notas.forEach { nota ->
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e4)) {
                Row(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalArrangement = Arrangement.spacedBy(Espaco.e10)) {
                    Texto("v${nota.versao}", cor = c.accent)
                    Texto(nota.data, cor = c.neutro500)
                    if (nota.versao == emUso) Texto(stringResource(R.string.changelog_atual), cor = c.success)
                }
                nota.itensEm(idioma).forEach { Texto("- $it", cor = c.neutro300) }
            }
        }
    }
}
