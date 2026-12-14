---
title: "O app Android: iguais sem compartilhar uma linha"
date: 2026-12-14
description: "Os docs prometiam um app Expo reaproveitando o core. O app saiu em Kotlin + Compose, e o core ficou de fora. O que impede dois códigos em linguagens diferentes de divergir não é disciplina: é um script que gera, do core, o que o app herda, e testes que quebram quando a cópia envelhece."
slug: "ondas-app-android"
draft: true
tags:
  - android
  - kotlin
  - design-system
---

O [doc 02](02-decisoes-de-stack.md) escolheu React em vez de Svelte por um motivo só: a fase 2 seria
React Native, e a lógica de domínio seria escrita uma vez. O app Android começou em dezembro de 2026
e é Kotlin com Jetpack Compose. A aposta foi perdida, e este documento é a conta.

## Por que Kotlin

O que o ondas precisa do Android é o que o navegador não dá: tocar com a tela apagada sem depender
da boa vontade do sistema, notificação e tela de bloqueio com os controles, fones e Bluetooth,
download em segundo plano que sobrevive ao app fechado. Em Kotlin isso é Media3 e WorkManager, as
bibliotecas que a plataforma mantém para exatamente isso. Em Expo é uma camada de terceiros sobre as
mesmas bibliotecas, mais uma ponte.

A interface também pesou. O design system do app
([ondas Android](https://claude.ai/artifact/FpNPFi38LwXGeaFyKX2pHr)) não usa componente pronto:
não há ripple, Switch nem Snackbar, tudo é desenhado. Compose Foundation sem Material é o caminho
curto para isso.

O custo é o que o doc 02 queria evitar: fila, permissões, tema e cache escritos duas vezes. E é
maior do que o `core`, porque a orquestração do player, o smart buffer e o download moram em
`packages/web/src/app/controller.ts`, que nenhum app nativo reaproveitaria de qualquer jeito.

## O que se compartilha no lugar do código

Quatro coisas, e nenhuma delas é um arquivo `.ts` importado:

| O quê | Como chega ao app | O que quebra se divergir |
|---|---|---|
| Contrato HTTP | O app fala com a mesma API, com o mesmo cookie `ondas_session`. O backend não muda | o servidor recusa campo a mais (`DisallowUnknownFields`) |
| Temas | `pnpm android:sync` escreve `temas.json` com os 9 temas resolvidos pelo `themeResolvedColors()` do core | `TemasTest` compara, hex por hex, com o que o Kotlin calcula |
| Textos | o mesmo script gera `strings_core.xml` nos três idiomas a partir de `packages/core/src/i18n/` | `pnpm android:sync --check` falha se o gerado envelheceu |
| Comportamento | vetores de teste gerados das funções puras do core, um conjunto por função portada | o porte em Kotlin não passa nos casos |

A regra é a mesma do alfabeto dos picos de onda, que já existia entre o Go e o TypeScript
([doc 02](02-decisoes-de-stack.md)): quando dois idiomas precisam concordar, um teste lê o que o
outro produziu. `Temas.kt` e `Oklab.kt` são cópias escritas à mão, e são cópias vigiadas.

### Dois desvios deliberados nos textos

**Plurais.** O core escreve `{one, other}` e trata zero como plural em português ("0 faixas"). O
`<plurals>` do Android segue o CLDR, que diria "0 faixa". Cada frase com plural vira então duas
strings, `chave__one` e `chave__other`, e o app escolhe a forma pela regra do core.

**Teclas.** A PWA ensina atalhos no texto ("Enter para entrar", "Esc fecha"). Num telefone isso é
ruído. As frases que citam teclado são trocadas em `android/i18n-android.json`, sempre nos três
idiomas; o script lista as que ainda não têm versão própria.

## O que há em `android/`

Fica na raiz, fora do workspace pnpm: o Gradle não sabe do pnpm e vice-versa. Módulo único `:app`,
`minSdk 26`, só retrato. As versões estão em `gradle/libs.versions.toml`, e só entra lá o que o
código já usa.

```bash
pnpm android:sync                      # regenera temas e textos a partir do core
cd android
./gradlew testDebugUnitTest lintDebug  # inclui a comparação com o core
./gradlew assembleDebug                # app/build/outputs/apk/debug/app-debug.apk
```

O build de debug fala com `http://10.0.2.2:8080`, que é a máquina que hospeda o emulador, e só ele
aceita tráfego sem TLS. O de release fala com `https://music.thiagotn.com`.

## O design system em Compose

Os componentes do artefato estão em `ui/componentes/`, com os mesmos nomes (`TrackRow`, `MiniPlayer`,
`BottomSheet`), agrupados por arquivo como no artefato: ações, entrada, listas, navegação, player,
feedback, sheets, marca. Nenhum importa Material. O toque é um modificador próprio (`toque`), que
troca o fundo no estado pressionado em vez de desenhar ripple.

Três regras do design system viraram código, não disciplina:

- **Texto vem de fora.** Componente nenhum tem frase escrita: rótulos e descrições acessíveis são
  parâmetros, e quem monta a tela busca nos recursos gerados do core. A exceção é o `Desastre`, que
  também é o único com cor escrita à mão.
- **Enfeite fica fora do leitor de tela.** Colchetes, `❯`, `»` e `#` são desenhados, e o nó
  acessível recebe o texto limpo (`[entrar]` é lido "entrar"). A linha de faixa é um nó só, com
  curtir e baixar como ações dela.
- **Movimento obedece ao sistema.** O cursor do prompt, o giro do download e a subida das sheets
  param quando as animações do aparelho estão desligadas.

A **vitrine** (`ui/vitrine/`) mostra todos os componentes com os dados dos previews do artefato, e é
a tela do app enquanto as telas de verdade não existem. A mesma lista alimenta os testes de
screenshot: um por componente, em Catppuccin Mocha e GitHub Light, com as referências em
`app/src/test/snapshots/`.

```bash
./gradlew verifyRoborazziDebug   # compara com as referências
./gradlew recordRoborazziDebug   # regrava, depois de uma mudança de desenho intencional
```

Os ícones Phosphor são gerados por `node scripts/android-icones.mjs` a partir do mesmo pacote que a
PWA usa. A `MediaNotification` não está aqui: é o molde de mídia do sistema, e chega com o player.

## Dados, sessão e catálogo

O que a entrada no app e as abas `~/em-alta` e `~/buscar` usam, em três pacotes:

- **`dominio/`** são os portes das funções puras: `Acesso.kt` (`access.ts`) e `Visao.kt` (o que as
  abas usam de `view.ts` e `format.ts`, mais o catálogo demo). `pnpm android:sync` gera `casos.json`
  com entradas e as respostas que o core dá hoje; `CasosDoCoreTest` exige as mesmas do Kotlin.
- **`dados/`** fala com a rede e com o disco. `OndasApi` (Retrofit) declara só as rotas que o app já
  chama, e as demais entram com a fase que as usa. Ler é tolerante e escrever é exato: o corpo de um
  pedido nunca leva `null` nem valor padrão, porque o servidor recusa campo a mais. `SessaoRepo` é o
  porte de `auth/http.ts`: na abertura o servidor decide quando responde (401 esquece a sessão), e
  sem rede vale o espelho do usuário guardado no aparelho. `CatalogoRepo` é o porte de
  `loadCatalog`: acervo e catálogo público em paralelo, e o público segue ao vivo → cache de até
  24h → demo.
- **`app/`** tem o módulo do Hilt e os view models.

Três escolhas que não são óbvias:

- **O cookie da sessão só viaja para a API do ondas.** O `PoteDeCookies` guarda apenas o que o host
  da API manda e o `AudiusClient` usa um cliente HTTP sem pote. As capas do acervo passam pela API e
  pedem o cookie, então o Coil usa o cliente do app.
- **O erro chega traduzido pelo código.** A API responde `{error, code, params}`; o app procura a
  string `erro_<code>` gerada do core (o `tErro` da PWA). Sem código conhecido, mostra a mensagem do
  servidor. `res/raw/keep.xml` impede o encolhimento de recursos de apagar essas strings, que só
  são achadas por nome.
- **A resposta do Audius é lida faixa a faixa.** O campo `artwork` traz, além dos tamanhos, uma lista
  de espelhos; um DTO estrito derrubava a lista inteira e o app caía no catálogo demo com a rede no
  ar. Uma faixa fora do formato é descartada sozinha, e `AudiusClientTest` guarda o formato real.

## O que ficou diferente do plano

- **`compileSdk` 37.2, `targetSdk` 36.** As bibliotecas AndroidX de dezembro de 2026 exigem compilar
  contra a 37.1 ou mais nova. Compilar contra uma API não muda o comportamento em runtime; o
  `targetSdk` é que muda, e ele fica na versão da imagem em que o app é testado.
- **Hilt e Kotlin 2.5.** O Hilt 2.61 embute um leitor de metadados que para no Kotlin 2.4. O
  processador recebe o `kotlin-metadata-jvm` novo como dependência; a linha sai quando o Hilt
  acompanhar.
- **A versão ainda é escrita à mão** em `android/gradle.properties`. O app entra no `pnpm release`
  como terceiro sistema, com nota e CHANGELOG próprios, quando houver o que distribuir.
- **O cache do catálogo é um arquivo JSON, não Room.** É uma lista só, lida e gravada inteira. O Room
  entra quando houver o que consultar: biblioteca, filas e o índice offline.
- **Sem Navigation Compose por enquanto.** Login, pedido de conta e três abas cabem em estado
  simples; a biblioteca de navegação entra se o player e os links de faixa pedirem pilha de telas.

## O que foi descartado

| Alternativa | Por que não |
|---|---|
| Expo reaproveitando o `core` | Era o plano. O player em segundo plano e os downloads ficariam atrás de uma ponte; o `core` reaproveitado seria a parte menor da lógica |
| Kotlin Multiplatform compartilhando o domínio | Trocaria o `core` em TypeScript por um em Kotlin, e a PWA, que é o produto que existe, é que teria de ser reescrita |
| Rodar o `core` num motor JavaScript dentro do app | Reaproveita as funções puras e paga um runtime inteiro por elas; a fronteira entre os dois vira o lugar dos bugs |
| Empacotar a PWA (TWA) | Não resolve nada do que motivou o app: é o mesmo navegador |
| `<plurals>` do Android | Diverge do core no zero em português |
