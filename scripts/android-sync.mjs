#!/usr/bin/env node
/**
 * `pnpm android:sync` — o que o app Android herda do core sai do core, não da mão.
 *
 * O app é Kotlin e não importa `packages/core`. Três coisas, porém, têm UMA fonte
 * e ela é o core: as cores dos temas, os textos e o comportamento das funções puras. Este script as leva para
 * `android/`:
 *
 *   1. `android/app/src/test/resources/temas.json` — os nove temas resolvidos em
 *      hex por `themeResolvedColors()`. O app tem a sua própria conta em Kotlin;
 *      um teste JUnit exige que ela dê este resultado. Mudou um tema no core, o
 *      JSON muda, e o teste do app quebra até o Kotlin acompanhar.
 *   3. `android/app/src/test/resources/casos.json` — entradas e saídas das funções
 *      puras do core que o app portou (acesso, formato, catálogo demo). O porte em
 *      Kotlin é testado contra elas.
 *   2. `android/app/src/main/res/values{,-en,-es}/strings_core.xml` — os três
 *      catálogos de `packages/core/src/i18n`, com as trocas de
 *      `android/i18n-android.json` por cima (frases que citam teclas não fazem
 *      sentido num telefone).
 *
 * Plural: o core trata zero como plural em português ("0 faixas"), contra o CLDR.
 * `<plurals>` do Android seguiria o CLDR e diria "0 faixa". Por isso cada frase
 * com plural vira DUAS strings (`chave__one`, `chave__other`) e quem escolhe é o
 * app, com a mesma regra de `i18n/motor.ts`.
 *
 * Com `--check` nada é escrito: sai com código 1 se algum arquivo estiver fora de
 * sincronia. Node puro, sem dependência, como `release.mjs`: os `.ts` do core são
 * lidos com `module.stripTypeScriptTypes` (Node 22.13+).
 */
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync, existsSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { argv, exit } from 'node:process';
import { fileURLToPath, pathToFileURL } from 'node:url';

const RAIZ = fileURLToPath(new URL('../', import.meta.url));
const CORE = join(RAIZ, 'packages/core/src');
const ANDROID = join(RAIZ, 'android');
const CHECK = argv.includes('--check');

/** Os módulos do core que este script lê. Nenhum deles importa valor de fora da lista. */
const MODULOS = ['themes.ts', 'theme/oklab.ts', 'theme/tokens.ts', 'i18n/pt-BR.ts', 'i18n/en.ts', 'i18n/es.ts',
  'i18n/motor.ts', 'access.ts', 'format.ts', 'catalog/demo.ts', 'queue.ts', 'retomada.ts', 'waveform.ts',
  'historico/marcador.ts', 'historico/fila.ts', 'likes/fila.ts', 'playlists/ordem.ts', 'i18n/index.ts', 'view.ts', 'share.ts', 'link.ts', 'catalog/acervo.ts', 'acervo/upload.ts', 'stores/ui.ts', 'prefs.ts'];

// Módulo que o Node não consegue ler só tirando os tipos (usa `constructor(public x)`), e do qual
// só o nome de uma classe é importado por quem interessa aqui: entra um substituto no lugar.
const SUBSTITUTOS = {
  'catalog/acervo.ts': 'export class AcervoError extends Error {}\n',
  // O store da interface importa o zustand; daqui só interessam os limites do fundo, lidos do próprio arquivo.
  'stores/ui.ts': [...readFileSync(join(CORE, 'stores/ui.ts'), 'utf8').matchAll(/^export const [A-Z_]+ = [\d.]+;$/gm)].map((m) => m[0]).join('\n') + '\n',
};

async function carregarCore() {
  const tmp = mkdtempSync(join(tmpdir(), 'ondas-android-sync-'));
  try {
    writeFileSync(join(tmp, 'package.json'), '{"type":"module"}');
    for (const m of MODULOS) {
      const destino = join(tmp, m.replace(/\.ts$/, '.js'));
      mkdirSync(dirname(destino), { recursive: true });
      writeFileSync(destino, SUBSTITUTOS[m] ?? stripTypeScriptTypes(readFileSync(join(CORE, m), 'utf8')));
    }
    const importar = (m) => import(pathToFileURL(join(tmp, m)).href);
    const [temas, tokens, pt, en, es, acesso, formato, demo, fila, retomada, onda, marcador, ouvidas, curtidas, ordem, visao, partilha, elo, subida, gosto, limites] = await Promise.all(
      ['themes.js', 'theme/tokens.js', 'i18n/pt-BR.js', 'i18n/en.js', 'i18n/es.js', 'access.js', 'format.js', 'catalog/demo.js',
        'queue.js', 'retomada.js', 'waveform.js', 'historico/marcador.js',
        'historico/fila.js', 'likes/fila.js', 'playlists/ordem.js', 'view.js', 'share.js', 'link.js', 'acervo/upload.js', 'prefs.js', 'stores/ui.js'].map(importar),
    );
    return { acesso, formato, demo, fila, retomada, onda, marcador, ouvidas, curtidas, ordem, visao, partilha, elo, subida, gosto, limites, THEMES: temas.THEMES, PADRAO: temas.DEFAULT_THEME_ID, resolver: tokens.themeResolvedColors,
      catalogos: { 'pt-BR': pt.PT_BR, en: en.EN, es: es.ES } };
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
}

// ── temas ──────────────────────────────────────────────────────────────
function temasJson({ THEMES, PADRAO, resolver }) {
  const temas = THEMES.map((t) => ({ id: t.id, name: t.name, bg: t.bg, fg: t.fg, accent: t.accent, ansi: t.ansi, cores: resolver(t) }));
  return JSON.stringify({ padrao: PADRAO, temas }, null, 2) + '\n';
}

// ── casos ──────────────────────────────────────────────────────────────
/**
 * Entradas e saídas das funções puras do core que o app portou para Kotlin. As entradas são
 * escolhidas aqui; as saídas são as que o core dá HOJE. O teste `CasosDoCoreTest` roda as mesmas
 * entradas no porte e exige as mesmas saídas.
 */
function casosJson({ acesso, formato, demo, fila, retomada, onda, marcador, ouvidas, curtidas, ordem, visao, partilha, elo, subida, gosto, limites }) {
  const generos = ['Electronic', 'Hip-Hop/Rap', 'Lo-Fi', 'Música Brasileira', 'R&B/Soul', '', null, 'Drum & Bass', 'ambient', 'Pós-Punk 80'];
  const tempos = [0, 1, 59, 60, 61, 84, 363, 3599, 3600, 7325, 12.9, -5];
  const faixa = (premium) => ({ id: 'x', title: '', artist: '', genre: '', dur: 0, art: '', stream: '', ...(premium === null ? {} : { premium }) });
  const premium = [];
  for (const marca of [null, true, false]) for (let i = 0; i < 7; i++) premium.push({ premium: marca, indice: i, saida: acesso.isPremium(faixa(marca), i) });
  const trancada = [];
  for (const marca of [null, true, false]) for (const logado of [false, true]) for (const i of [0, 2, 5]) {
    trancada.push({ premium: marca, indice: i, logado, saida: acesso.isLocked(faixa(marca), i, logado ? { name: 'a' } : null) });
  }
  const envio = [null, {}, { podeEnviar: true }, { podeEnviar: false }].map((s) => ({
    logado: s !== null, podeEnviar: s?.podeEnviar ?? null, saida: acesso.canUpload(s === null ? null : { name: 'a', ...s }),
  }));
  // ── fila: seis faixas; sem marca, a 3ª e a 6ª são [pro] pela posição ──
  const marcas = [null, null, null, true, false, null];
  const catalogo = marcas.map((m, i) => ({ ...faixa(m), id: `t${i}` }));
  const SORTEIOS = [0.95, 0.4, 0.05, 0.7, 0.2, 0.6];
  const sorteador = () => { let i = 0; return () => SORTEIOS[i++ % SORTEIOS.length]; };
  const passos = [];
  for (const logado of [false, true]) for (const lista of [null, ['t4', 't1', 'zz', 't0', 't2'], ['zz']]) for (const cur of [-1, 0, 2, 4]) {
    for (const shuffle of [false, true]) for (const repeat of [false, true]) {
      const ctx = { tracks: catalogo, session: logado ? { name: 'a' } : null, cached: {}, shuffle, repeat, cur, ...(lista ? { fila: lista } : {}) };
      const fim = fila.onEnded(ctx, sorteador());
      passos.push({
        logado, fila: lista, cur, shuffle, repeat,
        proxima: fila.stepIndex(ctx, 1, sorteador()), anterior: fila.stepIndex(ctx, -1, sorteador()),
        primeira: fila.firstPlayable(ctx), aoTerminar: fim.type === 'play' ? fim.index : fim.type,
      });
    }
  }
  const J = retomada.JANELA_DE_RETOMADA_MS;
  const retomadas = [];
  for (const pend of [null, { tipo: 'retomar', index: 2, em: 1000 }, { tipo: 'avancar', index: 0, em: 1000 }]) {
    for (const agora of [1000, 1000 + J, 1001 + J]) for (const tocando of [false, true]) {
      retomadas.push({ pendencia: pend, agora, tocando, saida: retomada.valeRetomar(pend, agora, tocando) });
    }
  }
  // ── forma de onda ──
  const textos = ['', 'A', '_', 'AZaz09-_', 'x!y', 'Af_'.repeat(70)];
  const reamostras = [[[0, 1, 0.5, 0.25], 2], [[0, 1, 0.5, 0.25], 4], [[0.1, 0.9, 0.3], 7], [[0.2], 3], [[], 5], [[0.5, 0.6], 0],
    [Array.from({ length: 200 }, (_, i) => ((i * 37) % 64) / 63), 120]];
  // ── marcador de posição: uma sessão de escuta, amostra a amostra ──
  const roteiro = [
    ['a', 0, 200, false, false, 1000], ['a', 0, 200, true, true, 1100], ['a', 0.3, 200, true, false, 1400], ['a', 1.3, 200, true, false, 2400],
    ['a', 3.2, 200, true, false, 4300], ['a', 5.1, 200, true, false, 6500], ['a', 7.0, 200, true, false, 8400], ['a', 90, 200, true, false, 8500],
    ['a', 91.5, 200, true, false, 10000], ['a', 93.4, 200, true, false, 12000], ['a', 95, 200, true, true, 14000], ['a', 96.8, 200, true, false, 16000],
    ['a', 98.5, 200, true, false, 18000], ['a', 100, 200, true, false, 19600], ['a', 101.9, 200, true, false, 21500], ['a', 103.8, 200, true, false, 23400],
    ['a', 105.5, 200, true, false, 25100], ['a', 107.4, 200, true, false, 27000], ['a', 109.3, 200, true, false, 28900], ['a', 111.2, 200, true, false, 30800],
    ['a', 113.1, 200, true, false, 32700], ['a', 115, 200, true, false, 34600], ['a', 116.9, 200, true, false, 36500], ['a', 118.8, 200, true, false, 38400],
    ['a', 120.7, 200, true, false, 40300], ['a', 120.7, 200, false, false, 40400], ['a', 30, 200, false, false, 41000], ['b', 0, 40, true, false, 42000],
    ['b', 1.9, 40, true, false, 43900], ['b', 3.8, 40, true, false, 45800], [null, 0, 0, false, false, 46000], [null, 0, 0, false, false, 47000],
  ].map(([curId, t, dur, playing, waiting, agora]) => ({ curId, t, dur, playing, waiting, agora }));
  let est = marcador.OBSERVADOR_VAZIO;
  const observacoes = roteiro.map((a) => {
    const r = marcador.observar(est, a);
    est = r.estado;
    return { amostra: a, efeitos: [...r.efeitos].sort(), estado: r.estado };
  });
  const restauracoes = [];
  const m = (trackId) => ({ trackId, pos: 30, dur: 200, em: 5 });
  for (const marc of [null, m('t1'), m('fora'), m('acervo:9')]) for (const curId of [null, 't0']) for (const deeplink of [false, true]) for (const atualizando of [false, true]) {
    restauracoes.push({
      marcador: marc?.trackId ?? null, curId, deeplink, atualizando,
      saida: marcador.decidirRestauracao({ marcador: marc, curId, deeplink, ids: new Set(['t0', 't1']), atualizando }),
    });
  }
  // ── smart buffer: a próxima faixa desbloqueada do caminho, se ainda não está no aparelho ──
  const buffers = [];
  for (const logado of [false, true]) for (const lista of [null, ['t4', 't1', 'zz', 't0', 't2'], ['zz']]) for (const de of [-1, 0, 2, 4, 5]) {
    for (const guardadas of [[], ['t1'], ['t0', 't3', 't5']]) {
      const ctx = { tracks: catalogo, session: logado ? { name: 'a' } : null, cached: Object.fromEntries(guardadas.map((id) => [id, true])), shuffle: false, repeat: false, cur: de, ...(lista ? { fila: lista } : {}) };
      buffers.push({ logado, fila: lista, de, baixadas: guardadas, saida: fila.prefetchTarget(ctx, de) });
    }
  }
  // ── link de música e endereço de faixa ──
  const PROPRIO = 'music.thiagotn.com';
  const comLink = [
    'olha isso https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10s, que som!', 'https://youtu.be/dQw4w9WgXcQ', 'https://youtu.be/curto',
    'https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1', 'https://www.youtube.com/shorts/dQw4w9WgXcQ', 'https://www.youtube.com/playlist?list=PL123',
    'https://www.youtube.com/@canal', 'https://m.youtube.com/live/dQw4w9WgXcQ?feature=share', 'HTTPS://YOUTU.BE/dQw4w9WgXcQ',
    'https://soundcloud.com/artista/uma-faixa', 'https://soundcloud.com/artista/sets', 'https://soundcloud.com/artista', 'https://soundcloud.com/artista/sets/album',
    'https://on.soundcloud.com/AbCdEf', 'https://on.soundcloud.com/a/b', 'https://exemplo.com/audio/minha%20faixa.MP3?x=1', '(https://exemplo.com/a.flac).',
    'https://exemplo.com/pagina.html', 'sem link nenhum', '', 'ftp://exemplo.com/a.mp3', 'https://music.thiagotn.com/t/artista-faixa-AbC123',
    'https://music.thiagotn.com/arquivo.ogg', 'http://[::1', 'veja "https://youtu.be/dQw4w9WgXcQ" e https://soundcloud.com/a/b',
  ];
  const links = comLink.map((texto) => { const saida = elo.acharLink(texto, PROPRIO); return { texto, saida, rotulo: saida ? elo.rotuloDoLink(saida) : null }; });
  const paraSlug = ['Maré Baixa', '  Céu de Sódio!!  ', '', '日本語', 'a'.repeat(70), 'um-dois_três   QUATRO', 'palavra '.repeat(12)];
  const paraCaminho = [
    { id: 'AbC123', title: 'Neon na Chuva', artist: 'Kaio Ruas' }, { id: 'acervo:0F8FAD5B-D9CB-469F-A165-70867728950E', title: 'x', artist: 'y' },
    { id: 'zz9', title: '', artist: '' }, { id: '3f2a', title: 'do acervo sem prefixo', artist: 'a', source: 'acervo' },
  ];
  const caminhos = ['/t/kaio-ruas-neon-na-chuva-AbC123', '/t/_0f8fad5bd9cb469fa16570867728950e', '/t/AbC123/', '/t/', '/t/a/b', '/x/AbC123', '/t/_curto', '/t/so-um-!!'];
  const elos = {
    proprio: PROPRIO, links,
    slug: paraSlug.map((entrada) => ({ entrada, saida: partilha.slugify(entrada) })),
    caminho: paraCaminho.map((f) => ({ id: f.id, titulo: f.title, artista: f.artist, acervo: f.source === 'acervo', saida: partilha.trackPath(f) })),
    titulo: ['01 - Minha_Faixa.mp3', 'C:\\Users\\x\\Música\\ao  vivo.FLAC', '/sdcard/Download/sem extensao', 'arquivo.tar.gz', '.mp3', 'nome.comextensaolonga'].map((entrada) => ({ entrada, saida: subida.tituloDoArquivo(entrada) })),
    prazo: [0, 1, 60 * 1024 * 1024, 60 * 1024 * 1024 + 1, 200 * 1024 * 1024, 5 * 1024 * 1024 * 1024].map((entrada) => ({ entrada, saida: subida.prazoDeAcompanhamento(entrada) })),
    lerCaminho: caminhos.map((entrada) => ({ entrada, saida: partilha.parseTrackPath(entrada) })),
  };
  // ── preferências que seguem a conta ──
  const brutas = [
    null, 'texto', {}, { tema: 'dracula', idioma: 'en', opacity: 0.55, blur: 12, wall: 'imagem' }, { tema: 'tema-que-nao-existe', idioma: 'fr', wall: 'video' },
    { opacity: 0.5499999999999999, blur: 12.6 }, { opacity: 0.1, blur: -3 }, { opacity: 7, blur: 900 }, { opacity: '0.5', blur: null, tema: 3 },
    { tema: 'github-light', extra: true }, { opacity: 0.3 }, { blur: 0, wall: 'nenhum' }, { idioma: 'pt-BR', wall: 'capa' },
  ];
  const paraDecidir = [
    { conta: undefined, local: { tema: 'dracula' }, pendente: { tema: 'nord' }, adotado: false },
    { conta: {}, local: {}, pendente: {}, adotado: false },
    { conta: {}, local: { tema: 'dracula', idioma: 'en', opacity: 0.8 }, pendente: {}, adotado: false },
    { conta: {}, local: { tema: 'dracula', idioma: 'en' }, pendente: {}, adotado: true },
    { conta: { tema: 'nord', blur: 10 }, local: { tema: 'dracula', blur: 10 }, pendente: {}, adotado: false },
    { conta: { tema: 'nord' }, local: { tema: 'dracula', wall: 'nenhum' }, pendente: { tema: 'github-light' }, adotado: true },
    { conta: { tema: 'nord', idioma: 'es', opacity: 0.6, blur: 4, wall: 'imagem' }, local: {}, pendente: {}, adotado: true },
    { conta: { tema: 'nord' }, local: { tema: 'nord' }, pendente: { opacity: 0.5 }, adotado: false },
    { conta: { tema: 'tema-de-outra-versao' }, local: { tema: 'dracula' }, pendente: {}, adotado: false },
  ];
  const prefs = {
    limites: { opacidadeMin: limites.OPACITY_MIN, opacidadeMax: limites.OPACITY_MAX, desfoqueMax: limites.BLUR_MAX, opacidadeAoEnviar: limites.OPACITY_ON_UPLOAD },
    ler: brutas.map((entrada) => ({ entrada, saida: gosto.lePrefs(entrada) })),
    decidir: paraDecidir.map((e) => ({ conta: e.conta ?? null, local: e.local, pendente: e.pendente, adotado: e.adotado, saida: gosto.decidirPrefs(e) })),
    wall: [['capa', ''], ['imagem', ''], ['imagem', 'x'], ['nenhum', ''], ['nenhum', 'x']].map(([wall, img]) => ({ wall, img, saida: gosto.wallEfetivo(wall, img) })),
  };
  // ── biblioteca ──
  const roteiros = [[], [['a', true]], [['a', true], ['a', false]], [['a', true], ['b', true], ['a', true]], [['a', false], ['b', true], ['c', false], ['b', false]]];
  const filasDeCurtidas = roteiros.map((ops) => ({ ops: ops.map(([id, curtir]) => ({ id, curtir })), saida: ops.reduce((f, [id, c]) => curtidas.enfileirar(f, id, c), curtidas.FILA_VAZIA) }));
  const F = (add, remove) => ({ add, remove });
  const aplicacoes = [[['x', 'y'], F([], [])], [['x', 'y'], F(['z', 'x'], ['y'])], [[], F(['a', 'b'], ['c'])], [['a', 'b', 'c'], F([], ['a', 'c'])]]
    .map(([ids, f]) => ({ ids, fila: f, saida: curtidas.aplicarFila(ids, f) }));
  const sobras = [[F(['a', 'b'], ['c']), F(['a'], ['c'])], [F(['a'], []), F([], [])], [F(['a'], ['b']), F(['a'], ['b'])], [F(['a', 'd'], ['b']), F(['x'], ['b', 'y'])]]
    .map(([atual, enviada]) => ({ atual, enviada, saida: curtidas.semOQueSubiu(atual, enviada) }));
  const movimentos = [[['a', 'b', 'c'], 'b', 1], [['a', 'b', 'c'], 'b', -1], [['a', 'b', 'c'], 'a', -1], [['a', 'b', 'c'], 'c', 1], [['a', 'b', 'c'], 'z', 1], [['a'], 'a', 1], [[], 'a', -1]]
    .map(([ids, id, dir]) => ({ ids, id, dir, saida: ordem.moverNaOrdem(ids, id, dir) }));
  const I = (trackId, em) => ({ trackId, titulo: 't-' + trackId, artista: 'x', dur: 10, em });
  const juncoes = [[[I('a', 5), I('b', 3)], []], [[I('a', 5), I('b', 3)], [I('b', 9), I('c', 4)]], [[], [I('a', 1), I('a', 2)]], [[I('a', 5)], [I('a', 5)]]]
    .map(([servidor, pend]) => ({ servidor, fila: pend, saida: ouvidas.comAFila(servidor, pend) }));
  const T = (id, source, owner) => ({ id, title: id, artist: 'x', genre: 'g', dur: 10, art: '', stream: 's', ...(source ? { source } : {}), ...(owner ? { owner } : {}) });
  const acervoMisto = [T('acervo:1', 'acervo'), T('acervo:2', 'acervo', 'ana'), T('p1'), T('p2'), T('acervo:3', 'acervo'), T('p3')];
  const marcasDeCurtida = { p2: true, 'acervo:1': true, sumiu: true };
  const marcasDeCache = { p3: true, 'acervo:2': true, fora1: true, fora2: true };
  const listaDaPlaylist = ['p3', 'nao-esta', 'acervo:1', 'p1'];
  const ouvidasAgora = [I('p2', 9), I('saiu', 8), I('acervo:3', 7)];
  const recortes = visao.LIBRARY_SEGMENTS.map((seg) => {
    const marks = { liked: marcasDeCurtida, cached: marcasDeCache, playlist: listaDaPlaylist };
    return {
      seg,
      visiveis: visao.visibleTracks({ tracks: acervoMisto, tab: 'library', q: '', genre: 'tudo', seg, ...marks, historico: ouvidasAgora }).map((t) => t.id),
      escondidas: visao.hiddenInSegment(seg, marks, acervoMisto),
    };
  });
  const biblioteca = {
    faixas: acervoMisto.map((t) => ({ id: t.id, acervo: t.source === 'acervo', dono: t.owner ?? null })),
    curtidas: Object.keys(marcasDeCurtida), baixadas: Object.keys(marcasDeCache), playlist: listaDaPlaylist, historico: ouvidasAgora,
    recortes,
    ordem: visao.LIBRARY_SEGMENTS,
    visitante: { recortes: visao.visibleLibrarySegments(null), padrao: visao.defaultLibrarySegment(null) },
    logado: { recortes: visao.visibleLibrarySegments({ name: 'a' }), padrao: visao.defaultLibrarySegment({ name: 'a' }) },
  };
  return JSON.stringify({
    elos,
    prefs,
    curtidasEnfileirar: filasDeCurtidas,
    curtidasAplicar: aplicacoes,
    curtidasSobra: sobras,
    moverNaOrdem: movimentos,
    historicoComAFila: juncoes,
    biblioteca,
    fila: { sorteios: SORTEIOS, premium: marcas, casos: passos, buffer: buffers },
    valeRetomar: retomadas,
    decodificarPicos: textos.map((t) => ({ entrada: t, saida: onda.decodificarPicos(t) })),
    reamostrarPicos: reamostras.map(([picos, barras]) => ({ picos, barras, saida: onda.reamostrarPicos(picos, barras) })),
    barCount: [0, 10, 36, 37, 300, 599, 600, 601, 5000].map((l) => ({ entrada: l, saida: onda.barCount(l) })),
    nivelLiso: onda.NIVEL_LISO,
    observar: observacoes,
    limiarDeEscuta: [0, 10, 59, 60, 61, 400].map((d) => ({ entrada: d, saida: marcador.limiarDeEscuta(d) })),
    posicaoDeRetomada: [[0, 200], [4.9, 200], [5, 200], [100, 200], [190, 200], [190.1, 200], [50, 0], [8, 12]].map(([pos, dur]) => ({ pos, dur, saida: marcador.posicaoDeRetomada(pos, dur) })),
    decidirRestauracao: restauracoes,
    slugGenre: generos.map((g) => ({ entrada: g, saida: formato.slugGenre(g) })),
    fmtTime: tempos.map((t) => ({ entrada: t, saida: formato.fmtTime(t) })),
    isPremium: premium,
    isLocked: trancada,
    canUpload: envio,
    demo: demo.demoTracks().map((t) => ({ id: t.id, title: t.title, artist: t.artist, genre: t.genre, dur: t.dur })),
  }, null, 2) + '\n';
}

// ── textos ─────────────────────────────────────────────────────────────
const nomeAndroid = (chave) => chave.replace(/[^A-Za-z0-9_]/g, '_');
const parametros = (texto) => [...new Set([...texto.matchAll(/\{(\w+)\}/g)].map((m) => m[1]))];

/** Escapa para um `<string>` do Android; `ordem` fixa a posição de cada `{param}`. */
function paraAndroid(texto, ordem) {
  let s = texto.replace(/\\/g, '\\\\').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  s = s.replace(/'/g, "\\'").replace(/"/g, '\\"').replace(/\n/g, '\\n');
  if (ordem.length) s = s.replace(/%/g, '%%');
  s = s.replace(/\{(\w+)\}/g, (tudo, p) => (ordem.includes(p) ? `%${ordem.indexOf(p) + 1}$s` : tudo));
  if (/^[@?]/.test(s)) s = '\\' + s;
  if (/^\s|\s$/.test(s)) s = `"${s}"`;
  return s;
}

function stringsXml(locale, catalogos, trocas) {
  const base = catalogos['pt-BR'];
  const linhas = [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<!-- GERADO por scripts/android-sync.mjs a partir de packages/core/src/i18n. Não edite: mude o catálogo do core',
    '     ou android/i18n-android.json e rode `pnpm android:sync`. Parâmetros seguem a ordem em que aparecem em pt-BR. -->',
    '<resources>',
  ];
  for (const chave of Object.keys(base)) {
    const frase = trocas[chave]?.[locale] ?? catalogos[locale][chave];
    const emPt = trocas[chave]?.['pt-BR'] ?? base[chave];
    // A ordem dos parâmetros é a do português, para a posição valer nos três idiomas.
    const ordem = parametros(typeof emPt === 'string' ? emPt : emPt.one + emPt.other);
    for (const p of parametros(typeof frase === 'string' ? frase : frase.one + frase.other)) if (!ordem.includes(p)) ordem.push(p);
    const nome = nomeAndroid(chave);
    const fmt = ordem.length ? '' : ' formatted="false"';
    if (typeof frase === 'string') {
      linhas.push(`    <string name="${nome}"${fmt}>${paraAndroid(frase, ordem)}</string>`);
    } else {
      linhas.push(`    <string name="${nome}__one"${fmt}>${paraAndroid(frase.one, ordem)}</string>`);
      linhas.push(`    <string name="${nome}__other"${fmt}>${paraAndroid(frase.other, ordem)}</string>`);
    }
  }
  linhas.push('</resources>', '');
  return linhas.join('\n');
}

/** Frases que citam tecla e ainda não têm troca em `i18n-android.json`: aviso, não erro. */
function citamTecla(catalogo, trocas) {
  const tecla = /\[(?:[a-z]|esc|enter|space|espaço|espacio)\]|\btecle\b|\bteclado\b|\bpress\b|\bpulsa\b|j\/k|\bmouse\b|\bkeyboard\b/i;
  return Object.entries(catalogo)
    .filter(([chave, f]) => !trocas[chave] && tecla.test(typeof f === 'string' ? f : f.one + f.other))
    .map(([chave]) => chave);
}

// ── saída ──────────────────────────────────────────────────────────────
const core = await carregarCore();
const caminhoTrocas = join(ANDROID, 'i18n-android.json');
const trocas = existsSync(caminhoTrocas) ? JSON.parse(readFileSync(caminhoTrocas, 'utf8')) : {};
for (const chave of Object.keys(trocas)) {
  if (chave.startsWith('$')) { delete trocas[chave]; continue; }
  if (!(chave in core.catalogos['pt-BR'])) { console.error(`i18n-android.json: a chave "${chave}" não existe no core`); exit(1); }
  for (const l of ['pt-BR', 'en', 'es']) if (trocas[chave][l] === undefined) { console.error(`i18n-android.json: "${chave}" sem ${l}`); exit(1); }
}

const PASTA = { 'pt-BR': 'values', en: 'values-en', es: 'values-es' };
const destinos = [
  [join(ANDROID, 'app/src/test/resources/temas.json'), temasJson(core)],
  [join(ANDROID, 'app/src/test/resources/casos.json'), casosJson(core)],
  ...Object.keys(PASTA).map((l) => [join(ANDROID, 'app/src/main/res', PASTA[l], 'strings_core.xml'), stringsXml(l, core.catalogos, trocas)]),
];

let fora = 0;
for (const [arquivo, conteudo] of destinos) {
  const atual = existsSync(arquivo) ? readFileSync(arquivo, 'utf8') : null;
  if (atual === conteudo) continue;
  fora++;
  const rel = arquivo.slice(RAIZ.length);
  if (CHECK) console.error(`fora de sincronia: ${rel}`);
  else { mkdirSync(dirname(arquivo), { recursive: true }); writeFileSync(arquivo, conteudo); console.log(`escrito: ${rel}`); }
}

const pendentes = citamTecla(core.catalogos['pt-BR'], trocas);
if (!CHECK && pendentes.length) console.log(`\n${pendentes.length} frases ainda citam teclado e não têm troca em android/i18n-android.json:\n  ${pendentes.join('\n  ')}`);
if (CHECK && fora) { console.error('\nrode `pnpm android:sync` e commite o resultado.'); exit(1); }
if (!fora) console.log('android: temas, textos e casos em sincronia com o core.');
