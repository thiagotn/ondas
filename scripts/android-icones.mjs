// Gera android/.../ui/componentes/Icones.kt a partir do @phosphor-icons/react que a PWA já usa.
// Rode à mão quando o design system ganhar um ícone: `node scripts/android-icones.mjs`.
import fs from 'node:fs';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const raiz = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const require = createRequire(path.join(raiz, 'packages/web/package.json'));
const defs = path.join(path.dirname(require.resolve('@phosphor-icons/react')), 'defs');

// nome → pesos usados pelo design system "ondas Android"
const ICONES = {
  Palette: ['regular'], User: ['regular'], CheckCircle: ['fill'], Heart: ['regular', 'fill'],
  DownloadSimple: ['regular'], CircleNotch: ['regular'], Pause: ['fill'], Play: ['fill'],
  Flame: ['regular', 'fill'], MagnifyingGlass: ['regular', 'fill'], Disc: ['regular', 'fill'],
  ShareNetwork: ['regular'], SkipBack: ['fill'], SkipForward: ['fill'], Shuffle: ['regular'], Repeat: ['regular'],
};

function paths(nome, peso) {
  const src = fs.readFileSync(path.join(defs, nome + '.es.js'), 'utf8');
  const ini = src.indexOf(`"${peso}",`);
  if (ini < 0) throw new Error(`peso ausente: ${nome} ${peso}`);
  const ds = [...src.slice(ini, src.indexOf('\n  ]', ini)).matchAll(/d: "([^"]+)"/g)].map((m) => m[1]);
  if (!ds.length) throw new Error(`sem path: ${nome} ${peso}`);
  return ds;
}

let out = `// GERADO por scripts/android-icones.mjs a partir de @phosphor-icons/react. Não edite à mão.
package com.thiagotn.ondas.ui.componentes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun icone(nome: String, vararg ds: String): ImageVector =
    ImageVector.Builder(name = nome, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 256f, viewportHeight = 256f)
        .apply { ds.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) } }
        .build()

/** Os ícones Phosphor do design system. O sufixo \`Fill\` é o peso preenchido (estado ligado). */
object Icones {
`;
for (const [nome, pesos] of Object.entries(ICONES)) {
  for (const peso of pesos) {
    const id = nome + (peso === 'fill' ? 'Fill' : '');
    out += `    val ${id}: ImageVector by lazy { icone("${id}", ${paths(nome, peso).map((d) => JSON.stringify(d)).join(', ')}) }\n`;
  }
}
out += '}\n';
fs.writeFileSync(path.join(raiz, 'android/app/src/main/kotlin/com/thiagotn/ondas/ui/componentes/Icones.kt'), out);
console.log('Icones.kt escrito.');
