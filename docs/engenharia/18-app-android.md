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

## O player

Três peças, e a divisão entre elas é o que deixa a regra testável sem Android:

- **`PlayerController`** é a regência: o porte do que `packages/web/src/app/controller.ts` faz com
  fila, fim de faixa, falhas e retomada. Não conhece Android; fala com um `Motor` e publica um
  `EstadoDoPlayer`. As regras puras por baixo (`dominio/Fila.kt`, `Marcador.kt`, `Onda.kt`) são
  portes de `queue.ts`, `retomada.ts`, `historico/marcador.ts` e `waveform.ts`, e passam nos mesmos
  `casos.json` gerados do core.
- **`ExoMotor`** é o `Motor` de verdade: um ExoPlayer que busca o áudio pelo cliente HTTP do app, de
  modo que o cookie da sessão acompanha `/api/acervo/{id}/audio` e o 302 para o arquivo é seguido.
  Faixa sem `stream` (catálogo demo) cai no playback simulado, como na PWA.
- **`PlaybackService`** é a sessão de mídia do sistema: notificação, tela de bloqueio, fone e
  Bluetooth. O player é do app e sobrevive ao serviço; o serviço sobe na primeira vez que o som vai
  sair.

O que não é óbvio:

- **O ExoPlayer toca uma faixa por vez.** A fila do ondas tem regras que a playlist dele não tem:
  anda pelas linhas que estão na tela, pula o que é [pro] para o visitante, sorteia a cada passo no
  aleatório. Quem decide a próxima é a regência, no fim de cada faixa. O preço é não haver emenda
  sem pausa entre faixas.
- **"Próxima" e "anterior" da notificação são emprestadas.** Com uma faixa só, o ExoPlayer diria
  que não há para onde ir. A sessão recebe um `ForwardingPlayer` que anuncia os dois comandos e os
  entrega à regência; o play de fora também passa por ela, porque pode ser o play de uma faixa
  armada.
- **Falha não é pulo infinito.** Um erro pula a faixa; três seguidos sem som e o player para,
  guarda o que queria tocar e retoma sozinho quando a rede volta ou o app volta para a frente, por
  até cinco minutos. Depois disso a pendência vence: ninguém quer a música de manhã explodindo à
  noite.
- **O `Maestro` vive com o processo, não com a tela.** É ele que mantém o histórico observando o
  player e a rede avisando da volta com a Activity fechada. O marcador de posição é guardado no
  aparelho primeiro e sobe depois (`PUT /api/playback`); a faixa conta como ouvida aos trinta
  segundos (`POST /api/history`). Na abertura, o marcador mais novo entre o aparelho e o servidor
  deixa a faixa armada, parada no ponto.

## A biblioteca

Curtidas, playlists e histórico são da conta, e a regra de cada um é um porte testado contra o core
(`dominio/Biblioteca.kt`: os recortes, a fila de curtidas, a ordem da playlist, o histórico com o que
ainda não subiu). `BibliotecaRepo` é o porte de `app/likes.ts` e `app/playlists.ts`.

- **Curtir funciona sem rede; playlist, não.** A curtida muda na tela na hora, a intenção entra numa
  fila guardada no aparelho e sobe quando der: vários toques seguidos viram um pedido só, e o que a
  pessoa fez enquanto o pedido estava no ar continua valendo por cima da resposta. Escrita de
  playlist vai direto ao servidor; sem rede, a tela diz que não deu e nada muda. A exceção é a ordem,
  que vale na tela na hora e volta atrás se o servidor recusar.
- **Playlist guarda ids, não faixas.** Faixa pública que saiu do em-alta some da playlist aberta, e o
  comentário da tela conta quantas ficaram de fora, para o vazio não parecer perda. O histórico é o
  contrário: guarda o retrato, e a faixa que saiu aparece apagada, sem toque.
- **Segurar uma linha marca; a barra diz o que fazer com as marcadas.** Com alguma marcada, tocar
  marca também. As marcas atravessam as abas: marca-se em `~/em-alta` e guarda-se numa playlist.
  Dentro de uma playlist a barra troca de papel: tira da playlist e, com uma só marcada, sobe e desce
  a faixa.
- **A fila do player continua sendo o que está na tela**: o recorte aberto, ou a playlist na ordem dela.

## O offline

- **O índice é a pasta.** Cada faixa baixada é um arquivo em `filesDir/offline`, com o id escapado no
  nome. O que está no aparelho é o que a pasta lista na abertura; não há tabela ao lado para
  divergir dela. O download grava num arquivo provisório e só troca o nome no fim, então o que tem
  nome de faixa está sempre inteiro, e a sobra de um download interrompido sai na abertura seguinte.
- **O download usa o cliente HTTP do app**, pela mesma razão do player: o cookie acompanha o áudio do
  acervo e o 302 para o arquivo é seguido. Tem os dois vigias da PWA (15 s até a resposta começar,
  20 s entre pedaços), sem os quais uma conexão que morre calada deixaria a linha em `baixando` para
  sempre.
- **Baixada toca do arquivo.** A regência pergunta pelo arquivo antes de carregar a faixa e entrega o
  endereço dele ao motor; a tela continua mostrando a faixa de verdade, com o buffer cheio.
- **O smart buffer é o mesmo download, calado.** Cada faixa que começa a tocar deixa guardada a
  próxima desbloqueada da fila (o `prefetchTarget` do core, portado e testado contra ele). Não avisa
  quando falha, porque ninguém pediu; só com conta, e desliga em `ondas whoami`.
- **A linha de status só aparece sem rede**, que é quando importa saber o que ainda toca.
- **Sair da conta não apaga os downloads**, como na PWA: são do aparelho.

## O acervo e o envio

- **Enviar arquivo** (`dados/Envios.kt`, porte de `acervo/upload.ts` e de `app/uploads.ts`): em
  `--acervo`, `[+ arquivo]` abre o seletor de documentos do sistema (`audio/*`, vários de uma vez).
  Cada arquivo pede a vaga à API, sobe os bytes direto para o armazenamento (por um cliente HTTP que
  herda o do app; o pote de cookies só responde ao host da API, então a sessão não viaja), finaliza
  e é acompanhado de 2 em 2 s até a faixa existir. Sobem um de cada vez; o prazo de acompanhamento é
  o do core. Uma recusa `envio_nao_permitido` para a fila e relê a sessão.
- **Faixa por link**: `[+ link]` abre uma folha para colar; e o app aparece no "Compartilhar" do
  Android para `text/plain`. O texto recebido passa por `acharLink` (porte de `link.ts`, com os
  vetores do core): se há link de faixa, a pessoa é levada a `--acervo` e um aviso pede confirmação
  antes de `POST /api/acervo/ingest`; se não há, um recado diz isso. Visitante e conta sem envio
  recebem o motivo em vez do aviso.
- **Apagar do acervo**: quando todas as marcadas são faixas que a própria conta enviou, a barra de
  seleção ganha `[apagar do acervo]`, com pergunta antes. A faixa apagada para de tocar, perde a
  cópia offline e a biblioteca é relida.
- **Compartilhar faixa**: o player cheio ganhou curtir, baixar e compartilhar. Compartilhar abre a
  folha do sistema com o endereço `/t/…` da PWA (`caminhoDaFaixa`, porte de `share.ts`).
- **O painel só existe para quem pode enviar.** Os outros veem o texto de sempre.
- **Nada disso foi exercitado contra um armazenamento de verdade.** A API local não tem R2: o
  caminho inteiro está coberto por testes com servidor falso (`EnviosTest`), e no emulador só se
  viu a recusa "acervo não configurado" chegar à linha da fila.

## Conta, aparência e o resto

- **A conta administra a si mesma** (`ondas whoami`): renomear, trocar a senha, apagar a conta
  (pede a senha de novo), ligar e desligar o catálogo público, e a linha do acervo com o que a
  conta ocupa contra a cota do plano. Cada uma das três primeiras abre a sua folha; a recusa do
  servidor aparece junto ao campo, no idioma do app. O uso é pedido só quando a folha abre.
- **A aparência segue a conta** (`dados/Aparencia.kt`, porte de `app/prefs.ts`): tema, idioma,
  opacidade, desfoque e modo do fundo. `decidirPrefs` e `lePrefs` são portes testados contra
  vetores do core. O aparelho guarda só o que foi escolhido nele e uma fila do que ainda não subiu;
  a subida espera 800 ms depois do gesto, e a fila sobe de novo quando a rede volta. Visitante muda
  só o aparelho. A fila de quem saiu é descartada, para não subir na próxima conta.
- **Fundo** (`ondas +list-themes`): `--opacity`, `--blur` e `--wallpaper` no pé do seletor de
  temas. A capa é a da faixa que toca; a imagem escolhida no seletor de fotos do sistema é reduzida
  (lado maior de até 1280 px) e fica só no aparelho.
- **Idioma por app**: escolhido em `ondas --about` → `[idioma]`, guardado num arquivo de leitura
  imediata e aplicado em `attachBaseContext`; a Activity nasce de novo ao trocar. Sem escolha, vale
  o do sistema.
- **Sobre e gestos**: a marca na barra de cima abre `ondas --about` (versão do app, reportar bug,
  gestos, idioma; em debug, a vitrine).
- **Depois de uma queda**, a abertura seguinte mostra o `Desastre` com o resumo do erro e segue
  quando a pessoa toca em continuar.
- **Escala de fonte** limitada a 130% na Activity, como pede o design system.

## Versão, CI e APK

- **O app é a terceira linha do `pnpm release`**: a nota é `android/release/notas.json`, e dela saem
  `versionName` e `versionCode` em `android/gradle.properties` e o `android/CHANGELOG.md`
  ([doc 14](14-versionamento-e-releases.md)). A mesma nota vai dentro do APK e é a folha
  `ondas --about` → `[notas da versão]`, no idioma do app.
- **Workflow `Android`** (`.github/workflows/android.yml`): roda quando muda `android/`, o core ou
  um dos dois scripts. Confere a sincronia com o core e a nota, roda lint, testes e as telas
  gravadas, monta o APK de release e o guarda como artefato. `android/**` saiu do gatilho do
  workflow das imagens, que não tem o que reconstruir por um commit do app.
- **Assinatura**: o `build.gradle.kts` lê a chave de quatro variáveis de ambiente
  (`ONDAS_KEYSTORE`, `ONDAS_KEYSTORE_PASSWORD`, `ONDAS_KEY_ALIAS`, `ONDAS_KEY_PASSWORD`); sem elas o
  release sai sem assinatura. `scripts/android-keystore.sh` cria o keystore fora do repo e grava os
  segredos no GitHub; as senhas são digitadas na hora, por quem o roda.
- **O release usa R8** (código e recursos reduzidos); o APK tem cerca de 3 MB. Foi montado com uma
  chave descartável e aberto no emulador contra produção, como visitante: listou o catálogo e tocou
  uma faixa pública do acervo.
- **A primeira execução do workflow passou** (no pull request, em 14/12/2026): as telas gravadas
  nesta máquina desenham igual no executor do GitHub. Em pull request o APK sai sem assinatura; a
  assinatura com os segredos só roda no push para a `main` ou em execução manual.

## Tela curta

O player cheio tem dois arranjos, escolhidos pela altura que sobra dentro do quadro (não pelo modelo
do aparelho): o inteiro, com a capa em cima do título, e o **compacto**, abaixo de 500dp (vezes a
escala da fonte). No compacto a capa vai para o lado do título, a onda perde o eco, o painel de
buffer some (a onda já mostra o buffer) e a fonte vira uma linha ao lado das ações; se nem assim
couber, o conteúdo rola. Quem preenche o player lê `LocalPlayerCompacto`.

O caso que motivou: um aparelho de 2,8" (480×640 a 210dpi, 366×415dp úteis), onde a capa era
desenhada por cima do título e da onda. As telas `*.curta.*` são gravadas nesse tamanho.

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
- **O player ainda não busca uma faixa pública que saiu do em-alta.** Se o marcador aponta para uma
  faixa do Audius que não está mais na lista, a PWA a busca pelo id; o app, por ora, abre sem retomada.
- **Curtir, baixar e compartilhar não estão na notificação.** Estão nas linhas da lista e no
  player cheio. Aleatório e repetir, que na PWA são teclas, viraram botões no player cheio.
- **A opacidade não desce de 0,60 no telefone.** A PWA vai até 0,30; aqui o texto fica sobre a
  imagem sem os painéis translúcidos do navegador, e o design system pede o piso. Uma conta com
  menos que isso é mostrada no piso, sem que o valor dela seja reescrito.
- **Sem o degradê de reserva do fundo.** Sem capa à mão (catálogo demo), não há fundo.
- **Antes do Android 12 o desfoque é aproximado**: não há desfoque de camada, então a imagem é
  carregada pequena e esticada. Não foi visto num aparelho antigo.
- **O idioma não aparece nos ajustes do sistema** ("idioma por app" do Android 13+): a escolha é só
  dentro do app. A notificação de mídia continua no idioma do sistema.
- **Apagar a conta não apaga os downloads**, como sair: são do aparelho.
- **Sem App Links para `/t/…`.** Abrir um link do ondas direto no app exige publicar
  `/.well-known/assetlinks.json` em produção com a impressão digital da chave de assinatura (o
  script da chave a mostra); é mudança em `packages/web` e no nginx, que a suíte não cobre.
- **Sem ajuste de compartilhamento por faixa** (`PATCH /api/acervo/{id}/compartilhamento`): continua
  só na PWA.
- **O envio não sobrevive ao fim do processo.** Roda numa corrotina do app, sem WorkManager nem
  notificação de progresso: fechar o app no meio interrompe o arquivo que subia.
- **Dentro de uma playlist, a barra das marcadas não oferece `[+ playlist]`.** Com as setas de mover
  não cabe na largura do telefone; para copiar faixas de uma playlist para outra, marque-as fora dela.
- **O download não usa WorkManager, o índice não está no Room e não há notificação de progresso.**
  O download roda numa corrotina do processo: com a música tocando o serviço de mídia mantém o
  processo vivo, que é o caso do smart buffer. Um download pedido à mão com o app fechado e sem
  música pode ser interrompido pelo sistema; a sobra é limpa e o toque seguinte recomeça. O
  WorkManager entra se isso incomodar no uso.

## O que foi descartado

| Alternativa | Por que não |
|---|---|
| Expo reaproveitando o `core` | Era o plano. O player em segundo plano e os downloads ficariam atrás de uma ponte; o `core` reaproveitado seria a parte menor da lógica |
| Kotlin Multiplatform compartilhando o domínio | Trocaria o `core` em TypeScript por um em Kotlin, e a PWA, que é o produto que existe, é que teria de ser reescrita |
| Rodar o `core` num motor JavaScript dentro do app | Reaproveita as funções puras e paga um runtime inteiro por elas; a fronteira entre os dois vira o lugar dos bugs |
| Empacotar a PWA (TWA) | Não resolve nada do que motivou o app: é o mesmo navegador |
| `<plurals>` do Android | Diverge do core no zero em português |
