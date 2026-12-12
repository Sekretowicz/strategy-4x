---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/AirRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/AirRulesTest.java"
  - "core/src/test/java/dev/game4x/core/mechanics/AirMissionsTest.java"
---

# core.mechanics: авиация

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.AirRules` — авиация: самолёт (`TAG_AIR`) по карте не ходит, стоит на базе (`base`: свой город или
аэродром `Job.AIRFIELD` на своей или ничьей клетке без чужих юнитов) или на своём авианосце с местом
(`canLand`; авианосец — корабль с меткой `TransportRules.TAG_CARRIES_AIR`, `isCarrier`, `hangarSpace`,
`carrierFor`; сухопутных он не возит) и раз в ход перелетает (`rebase`) не дальше `UnitDef.rebase` клеток.
Аэродром строит рабочий с меткой `work_airfield` на своей или ничьей суше (`Work.FOREIGN`) и уходит в него.
Задания — одно за ход в радиусе `UnitDef.range`: бомбёжка (`canBomb`, `bomb`, итог — `Sortie`; метка
`air_bombing`) — обстрел `BombardRules.volley`, до которого три преграды: дежурный истребитель (`interceptor`;
шанс — `BombardParams.interceptPercent`, по невидимке `stealth` — свой; бой насмерть, перехваченный не бомбит),
зенитная батарея города (`battery`, `Stat.AIR_DEFENSE`), юниты ПВО клетки (`UnitDef.airDefense`,
`flakPermille`); дежурство (`patrol`, `patrolling`, метка `air_intercept`) — приказ `UnitOrder.INTERCEPT`,
перехват во всём радиусе истребителя раз за ход. Точной бомбёжки и разведки нет. ИИ — `Barrage.fly`.
