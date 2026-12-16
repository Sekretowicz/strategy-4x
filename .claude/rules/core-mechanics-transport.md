---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/TransportRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/TransportRulesTest.java"
---

# core.mechanics: перевозка по морю

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.TransportRules` — перевозка по морю: корабль (`TAG_SEA`) с `UnitDef.capacity` > 0 везёт столько
сухопутных юнитов владельца; груз стоит в стопке клетки корабля, его корабль — `World.unitCarrier` (в снимке
`MapSnapshot.unitCarrier`), `World.cargoCount`. Посадка — шаг сухопутного на воду со своим кораблём с местом
(`canStand` → `transportFor`; севший без приказа — часовой) или `board` в порту; высадка — шаг на сушу или
`unload` в порту; `relocate` переносит корабль с грузом (зовут `UnitMovement.move` и бой). В море груз не
защищается (`CombatRules.defender`, `defensePower`) и пропадает с кораблём (`World.removeUnit`; в городе —
сходит на берег); с борта нападает только `UnitTags.TAG_AMPHIBIOUS` (иначе `Attack.FROM_SHIP`). Варвары не
садятся. Пути «через море» для сухопутного нет (свой корабль — только мост): перевозку ведёт ИИ (`Convoy`).
