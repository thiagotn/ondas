package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Opacidade
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho

private val FORMA = RoundedCornerShape(Raio.sm)

/** O rótulo sem os colchetes, para o leitor de tela: `[entrar]` é lido "entrar". */
internal fun semColchetes(rotulo: String) = rotulo.trim().removePrefix("[").removeSuffix("]").trim()

enum class VarianteDoBotao { Primario, Secundario }

/** Botão com borda: a decisão de uma tela ou sheet. Um primário por tela; nunca preenchido. */
@Composable
fun Button(
    rotulo: String,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    variante: VarianteDoBotao = VarianteDoBotao.Primario,
    habilitado: Boolean = true,
    bloco: Boolean = false,
) {
    val c = Ondas.cores
    val primario = variante == VarianteDoBotao.Primario
    Row(
        modifier
            .then(if (bloco) Modifier.fillMaxWidth() else Modifier)
            .alpha(if (habilitado) 1f else Opacidade.indisponivel)
            .heightIn(min = Tamanho.toque)
            .border(1.dp, if (primario) c.accent else c.neutro800, FORMA)
            .toque(if (primario) c.accent900 else c.neutro900, habilitado, aoTocar = aoTocar)
            .semantics { contentDescription = semColchetes(rotulo) }
            .padding(horizontal = Espaco.e12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.clearAndSetSemantics { }, cor = if (primario) c.accent200 else c.neutro300)
    }
}

enum class TomDoLink { Normal, Quieto, Forte, Perigo }

/** Botão só de texto, para ações dentro de uma linha ou de um aviso: `[renomear]`, `[ignorar]`. */
@Composable
fun Link(
    rotulo: String,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    tom: TomDoLink = TomDoLink.Normal,
    habilitado: Boolean = true,
) {
    val c = Ondas.cores
    val cor = when (tom) {
        TomDoLink.Normal -> c.accent300
        TomDoLink.Quieto -> c.neutro400
        TomDoLink.Forte -> c.success
        TomDoLink.Perigo -> c.danger
    }
    Box(
        modifier
            .sangrar(Espaco.e6)
            .alpha(if (habilitado) 1f else Opacidade.indisponivel)
            .heightIn(min = Tamanho.toque)
            .toque(c.neutro900, habilitado, aoTocar = aoTocar)
            .semantics { contentDescription = semColchetes(rotulo) }
            .padding(horizontal = Espaco.e6),
        contentAlignment = Alignment.CenterStart,
    ) {
        Texto(rotulo, Modifier.clearAndSetSemantics { }, cor = cor, umaLinha = true)
    }
}

enum class EstadoDoIcone { Repouso, Curtida, Baixando, Baixada }

/** Um ícone numa área de toque de 48dp. `contorno` é só do play do MiniPlayer. */
@Composable
fun IconButton(
    icone: ImageVector,
    descricao: String,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    estado: EstadoDoIcone = EstadoDoIcone.Repouso,
    contorno: Boolean = false,
    girando: Boolean = estado == EstadoDoIcone.Baixando,
    cor: Color? = null,
    grande: Boolean = false,
) {
    val c = Ondas.cores
    val tinta = cor ?: when {
        contorno -> c.accent200
        estado == EstadoDoIcone.Curtida -> c.danger
        estado == EstadoDoIcone.Baixada -> c.success
        estado == EstadoDoIcone.Baixando -> c.progress
        else -> c.neutro500
    }
    Box(
        modifier
            .size(Tamanho.toque)
            .then(if (contorno) Modifier.border(1.dp, c.accent, FORMA) else Modifier)
            .toque(if (contorno) c.accent900 else c.neutro800, aoTocar = aoTocar)
            .semantics { contentDescription = descricao },
        contentAlignment = Alignment.Center,
    ) {
        Icone(icone, tinta, tamanho = if (grande) Tamanho.iconeGrande else Tamanho.icone, girando = girando)
    }
}

/** O controle do player cheio: ícone em cima, legenda de uma palavra embaixo. */
@Composable
fun RowScope.ControlButton(
    icone: ImageVector,
    legenda: String,
    aoTocar: () -> Unit,
    ligado: Boolean = false,
    girando: Boolean = false,
) {
    val c = Ondas.cores
    Column(
        Modifier
            .weight(1f)
            .height(56.dp)
            .border(1.dp, if (ligado) c.accent else c.neutro800, FORMA)
            .toque(c.neutro900, aoTocar = aoTocar)
            .semantics(mergeDescendants = true) { contentDescription = legenda; selected = ligado },
        verticalArrangement = Arrangement.spacedBy(Espaco.e2, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icone(icone, if (ligado) c.accent200 else c.neutro300, tamanho = Tamanho.iconeGrande, girando = girando)
        Texto(legenda, Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.caption, cor = c.neutro500, umaLinha = true)
    }
}

/** A fileira de ControlButtons, dividindo a largura por igual. */
@Composable
fun Controls(modifier: Modifier = Modifier, conteudo: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espaco.e4), content = conteudo)
}

/** Uma opção de fileira (gênero, segmento, wallpaper): alvo de 48dp, desenho de 32dp. */
@Composable
internal fun Opcao(rotulo: String, ativa: Boolean, aoTocar: () -> Unit, recuo: androidx.compose.ui.unit.Dp) {
    val c = Ondas.cores
    Box(
        Modifier
            .heightIn(min = Tamanho.toque)
            .toque(Color.Transparent, papel = Role.Tab, aoTocar = aoTocar)
            .semantics { contentDescription = semColchetes(rotulo); selected = ativa }
            .padding(horizontal = recuo),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(32.dp)
                .background(if (ativa) c.accent900 else Color.Transparent, FORMA)
                .padding(horizontal = Espaco.e6),
            contentAlignment = Alignment.Center,
        ) {
            Texto(rotulo, Modifier.clearAndSetSemantics { }, cor = if (ativa) c.accent200 else c.neutro400, umaLinha = true)
        }
    }
}

/** O filtro de gênero, escrito como uma flag: `--genero= [todos] [techno] …`. Sangra até a borda da tela. */
@Composable
fun GenreChips(
    rotulo: String,
    generos: List<String>,
    ativo: Int,
    aoEscolher: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .sangrar(Espaco.e16)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Espaco.e16),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.padding(end = Espaco.e6).clearAndSetSemantics { }, cor = Ondas.cores.neutro500)
        generos.forEachIndexed { i, g -> Opcao("[$g]", i == ativo, { aoEscolher(i) }, recuo = Espaco.e2) }
    }
}

/** A barra do modo de seleção: ocupa o lugar do MiniPlayer enquanto houver faixa marcada. */
@Composable
fun SelectionBar(contagem: String, modifier: Modifier = Modifier, acoes: @Composable RowScope.() -> Unit) {
    val c = Ondas.cores
    Row(
        modifier
            .fillMaxWidth()
            .background(c.surface)
            .linha(c.neutro800, emCima = true)
            .heightIn(min = Tamanho.toque)
            .padding(horizontal = Espaco.e16),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(contagem, Modifier.weight(1f).semantics { stateDescription = contagem }, cor = c.label, umaLinha = true)
        acoes()
    }
}
