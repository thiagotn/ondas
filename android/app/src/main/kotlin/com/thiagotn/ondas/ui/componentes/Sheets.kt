package com.thiagotn.ondas.ui.componentes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.TemaDef
import com.thiagotn.ondas.ui.tema.Tamanho
import com.thiagotn.ondas.ui.tema.corDeHex
import kotlin.math.roundToInt

/**
 * A base de toda superfície temporária: sobe do pé da tela, com o nome do comando sobre a borda.
 * Ponha-a por cima de tudo, num Box que ocupe a tela. Fecha deslizando para baixo, tocando no véu
 * ou com o gesto de voltar; não tem botão de X. Sobe sem mola; com animações desligadas, aparece direto.
 */
@Composable
fun BottomSheet(
    rotulo: String,
    nomeAcessivel: String,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
    aviso: Boolean = false,
    veuLeve: Boolean = false,
    rodape: String? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val c = Ondas.cores
    val movimento = Ondas.movimento
    val entrada = remember { Animatable(if (movimento) 1f else 0f) }
    var altura by remember { mutableIntStateOf(0) }
    var arrasto by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { entrada.animateTo(0f, tween(180, easing = LinearOutSlowInEasing)) }
    BackHandler(onBack = aoFechar)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(if (veuLeve) c.scrimLeve else c.scrim)
            .pointerInput(Unit) { detectTapGestures { aoFechar() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val teto = maxHeight * 0.9f
        Moldura(
            rotulo,
            corDaBorda = if (aviso) c.warning else c.accent,
            corDoRotulo = if (aviso) c.warning else c.accent,
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(max = teto)
                .onSizeChanged { altura = it.height }
                .offset { IntOffset(0, (entrada.value * altura + arrasto).roundToInt()) }
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(
                    rememberDraggableState { arrasto = (arrasto + it).coerceAtLeast(0f) },
                    Orientation.Vertical,
                    onDragStopped = { v -> if (arrasto > altura * 0.25f || v > 1200f) aoFechar() else arrasto = 0f },
                )
                .semantics { paneTitle = nomeAcessivel },
            semBaseInferior = true,
            sobreposto = {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(32.dp, 2.dp).background(c.neutro700))
            },
        ) {
            Column(
                Modifier
                    .fillMaxWidth() // a folha ocupa a largura toda, por menor que seja o conteúdo
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = Espaco.e12, end = Espaco.e12, top = 22.dp, bottom = Espaco.e12),
                verticalArrangement = Arrangement.spacedBy(Espaco.e10),
            ) {
                conteudo()
                if (rodape != null) Texto(rodape, Modifier.padding(top = Espaco.e8), estilo = Ondas.tipo.status, cor = c.neutro500)
            }
        }
    }
}

/** Uma linha de seletor: marca `❯` na ativa, nome, e algo à direita. Um toque escolhe e fecha. */
@Composable
fun PickRow(
    nome: String,
    ativa: Boolean,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    corDoNome: Color = Ondas.cores.text,
    direita: (@Composable () -> Unit)? = null,
) {
    val c = Ondas.cores
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.linhaCompacta)
            .background(if (ativa) c.accent900 else Color.Transparent, RoundedCornerShape(Raio.sm))
            .toque(c.neutro900, papel = Role.RadioButton, aoTocar = aoTocar)
            .semantics(mergeDescendants = true) { selected = ativa }
            .padding(horizontal = Espaco.e8),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(if (ativa) "❯" else "", Modifier.width(ch(2)).clearAndSetSemantics { }, cor = c.accent)
        Texto(nome, Modifier.weight(1f), cor = corDoNome, umaLinha = true)
        direita?.invoke()
    }
}

/** Uma playlist no [PlaylistPicker]: nome e o que dizer dela (`12 faixas`, `1 já está aqui`). */
data class OpcaoDePlaylist(val id: String, val nome: String, val detalhe: String)

/** A sheet que pergunta em qual playlist pôr as faixas marcadas. A última linha cria uma nova. */
@Composable
fun PlaylistPicker(
    rotulo: String,
    nomeAcessivel: String,
    playlists: List<OpcaoDePlaylist>,
    rotuloDeNova: String,
    aoEscolher: (String) -> Unit,
    aoCriar: () -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Ondas.cores
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier) {
        Column {
            playlists.forEachIndexed { i, p ->
                PickRow(p.nome, i == 0, { aoEscolher(p.id) }) { Texto(p.detalhe, cor = c.neutro500, umaLinha = true) }
            }
            PickRow(rotuloDeNova, playlists.isEmpty(), aoCriar, corDoNome = c.accent300)
        }
    }
}

/** O leque do tema: o `bg` e as seis ANSI 1–6, em faixas de 12×18dp. */
@Composable
private fun Leque(t: TemaDef) {
    Row(Modifier.clip(RoundedCornerShape(Raio.xs)).background(Ondas.cores.neutro800).padding(1.dp).clearAndSetSemantics { }) {
        Box(Modifier.size(14.dp, 18.dp).background(corDeHex(t.bg)))
        t.ansi.subList(1, 7).forEach { Box(Modifier.size(12.dp, 18.dp).background(corDeHex(it))) }
    }
}

/** Um ajuste em forma de flag com opções: `--wallpaper [capa-atual] [imagem] [nenhum]`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionSetting(rotulo: String, opcoes: List<String>, ativa: Int, aoEscolher: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
        Texto(rotulo, Modifier.width(ch(12)).clearAndSetSemantics { }, cor = Ondas.cores.label, umaLinha = true)
        opcoes.forEachIndexed { i, o -> Opcao(o, i == ativa, { aoEscolher(i) }, recuo = Espaco.e2) }
    }
}

/**
 * O seletor de temas. Tocar numa linha troca o tema do app inteiro na hora, atrás do véu leve;
 * aplicar é fechar a sheet. Os ajustes de fundo entram por `ajustes`.
 */
@Composable
fun ThemePicker(
    rotulo: String,
    nomeAcessivel: String,
    temas: List<TemaDef>,
    ativo: String,
    aoEscolher: (String) -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
    ajustes: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier, veuLeve = true) {
        Column { temas.forEach { t -> PickRow(t.nome, t.id == ativo, { aoEscolher(t.id) }) { Leque(t) } } }
        if (ajustes != null) {
            Column(Modifier.fillMaxWidth().linha(Ondas.cores.neutro800, emCima = true).padding(start = Espaco.e8, end = Espaco.e8, top = Espaco.e8), content = ajustes)
        }
    }
}

/** Um idioma: o nome na própria língua, em minúsculas, e o código. */
data class OpcaoDeIdioma(val codigo: String, val nome: String)

@Composable
fun LangPicker(
    rotulo: String,
    nomeAcessivel: String,
    idiomas: List<OpcaoDeIdioma>,
    ativo: String,
    aoEscolher: (String) -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier, veuLeve = true) {
        Column {
            idiomas.forEach { i ->
                PickRow(i.nome, i.codigo == ativo, { aoEscolher(i.codigo) }) { Texto(i.codigo, cor = Ondas.cores.neutro500) }
            }
        }
    }
}

/** O aviso de permissão negada: uma BottomSheet de borda amarela, com duas saídas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Gate(
    rotulo: String,
    titulo: String,
    corpo: String,
    rotuloDeEntrar: String,
    rotuloDeAgoraNao: String,
    aoEntrar: () -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
    comTagPro: Boolean = false,
) {
    val c = Ondas.cores
    BottomSheet(rotulo, rotulo, aoFechar, modifier, aviso = true) {
        Texto(buildAnnotatedString { append(titulo); if (comTagPro) { append(" "); cor(c.warning, "[pro]") } })
        Texto(corpo, cor = c.neutro400)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espaco.e6), verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            Button(rotuloDeEntrar, aoEntrar)
            Button(rotuloDeAgoraNao, aoFechar, variante = VarianteDoBotao.Secundario)
        }
    }
}

/** A conta e os ajustes do aparelho. O conteúdo são [Panel]s, [SectionComment]s e [Link]s. */
@Composable
fun AccountSheet(rotulo: String, nomeAcessivel: String, aoFechar: () -> Unit, modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier, conteudo = conteudo)
}

/** O que é o ondas, a versão instalada e o caminho para as notas de versão. */
@Composable
fun AboutSheet(
    rotulo: String,
    nomeAcessivel: String,
    texto: String,
    versao: String,
    rotuloDoChangelog: String,
    aoAbrirChangelog: () -> Unit,
    aoFechar: () -> Unit,
    modifier: Modifier = Modifier,
    /** Outros caminhos que saem daqui: gestos, idioma. */
    extras: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = Ondas.cores
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espaco.e16)) {
            WaveLogo(104.dp, descricao = "ondas")
            Texto(texto, estilo = Ondas.tipo.body.copy(textAlign = TextAlign.Center), cor = c.neutro400)
            Texto(versao, cor = c.neutro500)
            Link(rotuloDoChangelog, aoAbrirChangelog)
            extras?.invoke(this)
        }
    }
}

/** A lista de gestos do app: o gesto em accent, a ação ao lado. */
@Composable
fun GesturesSheet(rotulo: String, nomeAcessivel: String, gestos: List<Pair<String, String>>, aoFechar: () -> Unit, modifier: Modifier = Modifier) {
    val c = Ondas.cores
    BottomSheet(rotulo, nomeAcessivel, aoFechar, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            gestos.forEach { (gesto, acao) ->
                Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(Espaco.e10)) {
                    Texto(gesto, Modifier.width(ch(15)), cor = c.accent)
                    Texto(acao, Modifier.weight(1f), cor = c.neutro400)
                }
            }
        }
    }
}

sealed interface EstadoDoEnvio {
    data class Enviando(val porcento: Int) : EstadoDoEnvio
    data class Processando(val texto: String) : EstadoDoEnvio
    data class Pronto(val texto: String) : EstadoDoEnvio
    data class Erro(val mensagem: String) : EstadoDoEnvio
}

/** Um item da fila de envio: um estado por linha, com cor e palavra. */
@Composable
fun UploadRow(nome: String, estado: EstadoDoEnvio, modifier: Modifier = Modifier, ultima: Boolean = false) {
    val c = Ondas.cores
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.linhaCompacta)
            .linha(c.neutro800, embaixo = !ultima)
            .padding(horizontal = Espaco.e12)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Espaco.e12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(nome, Modifier.width(ch(14)), cor = c.neutro300, umaLinha = true)
        when (estado) {
            is EstadoDoEnvio.Enviando -> {
                val cheios = (estado.porcento.coerceIn(0, 100) * 16 / 100)
                Texto(
                    "█".repeat(cheios) + "░".repeat(16 - cheios) + " ${estado.porcento.toString().padStart(3)}%",
                    Modifier.weight(1f).semantics { contentDescription = "${estado.porcento}%" },
                    cor = c.progress,
                    umaLinha = true,
                )
            }
            is EstadoDoEnvio.Processando -> Texto(estado.texto, Modifier.weight(1f), cor = c.warning)
            is EstadoDoEnvio.Pronto -> Texto(estado.texto, Modifier.weight(1f), cor = c.success)
            is EstadoDoEnvio.Erro -> Texto(estado.mensagem, Modifier.weight(1f).padding(vertical = Espaco.e6), cor = c.danger)
        }
    }
}

/** O envio de faixas para o acervo: as duas entradas, a fila e o campo de link. */
@Composable
fun UploadPanel(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espaco.e14), content = conteudo)
}

/** O fundo opcional: uma imagem (já desfocada por quem fornece) sob superfícies translúcidas. */
@Composable
fun Wallpaper(imagem: (@Composable () -> Unit)?, opacidadeDoFundo: Float, modifier: Modifier = Modifier, conteudo: @Composable () -> Unit) {
    val c = Ondas.cores
    Box(modifier.fillMaxSize().background(c.bg)) {
        if (imagem != null) {
            Box(Modifier.fillMaxSize().clearAndSetSemantics { }) { imagem() }
            // Opacidade mínima de 60% no fundo: o contraste do texto não pode depender da imagem.
            Box(Modifier.fillMaxSize().background(c.bg.copy(alpha = opacidadeDoFundo.coerceIn(0.6f, 1f))))
        }
        conteudo()
    }
}
