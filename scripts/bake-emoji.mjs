// Запекает эмодзи Twemoji (SVG) в PNG для assets/src/main/resources/proc/emoji.
// Запуск в пустой папке: npm i @twemoji/svg @resvg/resvg-js; node bake-emoji.mjs <каталог> 64 <коды...>
// Список кодов — assets/.../proc/ProcEmoji.java.
// Код из TINTED — свой значок: чужой SVG с перекрашенными цветами (в Twemoji нет угля, берём камень и черним).
import {Resvg} from '@resvg/resvg-js';
import fs from 'fs';
const TINTED = {
  coal: {from: '1faa8', colors: {'#66757F': '#15161A', '#99AAB5': '#26282E', '#CCD6DD': '#3A3E46', '#E1E8ED': '#5A606A'}},
};
const [,, outDir, size, ...codes] = process.argv;
fs.mkdirSync(outDir, {recursive: true});
for (const c of codes) {
  const tint = TINTED[c];
  const f = `node_modules/@twemoji/svg/${tint ? tint.from : c}.svg`;
  if (!fs.existsSync(f)) { console.log('MISSING', c); continue; }
  let svg = fs.readFileSync(f, 'utf8');
  if (tint) for (const [a, b] of Object.entries(tint.colors)) svg = svg.replaceAll(a, b);
  const png = new Resvg(svg, {fitTo: {mode: 'width', value: +size}}).render().asPng();
  fs.writeFileSync(`${outDir}/${c}.png`, png);
}
