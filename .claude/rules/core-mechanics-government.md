---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/GovernmentRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/GovernmentAndTradeTest.java"
---

# core.mechanics: наместник, ускорение, формы правления

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

Наместник — биты `CityGovernor` на город (`World.cityGovernor`, образец новых городов —
`playerGovernor`, по умолчанию `MOODS`): `CityWorkers.keepOrder` усмиряет город и возвращает жителей на
клетки (зовётся из `assignWorkers`, после роста и в `endTurn`), поручения «налегать» меняют веса
расстановки, `AiPlayer.govern` ведёт производство городов с `PRODUCTION`. Поэтому тест, которому нужны
беспорядки, снимает поручение (`world.setPlayerGovernor(player, 0)` до основания города).
Ускорение — `CityHurry.canHurry` (причина отказа), `hurryCitizens`/`hurryGold`, `hurry`: способ — от формы
правления (`GovernmentRules.hurry`): жители за щиты (`MoodParams.hurryShields`), память о них —
`World.cityResentment` в ходах, `MoodRules.resentful`; или золото (`MoodParams.hurryGold` за щит, вдвое с
пустым ящиком). `core.mechanics.GovernmentRules` — формы правления (`GovernmentDef` в `GameRules.governments`,
у игрока — `World.playerGovernment`, без них действуют числа `MoodParams`): `revolt` уводит в переходную форму
(анархию) на `GameRules.anarchyTurns` ходов, после неё `adopt` принимает выбранную; от формы зависят
способ ускорения, предел военной полиции (`militaryPolice`) и содержание юнитов (`GovernmentDef.UnitSupport` из
записи GOVT): `freeUnits` — бесплатные на державу и по размеру каждого города (посёлок, город, мегаполис),
`unitSupport` — золото за ход сверх них (входит в `ResearchRules.income`), `nextUnitSupport` — во что обойдётся ещё
один (`ProductionPlanner`, `Term.UPKEEP`); `ResearchRules.disbandUnpaid` в начале `ResearchRules.endTurn` распускает
юнитов, пока казна и доход до платы за юнитов не покроют её (дешёвые первыми; TODO — в оригинале, возможно,
продаются постройки). Флаг `GovernmentDef.buildingUpkeep` (анархия — нет) обнуляет `BuildingRules.maintenance`.
Тест — `UnitSupportTest`.
