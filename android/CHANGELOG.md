# Changelog do app Android

Todas as entregas do app Android, da mais nova para a mais velha. O app é um sistema à parte:
a versão dele não acompanha a da PWA, cujas entregas estão em
[`CHANGELOG.md`](../CHANGELOG.md).

**Este arquivo é gerado.** A nota se escreve em `android/release/notas.json` e sai daqui por
`pnpm release` — a mesma lista é a folha de notas de versão do app, nos três idiomas. Editar
este arquivo à mão é trabalho que o próximo `pnpm release` desfaz.

## 0.8.1 — 2026-12-18

- em telas pequenas o player cheio não se sobrepõe mais: a capa vai para o lado do título e tudo cabe na tela

## 0.8.0 — 2026-12-14

- as notas de cada versão do app ficam em `ondas --about` → `[notas da versão]`, no idioma do app

## 0.7.0 — 2026-12-14

- a conta se administra pelo app: renomear, trocar a senha, apagar a conta, ligar e desligar o catálogo público e ver quanto do acervo está ocupado
- tema, idioma e fundo seguem a conta: o que você escolhe aqui aparece nos outros aparelhos, e vice-versa
- fundo com a capa da faixa que toca ou uma imagem sua, com transparência e desfoque ajustáveis no seletor de temas
- o idioma do app pode ser escolhido em `ondas --about`, que também lista os gestos

## 0.6.0 — 2026-12-14

- enviar arquivos de áudio do aparelho para o acervo, com progresso
- adicionar uma faixa por link: cole o link, ou compartilhe de outro app para o ondas
- apagar do acervo as faixas que você enviou
- curtir, baixar e compartilhar direto do player

## 0.5.0 — 2026-12-14

- baixar faixas para ouvir sem rede, e ver só elas em `--offline`
- o buffer guarda no aparelho a próxima faixa da fila enquanto a atual toca

## 0.4.0 — 2026-12-14

- curtidas que funcionam sem rede e sobem quando ela volta
- playlists: criar, renomear, apagar, pôr e tirar faixas e mudar a ordem
- histórico do que você ouviu, com a opção de limpar

## 0.3.0 — 2026-12-14

- o player toca com a tela apagada e em segundo plano, com controles na notificação e na tela de bloqueio
- o app retoma a faixa e a posição de onde você parou, em qualquer aparelho

## 0.2.0 — 2026-12-14

- primeira versão do app Android: login, pedido de conta, modo visitante, `~/em-alta` e `~/buscar` com o catálogo de verdade e os nove temas
