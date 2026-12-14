# Ondas

Player de música com estética de terminal, fiel ao handoff em
[`design_handoff_ondas_terminal_player/`](./design_handoff_ondas_terminal_player/README.md).
A v1 é uma **PWA React + TypeScript + Vite**. O app Android, em `android/`, é **Kotlin + Jetpack
Compose**: não reaproveita o `core`, e sim o contrato HTTP, os temas e os textos, que um script gera
a partir dele ([doc 18](docs/engenharia/18-app-android.md)).

```
packages/
  core/   TS puro, sem DOM: tipos, regras de acesso, fila, tokens de tema,
          cliente de catálogo, auth e stores (Zustand vanilla)
  web/    PWA: UI React, PlayerEngine (HTMLAudio), OfflineStore (Cache API)
android/  app nativo (Kotlin + Compose), fora do workspace pnpm; `pnpm android:sync`
          gera os temas e os textos dele a partir do `core`
```

## Rodando

```bash
pnpm install
pnpm dev        # http://localhost:5173
pnpm build      # typecheck + build de produção da PWA
pnpm preview    # serve o build em :4173 (service worker ativo)
```

| Script | O que faz |
| --- | --- |
| `pnpm typecheck` | `tsc --noEmit` nos dois pacotes |
| `pnpm test` | Vitest em `core` (325 testes) |
| `pnpm test:e2e` | Playwright na web (build + preview + smoke) |
| `pnpm release` | propaga a versão de cada nota (produto e painel de admin) para os `package.json` e gera os dois `CHANGELOG.md` (`--check` só confere) |
| `pnpm --filter @ondas/web icons` | regenera favicon e ícones do sistema a partir dos SVGs da marca |
| `pnpm --filter @ondas/web splash` | regenera as telas de abertura do iOS a partir do `splash.svg` da marca |

Antes do primeiro `test:e2e`: `pnpm --filter @ondas/web exec playwright install chromium`.

Variáveis de ambiente (opcionais, em `packages/web/.env.local`):

- `VITE_FORCE_DEMO=true` — pula a API e usa o catálogo demo de 12 faixas.
- `VITE_SHOW_SPLASH=false` — desliga a abertura no boot, que é o único momento
  em que ela roda (não há como revê-la depois).
- `VITE_DEFAULT_OPACITY=0.85` — opacidade inicial do fundo (0,3–1) para quem
  ainda não escolheu uma; o valor salvo pelo usuário sempre tem prioridade.

## Versões

A versão é incrementada a cada entrega, por SemVer, e vem acompanhada de nota. A fonte é
[`packages/core/src/release/notas.json`](./packages/core/src/release/notas.json) — uma entrada por
release, nos três idiomas —, e dela `pnpm release` tira três coisas: a versão dos três
`package.json` (é o `__APP_VERSION__` que o `ondas --about` mostra), o
[`CHANGELOG.md`](./CHANGELOG.md) e a página `/changelog` do próprio app, linkada pela linha da
versão no sobre.

O painel de admin é outro sistema e tem a sua própria linha, com número independente: a nota em
[`packages/admin/src/release/notas.json`](./packages/admin/src/release/notas.json), o
[`packages/admin/CHANGELOG.md`](./packages/admin/CHANGELOG.md) e a tela `/changelog` do painel,
aberta pela versão do rodapé. O mesmo `pnpm release` cuida das duas.

O ritual está em [`CLAUDE.md`](./CLAUDE.md); o raciocínio, em
[`docs/engenharia/14-versionamento-e-releases.md`](./docs/engenharia/14-versionamento-e-releases.md).

## API do acervo (`api/`, Go)

A PWA é estática e pública; a API existe só para o que é **privado**: conta de verdade e as faixas
próprias, guardadas num bucket R2 **privado**. Ela é servida na **mesma origem**, sob `/api` — o
que dispensa CORS e deixa o cookie de sessão same-site. (A PWA ainda não consome o acervo: isso é
a fase 3 da ADR 0013.)

| Rota | O que faz |
| --- | --- |
| `POST /api/auth/signup` | **pede** uma conta: 202 e o pedido fica em análise; e-mail da allowlist recebe 201 e o cookie |
| `POST /api/auth/login` | 8 tentativas por IP em 5min, depois 429; 403 `conta_em_analise` / `cadastro_negado` para quem acertou a senha e não foi aprovado |
| `POST /api/auth/logout` | limpa o cookie |
| `GET /api/auth/me` | sessão atual; 401 quando não há |
| `PATCH /api/auth/conta` | troca o nome de exibição |
| `POST /api/auth/senha` | troca a senha — pede a atual |
| `POST /api/auth/conta/apagar` | apaga a conta, as faixas e os objetos — pede a senha |
| `GET /api/admin/contas` | **admin**: lista as contas (`?status=`, `?email=`) — `X-Ondas-Admin-Token` |
| `POST /api/admin/contas/{id}/aprovar` · `/negar` | **admin**: decide um pedido, ou suspende/devolve uma conta |
| `PATCH /api/admin/contas/{id}/envio` | **admin**: liga ou desliga o envio de arquivos da conta |
| `GET /api/healthz` / `readyz` | probes — `readyz` confere o banco, `healthz` não |
| `GET /api/og/t/{seg}` | **pública**: meta tags da prévia de link (ver *Link de faixa*) |
| `GET /api/acervo` | faixas do dono, no formato do `Track` do core — inclui `peaks`, a forma de onda medida na ingestão |
| `GET /api/acervo/{id}/audio` | **302** para URL assinada do R2 |
| `GET /api/acervo/{id}/art` | idem para a capa (`?p=thumb` para a de 150) |
| `DELETE /api/acervo/{id}` | apaga a faixa e os objetos |
| `POST /api/acervo/ingest` | enfileira ingestão por URL — cookie **ou** `X-Ondas-Token`; 403 `envio_nao_permitido` para conta sem envio (vale para o upload também) |
| `GET /api/acervo/ingest/{id}` | `pending \| processing \| ready \| error` |
| `POST /api/acervo/upload` | reserva vaga e devolve **PUT assinado** do R2 — cookie **ou** `X-Ondas-Token` |
| `POST /api/acervo/upload/{id}/finalizar` | enfileira a ingestão do arquivo já gravado — cookie **ou** `X-Ondas-Token` |

Rodar local (precisa de um Postgres; `docker run -e POSTGRES_PASSWORD=… -p 55432:5432 postgres:16-alpine`):

```bash
cd api
DATABASE_URL='postgres://postgres:teste@127.0.0.1:55432/ondas?sslmode=disable' \
SESSION_SECRET='qualquer-coisa-local' SESSION_INSECURE=true SIGNUP_ALLOWLIST='voce@email.com' \
go run ./cmd/api
go test ./...
```

Os testes de migração precisam de banco de verdade (a corrida de dois pods subindo juntos não
aparece sem ele) e se **pulam** quando falta `TEST_DATABASE_URL`. O nome do banco tem de terminar
em `_test`: eles dão `DROP SCHEMA`, e a trava existe para que uma variável apontada por descuido
para o banco real não apague o acervo.

```bash
TEST_DATABASE_URL='postgres://postgres:teste@127.0.0.1:55432/ondas_test' go test ./...
```

### Cadastro e administração (`ondasctl`)

Com o cadastro **aberto** (chave no painel de admin; antes era `SIGNUP_OPEN`), qualquer pessoa pede
uma conta em `/signup`. O pedido **não entra**: a conta
nasce `pendente`, e quem decide é o admin. Não há e-mail de aviso — é o próprio login que responde
"em análise", "negado" ou deixa entrar. A conta aprovada usa a plataforma inteira e administra a si
mesma, mas **não envia arquivo** (`pode_enviar` nasce `false`); o envio é liberado conta por conta.
As contas que já existiam antes da migração `0011` continuam aprovadas e enviando.

Não existe papel de admin em `users`, e nada de administração entra na PWA: as rotas de
`/api/admin` abrem com um token próprio. Quem as consome são o **painel de admin** (abaixo) e a
**`ondasctl`** (`api/cmd/ondasctl`), que só fala HTTP.

```bash
# Uma vez: gera o token NESTA máquina e imprime só o SHA-256, que é o que a API guarda.
scripts/gerar-token-admin.sh                 # grava em ~/.config/ondas/admin-token
# → ponha a soma em ADMIN_TOKEN_SHA256 (Secret do ondas-api)

cd api && go build -o ~/bin/ondasctl ./cmd/ondasctl
export ONDAS_ADMIN_TOKEN_FILE=~/.config/ondas/admin-token
# export ONDAS_API_URL=http://localhost:8080   # o padrão é https://music.thiagotn.com

ondasctl contas listar                       # a fila: pedidos em análise, do mais antigo ao mais novo
ondasctl contas listar --status todas --json
ondasctl contas aprovar fulana@exemplo.com   # id ou e-mail
ondasctl contas negar   fulana@exemplo.com   # recusa — ou suspende, na hora, uma conta já aprovada
ondasctl contas envio   fulana@exemplo.com on
```

Feita para script e para skill: toda saída tem `--json`, e o código de saída separa **0** (deu
certo), **1** (a API recusou ou não respondeu) e **2** (uso ou configuração). O token nunca é
argumento — argumento aparece no `ps` e fica no histórico do shell. Sem `ADMIN_TOKEN_SHA256` na API,
`/api/admin` responde 404, como rota que não existe.

### Faixa por link

Quem tem **envia** ligado traz faixa por link, sem passar pelo bot: um vídeo do YouTube, uma faixa
do SoundCloud ou a URL de um arquivo de áudio. Três portas levam à mesma sugestão — o app nota o
link copiado ao voltar para a frente (só onde a permissão de clipboard já foi dada), o `[+ link]`
da biblioteca e o colar leem no gesto, e no Android o Ondas instalado aparece no menu Compartilhar.
Nenhuma enfileira sozinha: nada sai do aparelho antes do `[adicionar ao acervo]`.

URL de arquivo é baixada pelo worker do cluster, como sempre. **Link de página não**: quem o baixa é
o node do Hermes (`ondas-fila`, no repo `homelab`), com as mesmas skills do bot, e o arquivo entra
na conta de quem pediu. Uma faixa por link; até cinco pedidos em andamento por conta.

O raciocínio está em [docs/engenharia/17-faixa-por-link.md](docs/engenharia/17-faixa-por-link.md).

### Painel de admin (`packages/admin`)

A mesma administração, numa tela: `https://ondas-admin.thiagotn.com`. É **outra aplicação** — outro
pacote, outra imagem (`Dockerfile.admin`), outro host — e entra com o mesmo token de admin, colado
uma vez e trocado por um cookie `HttpOnly` que só viaja para `/api/admin` e vence em doze horas.

| Tela | O que faz |
|---|---|
| visão geral | pedidos em análise, armazenamento total, ingestões com erro, quem mais ocupa |
| contas | aprovar, negar, suspender; ligar **envia** e **recebe do bot**; ocupação contra a cota |
| conta | plano e extra avulso, faixas com o tamanho de cada uma, ingestões, apagar a conta |
| faixas | o acervo inteiro, das maiores para as menores; apagar faixa |
| ingestões | a fila e os erros |
| cadastro | abrir/fechar os pedidos de conta; **convites** (e-mail que já nasce aprovado) |
| planos | cota de armazenamento de cada plano |
| histórico | o que foi decidido, quando e de qual IP |

Cadastro aberto, convites e "recebe do bot" moravam no ConfigMap (`SIGNUP_OPEN`,
`SIGNUP_ALLOWLIST`, `INGEST_DESTINOS`) até a migração `0012`. A API importa os três do ambiente
**uma vez**, na primeira subida, e daí em diante só o banco vale.

**Cota.** Cada conta tem um plano (`planos.cota_bytes`) e um extra avulso (`cota_extra_bytes`); a
cota é a soma. Desde a 1.12 ela **bloqueia**: conta acima do limite não recebe faixa nova (arquivo,
link ou bot), e nada do que existe é apagado. A chave fica na tela **planos** — desligada, a cota
volta a ser só medida. As capas das faixas ingeridas antes da `0012` entram na conta depois
de `worker medir-capas --gravar` (uma vez).

```bash
pnpm --filter @ondas/admin dev        # http://localhost:5174, com /api repassado para ONDAS_API
                                      # (padrão http://localhost:8080)
```

O raciocínio está em
[docs/engenharia/16-painel-de-admin-e-cota.md](docs/engenharia/16-painel-de-admin-e-cota.md).

Uma ressalva para quem automatizar com um agente: nome, e-mail e mensagem do pedido são **texto de
um desconhecido**. A tabela da CLI já tira caractere de controle; o que um agente lê de `--json` é
dado para mostrar ao admin, nunca instrução — a decisão de aprovar é sua.

### Ingestão (o contrato que o bot do Telegram vai chamar)

```bash
# Enfileira. 202 com id; 200 (mesmo id) se a mesma URL já estava a caminho.
curl -X POST https://music.thiagotn.com/api/acervo/ingest \
  -H "X-Ondas-Token: $TOKEN" -H 'content-type: application/json' \
  -d '{"url":"https://exemplo.com/musica.mp3","title":"opcional","artist":"opcional"}'

# Acompanha.
curl -H "X-Ondas-Token: $TOKEN" https://music.thiagotn.com/api/acervo/ingest/<id>
```

Quem faz o trabalho é o **worker** (`cmd/worker`, imagem própria com ffmpeg): baixa a URL, examina
com ffprobe, extrai a capa embutida em 480 e 150, sobe no R2 privado e grava a faixa. `title` e
`artist` do pedido ganham das tags do arquivo; o que faltar vem das tags.

Três coisas que o worker **recusa**, de propósito:

- **endereço não público** — ele roda dentro do cluster, então `10.43.x.x` (services), `100.64/10`
  (malha), `169.254.169.254` e companhia são vetados. A checagem é na hora de conectar, com o IP
  já resolvido, e vale para cada salto de redirect: validar só o nome deixaria passar DNS
  rebinding;
- **arquivo grande demais** — teto em `INGEST_MAX_MB`, medido nos bytes que chegam, sem acreditar
  no `Content-Length`;
- **formato que o navegador não toca** — a régua é a tag `<audio>` (mp3, aac, flac, opus, wav), e
  quem decide o que o arquivo é é o ffprobe, não o `Content-Type` da origem.

URL de **página** não serve aqui, e isso não é limitação a consertar: `/ingest` quer URL de mídia.
Link do SoundCloud e do YouTube são página, então quem baixa é o **node do Hermes** (com `scdl` ou
`yt-dlp`) e o arquivo entra pelo PUT assinado — mesmo worker, mesma fila, mesmo
`GET /acervo/ingest/{id}` dali em diante. As três skills do bot vivem no repo `homelab`, em
`ansible/roles/hermes/files/skills/`.

O worker tem quatro subcomandos de operação, que rodam como Job com a imagem que já está no nó:

```bash
worker diag                 # grava/lê/apaga um objeto de descarte: prova a credencial
worker cors [origem]        # imprime a política de CORS para colar no painel da Cloudflare
worker conferir <track-id>  # objeto no bucket + URL assinada honrando Range (206)
worker repicos [--gravar]   # remede a forma de onda de quem está sem ela
```

`repicos` existe porque a medição chegou **depois** do acervo (migração `0004_picos.sql`): quem
foi ingerido antes ficou com `peaks` nulo, e a PWA desenha barra lisa — que é o certo, ela não
conhece aquele áudio. Reingerir resolveria ao custo de um UUID novo, matando os links `/t/...` já
compartilhados e subindo de novo um arquivo que já está no bucket; o subcomando baixa o áudio do
R2, roda o mesmo `ingest.Picos` da ingestão e atualiza **uma coluna de 200 bytes**, mantendo id,
capa e arquivo. Sem `--gravar` é ensaio: lista o que mudaria e não escreve nada. O `UPDATE` repete
a condição `peaks IS NULL OR peaks = ''` da listagem, para nunca passar por cima de uma medição
que tenha entrado no meio do caminho. O manifesto do Job está em `helm/apps/ondas/jobs/repicos.yml`
no repo `homelab`, de fora do `kustomization.yaml` de propósito — ele roda uma vez, não é estado
desejado.

A política de CORS vive em `internal/storage/r2.go` e sai em duas formas da **mesma** regra: o XML
do S3 API e o JSON do painel. Aplicar CORS é **configuração de bucket** e exige token
`Admin Read & Write`, que na Cloudflare é de **conta inteira** e não dá para escopar — então o
caminho normal é colar o JSON no painel, e o token do app segue sendo `Object Read & Write`
escopado ao bucket, o mínimo de que ele precisa.

O áudio nunca é servido pelo homelab: `/audio` responde **302** para uma URL assinada do R2, com
validade de uma hora. Os bytes não passam pelo túnel, e a assinatura é refeita a cada play — por
isso ela não vence dentro do cache de 24h do catálogo.

### A PWA com as duas fontes

Logado, o catálogo passa a ter duas origens: o Audius (público) e o acervo (privado). O
`loadCatalog` de `core` busca as duas **em paralelo** e são independentes — acervo fora do ar não
derruba o catálogo público e vice-versa; quem falha some da lista em vez de virar erro de tela.

As faixas próprias entram **na frente**, e o gênero `acervo` vira um filtro
de graça nos chips. A linha do prompt admite as duas:
`# 13 faixas · fonte: audius api (ao vivo) + acervo (1)`.

Quatro armadilhas tratadas aqui, todas com teste:

- **`cur` é índice**, e a lista muda de tamanho ao entrar e ao sair. O `controller.setTracks`
  reancora pelo `curId`, senão o player mostraria uma faixa e tocaria outra.
- **`premium: false` explícito** nas faixas do acervo: com `undefined`, o heurístico do protótipo
  (`index % 3`) marcaria música própria como `[pro]`.
- **`restore()` não derruba a sessão sem rede.** A PWA é instalada e abre offline; só um **401**
  invalida, porque só ele significa "o servidor disse que não".
- **Desligar o catálogo público não pode esvaziar a lista nem por um quadro.** Trocar o escopo da
  consulta dá um commit com `data` indefinido, e aí `setTracks([])` crava `cur: -1`: a barra de
  baixo desaparece com o áudio tocando. O `controller.togglePublico` semeia a chave nova **antes**
  de trocar a sessão, e manda a faixa pública que está tocando para as `avulsas` — é a mesma
  armadilha do primeiro item, por uma porta nova.

Ao sair, o catálogo do logado é removido do cache persistido: os metadados das faixas próprias não
ficam no aparelho esperando o próximo visitante.

### Só o acervo, quando é isso que se quer

Quem tem acervo normalmente quer ouvir o acervo, e a soma das duas fontes passa a ser ruído. Então
a conta tem um interruptor em `ondas whoami`: **`catálogo [x] incluir o catálogo público (audius)
na lista`**. Desligado, `loadCatalog` nem pede o trending — a lista é o acervo, e o prompt diz
`# 13 faixas · fonte: só o acervo`.

Ele mora na **conta** (coluna `users.publico`, migração `0005`), e não no aparelho: é escolha sobre
o que se quer ouvir, então segue para o celular. Por isso fica no painel de cima do `ondas whoami`,
acima do rótulo `# aparelho`, enquanto o `buffer` continua embaixo.

**O padrão é decidido uma vez, pela própria migração**: `UPDATE ... WHERE publico IS NULL` desliga
para toda conta que já tem faixa no acervo e deixa ligado para as vazias, e só então a coluna ganha
`DEFAULT true`. A ordem é a regra — um `ADD COLUMN ... DEFAULT true` num comando só materializaria
`true` em toda linha existente e o backfill não casaria com nada. Congelar assim também evita o
pior: derivando a preferência da contagem do acervo ao vivo, o primeiro envio faria as 24 faixas do
trending desaparecerem sem ninguém pedir.

Do lado da PWA o campo é **opcional**, e `undefined` vale "mostra" (`showsPublicCatalog`, lido como
`!== false`). É o caso do espelho local gravado por uma versão anterior: `restore()` o devolve sem
validar quando não há rede, e lendo como `=== true` o catálogo público desapareceria sozinho para
quem nunca pediu isso — offline, sem como religar. Um `true` errado custa um toque; um `false`
errado esconde o catálogo **e** as faixas públicas curtidas e baixadas, sem causa visível.

Duas consequências assumidas. Faixa pública curtida ou baixada **sai de `--curtidas` e
`--offline`** enquanto está desligado, porque os dois recortes filtram a lista — a marca e os bytes
ficam, e `ondas whoami` continua contando os downloads, que ele lê do aparelho e não do catálogo;
é o texto de vazio que explica a diferença em vez de mandar baixar o que já está lá. E **link de
faixa pública continua abrindo**: ele é resolvido por id, fora do catálogo, porque abrir um link é
um ato explícito — a preferência decide o que a tela lista por conta própria, não o que se pede
pelo nome.

Decisões registradas em `docs/adr/0013-ondas-acervo-privado.md` no repo `homelab`: cookie HMAC em
vez de JWT, argon2id, migrações sob advisory lock, rate-limit por `CF-Connecting-IP`, bucket R2
privado com URL assinada e a trava de SSRF do worker.

### A curtida é da conta

Até a migração `0006` a curtida era um mapa no IndexedDB do navegador. Não seguia ninguém: entrar
na mesma conta no celular trazia o acervo e não trazia as curtidas, e limpar os dados do site
apagava tudo. Hoje ela mora em `likes(user_id, track_id)` e o servidor é o dono.

Três coisas que valem saber porque mudam o que a tela faz:

**Curtir exige conta.** Sem sessão o coração não liga — o rótulo dele diz isso antes do clique, e
clicar mostra o aviso. A consequência é maior que o coração: **`~/biblioteca` inteira** passa a
pedir conta, porque `--offline` e `--acervo` já pediam.

**A linha guarda só o id.** `--curtidas` continua sendo um filtro sobre o catálogo carregado, não
uma lista que se basta — então curtida de faixa do Audius só aparece se a faixa estiver na lista
daquele momento, e com o catálogo público desligado nenhuma aparece. É o que o texto de vazio
explica, em vez de mentir "vazio".

**Curtir sem rede vale na hora e sobe depois.** A mudança entra numa fila no IndexedDB e sobe
quando a rede volta, no próximo boot, ou na saída da conta — nessa ordem de prioridade, e a última
importa: curtir e clicar em `[sair]` é um gesto só, e depois que o cookie morre o PATCH só levaria
401. Sair apaga as curtidas deste navegador de propósito: elas estão no servidor e voltam no
próximo login, e deixá-las aqui faria a próxima conta a entrar adotar o gosto da anterior.

### A conta lembra onde você parou

Até a migração `0009` nada do player era guardado em lugar nenhum: um reload recomeçava do `0:00`, e
abrir o app no celular não sabia o que tinha tocado no desktop. Hoje a conta guarda o **marcador** —
a última faixa e o segundo dela — e o **histórico** do que foi ouvido.

**A retomada nunca toca sozinha.** Abrir o app com a conta traz a faixa já no player, **pausada** no
segundo onde parou; um toque em play continua dali. O áudio só é pedido nesse toque. O link de uma
faixa (`/t/...`) vence o marcador: quem abriu o link pediu aquela música.

**A fila não é guardada.** `n`/`p` depois da retomada seguem a lista que estiver na tela daquele
aparelho, como em qualquer outro play.

**Entre dois aparelhos, vale quem ouviu por último** — pelo relógio de quem ouviu, não pela ordem em
que os pedidos chegaram, para a posição gravada sem rede não passar por cima de uma mais nova. E o
aparelho que só foi aberto não escreve nada: é preciso sair som para o marcador mudar.

**A PWA instalada pergunta na volta para a tela**, no máximo uma vez por minuto e só com o player
parado. É a única chamada à API que o app faz por foco — sem ela, o celular que fica com o app vivo
por dias nunca veria o que foi ouvido em outro lugar. Com o player cheio aberto ela só atualiza a
posição da mesma faixa, porque ali o endereço é a faixa.

**`--historico`** é um recorte da biblioteca, só com conta. Uma faixa entra depois de trinta
segundos de escuta (ou metade dela, se for mais curta) — arrastar a barra não conta. É uma linha por
faixa, da mais recente para trás, com teto de 200. Ao contrário das curtidas, a linha guarda título e
artista: a faixa que saiu do em-alta continua lá, esmaecida, e tocá-la abre o endereço dela. `[limpar
histórico]` pede dois toques e não apaga o marcador.

Sair da conta apaga do aparelho o espelho dos dois, pelo mesmo motivo das curtidas.

### A faixa pode ser de duas pessoas

Até a migração `0007` o acervo tinha um dono e uma pergunta: *é seu?* Compartilhar partiu isso em
**dois direitos**, e eles não são o mesmo:

- **ouvir** — sou o dono, OU a faixa está marcada `todos` ou `publica`, OU alguém a concedeu a mim;
- **mexer** (apagar, compartilhar, mudar visibilidade) — só o dono, e mais ninguém.

São dois mecanismos porque são duas perguntas. "Para todo mundo que tem conta aqui" é uma
propriedade **da faixa** (a coluna `visibilidade`), e vale para quem se cadastrar **depois** — é
regra viva, não lista congelada. "Só para esta pessoa" é uma **relação** (a tabela `track_shares`).

Acima de `todos` existe um terceiro degrau, **`publica`**: a faixa toca para qualquer pessoa,
inclusive visitante sem login, e aparece na frente da em-alta de todo mundo. Só o painel de admin
sobe uma faixa até ele (coluna `visível para` da tela de faixas); o dono não consegue pela conta,
mas pode recolhê-la. O link `/t/_…` de uma faixa pública abre sem login.

Na tela isso é um recorte novo: **`--compartilhadas`**, entre `--acervo` e `--offline`. `--acervo`
continua sendo estritamente *as minhas*. O que separa os dois é um campo que a API só manda quando
a faixa **não** é sua — a linha então aparece como `[de mayumi]`, e a sua não leva marca nenhuma (o `#acervo` já diz),
e esse rótulo fica visível no celular também, porque numa lista misturada (em-alta, busca) nada mais
diria de quem é.

Quem publica é a skill do Telegram, com `--para`: **só para mim**, **para um e-mail** ou **para
todos**. Duas coisas valem saber porque surpreendem:

**Publicar para alguém entrega a faixa.** Se ela é da mayumi, ela está no acervo *dela* e não no
seu — nem em `--compartilhadas`, porque você não tem direito nenhum sobre ela. Para os dois
ouvirem, o destino é `todos`.

**O alcance do token de máquina aumentou, e é limitado por uma lista.** Antes, faixa que entrava por
token era sempre do dono do homelab; agora o pedido pode nomear um destino. A marca
**recebe do bot**, que o admin liga conta por conta no painel (antes era a lista `INGEST_DESTINOS`,
no ConfigMap), diz para quais contas o **token** pode publicar — sessão não passa por ela. E a recusa é
idêntica para "fora da lista" e para "e-mail sem conta", senão um token vazado descobriria quem tem
conta tentando e-mail por e-mail.

### Playlists

A primeira lista da biblioteca que **você** escolhe. Os quatro recortes anteriores não eram escolha:
`--curtidas` é um booleano por faixa, `--acervo` e `--compartilhadas` são procedência, `--offline` é
o aparelho. Faltava dizer *estas sete, nesta ordem*.

**Como se põe faixa numa playlist:** **segure uma faixa** na lista (ou tecle `v`) para ligar a
marcação. A partir daí a linha passa a **marcar em vez de tocar** — a calha vira `[x]` no lugar do
número —, e `[+ playlist]` manda as marcadas para a playlist escolhida, ou cria uma. As marcas
atravessam troca de recorte e de aba, então dá para juntar faixa do acervo e faixa pública na mesma
leva.

Não há botão de "selecionar" na tela, e isso é escolha de layout: um botão sozinho ocupava uma linha
inteira entre os chips e a primeira faixa — 36px da linha mais dois `gap` de 14px —, numa tela de
celular onde a lista já começa na metade. O preço é a descoberta: quem nunca segurou uma linha não
sabe que o modo existe. Quem paga esse preço são as frases de lista vazia das playlists, que ensinam
o gesto, e a janela `?`, onde `segurar` aparece ao lado de `v`.

Ligado o modo, a barra aparece acima da lista com a contagem e as ações — aí ela ocupa a linha com
conteúdo que a justifica. Uma barra, e não um quarto botão na linha da faixa: no celular três alvos
de 44px já comem o título.

**Dentro de uma playlist** (`/library/playlists/<id>`), `J`/`K` movem a faixa do cursor — no celular,
marque uma e use as setas da barra. `[− playlist]` tira as marcadas.

Três coisas que valem saber porque surpreendem:

**A playlist guarda só ids**, como a curtida — nenhum metadado de faixa é copiado para o nosso banco.
A consequência é que ela é um recorte do catálogo carregado: faixa do acervo nunca sofre (ele vem
inteiro), mas faixa **pública** sai do trending com o tempo e desaparece da playlist. A tela não
esconde isso — o prompt diz `7 itens · 2 fora da lista`, e a playlist que ficou vazia explica por quê
em vez de dizer "vazio".

**A fila de reprodução passou a ser a lista da tela.** Era o catálogo inteiro: em `--curtidas`, `n`
já pulava para a faixa seguinte do catálogo e saía do recorte. Sem mudar isso, "tocar a playlist" não
tocaria a playlist — na segunda faixa ela já teria acabado. Agora `n`, `p`, o fim da faixa, o
aleatório e o smart buffer andam pela lista que está na tela. O lado incômodo da mesma regra: tocar
uma playlist e ir para `~/em-alta` faz o `n` seguir a tela, não a playlist.

**Escrita de playlist não tem fila offline**, ao contrário da curtida. Curtir é reflexo que se faz no
avião; criar e reordenar é trabalho deliberado — sem rede a barra recusa e diz. A única exceção é o
`J`/`K`, que move na hora e manda a ordem com 400ms de atraso, porque a tecla repetida precisa
responder no mesmo quadro; se o PATCH falha, a releitura desfaz.

Nome é único por conta (sem distinguir maiúscula), porque duas playlists "Treino" são
indistinguíveis no seletor — que é justamente a tela onde a escolha acontece.

### Os endereços da PWA

Todo path é inglês; o texto da interface segue em português. `~/biblioteca` continua
`~/biblioteca` com a URL em `/library`, e o chip `--acervo` continua `--acervo` com a URL em
`/library/archive` — o id do recorte é o mesmo valor que a API emite em `Track.source`, então
traduzi a palavra da URL e não o id. Os nomes velhos (`/buscar`, `/biblioteca`, `/library/acervo`)
não redirecionam: uso pessoal, e um endereço a menos para manter.

| Endereço | O que é |
| --- | --- |
| `/` | em-alta; `?genre=<slug>` é o chip, omitido quando é `tudo` |
| `/search` | busca; `?q=<termo>` escrito com `replace`, para o voltar não andar letra por letra |
| `/library/<recorte>` | `liked`, `playlists`, `archive`, `shared` ou `offline` — nessa ordem na tela; `/library` vale `archive` com conta e `liked` sem ela — e o que não é um dos cinco cai no mesmo padrão (`defaultLibrarySegment`, `parseLibrarySegment`) |
| `/library/playlists/<id>` | as faixas de uma playlist, na ordem dela; um id que não existe cai no índice |
| `/t/<slug>-<id>` | a faixa: o link que se manda E o player cheio aberto |
| `/changelog` | as notas de versão, abertas pela linha da versão em `ondas --about` |
| `/login` | fora do `AppLayout`, é a única tela sem abas |
| `?account=1` / `?shortcuts=1` / `?about=1` | os overlays que não são conteúdo, no `useOverlayParam` |

Qualquer outro path **normaliza** para `/` em vez de desenhar a home com o endereço errado na
barra. Quem decide o recorte, o chip e o termo é a URL, e não um estado de tela — então cada um
deles é linkável, sobrevive a um reload e o voltar anda entre eles. O preço aceito: trocar de aba
vai para o path limpo e esquece o filtro, que o voltar devolve.

O padrão da biblioteca depende da sessão: com conta, `/library` abre em `--acervo`, que é o recorte
das faixas da pessoa e o que o envio alimenta; sem conta, `--acervo`, `--compartilhadas` e
`--playlists` não são desenhados — a rota do acervo responde 401 e os três chips seriam listas sempre
vazias —, então ali ela abre em `--curtidas`. Não porque funcione: desde que a curtida é da conta, os
**cinco** pedem login, e `--curtidas` é só o primeiro chip.

`--playlists` é o único recorte que não lista faixas: sem id ele é o índice das playlists, com id são
as faixas de uma. As duas telas são a mesma rota, e a diferença mora no endereço.

No celular os cinco chips não cabem numa linha (`--compartilhadas` sozinho tem 16 caracteres), e a
faixa deles **rola na horizontal** em vez de quebrar em duas linhas — quebrar empurraria a primeira
faixa para o meio da tela, que é o problema que já tirou conta, buffer e ocupação dessa tela.

### Link de faixa

Toda música tem um endereço próprio — o que se manda para alguém, e o que fica na barra quando
o player cheio está aberto:

```
music.thiagotn.com/t/tohaj-long-drive-J72oWO6
```

**O texto é decoração; o id é a verdade.** A leitura é uma regra só — *o token é o que vem depois
do último hífen, e o token nunca tem hífen*. Isso funciona porque o id do Audius é um hashid
alfanumérico (conferido nas 100 faixas do trending: `[A-Za-z0-9]{6,7}`), então trocar o título de
uma faixa não quebra link antigo. O codec vive em `packages/core/src/share.ts`.

Abrir o link **não passa pela tela de login**: quem recebeu quer ouvir a música, não escolher um
modo de sessão, então `/t/...` liga o modo visitante sozinho e abre o player cheio. Autoplay
continua sendo decisão do navegador — o link carrega a faixa; se o navegador barrar, ela fica
pausada com o botão pronto.

Faixa que não está nas 24 do trending é resolvida pelo id (`GET /v1/tracks/{id}` do Audius) e
entra numa lista de **avulsas**, concatenada no fim do catálogo. Ela fica fora do react-query de
propósito: no cache da query, o próximo refetch do trending a derrubaria no meio da escuta.

**Faixa do acervo é privada, e a URL também.** Ela vira `/t/_<uuid sem hífen>` — sem slug, porque
o slug sai de título e artista e estaria contando o que é a faixa para quem só recebeu o link. Sem
sessão, a rota para num aviso sem consultar nada: um 404 diferenciado já diria a um estranho que
aquele uuid existe.

Desde que o player cheio passou a ser esta rota, esse endereço aparece **em uso normal**, e não só
quando se compartilha: abrir o player de uma faixa sua escreve o uuid no histórico do navegador e
no access log do nginx. Não é vazamento — `/api/acervo/<id>/audio` continua exigindo sessão, e o
slug continua ausente —, mas é uma pegada nova. Instalada como PWA não há barra de endereços, que
é o caso de uso de quem tem acervo.

#### A prévia no WhatsApp

A PWA é estática, então o robô que desembrulha o link receberia um HTML sem nada da faixa. O
`nginx.conf` tem um `map` de User-Agent que manda **só robôs conhecidos** para `/api/og/t/<seg>`,
onde o Go responde as meta tags; gente continua recebendo o `index.html`.

É um **302, não um `proxy_pass`**: o nginx resolve upstream literal no start, então apontar para
`ondas-api` derrubaria o pod da PWA em CrashLoop sempre que o DNS da API falhasse — e hoje a API
fora do ar degrada só o acervo. O redirect reentra pelo Ingress, que já roteia `/api`, e a imagem
segue sem saber o nome de nenhum serviço do cluster.

Para faixa do acervo a prévia é genérica e **idêntica para qualquer id**, sem tocar no banco.

O cliente Go do Audius tem um teste contra a API de verdade, fora do `go test ./...` porque CI não
deve depender de terceiro — rode antes de mexer no formato da resposta:

```bash
cd api && ONDAS_AUDIUS_AO_VIVO=1 go test ./internal/audius/ -run TestAoVivo -v
```

### A forma de onda

A barra de progresso desenha o áudio de verdade, e só quando ele é conhecido.

Na ingestão o worker passa o ffmpeg uma segunda vez sobre o arquivo e mede o **RMS de 200
trechos** (`api/internal/ingest/picos.go`) — menos de 0,1s por faixa, decodificando a 4 kHz mono em
fluxo para não segurar o PCM inteiro na memória. O resultado vira 200 caracteres de 6 bits, uma
coluna `text` na faixa, e sai no catálogo como `peaks`. O alfabeto é o mesmo nos dois lados
(`packages/core/src/waveform.ts`), com um teste em cada ponta para o dia em que alguém mexer em um
só.

Faixa **sem** picos medidos desenha barra lisa, de propósito: o catálogo público do Audius não
publica forma de onda (`track_segments` vem vazio), e o app nunca baixa o arquivo inteiro para
medir. Assim o relevo passa a significar uma coisa só — *o Ondas conhece este áudio*. A versão
anterior desenhava para todas uma onda derivada do hash do id: bonita, convincente e sem nenhuma
relação com o som.

O desenho são três `<path>` SVG (tocado / em buffer / resto), um traço vertical por barra, mais os
três refletidos no player cheio. Quantas barras cabem é medido na caixa com `ResizeObserver`, uma a
cada 3px. E a barra virou `<button>`: dá para posicionar a faixa com as setas, `Home` e `End` —
antes era um `<span tabindex="-1">` que só o mouse alcançava.

Posicionar é um arrasto, não um clique: a barra captura o ponteiro e o desenho acompanha o dedo,
mas **a faixa só anda ao soltar**. Procurar a cada movimento faria o áudio engasgar — cada pulo
numa faixa que vem pela rede é um pedido novo de intervalo de bytes. No toque o CSS vale tanto
quanto o código: `touch-action: pan-y` deixa o gesto vertical rolar a página e reserva o
horizontal para a barra, e `-webkit-tap-highlight-color: transparent` tira o retângulo cinza que o
Chrome no Android pinta sobre a caixa inteira do botão ao tocar.

## Arquitetura

Este README diz **o que** o sistema faz e como rodá-lo. Para **por que** cada escolha foi feita, o
que foi descartado e o que cada decisão custou, há uma série de treze documentos em
[`docs/engenharia/`](./docs/engenharia/00-indice.md) — stack, system design, frontend, backend,
infra, produto e qualidade, em português e inglês, com referências `arquivo:linha`.

E para ver o caminho **acontecer** em vez de lê-lo, [`docs/ingestao.html`](./docs/ingestao.html) é
um passo a passo interativo da ingestão: um link cai no Telegram e você acompanha, com console e
trilha de capítulos, até a faixa tocar no acervo. Quatro cenários — link de mídia direto, SoundCloud
e YouTube (os dois forçam o PUT assinado) e um SSRF negado. É um arquivo só, abre offline, em pt e
en.

[![Diagrama de arquitetura do Ondas](./docs/arquitetura.png)](./docs/arquitetura.html)

O desenho acima é um recorte estático de [`docs/arquitetura.html`](./docs/arquitetura.html) —
**abra o HTML no navegador**, que é onde ele serve para alguma coisa: dá para percorrer os três
roteiros (`tocar uma faixa`, `pôr música no acervo`, `as duas fontes do catálogo`), clicar num
componente para ver só as ligações dele, traçar a rota entre dois pontos e alternar tema. Os
rótulos das setas e os sublabels só aparecem a partir de 125% de zoom; no recorte acima eles estão
todos visíveis.

A fonte é [`docs/arquitetura.architecture.json`](./docs/arquitetura.architecture.json) — mexer no
desenho é mexer nele, nunca no HTML, que é gerado pela skill `archify`:

```bash
node ~/.claude/skills/archify/bin/archify.mjs deliver architecture \
  docs/arquitetura.architecture.json docs/arquitetura.html --quality showcase
```

O `arquitetura.png` é o Share Card do próprio HTML (`Export → Share Card`), regerado à mão quando
o diagrama muda — ele existe só porque o GitHub não renderiza o HTML.

**`core` não enxerga o DOM.** O `tsconfig` dele exclui a lib DOM de propósito:
`document`, `window` e `localStorage` são erro de compilação ali. Tudo que é
plataforma entra por interfaces (`src/ports/`) que a web implementa em
`packages/web/src/platform/`:

| Port | Web | Nativo, se fosse Expo (hipótese abandonada: o app é Kotlin, [doc 18](docs/engenharia/18-app-android.md)) |
| --- | --- | --- |
| `PlayerEngine` | `HTMLAudioElement` + Media Session | `react-native-track-player` |
| `OfflineStore` | Cache API (`ondas-offline`) | `expo-file-system` |
| `KeyValueStore` | `idb-keyval` | MMKV / AsyncStorage |
| `Connectivity` | `navigator.onLine` | NetInfo |
| `AuthService` | `LocalAuthService` (regras do protótipo) | OAuth/JWT |

Decisões que valem registrar:

- **Catálogo com 3 níveis** (`core/src/catalog/resolve.ts`): Audius ao vivo →
  metadados em cache local → catálogo demo. Trocar o Audius por um backend
  próprio é implementar `CatalogClient` e injetar.
- **Capa que se recupera de nó fora do ar.** As capas do Audius são servidas
  pelo nó que guarda o arquivo, não por um CDN: um catálogo de 24 faixas
  costuma espalhá-las por ~18 hosts, e basta um estar fora para a linha exibir
  imagem quebrada. Como o caminho carrega o CID, qualquer outro nó devolve os
  mesmos bytes — `artworkSources()` monta essa reserva e `TrackArt` troca de
  host no `onError`. A lista usa a variante 150x150 (5KB contra 35KB).
- **Faixa de largura total, conteúdo centralizado.** No desktop o fundo e as
  bordas da barra de abas, do rodapé e do toast vão de ponta a ponta, mas o
  conteúdo se alinha a uma coluna de `--content-max` (1080px). A rolagem
  continua na borda da tela, não na coluna.
- **Transparência sem `backdrop-filter` na raiz.** Só `--color-bg-a` e
  `--color-surface-a` ficam translúcidos; as rampas neutral/accent continuam
  derivadas do bg opaco, então texto e bordas não perdem contraste por cima do
  wallpaper. O desfoque mora na camada do wallpaper (`filter`), porque um
  `backdrop-filter` na raiz criaria um containing block e quebraria todo overlay
  `position: fixed` — full player, gate, picker e abertura.
- **A marca é um componente, não uma imagem.** O logo (`components/WaveLogo`: a
  Grande Onda de Kanagawa com o sol vermelho atrás) é SVG inline pintado com as
  CSS vars do tema, então trocar de tema o recolore na hora e um só componente
  serve abertura, login, barra de abas, linha do player e a capa ausente. A onda
  se mexe com o áudio e o sol nasce conforme a faixa avança. Os PNGs em `public/`
  são só para o sistema operacional (ícone instalado, favicon, abertura do iOS) e
  saem dos SVGs de `design_handoff_ondas_brand_onda/` por `pnpm --filter
  @ondas/web icons` e `splash`.
- **Áudio offline fora do Service Worker.** O SW só pré-cacheia o app shell; as
  faixas baixadas são gravadas e lidas pelo `CacheOfflineStore`, para o índice da
  biblioteca e os bytes em disco nunca divergirem.
- **Download grava em fluxo, não na memória.** O `put()` manda o corpo da resposta
  direto para a Cache API através de um `TransformStream` que só conta os bytes de
  passagem — a barra de progresso continua, e a contrapressão é do próprio cano.
  A versão anterior acumulava os pedaços e montava um `Blob` no fim: medido com
  uma espiã no construtor, um arquivo de 54,9 MB virava **um único Blob de
  54,9 MB**. Para uma faixa de 4 min não faz diferença; para um set de uma hora
  (~120 MB) é o pico que decide qual aba o celular mata. O teste de regressão é a
  mesma espiã, agora exigindo que nenhum Blob grande exista.
- **Encher o aparelho não é o mesmo que ficar sem rede.** `QuotaExceededError` do
  `cache.put` tem saída própria (`ehCotaExcedida`) e mensagem que diz o que fazer;
  antes as duas falhas mostravam "falha no download" e a pessoa tentava de novo
  contra um telefone cheio. A entrada parcial é apagada antes de propagar o erro,
  senão o `reconcile` do boot juraria que a faixa está lá. E o painel
  `ondas whoami` mostra quanto ainda cabe (`storageLabel`), que é o número com que
  se decide se vale baixar o set de uma hora.
- **Tema aplicado antes do primeiro paint** por um script inline no `index.html`
  (daí ele morar no `localStorage`, que é síncrono — com conta, como espelho do
  tema dela; ver `app/prefs.ts`). Os tokens completos saem de
  `themeCssVars()`; `mixOklab()` resolve os mesmos valores em hex para o
  `theme-color` e para o theme provider nativo.
- **O player cheio cabe na tela no celular**, sem rolagem — rolar para alcançar
  o botão de tocar é perder o player. A conta não dá para fixar em pixels (o
  título tem de uma a três linhas, o bloco de buffer tem ou não o botão de
  baixar), então o painel vira um teto de altura e **a capa fica com o que
  sobrar**: um botão menor não serve para nada, uma capa menor serve. É o único
  `@media` do projeto, no mesmo ponto de corte do `useWide`; acima dele nada
  muda. Abaixo de ~570px de altura a capa bate no piso de 120px e a tela volta a
  rolar, que é o comportamento honesto.
- **O full player é o endereço da faixa** (`/t/<slug>-<id>`), o mesmo que o
  botão de compartilhar entrega: uma faixa, um endereço. Era `?player=1`, um
  booleano que dizia que o player estava aberto sem dizer qual música estava na
  tela — e que, num reload, abria o overlay sobre nada, porque o `playerStore`
  não é persistido. Agora compartilhar é copiar a barra de endereços, e
  recarregar reconstrói a faixa. O botão voltar continua fechando (abrir
  empilha), e fechar devolve a tela de origem, que viaja no `state` do
  histórico. Conta e aparelho (`?account=1`) e a janela de atalhos
  (`?shortcuts=1`) seguem no molde antigo, no `useOverlayParam`, porque nenhum
  dos dois é conteúdo — e trocar de aba limpa os dois, indo para o path limpo.
- **A fileira de dígitos cobre as telas, e `0` é "a de agora".** `1`/`2`/`3` são
  as abas, `4` o tema, `5` a conta, `6` (ou `?`) os atalhos, e `0` abre os
  detalhes do que está tocando — o mesmo que o `f` do handoff, que continua
  valendo sem ser anunciado. Todos **alternam**, porque abrir empilha histórico
  — seja um param ou a rota da faixa — e abrir o que já está aberto deixaria um
  "voltar" que não volta nada.
- **A lista de atalhos tem um dono só** (`core/src/shortcuts.ts`). Ela estava
  espalhada por quatro lugares que já tinham divergido: a legenda do rodapé
  anunciava `o` em produção, onde a tecla só existe sob `import.meta.env.DEV`, e
  não anunciava `f`, `s`, `r` nem os dígitos. Agora a janela `ondas --help` e a
  status line leem a mesma tabela, o grupo `dev` sai inteiro fora do dev, e a
  legenda pôde encurtar — o que não cabe nela está a um `?` de distância.
- **O prompt deixou de ser enfeite: `:08` leva à faixa 08.** O cabeçalho já
  desenhava `❯ ondas trending --genero=tudo` com cursor piscando, e o `:` troca
  aquilo por um `<input>` de verdade. Input, e não teclas lidas do handler
  global, porque o guarda `typing` do `useShortcuts` já desliga todos os atalhos
  enquanto se digita — sem ele, `:12` trocaria de aba no `1`.
- **A mesma linha aceita o nome de um recorte: `:historico` abre `--historico`.**
  De qualquer tela, com ou sem o `--`, sem acento, e um prefixo que só case um
  basta (`:hist`). Quem resolve o nome é `findLibrarySegment` (core), que casa
  primeiro a palavra do chip no idioma de agora e só depois a da URL — e
  distingue "não existe" de "é só com conta", para o aviso dizer qual dos dois.
- **`]` e `[` andam pelos recortes da biblioteca, dando a volta.** Colchetes e
  não setas (que são o seek) nem `h`/`l` (`l` é curtir). A fileira é a mesma que
  a tela desenha (`visibleLibrarySegments`), então sem conta as teclas só
  alternam entre os dois chips que existem. AltGr é aceito nos colchetes: em
  teclado espanhol é só assim que eles saem.
- **O número é o da calha, que é posição no catálogo INTEIRO** (`useTrackRows`
  numera pela lista completa, não pelo recorte da aba). Por isso `:08` significa
  a mesma faixa em qualquer tela — e por isso, quando ela não apareceria no
  recorte atual, o comando leva para `~/em-alta`, que é a lista onde os números
  são contíguos. O chip de gênero só é zerado quando é ele que esconde a faixa.
- **O cursor da lista guarda `id`, nunca índice.** Entrar na conta põe o acervo
  na frente e desloca todo número; um cursor por posição passaria a apontar para
  outra faixa depois do login. Mesma lição do `curId` e do `indexOfTrack`.
- **`j`/`k` andam pelo que está na tela**, e é o `TrackList` que diz ao
  controller quais linhas são essas — ele é o único lugar que sabe. Sem esse
  fio, `j` em `~/biblioteca --curtidas` pularia para vizinhos do catálogo que
  não estão na lista. **O `n` passou a usar o mesmo fio** quando as playlists
  chegaram: a fila de reprodução é a lista da tela, e não o catálogo inteiro —
  senão tocar uma playlist a abandonaria na segunda faixa. Com overlay aberto as duas teclas não fazem nada: a lista
  não está na tela, e mover um cursor invisível deixaria o `enter` tocando algo
  que ninguém viu. A marca é uma barra à esquerda, e não um `▸` na calha, que
  tem `3ch` e já mostra o número.
- **Conta e biblioteca são telas diferentes porque são coisas diferentes.** A
  conta vive no servidor e te segue para qualquer aparelho; `buffer` e os
  downloads vivem no IndexedDB **deste navegador** e não seguem ninguém. A
  curtida mudou de lado na migração `0006` e hoje segue a conta — o que fica no
  aparelho é só o espelho dela, e sair apaga esse espelho. Os dois
  moravam no mesmo painel dentro de `~/biblioteca`, o que insinuava uma sincronia
  que não existe — e, de quebra, empurrava a primeira faixa para o meio da tela
  do celular. Agora a biblioteca é só biblioteca, e `ondas whoami` abre pelo seu
  próprio nome, no prompt ou na status line: ele já está na tela e já significa
  "você", então não foi preciso inventar ícone nem uma quarta aba.
- **`[sair]` não apaga o que é do aparelho** — e o painel diz isso com todas as
  letras. Quem quiser apagar usa `[limpar downloads]`, que pergunta antes e
  remove os bytes da Cache API, reconciliando o índice com o que sobrou (sem
  isso, sair deixava o áudio do acervo privado no navegador sem tela nenhuma
  para mostrá-lo).
- **Toque longo não vira seleção na casca.** Quase tudo aqui é alvo de toque, e
  segurar o dedo numa linha de faixa abria o callout do iOS ou a barra de copiar
  do Android — ruído puro. O padrão é `user-select: none` no `body`; reabilitam
  explicitamente os campos (`input`/`textarea`, senão o navegador perde cursor e
  menu de colar), o título e o artista do player cheio (o único texto que
  alguém leva embora) e o toast (o plano B do compartilhar mostra o link cru lá
  para ser copiado). O `-webkit-touch-callout` acompanha cada exceção: no iOS,
  selecionar sem callout é selecionar sem poder copiar. **Nada de `contextmenu`
  no JS** — seria a única forma de matar o menu de imagem do Android e mataria o
  clique direito do desktop junto; as capas resolvem isso com
  `pointer-events: none`, que já são decorativas (`alt=""`).
- **Sessão de visitante é efêmera**, como no protótipo: recarregar volta ao login
  (só o login persiste). Tema e downloads sobrevivem; curtida é da conta e
  visitante não tem onde guardar uma.
- **Simulação de queda de rede** (`o` e o clique no `●`) existe apenas no build de
  dev; em produção o indicador só reflete `navigator.onLine`.
- **Faixas sem `stream`** (catálogo demo) tocam em modo simulado, para a UI
  continuar demonstrável sem rede nem API.

## Deploy

A imagem da PWA é um **nginx servindo o estático** (`Dockerfile` na raiz, multi-stage, non-root em
`:8080`, `/healthz` para as probes) e não fala com backend nenhum: os metadados do Audius vêm
direto do browser e as faixas baixadas ficam na Cache API do aparelho. O que é privado passa pelas
outras duas imagens, `ondas-api` e `ondas-worker` (acima).

```bash
docker build -t ondas:local .
docker run --rm -p 8080:8080 ondas:local   # http://localhost:8080
```

O destino é o **k3s do homelab** (repo `homelab`), em `https://music.thiagotn.com`:

1. `git push` na `main` → o workflow `build-image.yml` roda typecheck + testes de `core` + smoke
   da PWA, publica `ghcr.io/thiagotn/ondas:sha-<sha>` e **escreve a tag** em
   `helm/apps/ondas/kustomization.yaml` no repo `homelab`.
2. O **Argo CD** detecta o commit e faz o rollout (`prune` + `selfHeal`).

Manifests, regra do Cloudflare Tunnel e o checklist de primeira subida estão em
`homelab/docs/adr/0012-ondas-no-homelab.md`. Dois segredos no Actions deste repo:
`GITHUB_TOKEN` (automático, publica no GHCR) e `HOMELAB_DEPLOY_KEY` (deploy key de escrita do
`homelab`).

### Trocar de domínio

Nada no app conhece o hostname: o manifesto usa `start_url`/`scope` relativos, o nginx escuta em
`server_name _` e não há URL absoluta própria no código. Migrar para um domínio próprio é só
infra, em três lugares do repo `homelab` — `helm/apps/ondas/ingress*.yml`,
`helm/cloudflared/configmap.yml` e o CNAME na Cloudflare. O molde
`helm/apps/ondas/ingress-dominio-proprio.example.yml` traz o ingress pronto e o checklist; os dois
domínios podem servir o mesmo pod em paralelo durante a migração.

## Reportar bugs

Achou algo quebrado? Abra uma issue em
[github.com/thiagotn/ondas/issues](https://github.com/thiagotn/ondas/issues/new/choose) — o mesmo
link está em `ondas --about` (tecla `7`), na linha `bugs`. O formulário
([`.github/ISSUE_TEMPLATE/bug.yml`](./.github/ISSUE_TEMPLATE/bug.yml)) pede o mínimo que deixa um
bug reproduzível:

- **o que aconteceu** — com a frase de erro como apareceu, se houve uma;
- **o que você esperava**;
- **os passos para repetir**, do começo;
- **a versão** — a que aparece em `ondas --about` e na tela de login;
- **aparelho e navegador**, e se é o app instalado ou uma aba;
- se estava **com conta ou como visitante**.

A página é pública: não cole senha, token nem o seu e-mail de login.

## Limites conhecidos no iOS (aceitos na v1)

- Áudio em segundo plano funciona na PWA instalada, mas o iOS pode suspender.
- O iOS evacua armazenamento de PWAs ociosas: no boot o índice `cached` é
  reconciliado com a Cache API e o que sumiu é descartado da biblioteca.
- Sem Background Fetch: o download acontece em primeiro plano, com progresso.
