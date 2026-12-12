---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/VisionRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/VisionRulesTest.java"
---

# core.mechanics: туман войны

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

Туман войны по Civ3 (`GameRules.vision`, `VisionParams`; `NONE` — тумана нет, все видят всё; правила оригинала —
`REFERENCE_CIV3_MECHANICS.md`, «Обзор и туман войны», решения — `docs/design/vision.md`): ведёт сам
`World` — смотрящие (юнит, город, каждая клетка территории игрока) видят на `radius` шагов, город — на
`cityRadius`, с возвышенности (`heights` по id рельефа, у клетки — наибольшая из трёх осей) ещё кольцо, если между
ними есть клетка ниже смотрящего, юнит с меткой `UnitDef.TAG_RADAR` — на `radarRadius` сквозь рельеф. Видимость —
счётчик смотрящих на пару (игрок, клетка) (`sightCount`, `visible`), разведанное — `Bits` (`explored`); правится
по ходу дела в `addUnit`, `removeUnit`, `setUnitTile` (сначала новая округа, потом снять старую), `setUnitOwner`,
`addCity`, `removeCity`, `setCityOwner`, `claimTile` — менять владельца клетки или юнита в обход них нельзя.
Скрывшуюся клетку игрок запоминает (`knownImprovements`, `knownOwner`, города — `cityMemoryAt`, `cityMemory*`, номер
записи непостоянен); `rebuildVision` — сверка с нуля для тестов; варвары видят всё. `core.mechanics.VisionRules` —
`giveMap` (обмен картами действием, пунктом сделки не стал), `exploredCount`. В снимке — `fog`, `explored`,
`visible`, `knownImprovements`, `knowsImprovement`, `knownOwner`, `rememberedCityAt`, `rememberedCity*`; правду
снимок несёт по-прежнему — прятать скрытое должен клиент (в `desktop` прячет: `desktop/CLAUDE.md`, «Туман войны»). ИИ тумана не учитывает (видит всё).
