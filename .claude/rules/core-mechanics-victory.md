---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/VictoryRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/VictoryRulesTest.java"
  - "core/src/test/java/dev/game4x/core/mechanics/VictoryFixture.java"
---

# core.mechanics: победа и выбывание

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.VictoryRules` — победа и выбывание (`GameRules.victory`, `VictoryParams`: режимы `Mode`, предел ходов,
пределы и цены очков; `NONE` — победы нет): `endTurn` (последним в `UnitRules.endTurn`) начисляет очки за точки
победы (`World.victoryLocations`, `holder`), ведёт счёт, стирает выбывших (уничтоженных — `destroyed` — и при `NONE`;
потерю города `cityTaken` считает тоже всегда) (`defeat`: юниты и колонии пропадают, войны с выбывшим кончаются,
города сносятся — `CityTransfer.raze`, `World.removeCity`, после него номера городов непостоянны) и ищет победителя
(`World.winner`, `Win`: господство, завоевание, культура, очки, время); события сообщают правила сами —
`unitDefeated`, `cityTaken`, `techLearned`, `wonderBuilt` (всегда последним действием: выбывание меняет номера
городов); король — `UnitDef.TAG_KING`, счёт королей ведёт `World`; коалиция — `allied` (зафиксированный мир при
`VictoryParams.coalition`), `points`, `score`, `won`. В снимке — `victory`, `victoryLocation*`, `playerPoints`,
`playerScore`, `playerDefeated`, `playerInGame`, `playerWon`, `win`, `winner`, `turnsLeft`, `playerSpaceship`,
`spaceshipNeeded`. Цены очков за юнита, город, технологию и чудо — догадка, не оригинал; решения —
`docs/design/victory.md`. Космическая гонка (`Mode.SPACE_RACE`, `Win.SPACE`): корабль считает `BuildingRules`
(`spaceshipNeeded`, `spaceshipBuilt`, `spaceshipDone`, `spaceProgram`), победа — первой в проверке по игрокам;
город со своей программой ушёл — `cityLost` (из `CityTransfer.transfer`, `destroy`, `raze`) губит все части владельца и
пишет журнал `World.addSpaceshipLoss` (по нему клиент показывает окна). ИИ о
победе не знает, кроме гонки (`ProductionPlanner`, `Term.SPACE`).
