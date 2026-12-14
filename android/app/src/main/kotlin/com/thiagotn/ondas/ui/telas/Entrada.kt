package com.thiagotn.ondas.ui.telas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.EstadoDoCadastro
import com.thiagotn.ondas.app.EstadoDoLogin
import com.thiagotn.ondas.dominio.SENHA_MINIMA
import com.thiagotn.ondas.ui.componentes.Button
import com.thiagotn.ondas.ui.componentes.FieldError
import com.thiagotn.ondas.ui.componentes.Lockup
import com.thiagotn.ondas.ui.componentes.TextField
import com.thiagotn.ondas.ui.componentes.Texto
import com.thiagotn.ondas.ui.componentes.VarianteDoBotao
import com.thiagotn.ondas.ui.tema.Espaco
import com.thiagotn.ondas.ui.tema.Ondas

@Composable
private fun Porta(conteudo: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Ondas.cores.bg).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Lockup(stringResource(R.string.splash_tagline))
        conteudo()
    }
}

@Composable
private fun Erro(erro: Throwable?) {
    if (erro == null) return
    FieldError(stringResource(R.string.ui_erro) + " " + LocalContext.current.textoDoErro(erro))
}

/** A porta do app: entrar, seguir como visitante ou pedir uma conta. */
@Composable
fun TelaDeLogin(
    estado: EstadoDoLogin,
    aoMudarEmail: (String) -> Unit,
    aoMudarSenha: (String) -> Unit,
    aoEntrar: () -> Unit,
    aoSeguirComoVisitante: () -> Unit,
    aoPedirConta: () -> Unit,
) {
    val pode = !estado.ocupado && estado.email.isNotBlank() && estado.senha.isNotEmpty()
    Porta {
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            TextField("login:", estado.email, aoMudarEmail, teclado = KeyboardType.Email)
            TextField("password:", estado.senha, aoMudarSenha, senha = true, acaoDoTeclado = ImeAction.Go, aoConfirmar = { if (pode) aoEntrar() })
        }
        Erro(estado.erro)
        Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
            Button(stringResource(R.string.login_entrarCompleto), aoEntrar, habilitado = pode, bloco = true)
            Button(stringResource(R.string.login_visitante), aoSeguirComoVisitante, variante = VarianteDoBotao.Secundario, bloco = true)
            Button(stringResource(R.string.login_pedirConta), aoPedirConta, variante = VarianteDoBotao.Secundario, bloco = true)
        }
    }
}

/** O pedido de conta. Em análise (202), o formulário dá lugar ao recado; aprovada (201), o app já entra. */
@Composable
fun TelaDeCadastro(
    estado: EstadoDoCadastro,
    aoMudar: ((EstadoDoCadastro) -> EstadoDoCadastro) -> Unit,
    aoEnviar: () -> Unit,
    aoVoltar: () -> Unit,
) {
    BackHandler(onBack = aoVoltar)
    Porta {
        if (estado.recebido) {
            Texto(stringResource(R.string.cadastro_recebido), cor = Ondas.cores.success)
        } else {
            Texto(stringResource(R.string.cadastro_intro), cor = Ondas.cores.neutro400)
            Column(verticalArrangement = Arrangement.spacedBy(Espaco.e6)) {
                TextField("name:", estado.nome, { v -> aoMudar { it.copy(nome = v) } }, dica = stringResource(R.string.cadastro_nomePlaceholder))
                TextField("login:", estado.email, { v -> aoMudar { it.copy(email = v) } }, teclado = KeyboardType.Email)
                TextField(
                    "password:", estado.senha, { v -> aoMudar { it.copy(senha = v) } }, senha = true,
                    dica = stringResource(R.string.cadastro_senhaPlaceholder, SENHA_MINIMA.toString()),
                )
                TextField(
                    "note:", estado.mensagem, { v -> aoMudar { it.copy(mensagem = v) } }, acaoDoTeclado = ImeAction.Done,
                    dica = stringResource(R.string.cadastro_mensagemPlaceholder),
                )
            }
            Erro(estado.erro)
            Button(stringResource(R.string.cadastro_enviar), aoEnviar, habilitado = estado.podeEnviar, bloco = true)
        }
        Button(stringResource(R.string.cadastro_voltar), aoVoltar, variante = VarianteDoBotao.Secundario, bloco = true)
    }
}
