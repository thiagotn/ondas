package com.thiagotn.ondas.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas
import com.thiagotn.ondas.ui.tema.Opacidade
import com.thiagotn.ondas.ui.tema.Raio
import com.thiagotn.ondas.ui.tema.Tamanho

@Composable
private fun CampoBase(
    valor: String,
    aoMudar: (String) -> Unit,
    descricao: String,
    modifier: Modifier,
    dica: String?,
    senha: Boolean,
    acaoDoTeclado: ImeAction,
    aoConfirmar: (() -> Unit)?,
    teclado: KeyboardType = KeyboardType.Text,
    aoFocar: (Boolean) -> Unit,
) {
    val c = Ondas.cores
    BasicTextField(
        value = valor,
        onValueChange = aoMudar,
        modifier = modifier.onFocusChanged { aoFocar(it.isFocused) }.semantics { contentDescription = descricao },
        textStyle = Ondas.tipo.input.copy(color = c.text),
        singleLine = true,
        cursorBrush = SolidColor(c.accent),
        visualTransformation = if (senha) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (senha) KeyboardType.Password else teclado,
            imeAction = acaoDoTeclado,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onAny = { aoConfirmar?.invoke() }),
        decorationBox = { campo ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (valor.isEmpty() && dica != null) {
                    Texto(dica, Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.input, cor = c.neutro600, umaLinha = true)
                }
                campo()
            }
        },
    )
}

/** O campo de busca: o `/` do terminal como prefixo, a contagem de resultados à direita. Sem lupa. */
@Composable
fun SearchBox(
    valor: String,
    aoMudar: (String) -> Unit,
    dica: String,
    modifier: Modifier = Modifier,
    contagem: Int? = null,
    aoBuscar: (() -> Unit)? = null,
) {
    val c = Ondas.cores
    var foco by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(Raio.sm)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.toque)
            .background(c.surface, forma)
            .border(1.dp, if (foco) c.accent else c.neutro700, forma)
            .padding(horizontal = Espaco.e10),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto("/", Modifier.clearAndSetSemantics { }, estilo = Ondas.tipo.input, cor = c.accent)
        CampoBase(valor, aoMudar, dica, Modifier.weight(1f), dica, false, ImeAction.Search, aoBuscar) { foco = it }
        if (contagem != null) Texto("$contagem", estilo = Ondas.tipo.meta, cor = c.neutro600)
    }
}

/** A linha de prompt do login: rótulo de 9 caracteres à esquerda, sublinhada. */
@Composable
fun TextField(
    rotulo: String,
    valor: String,
    aoMudar: (String) -> Unit,
    modifier: Modifier = Modifier,
    senha: Boolean = false,
    acaoDoTeclado: ImeAction = ImeAction.Next,
    teclado: KeyboardType = KeyboardType.Text,
    dica: String? = null,
    aoConfirmar: (() -> Unit)? = null,
) {
    val c = Ondas.cores
    var foco by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Tamanho.toque)
            .linha(if (foco) c.accent else c.neutro800, embaixo = true),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.width(ch(9)).clearAndSetSemantics { }, cor = c.success, umaLinha = true)
        CampoBase(valor, aoMudar, rotulo.removeSuffix(":"), Modifier.weight(1f), dica, senha, acaoDoTeclado, aoConfirmar, teclado) { foco = it }
    }
}

/** A caixa em linha dos formulários de conta: renomear, senha, nome de playlist, colar link. */
@Composable
fun EntryField(
    valor: String,
    aoMudar: (String) -> Unit,
    dica: String,
    modifier: Modifier = Modifier,
    senha: Boolean = false,
    aoConfirmar: (() -> Unit)? = null,
) {
    val c = Ondas.cores
    var foco by remember { mutableStateOf(false) }
    Box(
        modifier
            .heightIn(min = Tamanho.toque)
            .border(1.dp, if (foco) c.accent else c.neutro800, RoundedCornerShape(Raio.sm))
            .padding(horizontal = Espaco.e8),
        contentAlignment = Alignment.CenterStart,
    ) {
        CampoBase(valor, aoMudar, dica, Modifier.fillMaxWidth(), dica, senha, ImeAction.Done, aoConfirmar) { foco = it }
    }
}

/** O erro abaixo de um campo. Sempre começa por `error:`. */
@Composable
fun FieldError(mensagem: String, modifier: Modifier = Modifier) {
    Texto(mensagem, modifier, cor = Ondas.cores.danger)
}

/** O ajuste contínuo do ThemePicker: rótulo em forma de flag, trilho desenhado e o valor. */
@Composable
fun Slider(
    rotulo: String,
    valor: Float,
    aoMudar: (Float) -> Unit,
    textoDoValor: String,
    modifier: Modifier = Modifier,
    ligado: Boolean = true,
) {
    val c = Ondas.cores
    val mudar by rememberUpdatedState(aoMudar)
    Row(
        modifier.fillMaxWidth().heightIn(min = Tamanho.toque).alpha(if (ligado) 1f else Opacidade.ajusteDesligado),
        horizontalArrangement = Arrangement.spacedBy(Espaco.e10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(rotulo, Modifier.width(ch(12)).clearAndSetSemantics { }, cor = c.label, umaLinha = true)
        Canvas(
            Modifier
                .weight(1f)
                .height(Tamanho.toque)
                .semantics {
                    contentDescription = rotulo.trimStart('-')
                    progressBarRangeInfo = ProgressBarRangeInfo(valor, 0f..1f)
                    if (ligado) setProgress { mudar(it.coerceIn(0f, 1f)); true }
                }
                .then(
                    if (!ligado) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(Unit) { detectTapGestures { mudar((it.x / size.width).coerceIn(0f, 1f)) } }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { toque, _ ->
                                    toque.consume()
                                    mudar((toque.position.x / size.width).coerceIn(0f, 1f))
                                }
                            }
                    },
                ),
        ) {
            val meio = size.height / 2
            val x = size.width * valor.coerceIn(0f, 1f)
            val trilho = 2.dp.toPx()
            drawRect(c.neutro800, Offset(0f, meio - trilho / 2), Size(size.width, trilho))
            drawRect(c.accent, Offset(0f, meio - trilho / 2), Size(x, trilho))
            drawRoundRect(c.accent, Offset(x - 5.dp.toPx(), meio - 10.dp.toPx()), Size(10.dp.toPx(), 20.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        Texto(textoDoValor, Modifier.width(ch(4)).clearAndSetSemantics { }, estilo = Ondas.tipo.body.copy(textAlign = TextAlign.End), umaLinha = true)
    }
}
