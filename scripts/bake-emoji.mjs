// Запекает эмодзи Twemoji (SVG) в PNG для assets/src/main/resources/proc/emoji.
// Запуск в пустой папке: npm i @twemoji/svg @resvg/resvg-js; node bake-emoji.mjs <каталог> 64 <коды...>
// Список кодов — assets/.../proc/ProcEmoji.java.
import {Resvg} from '@resvg/resvg-js';
import fs from 'fs';
const [,, outDir, size, ...codes] = process.argv;
fs.mkdirSync(outDir, {recursive: true});
for (const c of codes) {
  const f = `node_modules/@twemoji/svg/${c}.svg`;
  if (!fs.existsSync(f)) { console.log('MISSING', c); continue; }
  const png = new Resvg(fs.readFileSync(f), {fitTo: {mode: 'width', value: +size}}).render().asPng();
  fs.writeFileSync(`${outDir}/${c}.png`, png);
}
