---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/OccupationRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/OccupationRulesTest.java"
  - "core/src/test/java/dev/game4x/core/mechanics/CitizenNationalityTest.java"
---

# core.mechanics: захваченные города

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.OccupationRules` — захваченные города по Civ3 (числа — `MoodParams.occupation`, `OccupationParams`;
`NONE` — захват без последствий): взятый город помечен (`World.cityUnsettled`), в конце хода жители прежнего
владельца решают, сопротивляться ли (`resistChance`: отношение культур держав и формы правления —
`GovernmentDef.resistance`); сопротивляющиеся (`World.cityResisters`, `cityResistNation`) не работают, не едят,
в `MoodRules.mood` не входят (`CityWorkers.citizens` — жители без них), стройку не ускорить (`Hurry.RESISTANCE`);
гарнизон (`garrison`: сухопутные с атакой или защитой) усмиряет по одному на юнита за ход; `aggrieved` — жители,
с чьей державой владелец воюет (рождённые довольными недовольны); ассимиляция — `GovernmentDef.assimilation`;
переход города — `flipPressure`, `flipDivisor`, `flipChance`, `safeGarrison`, `garrisonFor`, сам переход —
`CityTransfer.defect` (гарнизон пропадает, новый владелец получает в городе `CityProduction.bestDefender` — сильнейшего
сухопутного защитника, которого город может для него строить). Всё случайное — `OccupationRules.endTurn(world, random)`: звать после
`UnitRules.endTurn`, как `BarbarianRules.endTurn`; `settle` решает о сопротивлении сразу (клиенту для окна
советника). У экспансионистов (`CivDef.EXPANSIONIST`) ассимиляция вдвое быстрее. Что цивилизация меняет числом —
`CivDef.modifiers` (та же система эффектов): `Stat.BUILDING_COST` — цена построек по меткам и id, кроме великих чудес
(`BuildingRules.cost(мир, город, постройка)`, кэш на игрока — `World.buildingCost`; цену постройки брать только
так, не из `BuildingDef.cost`), `Stat.BORDER_CULTURE` — пороги культуры для границ (`World.borderCulturePercent`,
`CityBorders.borderLevel(мир, город)`); сама черта-строка этого не даёт — модификаторы кладёт импортёр. Взявший город силой забирает
долю казны (`CityTransfer.plunder`); город помнит это — `World.cityConquered`, `cityLoot`. В снимке —
`cityResisters`, `cityAggrieved`, `cityFlipRisk`.
