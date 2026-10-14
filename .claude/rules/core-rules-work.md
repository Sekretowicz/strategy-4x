---
paths:
  - "core/src/main/java/dev/game4x/core/rules/WorkRules.java"
  - "core/src/test/java/dev/game4x/core/rules/WorkRulesTest.java"
  - "core/src/test/java/dev/game4x/core/rules/RailroadTest.java"
---

# core.rules: работы рабочих и железные дороги

Общее о правилах — `core/src/main/java/dev/game4x/core/rules/CLAUDE.md`.

`core.rules.WorkRules` — работы рабочих (`Job`: дорога, шахта, орошение, крепость; свойства работы —
метка юнита, урожай, поле записи улучшений и номер в нём — в самом `Job`, в мире работа хранится как `Job.stored()`): улучшения клетки —
`short` в `World`, разбитый на поля (`Job.Layer`: биты 0–1 транспорт — уровни, дорога 1, под железную дорогу 2; биты 2–6 поле — шахта 1,
орошение 2; биты 7–11 сооружение — крепость 1, колония 2; биты 12–15 свободны под порчу клетки): в поле одно улучшение, поэтому улучшения одного поля
вытесняют друг друга сами, а разных — уживаются; проверка — `job.in(запись)`, добавление — `job.addTo`, запись одного улучшения — `job.code()`.
Железная дорога — `Job.RAILROAD` (метка `work_railroad`, транспорт 2: считается и за дорогу, разорение оставляет
дорогу): только поверх дороги (`Work.NO_ROAD`; приказ «тянуть до клетки» сначала кладёт дорогу), нужны технология и
ресурсы работы (`JobDef.requiresResources`, `WorkRules.supplied` — дошли хотя бы до одного города владельца, иначе
`Work.NO_RESOURCE`); шаг между клетками с ней стоит ноль (`UnitRules.stepCost`; `World.hasRailroads` выключает оценку
поиска пути), шахте и орошению прибавляет `GameRules.railroadBonus`; под городом появляется сама (`WorkRules.endTurn`).
