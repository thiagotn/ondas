package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.JetBrainsMono
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho

/**
 * Uma linha de aviso passageiro, colada acima do MiniPlayer. Uma frase, sem ação. Quem hospeda
 * cuida do tempo (3200 ms, como `packages/core/src/stores/ui.ts`) e de mostrar um por vez.
 */
@Composable
fun Toast(frase: String, modifier: Modifier = Modifier) {
    val c = Ondas.cores
    SelectionContainer {
        Texto(
            buildAnnotatedString { cor(c.accent, "» "); append(frase) },
            modifier
                .fillMaxWidth()
                .background(c.bg)
                .linha(c.neutro800, emCima = true)
                .padding(horizontal = Espaco.e14, vertical = Espaco.e10)
                .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = frase },
            cor = c.neutro300,
        )
    }
}

/** A moldura tracejada dos avisos (GuestNotice, LinkNotice): rótulo, texto e as ações. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Notice(rotulo: String, texto: String, modifier: Modifier = Modifier, acoes: @Composable FlowRowScope.() -> Unit) {
    val c = Ondas.cores
    FlowRow(
        modifier.fillMaxWidth().bordaTracejada(c.neutro700).padding(horizontal = Espaco.e10, vertical = Espaco.e8),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(buildAnnotatedString { cor(c.warning, rotulo); append(" "); append(texto) }, Modifier.padding(vertical = Espaco.e4), cor = c.neutro300)
        acoes()
    }
}

/** O aviso de sessão de visitante. Não pode ser dispensado; some ao entrar. */
@Composable
fun GuestNotice(rotulo: String, texto: String, rotuloDeEntrar: String, aoEntrar: () -> Unit, modifier: Modifier = Modifier) {
    Notice(rotulo, texto, modifier) { Link(rotuloDeEntrar, aoEntrar, Modifier.padding(start = Espaco.e6)) }
}

/** O aviso de que chegou um link de música (pelo Compartilhar do sistema ou copiado). */
@Composable
fun LinkNotice(
    origem: String,
    link: String,
    rotuloDeAdicionar: String,
    rotuloDeIgnorar: String,
    aoAdicionar: () -> Unit,
    aoIgnorar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Notice(origem, link, modifier) {
        Link(rotuloDeAdicionar, aoAdicionar, Modifier.padding(start = Espaco.e6))
        Link(rotuloDeIgnorar, aoIgnorar, Modifier.padding(start = Espaco.e6), tom = TomDoLink.Quieto)
    }
}

/** A linha fina de estado: só aparece quando há algo a dizer (sem rede) e dentro da AccountSheet. */
@Composable
fun StatusLine(rede: String, online: Boolean, usuario: String, buffer: String?, modifier: Modifier = Modifier) {
    val c = Ondas.cores
    val estilo = Ondas.tipo.status
    val corDaRede = if (online) c.success else c.danger
    Row(
        modifier
            .fillMaxWidth()
            .background(c.surface)
            .linha(c.neutro800, emCima = true)
            .heightIn(min = Tamanho.status)
            .padding(horizontal = Espaco.e12)
            .semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(Espaco.e14),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espaco.e6), verticalAlignment = Alignment.CenterVertically) {
            // A forma também muda, para o estado não depender só da cor: disco online, quadrado offline.
            Box(Modifier.size(6.dp).background(corDaRede, if (online) CircleShape else RoundedCornerShape(0.dp)))
            Texto(rede, estilo = estilo, cor = corDaRede)
        }
        Texto(usuario, estilo = estilo, cor = c.neutro500, umaLinha = true)
        Spacer(Modifier.weight(1f))
        if (buffer != null) Texto(buffer, estilo = estilo, cor = c.neutro500, umaLinha = true)
    }
}

/** A abertura: marca, nome, tagline e a barra de progresso em caracteres. Tocar pula a espera. */
@Composable
fun Splash(tagline: String, progresso: Float, frase: String, aoTocar: () -> Unit, modifier: Modifier = Modifier) {
    val c = Ondas.cores
    val total = 20
    val cheios = (progresso.coerceIn(0f, 1f) * total).toInt()
    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = aoTocar)
            .safeDrawingPadding()
            .padding(Espaco.e24),
        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WaveLogo(150.dp, descricao = "ondas")
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            Texto("ondas", Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.display)
            Texto(tagline, estilo = Ondas.tipo.meta.copy(textAlign = TextAlign.Center), cor = c.neutro500)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            Texto(
                buildAnnotatedString { cor(c.accent, "█".repeat(cheios)); cor(c.neutro800, "░".repeat(total - cheios)) },
                Modifier.clearAndSetSemantics { },
                estilo = Ondas.tipo.meta,
            )
            Texto(frase, estilo = Ondas.tipo.meta.copy(textAlign = TextAlign.Center), cor = c.neutro500)
        }
    }
}

/**
 * A tela de erro fatal. É o único lugar com cor escrita à mão (Catppuccin Mocha), de propósito:
 * precisa aparecer mesmo quando o tema não carregou. Não troque por tokens nem use [Texto].
 */
@Composable
fun Desastre(titulo: String, detalhe: String, consolo: String, rotuloDeRecarregar: String, aoRecarregar: () -> Unit, modifier: Modifier = Modifier) {
    val fundo = Color(0xFF1E1E2E)
    val texto = Color(0xFFCDD6F4)
    val apagado = Color(0xFF7F849C)
    val destaque = Color(0xFFCBA6F7)
    val base = TextStyle(fontFamily = JetBrainsMono, fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Normal, color = texto)
    Column(
        modifier.fillMaxSize().background(fundo).safeDrawingPadding().padding(horizontal = Espaco.e16, vertical = Espaco.e24),
        verticalArrangement = Arrangement.spacedBy(Espaco.e12),
    ) {
        BasicText(buildAnnotatedString { cor(Color(0xFFF38BA8), "error:"); append(" $titulo") }, style = base)
        BasicText(detalhe, style = base.copy(fontSize = 12.sp, color = apagado))
        BasicText(consolo, style = base.copy(color = apagado))
        Box(
            Modifier
                .widthIn(min = Tamanho.toque)
                .heightIn(min = Tamanho.toque)
                .border(1.dp, destaque, RoundedCornerShape(Raio.sm))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = aoRecarregar)
                .semantics { contentDescription = semColchetes(rotuloDeRecarregar) }
                .padding(horizontal = Espaco.e12),
            contentAlignment = Alignment.Center,
        ) { BasicText(rotuloDeRecarregar, Modifier.clearAndSetSemantics { }, style = base.copy(color = destaque)) }
    }
}
