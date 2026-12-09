# Сторонний код

## OpenCiv3 (C7)

https://github.com/C7-Game/OpenCiv3 — лицензия MIT.

Портировано или воспроизведено по их коду:
- `assets/.../civ3/PcxReader.java` — по `ConvertCiv3Media/ReadPcx.cs`
- `assets/.../civ3/Civ3TerrainBlend.java` — правила выбора листа и спрайта рельефа
  по `C7Engine/TerrainTextureFiles.cs`
- `assets/.../civ3/Civ3TerrainOverlay.java` — правила выбора спрайтов холмов, гор, леса, болот
  по `C7/MapView.cs` и `C7/Lua/civ3/textures/terrain.lua`
- `civ3-import/.../BiqFile.java`, `Civ3Scenario.java` — раскладка секций и полей `.biq`
  по `QueryCiv3/`

```
MIT License

Copyright (c) OpenCiv3 contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## blast.c (zlib/contrib/blast)

https://github.com/madler/zlib/tree/master/contrib/blast — Mark Adler.

`civ3-import/.../PkwareDcl.java` — самостоятельная реализация на Java по алгоритму и таблицам
из `blast.c`; это изменённая версия, не оригинал.

```
Copyright (C) 2003 Mark Adler

This software is provided 'as-is', without any express or implied
warranty.  In no event will the author be held liable for any damages
arising from the use of this software.

Permission is granted to anyone to use this software for any purpose,
including commercial applications, and to alter it and redistribute it
freely, subject to the following restrictions:

1. The origin of this software must not be misrepresented; you must not
   claim that you wrote the original software. If you use this software
   in a product, an acknowledgment in the product documentation would be
   appreciated but is not required.
2. Altered source versions must be plainly marked as such, and must not be
   misrepresented as being the original software.
3. This notice may not be removed or altered from any source distribution.

Mark Adler    madler@alumni.caltech.edu
```

## Twemoji

https://github.com/jdecked/twemoji (пакет `@twemoji/svg`) — графика под лицензией CC-BY 4.0
(https://creativecommons.org/licenses/by/4.0/), авторские права Twitter, Inc и контрибьюторов.
Из SVG запечены PNG 64 px в `assets/src/main/resources/proc/emoji` (скрипт — `scripts/bake-emoji.mjs`);
используются значками юнитов и ресурсов процедурного рендера. Изменения: растеризация в PNG.
В публичной сборке и на странице игры нужна ссылка на авторов: «Emoji graphics © Twitter, Inc and other contributors, CC-BY 4.0».
