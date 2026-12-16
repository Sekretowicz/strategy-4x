---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/BarbarianRules.java"
  - "core/src/main/java/dev/game4x/core/ai/BarbarianAi.java"
  - "core/src/main/java/dev/game4x/core/data/BarbarianScale.java"
  - "core/src/test/java/dev/game4x/core/mechanics/BarbarianRulesTest.java"
---

# core.mechanics: варвары

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.BarbarianRules` — варвары: их юнитами владеет номер `World.barbarianPlayer()`
(сразу за последним игроком: перебор `player < playerCount()` варваров не задевает, а данные игрока под
этим номером есть), лагеря — параллельные массивы в `World` (клетка, счётчик до следующего юнита, восстание;
номер лагеря непостоянен), `canPlaceCamp` возвращает причину отказа, `placeCamp` ставит лагерь со сторожем,
вошедший в пустой лагерь юнит игрока разоряет его за золото (`UnitMovement.move` и победитель в `CombatRules.attack`),
`unitType`/`lineType` — каким типом варвары сейчас воюют (догоняют игроков: технологию должно знать больше
половины живых), `endTurn(world, random)` — лагеря появляются, копят отряд и восстают (звать после
`UnitTurn.endTurn`), `sack` — варвар грабит беззащитный город по соседству и исчезает с добычей. Числа —
`GameRules.barbarians` (`BarbarianParams`); без них варваров нет. Обычно числа выводятся из одного —
агрессивности варваров: `BarbarianScale.params(агрессивность, типы юнитов)` (0 — нет варваров, уровни Civ3 —
константы `SEDENTARY` 50, `ROAMING` 100 — прежние числа, `RESTLESS` 150, `RAGING` 200; каждое число — степенная
кривая `base × (a/100)^exponent`, коэффициенты — `data/rules/barbarians.json`, сборка `core` кладёт `data/rules`
в classpath под `rules/`: `BarbarianScale.standard()`; мод — `DataRegistry.barbarianScale`); явные числа —
для тестов. Порог нападения и разброс цели ИИ варваров — тоже там (`attackPercent`, `targetJitter`). `CombatRules.attackPower`/`defensePower` —
грубые оценки силы для ИИ. `core.ai.BarbarianAi.playTurn(world, ..., random)` — ход варваров (после игроков,
перед концом хода): полный отряд выходит в набег на слабейший город в досягаемости или, если тот не по
силам, разорять улучшения (разорять нечего — отряд ждёт в лагере; вышедший без цели и без добычи в
досягаемости исчезает: набег кончен); намерение юнита — приказ `UnitOrder.RAID` (цель — клетка города, без цели —
разорять; работа приказа 1 — «из восставшего лагеря, шансов не считает»). Морские варвары: лагерь у моря
(`BarbarianRules.harbor` — соседняя вода, не озеро) раз в `shipTurns` ходов спускает корабль типа
`shipType` (сильнейший в атаке морской тип, известный большинству; начальный — `BarbarianParams.navalUnit`),
пока кораблей меньше `maxShips`; корабли ходит `BarbarianAi` без приказа — охотятся на корабли игроков,
иначе плывут в случайную сторону. Предел числа варваров — `BarbarianRules.maxUnits`/`room`
(`BarbarianParams.unitsPerPlayer`, `landTilesPerUnit`: на игрока и на клетки суши; на пределе лагеря не копят, не
восстают, не спускают корабли, новых лагерей нет; счёт юнитов по владельцу — `World.unitCountOf`, суша — `landTiles`).
ИИ игроков против варваров — `core.ai.BarbarianHunt` (см. ниже). Решения и их причины — `docs/design/barbarians.md`.
