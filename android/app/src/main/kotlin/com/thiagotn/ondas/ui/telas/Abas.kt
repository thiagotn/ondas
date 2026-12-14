package com.thiagotn.ondas.ui.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.thiagotn.ondas.R
import com.thiagotn.ondas.app.EstadoDoCatalogo
import com.thiagotn.ondas.dominio.Faixa
import com.thiagotn.ondas.dominio.GENERO_TODOS
import com.thiagotn.ondas.dominio.Usuario
import com.thiagotn.ondas.dominio.ehPremium
import com.thiagotn.ondas.dominio.estaTrancada
import com.thiagotn.ondas.dominio.faixasDaBusca
import com.thiagotn.ondas.dominio.faixasDaHome
import com.thiagotn.ondas.dominio.fmtTempo
import com.thiagotn.ondas.dominio.mostraCatalogoPublico
import com.thiagotn.ondas.dominio.opcoesDeGenero
import com.thiagotn.ondas.dominio.podeEnviar
import com.thiagotn.ondas.dominio.termoDigitado
import com.thiagotn.ondas.offline.EstadoOffline
import com.thiagotn.ondas.ui.componentes.DownloadDaLinha
import com.thiagotn.ondas.ui.componentes.EmptyLine
import com.thiagotn.ondas.ui.componentes.FieldError
import com.thiagotn.ondas.ui.componentes.GenreChips
import com.thiagotn.ondas.ui.componentes.GuestNotice
import com.thiagotn.ondas.ui.componentes.SearchBox
import com.thiagotn.ondas.ui.componentes.TabScaffold
import com.thiagotn.ondas.ui.componentes.TrackList
import com.thiagotn.ondas.ui.componentes.TrackRow
import com.thiagotn.ondas.ui.tema.Espaco

@Composable
internal fun Aba(conteudo: @Composable () -> Unit) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = Espaco.e16, end = Espaco.e16, top = Espaco.e16, bottom = Espaco.e24),
        verticalArrangement = Arrangement.spacedBy(Espaco.e14),
    ) { conteudo() }
}

@Composable
internal fun quem(usuario: Usuario?) = usuario?.nome ?: stringResource(R.string.who_visitante)

internal fun avisoDeVisitante(usuario: Usuario?, aoEntrar: () -> Unit): (@Composable () -> Unit)? =
    if (usuario != null) {
        null
    } else {
        { GuestNotice(stringResource(R.string.ui_aviso), stringResource(R.string.visitante_aviso), stringResource(R.string.ui_entrar), aoEntrar) }
    }

/** O que toda lista de faixas sabe e pode fazer: quem olha, o que toca, o que está curtido e marcado. */
data class Lista(
    val usuario: Usuario?,
    val tocandoId: String? = null,
    val curtidas: Set<String> = emptySet(),
    val marcadas: Set<String> = emptySet(),
    val offline: EstadoOffline = EstadoOffline(),
    val aoTocar: (Faixa) -> Unit = {},
    val aoCurtir: (Faixa) -> Unit = {},
    val aoMarcar: (Faixa) -> Unit = {},
    val aoBaixar: (Faixa) -> Unit = {},
    val aoEntrar: () -> Unit = {},
)

/**
 * As linhas de uma lista. A posição que decide o [pro] é a da faixa no CATÁLOGO, não na lista
 * filtrada: filtrar por gênero não muda o que é [pro]. Segurar marca; com alguma marcada, tocar
 * marca também. Faixa que não está no catálogo (um retrato do histórico) aparece, mas não responde.
 */
@Composable
internal fun Faixas(faixas: List<Faixa>, todas: List<Faixa>, lista: Lista) {
    val rotulos = rotulosDaLinha()
    val posicao = todas.withIndex().associate { (i, f) -> f.id to i }
    val marcando = lista.marcadas.isNotEmpty()
    TrackList {
        faixas.forEachIndexed { i, f ->
            val noCatalogo = posicao[f.id]
            TrackRow(
                numero = i + 1, titulo = f.titulo, artista = f.artista, genero = f.genero, duracao = fmtTempo(f.duracao.toDouble()),
                rotulos = rotulos, aoTocar = { if (marcando) lista.aoMarcar(f) else lista.aoTocar(f) },
                capa = capa(f.capaMini ?: f.capa), atual = f.id == lista.tocandoId,
                selecionada = f.id in lista.marcadas, curtida = f.id in lista.curtidas,
                pro = noCatalogo != null && ehPremium(f, noCatalogo),
                foraDeAlcance = noCatalogo != null && estaTrancada(f, noCatalogo, lista.usuario),
                indisponivel = noCatalogo == null,
                download = when {
                    f.id in lista.offline.baixadas -> DownloadDaLinha.Baixada
                    f.id in lista.offline.baixando -> DownloadDaLinha.Baixando((lista.offline.baixando.getValue(f.id) * 100).toInt())
                    else -> DownloadDaLinha.Disponivel
                },
                aoBaixar = { lista.aoBaixar(f) },
                // Marcar serve às playlists, que são da conta.
                aoSegurar = if (lista.usuario != null) ({ lista.aoMarcar(f) }) else null,
                aoCurtir = { lista.aoCurtir(f) },
            )
        }
    }
}

@Composable
private fun nomeDoGenero(genero: String) = if (genero == GENERO_TODOS) stringResource(R.string.genero_tudo) else genero

/** `~/em-alta`: o catálogo, com o acervo na frente, filtrado por gênero. */
@Composable
fun AbaEmAlta(estado: EstadoDoCatalogo, lista: Lista, genero: String, aoMudarGenero: (String) -> Unit) {
    val usuario = lista.usuario
    val catalogo = estado.catalogo
    val todas = catalogo?.faixas.orEmpty()
    val faixas = faixasDaHome(todas, genero)
    val flag = stringResource(R.string.genero_flag)
    val fonte = if (catalogo != null) textoDaFonte(catalogo.fonte) else stringResource(R.string.prompt_fonteDesconhecida)
    var comentario = "# " + plural(R.string.prompt_faixas__one, R.string.prompt_faixas__other, faixas.size) + " · " + stringResource(R.string.prompt_fonte, fonte)
    if (catalogo != null && catalogo.acervo > 0 && catalogo.acervo < todas.size) comentario += " " + stringResource(R.string.prompt_maisAcervo, catalogo.acervo.toString())
    if (estado.atualizando) comentario += " · " + stringResource(R.string.prompt_atualizando)
    Aba {
        TabScaffold(
            quem(usuario), stringResource(R.string.cwd_home), comentario,
            comando = stringResource(R.string.cmd_trending, flag, nomeDoGenero(genero)),
            aviso = avisoDeVisitante(usuario, lista.aoEntrar),
        )
        val opcoes = opcoesDeGenero(todas)
        if (opcoes.size > 1) {
            GenreChips("--$flag=", opcoes.map { nomeDoGenero(it) }, opcoes.indexOf(genero).coerceAtLeast(0), { aoMudarGenero(opcoes[it]) })
        }
        when {
            estado.carregando -> EmptyLine(stringResource(R.string.lista_carregando))
            estado.erro != null && catalogo == null -> FieldError(stringResource(R.string.ui_erro) + " " + LocalContext.current.textoDoErro(estado.erro))
            faixas.isNotEmpty() -> Faixas(faixas, todas, lista)
            // Catálogo público desligado e nada no acervo: a saída é enviar, ou religar o catálogo.
            !mostraCatalogoPublico(usuario) && todas.isEmpty() -> EmptyLine(
                if (podeEnviar(usuario)) {
                    stringResource(R.string.vazio_acervoNaHome, stringResource(R.string.cwd_library))
                } else {
                    stringResource(R.string.vazio_acervoNaHomeSemEnvio, stringResource(R.string.conta_conta))
                },
            )
            else -> EmptyLine(stringResource(R.string.vazio_nenhumaFaixa))
        }
    }
}

/** `~/buscar`: filtra o catálogo carregado por título, artista ou gênero. */
@Composable
fun AbaBuscar(estado: EstadoDoCatalogo, lista: Lista, termo: String, aoMudarTermo: (String) -> Unit) {
    val usuario = lista.usuario
    val todas = estado.catalogo?.faixas.orEmpty()
    val faixas = faixasDaBusca(todas, termo)
    val q = termoDigitado(termo)
    val comentario = "# " + if (q.isEmpty()) stringResource(R.string.prompt_sugestoes) else plural(R.string.prompt_resultados__one, R.string.prompt_resultados__other, faixas.size)
    Aba {
        TabScaffold(
            quem(usuario), stringResource(R.string.cwd_search), comentario,
            comando = stringResource(R.string.cmd_search) + if (q.isEmpty()) "" else " \"$q\"",
            aviso = avisoDeVisitante(usuario, lista.aoEntrar),
        )
        SearchBox(termo, aoMudarTermo, stringResource(R.string.busca_placeholder), contagem = if (q.isEmpty()) null else faixas.size)
        when {
            estado.carregando -> EmptyLine(stringResource(R.string.lista_carregando))
            faixas.isNotEmpty() -> Faixas(faixas, todas, lista)
            q.isNotEmpty() -> EmptyLine(stringResource(R.string.vazio_busca, q))
            else -> EmptyLine(stringResource(R.string.vazio_nenhumaFaixa))
        }
    }
}
