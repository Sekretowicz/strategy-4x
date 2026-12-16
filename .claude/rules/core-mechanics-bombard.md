---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/BombardRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/BombardRulesTest.java"
---

# core.mechanics: обстрел и ракеты

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.BombardRules` — обстрел по Civ3 и ракеты: стрелок (`shooter`: сухопутный или корабль с
`UnitDef.bombard` и `bombardRange`) бьёт по клетке в дальности (`canBombard` — причина отказа, `bombard` — итог в
`Result`), `rateOfFire` выстрелов с шансом `B / (B + D)`; цель — юнит, которого можно ранить (`victim`; не убивает
без меток `lethal_land`/`lethal_sea`), иначе жители и постройки города или улучшения клетки; цель — клетка с чужими юнитами с атакой или защитой, городом
или любым улучшением в чужих границах (`targetOwner`) (`GameRules.bombard`,
`BombardParams`; `Job.bombed`); ракета (`one_shot`) пропадает; тактическую (`TransportRules.TAG_TACTICAL`) возит
ракетоносец (`TAG_CARRIES_MISSILES`), и она стреляет с борта. `TransportRules.accepts`/`room` — кто кого возит.
Ядерных ракет и защитного обстрела нет. Город в одного жителя при взятии разрушается
(`CityTransfer.capture`); разрушенные города — руины в `World` (`ruinCount`, `ruinVictim`, `ruinBy`, `ruinKind`...).
